/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2026  Haoke Community Optimization
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package souch.smp.update;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import souch.smp.BuildConfig;
import souch.smp.update.HaokeUpdateModels.Availability;
import souch.smp.update.HaokeUpdateModels.Checkpoint;
import souch.smp.update.HaokeUpdateModels.DeviceRuntime;
import souch.smp.update.HaokeUpdateModels.ErrorCode;
import souch.smp.update.HaokeUpdateModels.ReleaseInfo;
import souch.smp.update.HaokeUpdateModels.UpdateConfig;
import souch.smp.update.HaokeUpdateModels.UpdateValidationException;
import souch.smp.update.HaokeUpdateModels.VerificationResult;

/**
 * Single-owner Android lifecycle controller for Haoke signed v1 update notifications:
 * - Reads actual installed package, versionCode, signing certificate SHA-256, SDK and ABIs
 * - Single-flight HTTPS check with real connection abort and generation guard
 * - Quiet foreground check with 1-minute debounce and bounded 2-retry session budget (1m, 5m)
 * - Cancels retries and in-flight auto checks immediately on background or active playback
 * - Manual check bypasses debounce/snooze/ignore without bypassing cryptographic or identity checks
 */
public final class HaokeUpdateManager {

    public interface ManualCheckCallback {
        void onManualCheckResult(@NonNull CheckOutcome outcome);
    }

    public interface AutoPromptListener {
        boolean isSafeToPrompt();
        void onPresentAutoUpdate(@NonNull ReleaseInfo release);
    }

    public static final class CheckOutcome {
        @Nullable public final Availability availability;
        @Nullable public final ReleaseInfo release;
        @Nullable public final ErrorCode errorCode;

        private CheckOutcome(@Nullable Availability availability, @Nullable ReleaseInfo release, @Nullable ErrorCode errorCode) {
            this.availability = availability;
            this.release = release;
            this.errorCode = errorCode;
        }

        public static CheckOutcome ok(@NonNull Availability a, @Nullable ReleaseInfo r) {
            return new CheckOutcome(a, r, null);
        }

        public static CheckOutcome fail(@NonNull ErrorCode code) {
            return new CheckOutcome(null, null, code);
        }
    }

    private static final String PREFS_FILE = "haoke_updates_v1";

    private final Context appContext;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean inFlight = new AtomicBoolean(false);
    private final AtomicInteger generation = new AtomicInteger(0);
    private final AtomicReference<HttpURLConnection> activeConnection = new AtomicReference<>(null);
    private final AtomicBoolean currentCancelled = new AtomicBoolean(false);

    @Nullable
    private UpdateConfig cachedConfig;
    @Nullable
    private HaokeUpdatePolicyStore policyStore;
    @Nullable
    private AutoPromptListener autoPromptListener;
    @Nullable
    private Runnable pendingRetryTask;
    private int sessionRetryCount = 0;
    private boolean foregroundActive = false;

    public HaokeUpdateManager(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void attachForeground(@NonNull AutoPromptListener listener) {
        this.autoPromptListener = listener;
        this.foregroundActive = true;
        scheduleAutomaticCheckIfEligible();
    }

    public void detachForeground() {
        this.foregroundActive = false;
        this.autoPromptListener = null;
        cancelPendingRetries();
        cancelInFlightIfAuto();
    }

    public void notifyBusyAudioActivity() {
        cancelPendingRetries();
    }

    public void scheduleAutomaticCheckIfEligible() {
        if (!foregroundActive || autoPromptListener == null || !autoPromptListener.isSafeToPrompt()) {
            return;
        }
        HaokeUpdatePolicyStore store = getPolicyStore();
        if (store == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (store.shouldDebounceAutoCheck(now)) {
            return;
        }
        startCheck(false, null);
    }

    public void checkManually(@NonNull ManualCheckCallback callback) {
        cancelPendingRetries();
        startCheck(true, callback);
    }

    public boolean markPresented(@NonNull ReleaseInfo release) {
        HaokeUpdatePolicyStore store = getPolicyStore();
        return store != null && store.markPresented(release.versionCode);
    }

    public void snoozeLater(@NonNull ReleaseInfo release) {
        HaokeUpdatePolicyStore store = getPolicyStore();
        if (store != null) {
            store.snoozeLater(release.versionCode, System.currentTimeMillis());
        }
    }

    public void ignoreVersion(@NonNull ReleaseInfo release) {
        HaokeUpdatePolicyStore store = getPolicyStore();
        if (store != null) {
            store.ignoreVersion(release.versionCode);
        }
    }

    private volatile boolean currentIsManual = false;

    private void startCheck(boolean manual, @Nullable ManualCheckCallback manualCallback) {
        if (manual && inFlight.get() && !currentIsManual) {
            abortActiveRequest();
        }
        if (!inFlight.compareAndSet(false, true)) {
            if (manual && manualCallback != null) {
                mainHandler.post(() -> manualCallback.onManualCheckResult(CheckOutcome.fail(ErrorCode.CANCELLED)));
            }
            return;
        }

        currentIsManual = manual;
        final int runGen = generation.incrementAndGet();
        final AtomicBoolean cancelFlag = new AtomicBoolean(false);
        currentCancelled.set(false);

        final UpdateConfig config = resolveConfig();
        final HaokeUpdatePolicyStore store = getPolicyStore();
        final DeviceRuntime device = resolveDeviceRuntime();

        if (config == null || store == null || device == null) {
            inFlight.set(false);
            if (manual && manualCallback != null) {
                mainHandler.post(() -> manualCallback.onManualCheckResult(CheckOutcome.fail(ErrorCode.INVALID_CONFIGURATION)));
            }
            return;
        }

        ioExecutor.execute(() -> {
            CheckOutcome outcome;
            try {
                long now = System.currentTimeMillis();
                store.recordCheckAttempt(now);
                Checkpoint prevCp = store.loadCheckpoint();
                String envJson = HaokeUpdateVerifier.fetchEnvelope(
                        config.feedUrl(), activeConnection, cancelFlag, HaokeUpdateVerifier.DEFAULT_TIMEOUT_MS);
                if (cancelFlag.get() || currentCancelled.get() || generation.get() != runGen) {
                    throw new UpdateValidationException(ErrorCode.CANCELLED);
                }
                VerificationResult res = HaokeUpdateVerifier.verifyEnvelope(
                        envJson, config, device, prevCp, System.currentTimeMillis());
                if (!store.saveCheckpoint(res.checkpoint)) {
                    throw new UpdateValidationException(ErrorCode.INVALID_CHECKPOINT);
                }
                outcome = CheckOutcome.ok(res.availability, res.release);
            } catch (UpdateValidationException e) {
                outcome = CheckOutcome.fail(e.code);
            } catch (Throwable t) {
                outcome = CheckOutcome.fail(ErrorCode.NETWORK_ERROR);
            } finally {
                inFlight.set(false);
            }

            final CheckOutcome finalOutcome = outcome;
            mainHandler.post(() -> {
                if (generation.get() != runGen) {
                    return;
                }
                if (manual) {
                    if (manualCallback != null) {
                        manualCallback.onManualCheckResult(finalOutcome);
                    }
                    return;
                }
                if (!foregroundActive || autoPromptListener == null) {
                    return;
                }
                if (finalOutcome.errorCode != null) {
                    if (finalOutcome.errorCode != ErrorCode.CANCELLED) {
                        scheduleBoundedRetry();
                    }
                    return;
                }
                sessionRetryCount = 0;
                if (finalOutcome.availability == Availability.AVAILABLE && finalOutcome.release != null) {
                    long now = System.currentTimeMillis();
                    if (store.canAutoPrompt(finalOutcome.release.versionCode, now)
                            && autoPromptListener.isSafeToPrompt()) {
                        if (store.markPresented(finalOutcome.release.versionCode)) {
                            autoPromptListener.onPresentAutoUpdate(finalOutcome.release);
                        }
                    }
                }
            });
        });
    }

    private void scheduleBoundedRetry() {
        if (!foregroundActive || sessionRetryCount >= HaokeUpdatePolicyStore.MAX_SESSION_RETRIES) {
            return;
        }
        cancelPendingRetries();
        long delayMs = (sessionRetryCount == 0)
                ? HaokeUpdatePolicyStore.RETRY_DELAY_1_MS
                : HaokeUpdatePolicyStore.RETRY_DELAY_2_MS;
        sessionRetryCount++;
        pendingRetryTask = () -> {
            pendingRetryTask = null;
            if (foregroundActive && autoPromptListener != null && autoPromptListener.isSafeToPrompt()) {
                startCheck(false, null);
            }
        };
        mainHandler.postDelayed(pendingRetryTask, delayMs);
    }

    private void cancelPendingRetries() {
        if (pendingRetryTask != null) {
            mainHandler.removeCallbacks(pendingRetryTask);
            pendingRetryTask = null;
        }
    }

    private void cancelInFlightIfAuto() {
        if (inFlight.get() && !currentIsManual) {
            abortActiveRequest();
        }
    }

    private void abortActiveRequest() {
        generation.incrementAndGet();
        currentCancelled.set(true);
        HttpURLConnection conn = activeConnection.getAndSet(null);
        if (conn != null) {
            ioExecutor.execute(() -> {
                try {
                    conn.disconnect();
                } catch (Throwable ignored) {
                }
            });
        }
        inFlight.set(false);
    }

    @Nullable
    private synchronized UpdateConfig resolveConfig() {
        if (cachedConfig != null) {
            return cachedConfig;
        }
        String certSha256 = readInstalledSigningCertSha256(appContext);
        if (certSha256 == null) {
            return null;
        }
        cachedConfig = new UpdateConfig(
                BuildConfig.HAOKE_SOFTWARE_ID,
                appContext.getPackageName(),
                BuildConfig.HAOKE_UPDATE_CHANNEL,
                certSha256,
                Collections.singletonMap(BuildConfig.HAOKE_UPDATE_KEY_ID, BuildConfig.HAOKE_UPDATE_PUBLIC_KEY_B64));
        return cachedConfig;
    }

    @Nullable
    private synchronized HaokeUpdatePolicyStore getPolicyStore() {
        if (policyStore != null) {
            return policyStore;
        }
        UpdateConfig cfg = resolveConfig();
        if (cfg == null) {
            return null;
        }
        SharedPreferences prefs = appContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE);
        policyStore = new HaokeUpdatePolicyStore(cfg.storageScopeKey(), new SharedPrefsBackend(prefs));
        return policyStore;
    }

    @Nullable
    private DeviceRuntime resolveDeviceRuntime() {
        try {
            PackageInfo pi = appContext.getPackageManager().getPackageInfo(appContext.getPackageName(), 0);
            int verCode;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                verCode = (int) pi.getLongVersionCode();
            } else {
                @SuppressWarnings("deprecation")
                int legacy = pi.versionCode;
                verCode = legacy;
            }
            List<String> abis;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && Build.SUPPORTED_ABIS != null) {
                abis = Arrays.asList(Build.SUPPORTED_ABIS);
            } else {
                List<String> legacyAbis = new ArrayList<>();
                @SuppressWarnings("deprecation")
                String abi1 = Build.CPU_ABI;
                @SuppressWarnings("deprecation")
                String abi2 = Build.CPU_ABI2;
                if (abi1 != null && !abi1.isEmpty()) legacyAbis.add(abi1);
                if (abi2 != null && !abi2.isEmpty() && !abi2.equals(abi1)) legacyAbis.add(abi2);
                abis = legacyAbis;
            }
            return new DeviceRuntime(verCode, Build.VERSION.SDK_INT, abis);
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    @SuppressWarnings("deprecation")
    private static String readInstalledSigningCertSha256(@NonNull Context ctx) {
        try {
            PackageManager pm = ctx.getPackageManager();
            Signature[] sigs = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo pi = pm.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                SigningInfo si = pi.signingInfo;
                if (si != null) {
                    sigs = si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
                }
            } else {
                PackageInfo pi = pm.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNATURES);
                sigs = pi.signatures;
            }
            if (sigs == null || sigs.length == 0 || sigs[0] == null) {
                return null;
            }
            return HaokeUpdateVerifier.sha256Hex(sigs[0].toByteArray());
        } catch (Throwable t) {
            return null;
        }
    }

    private static final class SharedPrefsBackend implements HaokeUpdatePolicyStore.KeyValueBackend {
        private final SharedPreferences prefs;

        SharedPrefsBackend(@NonNull SharedPreferences prefs) {
            this.prefs = prefs;
        }

        @Nullable
        @Override
        public String getString(@NonNull String key) {
            return prefs.getString(key, null);
        }

        @Override
        public long getLong(@NonNull String key, long defValue) {
            return prefs.getLong(key, defValue);
        }

        @Override
        public int getInt(@NonNull String key, int defValue) {
            return prefs.getInt(key, defValue);
        }

        @Override
        public boolean putAll(
                @Nullable String digestKey, @Nullable String digestVal,
                @Nullable String longKey1, long longVal1,
                @Nullable String longKey2, long longVal2,
                @Nullable String intKey1, int intVal1,
                @Nullable String intKey2, int intVal2) {
            try {
                SharedPreferences.Editor ed = prefs.edit();
                if (digestKey != null) ed.putString(digestKey, digestVal);
                if (longKey1 != null) ed.putLong(longKey1, longVal1);
                if (longKey2 != null) ed.putLong(longKey2, longVal2);
                if (intKey1 != null) ed.putInt(intKey1, intVal1);
                if (intKey2 != null) ed.putInt(intKey2, intVal2);
                return ed.commit();
            } catch (Throwable t) {
                return false;
            }
        }
    }
}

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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.Charset;

import souch.smp.update.HaokeUpdateModels.Checkpoint;

/**
 * Pure-Java reminder, debounce, snooze, ignore, and anti-rollback checkpoint state machine
 * implementing the Haoke foreground check & prompt policy.
 * Storage is scoped per (softwareId, applicationId, channel, certificateSha256).
 */
public final class HaokeUpdatePolicyStore {

    public static final long AUTO_DEBOUNCE_MS = 60_000L;
    public static final long LATER_SNOOZE_MS = 86_400_000L;
    public static final long RETRY_DELAY_1_MS = 60_000L;
    public static final long RETRY_DELAY_2_MS = 300_000L;
    public static final int MAX_SESSION_RETRIES = 2;

    private static final Charset UTF_8 = Charset.forName("UTF-8");

    public interface KeyValueBackend {
        @Nullable String getString(@NonNull String key);
        long getLong(@NonNull String key, long defValue);
        int getInt(@NonNull String key, int defValue);
        boolean putAll(
                @Nullable String digestKey, @Nullable String digestVal,
                @Nullable String longKey1, long longVal1,
                @Nullable String longKey2, long longVal2,
                @Nullable String intKey1, int intVal1,
                @Nullable String intKey2, int intVal2);
    }

    private final String prefix;
    private final KeyValueBackend backend;

    public HaokeUpdatePolicyStore(@NonNull String scopeKey, @NonNull KeyValueBackend backend) {
        this.prefix = HaokeUpdateVerifier.sha256Hex(scopeKey.getBytes(UTF_8))
                .substring(0, 16) + "_";
        this.backend = backend;
    }

    private String k(String name) {
        return prefix + name;
    }

    public boolean shouldDebounceAutoCheck(long nowMs) {
        long lastCheck = backend.getLong(k("last_check_ms"), -1L);
        if (lastCheck < 0L) {
            return false;
        }
        if (nowMs < lastCheck) {
            return false;
        }
        return (nowMs - lastCheck) < AUTO_DEBOUNCE_MS;
    }

    public boolean recordCheckAttempt(long nowMs) {
        return backend.putAll(null, null, k("last_check_ms"), nowMs, null, 0L, null, 0, null, 0);
    }

    @Nullable
    public Checkpoint loadCheckpoint() {
        long rev = backend.getLong(k("cp_rev"), -1L);
        if (rev < 0L) {
            return null;
        }
        String digest = backend.getString(k("cp_digest"));
        int maxVer = backend.getInt(k("cp_max_ver"), -1);
        if (digest == null || maxVer < 0) {
            return new Checkpoint(-1L, "", -1);
        }
        return new Checkpoint(rev, digest, maxVer);
    }

    public boolean saveCheckpoint(@NonNull Checkpoint cp) {
        return backend.putAll(
                k("cp_digest"), cp.digest,
                k("cp_rev"), cp.revision,
                null, 0L,
                k("cp_max_ver"), cp.maxVersionCode,
                null, 0);
    }

    public boolean canAutoPrompt(int releaseVersionCode, long nowMs) {
        int ignored = backend.getInt(k("ignored_ver"), -1);
        if (ignored == releaseVersionCode) {
            return false;
        }
        int snoozedVer = backend.getInt(k("snoozed_ver"), -1);
        long snoozedUntil = backend.getLong(k("snoozed_until_ms"), 0L);
        if (snoozedVer == releaseVersionCode) {
            return nowMs >= snoozedUntil;
        }
        int ackedVer = backend.getInt(k("acked_ver"), -1);
        return ackedVer < releaseVersionCode;
    }

    public boolean markPresented(int releaseVersionCode) {
        int prevAck = backend.getInt(k("acked_ver"), -1);
        int nextAck = Math.max(prevAck, releaseVersionCode);
        return backend.putAll(
                null, null,
                k("snoozed_until_ms"), 0L,
                null, 0L,
                k("acked_ver"), nextAck,
                k("snoozed_ver"), -1);
    }

    public boolean snoozeLater(int releaseVersionCode, long nowMs) {
        int prevAck = backend.getInt(k("acked_ver"), -1);
        int nextAck = Math.max(prevAck, releaseVersionCode);
        return backend.putAll(
                null, null,
                k("snoozed_until_ms"), nowMs + LATER_SNOOZE_MS,
                null, 0L,
                k("acked_ver"), nextAck,
                k("snoozed_ver"), releaseVersionCode);
    }

    public boolean ignoreVersion(int releaseVersionCode) {
        int prevAck = backend.getInt(k("acked_ver"), -1);
        int nextAck = Math.max(prevAck, releaseVersionCode);
        return backend.putAll(
                null, null,
                k("snoozed_until_ms"), 0L,
                null, 0L,
                k("acked_ver"), nextAck,
                k("ignored_ver"), releaseVersionCode);
    }
}

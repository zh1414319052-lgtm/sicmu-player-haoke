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

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import souch.smp.update.HaokeUpdateModels.Availability;
import souch.smp.update.HaokeUpdateModels.Checkpoint;
import souch.smp.update.HaokeUpdateModels.DeviceRuntime;
import souch.smp.update.HaokeUpdateModels.ErrorCode;
import souch.smp.update.HaokeUpdateModels.ReleaseInfo;
import souch.smp.update.HaokeUpdateModels.UpdateConfig;
import souch.smp.update.HaokeUpdateModels.UpdateValidationException;
import souch.smp.update.HaokeUpdateModels.VerificationResult;

/**
 * Strict, zero-dependency verifier and bounded HTTPS fetcher for Haoke Android v1
 * Ed25519 signed update feeds (https://haoke.org/api/client-updates/v1/{applicationId}/{channel}).
 */
public final class HaokeUpdateVerifier {

    public static final int MAX_ENVELOPE_BYTES = 65_536;
    public static final int MAX_PAYLOAD_BYTES = 32_768;
    public static final int DEFAULT_TIMEOUT_MS = 12_000;
    public static final long DAY_MS = 86_400_000L;
    public static final long CLOCK_SKEW_MS = 300_000L;
    public static final long MAX_LIFETIME_MS = 2L * DAY_MS;

    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private static final Pattern ID_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,79}$");
    private static final Pattern APP_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*(?:\\.[a-z][a-z0-9_]*)+$");
    private static final Pattern HEX64_PATTERN = Pattern.compile("^[a-f0-9]{64}$");
    private static final Pattern ISO_UTC_PATTERN = Pattern.compile(
            "^(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2}):(\\d{2}):(\\d{2})\\.(\\d{3})Z$");
    private static final Pattern BASE64_PATTERN = Pattern.compile(
            "^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$");

    private static final Set<String> VALID_ABIS = new HashSet<>(Arrays.asList(
            "arm64-v8a", "armeabi-v7a", "x86", "x86_64", "universal"));

    private static final Set<String> ENVELOPE_KEYS = new HashSet<>(Arrays.asList(
            "algorithm", "keyId", "payload", "signature"));
    private static final Set<String> PAYLOAD_KEYS = new HashSet<>(Arrays.asList(
            "schemaVersion", "applicationId", "channel", "revision", "issuedAt", "expiresAt", "status", "release"));
    private static final Set<String> RELEASE_KEYS = new HashSet<>(Arrays.asList(
            "releaseId", "softwareId", "versionCode", "versionName", "publishedAt",
            "notes", "pageUrl", "apkSha256", "certificateSha256", "sizeBytes", "minSdk", "abis"));
    private static final Set<String> NOTES_KEYS = new HashSet<>(Arrays.asList("zh", "en"));

    private static final int[] B64_INV = new int[128];
    private static final char[] B64_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    static {
        Arrays.fill(B64_INV, -1);
        for (int i = 0; i < B64_CHARS.length; i++) {
            B64_INV[B64_CHARS[i]] = i;
        }
    }

    private HaokeUpdateVerifier() {
    }

    public static void validateConfig(@NonNull UpdateConfig config, @NonNull DeviceRuntime device)
            throws UpdateValidationException {
        if (!ID_PATTERN.matcher(config.softwareId).matches()
                || !APP_ID_PATTERN.matcher(config.applicationId).matches()
                || !("stable".equals(config.channel) || "qa".equals(config.channel))
                || !HEX64_PATTERN.matcher(config.certificateSha256).matches()) {
            throw new UpdateValidationException(ErrorCode.INVALID_CONFIGURATION);
        }
        if (config.publicKeys.isEmpty()) {
            throw new UpdateValidationException(ErrorCode.MISSING_PIN);
        }
        for (Map.Entry<String, String> e : config.publicKeys.entrySet()) {
            if (e.getKey() == null || e.getKey().isEmpty() || e.getValue() == null) {
                throw new UpdateValidationException(ErrorCode.MISSING_PIN);
            }
            decodeStrictBase64(e.getValue(), 32, 32);
        }
        if (device.versionCode < 1 || device.sdkInt < 1) {
            throw new UpdateValidationException(ErrorCode.INVALID_DEVICE);
        }
    }

    @NonNull
    public static VerificationResult verifyEnvelope(
            @NonNull String envelopeText,
            @NonNull UpdateConfig config,
            @NonNull DeviceRuntime device,
            @Nullable Checkpoint previousCheckpoint,
            long nowMs) throws UpdateValidationException {
        validateConfig(config, device);

        byte[] rawEnvBytes = envelopeText.getBytes(UTF_8);
        if (rawEnvBytes.length > MAX_ENVELOPE_BYTES) {
            throw new UpdateValidationException(ErrorCode.ENVELOPE_TOO_LARGE);
        }

        Map<String, Object> envelope;
        try {
            envelope = StrictJson.parseObject(envelopeText);
        } catch (IllegalArgumentException e) {
            throw new UpdateValidationException(ErrorCode.INVALID_ENVELOPE);
        }
        requireExactKeys(envelope, ENVELOPE_KEYS);

        String algorithm = requireString(envelope.get("algorithm"), ErrorCode.INVALID_ENVELOPE);
        String keyId = requireString(envelope.get("keyId"), ErrorCode.UNTRUSTED_KEY);
        String payloadB64 = requireString(envelope.get("payload"), ErrorCode.INVALID_BASE64);
        String sigB64 = requireString(envelope.get("signature"), ErrorCode.INVALID_BASE64);

        if (!"Ed25519".equals(algorithm) || !config.publicKeys.containsKey(keyId)) {
            throw new UpdateValidationException(ErrorCode.UNTRUSTED_KEY);
        }

        byte[] pubKey = decodeStrictBase64(config.publicKeys.get(keyId), 32, 32);
        byte[] payloadBytes = decodeStrictBase64(payloadB64, -1, MAX_PAYLOAD_BYTES);
        byte[] signatureBytes = decodeStrictBase64(sigB64, 64, 64);

        if (!Ed25519Verifier.verify(pubKey, payloadBytes, signatureBytes)) {
            throw new UpdateValidationException(ErrorCode.INVALID_SIGNATURE);
        }

        String payloadJson = decodeStrictUtf8(payloadBytes);
        Map<String, Object> payload;
        try {
            payload = StrictJson.parseObject(payloadJson);
        } catch (IllegalArgumentException e) {
            throw new UpdateValidationException(ErrorCode.INVALID_PAYLOAD);
        }
        requireExactKeys(payload, PAYLOAD_KEYS);

        long schemaVersion = requireLong(payload.get("schemaVersion"), ErrorCode.UNKNOWN_SCHEMA);
        if (schemaVersion != 1L) {
            throw new UpdateValidationException(ErrorCode.UNKNOWN_SCHEMA);
        }

        String appId = requireString(payload.get("applicationId"), ErrorCode.IDENTITY_MISMATCH);
        String channel = requireString(payload.get("channel"), ErrorCode.IDENTITY_MISMATCH);
        if (!config.applicationId.equals(appId) || !config.channel.equals(channel)) {
            throw new UpdateValidationException(ErrorCode.IDENTITY_MISMATCH);
        }

        long revision = requireLong(payload.get("revision"), ErrorCode.INVALID_STATE);
        if (revision < 0L) {
            throw new UpdateValidationException(ErrorCode.INVALID_STATE);
        }

        String status = requireString(payload.get("status"), ErrorCode.INVALID_STATE);
        if (!("none".equals(status) || "published".equals(status) || "withdrawn".equals(status))) {
            throw new UpdateValidationException(ErrorCode.INVALID_STATE);
        }

        long issuedAt = parseStrictUtcIso(requireString(payload.get("issuedAt"), ErrorCode.INVALID_TIME));
        long expiresAt = parseStrictUtcIso(requireString(payload.get("expiresAt"), ErrorCode.INVALID_TIME));
        if (issuedAt > nowMs + CLOCK_SKEW_MS
                || expiresAt <= nowMs
                || expiresAt <= issuedAt
                || (expiresAt - issuedAt) > MAX_LIFETIME_MS) {
            throw new UpdateValidationException(ErrorCode.EXPIRED_OR_FUTURE);
        }

        Object releaseObj = payload.get("release");
        ReleaseInfo releaseInfo = null;
        Availability availability;

        if (!"published".equals(status)) {
            if (releaseObj != null) {
                throw new UpdateValidationException(ErrorCode.INVALID_STATE);
            }
            if ("none".equals(status) && revision != 0L) {
                throw new UpdateValidationException(ErrorCode.INVALID_STATE);
            }
            if ("withdrawn".equals(status) && revision <= 0L) {
                throw new UpdateValidationException(ErrorCode.INVALID_STATE);
            }
            availability = "none".equals(status) ? Availability.NONE : Availability.WITHDRAWN;
        } else {
            if (revision <= 0L || !(releaseObj instanceof Map)) {
                throw new UpdateValidationException(ErrorCode.INVALID_STATE);
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> rel = (Map<String, Object>) releaseObj;
            requireExactKeys(rel, RELEASE_KEYS);

            String releaseId = requireString(rel.get("releaseId"), ErrorCode.INVALID_RELEASE);
            String softwareId = requireString(rel.get("softwareId"), ErrorCode.IDENTITY_MISMATCH);
            long verCodeLong = requireLong(rel.get("versionCode"), ErrorCode.INVALID_RELEASE);
            String versionName = requireString(rel.get("versionName"), ErrorCode.INVALID_RELEASE);
            String publishedAtStr = requireString(rel.get("publishedAt"), ErrorCode.INVALID_TIME);
            String pageUrl = requireString(rel.get("pageUrl"), ErrorCode.UNTRUSTED_URL);
            String apkSha256 = requireString(rel.get("apkSha256"), ErrorCode.INVALID_ARTIFACT);
            String certSha256 = requireString(rel.get("certificateSha256"), ErrorCode.CERTIFICATE_MISMATCH);
            long sizeBytes = requireLong(rel.get("sizeBytes"), ErrorCode.INVALID_ARTIFACT);
            long minSdkLong = requireLong(rel.get("minSdk"), ErrorCode.INVALID_RELEASE);

            if (!ID_PATTERN.matcher(releaseId).matches()
                    || verCodeLong < 1L || verCodeLong > Integer.MAX_VALUE
                    || !isPlainText(versionName, 80) || versionName.trim().isEmpty()
                    || minSdkLong < 1L || minSdkLong > 1000L) {
                throw new UpdateValidationException(ErrorCode.INVALID_RELEASE);
            }
            if (!config.softwareId.equals(softwareId)) {
                throw new UpdateValidationException(ErrorCode.IDENTITY_MISMATCH);
            }
            long publishedAt = parseStrictUtcIso(publishedAtStr);
            if (publishedAt > issuedAt + CLOCK_SKEW_MS) {
                throw new UpdateValidationException(ErrorCode.INVALID_TIME);
            }

            Object notesObj = rel.get("notes");
            if (!(notesObj instanceof Map)) {
                throw new UpdateValidationException(ErrorCode.INVALID_NOTES);
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> notesMap = (Map<String, Object>) notesObj;
            requireExactKeys(notesMap, NOTES_KEYS);
            String notesZh = requireString(notesMap.get("zh"), ErrorCode.INVALID_NOTES);
            String notesEn = requireString(notesMap.get("en"), ErrorCode.INVALID_NOTES);
            if (!isPlainText(notesZh, 4000) || !isPlainText(notesEn, 4000)) {
                throw new UpdateValidationException(ErrorCode.INVALID_NOTES);
            }

            String expectedPageUrl = "https://haoke.org/software/" + config.softwareId + "/releases/" + releaseId;
            if (!expectedPageUrl.equals(pageUrl)) {
                throw new UpdateValidationException(ErrorCode.UNTRUSTED_URL);
            }

            if (!HEX64_PATTERN.matcher(apkSha256).matches() || sizeBytes < 1L) {
                throw new UpdateValidationException(ErrorCode.INVALID_ARTIFACT);
            }
            if (!HEX64_PATTERN.matcher(certSha256).matches()
                    || !config.certificateSha256.equals(certSha256)) {
                throw new UpdateValidationException(ErrorCode.CERTIFICATE_MISMATCH);
            }

            Object abisObj = rel.get("abis");
            if (!(abisObj instanceof List)) {
                throw new UpdateValidationException(ErrorCode.INVALID_RELEASE);
            }
            @SuppressWarnings("unchecked")
            List<Object> rawAbis = (List<Object>) abisObj;
            if (rawAbis.isEmpty()) {
                throw new UpdateValidationException(ErrorCode.INVALID_RELEASE);
            }
            List<String> abis = new ArrayList<>(rawAbis.size());
            Set<String> seenAbis = new HashSet<>();
            for (Object o : rawAbis) {
                String abi = requireString(o, ErrorCode.INVALID_RELEASE);
                if (!VALID_ABIS.contains(abi) || !seenAbis.add(abi)) {
                    throw new UpdateValidationException(ErrorCode.INVALID_RELEASE);
                }
                abis.add(abi);
            }

            int versionCode = (int) verCodeLong;
            int minSdk = (int) minSdkLong;
            releaseInfo = new ReleaseInfo(
                    releaseId, softwareId, versionCode, versionName, publishedAtStr,
                    notesZh, notesEn, pageUrl, apkSha256, certSha256, sizeBytes, minSdk, abis);

            if (versionCode <= device.versionCode) {
                availability = Availability.CURRENT;
            } else if (device.sdkInt < minSdk || !isAbiCompatible(device.supportedAbis, abis)) {
                availability = Availability.INCOMPATIBLE;
            } else {
                availability = Availability.AVAILABLE;
            }
        }

        Map<String, Object> business = new LinkedHashMap<>(payload);
        business.remove("issuedAt");
        business.remove("expiresAt");
        String digest = sha256Hex(StrictJson.toCanonicalJson(business).getBytes(UTF_8));
        Checkpoint nextCheckpoint = acceptCheckpoint(revision, digest, releaseInfo, previousCheckpoint);

        return new VerificationResult(availability, revision, expiresAt, releaseInfo, nextCheckpoint);
    }

    @NonNull
    public static String fetchEnvelope(
            @NonNull String urlStr,
            @Nullable AtomicReference<HttpURLConnection> activeConnectionRef,
            @Nullable AtomicBoolean cancelledFlag,
            int timeoutMs) throws UpdateValidationException {
        validateFeedUrl(urlStr);
        if (timeoutMs < 1 || timeoutMs > DEFAULT_TIMEOUT_MS) {
            throw new UpdateValidationException(ErrorCode.INVALID_CONFIGURATION);
        }
        if (cancelledFlag != null && cancelledFlag.get()) {
            throw new UpdateValidationException(ErrorCode.CANCELLED);
        }

        HttpURLConnection conn = null;
        long deadlineMs = System.currentTimeMillis() + timeoutMs;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            if (activeConnectionRef != null) {
                activeConnectionRef.set(conn);
            }
            if (cancelledFlag != null && cancelledFlag.get()) {
                throw new UpdateValidationException(ErrorCode.CANCELLED);
            }
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setDoInput(true);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Cache-Control", "no-store");

            int code = conn.getResponseCode();
            if (cancelledFlag != null && cancelledFlag.get()) {
                throw new UpdateValidationException(ErrorCode.CANCELLED);
            }
            if (code != 200) {
                throw new UpdateValidationException(ErrorCode.HTTP_REJECTED);
            }
            if (conn.getURL() == null || !urlStr.equals(conn.getURL().toString())) {
                throw new UpdateValidationException(ErrorCode.HTTP_REJECTED);
            }
            String clHeader = conn.getHeaderField("Content-Length");
            if (clHeader != null) {
                String trimmed = clHeader.trim();
                if (!trimmed.matches("^\\d+$")) {
                    throw new UpdateValidationException(ErrorCode.ENVELOPE_TOO_LARGE);
                }
                try {
                    if (Long.parseLong(trimmed) > MAX_ENVELOPE_BYTES) {
                        throw new UpdateValidationException(ErrorCode.ENVELOPE_TOO_LARGE);
                    }
                } catch (NumberFormatException e) {
                    throw new UpdateValidationException(ErrorCode.ENVELOPE_TOO_LARGE);
                }
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            try (InputStream in = conn.getInputStream()) {
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (cancelledFlag != null && cancelledFlag.get()) {
                        throw new UpdateValidationException(ErrorCode.CANCELLED);
                    }
                    if (System.currentTimeMillis() > deadlineMs) {
                        throw new UpdateValidationException(ErrorCode.TIMEOUT);
                    }
                    if (out.size() + n > MAX_ENVELOPE_BYTES) {
                        throw new UpdateValidationException(ErrorCode.ENVELOPE_TOO_LARGE);
                    }
                    out.write(buf, 0, n);
                }
            }
            return decodeStrictUtf8(out.toByteArray());
        } catch (UpdateValidationException e) {
            throw e;
        } catch (java.net.SocketTimeoutException e) {
            throw new UpdateValidationException(ErrorCode.TIMEOUT);
        } catch (Throwable t) {
            if (cancelledFlag != null && cancelledFlag.get()) {
                throw new UpdateValidationException(ErrorCode.CANCELLED);
            }
            throw new UpdateValidationException(ErrorCode.NETWORK_ERROR);
        } finally {
            if (activeConnectionRef != null) {
                activeConnectionRef.compareAndSet(conn, null);
            }
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    public static void validateFeedUrl(@NonNull String urlStr) throws UpdateValidationException {
        try {
            URI uri = URI.create(urlStr);
            if (!"https".equals(uri.getScheme())
                    || !"haoke.org".equals(uri.getHost())
                    || uri.getPort() != -1
                    || uri.getUserInfo() != null
                    || uri.getQuery() != null
                    || uri.getFragment() != null
                    || uri.getPath() == null
                    || !uri.getPath().startsWith("/api/client-updates/v1/")) {
                throw new UpdateValidationException(ErrorCode.UNTRUSTED_URL);
            }
        } catch (UpdateValidationException e) {
            throw e;
        } catch (Throwable t) {
            throw new UpdateValidationException(ErrorCode.UNTRUSTED_URL);
        }
    }

    private static boolean isAbiCompatible(@NonNull List<String> deviceAbis, @NonNull List<String> releaseAbis) {
        if (releaseAbis.contains("universal") || deviceAbis.isEmpty()) {
            return true;
        }
        for (String abi : deviceAbis) {
            if (releaseAbis.contains(abi)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private static Checkpoint acceptCheckpoint(
            long revision,
            @NonNull String digest,
            @Nullable ReleaseInfo release,
            @Nullable Checkpoint prev) throws UpdateValidationException {
        int nextMaxVer = release != null ? release.versionCode : 0;
        if (prev != null) {
            if (prev.revision < 0L
                    || !HEX64_PATTERN.matcher(prev.digest).matches()
                    || prev.maxVersionCode < 0) {
                throw new UpdateValidationException(ErrorCode.INVALID_CHECKPOINT);
            }
            if (revision < prev.revision) {
                throw new UpdateValidationException(ErrorCode.REVISION_ROLLBACK);
            }
            if (revision == prev.revision && !digest.equals(prev.digest)) {
                throw new UpdateValidationException(ErrorCode.REVISION_CONTENT_CHANGED);
            }
            if (release != null && release.versionCode < prev.maxVersionCode) {
                throw new UpdateValidationException(ErrorCode.VERSION_ROLLBACK);
            }
            nextMaxVer = Math.max(prev.maxVersionCode, nextMaxVer);
        }
        return new Checkpoint(revision, digest, nextMaxVer);
    }

    private static void requireExactKeys(@NonNull Map<String, Object> map, @NonNull Set<String> expected)
            throws UpdateValidationException {
        if (map.size() != expected.size() || !map.keySet().containsAll(expected)) {
            throw new UpdateValidationException(ErrorCode.INVALID_FIELDS);
        }
    }

    @NonNull
    private static String requireString(@Nullable Object val, @NonNull ErrorCode code)
            throws UpdateValidationException {
        if (!(val instanceof String)) {
            throw new UpdateValidationException(code);
        }
        return (String) val;
    }

    private static long requireLong(@Nullable Object val, @NonNull ErrorCode code)
            throws UpdateValidationException {
        if (!(val instanceof Long)) {
            throw new UpdateValidationException(code);
        }
        return (Long) val;
    }

    private static boolean isPlainText(@NonNull String s, int maxLen) {
        if (s.length() > maxLen) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '<' || c == '>' || c == 0x7F) {
                return false;
            }
            if (c < 0x20 && c != '\n' && c != '\r' && c != '\t') {
                return false;
            }
        }
        return true;
    }

    public static long parseStrictUtcIso(@NonNull String value) throws UpdateValidationException {
        Matcher m = ISO_UTC_PATTERN.matcher(value);
        if (!m.matches()) {
            throw new UpdateValidationException(ErrorCode.INVALID_TIME);
        }
        int year = Integer.parseInt(m.group(1));
        int month = Integer.parseInt(m.group(2));
        int day = Integer.parseInt(m.group(3));
        int hour = Integer.parseInt(m.group(4));
        int minute = Integer.parseInt(m.group(5));
        int second = Integer.parseInt(m.group(6));
        int millis = Integer.parseInt(m.group(7));

        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
        cal.setLenient(false);
        try {
            cal.set(Calendar.YEAR, year);
            cal.set(Calendar.MONTH, month - 1);
            cal.set(Calendar.DAY_OF_MONTH, day);
            cal.set(Calendar.HOUR_OF_DAY, hour);
            cal.set(Calendar.MINUTE, minute);
            cal.set(Calendar.SECOND, second);
            cal.set(Calendar.MILLISECOND, millis);
            long ms = cal.getTimeInMillis();
            String formatted = String.format(Locale.US, "%04d-%02d-%02dT%02d:%02d:%02d.%03dZ",
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH) + 1,
                    cal.get(Calendar.DAY_OF_MONTH),
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    cal.get(Calendar.SECOND),
                    cal.get(Calendar.MILLISECOND));
            if (!value.equals(formatted)) {
                throw new UpdateValidationException(ErrorCode.INVALID_TIME);
            }
            return ms;
        } catch (UpdateValidationException e) {
            throw e;
        } catch (Throwable t) {
            throw new UpdateValidationException(ErrorCode.INVALID_TIME);
        }
    }

    @NonNull
    public static byte[] decodeStrictBase64(@Nullable String value, int exactLen, int maxLen)
            throws UpdateValidationException {
        if (value == null) {
            throw new UpdateValidationException(ErrorCode.INVALID_BASE64);
        }
        int maxEncoded = ((maxLen + 2) / 3) * 4;
        if (value.length() > maxEncoded || !BASE64_PATTERN.matcher(value).matches()) {
            throw new UpdateValidationException(ErrorCode.INVALID_BASE64);
        }
        int len = value.length();
        if (len == 0) {
            if (exactLen > 0) throw new UpdateValidationException(ErrorCode.INVALID_BASE64);
            return new byte[0];
        }
        int pad = value.endsWith("==") ? 2 : (value.endsWith("=") ? 1 : 0);
        int outLen = (len / 4) * 3 - pad;
        if (outLen > maxLen || (exactLen >= 0 && outLen != exactLen)) {
            throw new UpdateValidationException(ErrorCode.INVALID_BASE64);
        }
        byte[] out = new byte[outLen];
        int o = 0;
        for (int i = 0; i < len; i += 4) {
            int c0 = b64Val(value.charAt(i));
            int c1 = b64Val(value.charAt(i + 1));
            int c2 = (value.charAt(i + 2) == '=') ? 0 : b64Val(value.charAt(i + 2));
            int c3 = (value.charAt(i + 3) == '=') ? 0 : b64Val(value.charAt(i + 3));
            int triple = (c0 << 18) | (c1 << 12) | (c2 << 6) | c3;
            out[o++] = (byte) ((triple >> 16) & 0xFF);
            if (o < outLen) out[o++] = (byte) ((triple >> 8) & 0xFF);
            if (o < outLen) out[o++] = (byte) (triple & 0xFF);
        }
        if (!encodeBase64(out).equals(value)) {
            throw new UpdateValidationException(ErrorCode.INVALID_BASE64);
        }
        return out;
    }

    private static int b64Val(char c) throws UpdateValidationException {
        if (c >= 128 || B64_INV[c] < 0) {
            throw new UpdateValidationException(ErrorCode.INVALID_BASE64);
        }
        return B64_INV[c];
    }

    @NonNull
    public static String encodeBase64(@NonNull byte[] data) {
        StringBuilder sb = new StringBuilder(((data.length + 2) / 3) * 4);
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 0xFF;
            int b1 = (i + 1 < data.length) ? (data[i + 1] & 0xFF) : 0;
            int b2 = (i + 2 < data.length) ? (data[i + 2] & 0xFF) : 0;
            int triple = (b0 << 16) | (b1 << 8) | b2;
            sb.append(B64_CHARS[(triple >> 18) & 0x3F]);
            sb.append(B64_CHARS[(triple >> 12) & 0x3F]);
            sb.append((i + 1 < data.length) ? B64_CHARS[(triple >> 6) & 0x3F] : '=');
            sb.append((i + 2 < data.length) ? B64_CHARS[triple & 0x3F] : '=');
        }
        return sb.toString();
    }

    @NonNull
    private static String decodeStrictUtf8(@NonNull byte[] bytes) throws UpdateValidationException {
        CharsetDecoder decoder = UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            CharBuffer cb = decoder.decode(ByteBuffer.wrap(bytes));
            return cb.toString();
        } catch (CharacterCodingException e) {
            throw new UpdateValidationException(ErrorCode.INVALID_UTF8);
        }
    }

    @NonNull
    public static String sha256Hex(@NonNull byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(data);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : dig) {
                sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (Throwable t) {
            throw new IllegalStateException("SHA-256 unavailable", t);
        }
    }
}

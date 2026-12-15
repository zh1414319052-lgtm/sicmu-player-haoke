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

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable models and safe error codes for Haoke Android v1 signed client updates.
 */
public final class HaokeUpdateModels {

    private HaokeUpdateModels() {
    }

    public enum Availability {
        NONE,
        WITHDRAWN,
        CURRENT,
        INCOMPATIBLE,
        AVAILABLE
    }

    public enum ErrorCode {
        INVALID_CONFIGURATION,
        MISSING_PIN,
        INVALID_DEVICE,
        INVALID_ENVELOPE,
        ENVELOPE_TOO_LARGE,
        INVALID_UTF8,
        INVALID_BASE64,
        UNTRUSTED_KEY,
        INVALID_SIGNATURE,
        INVALID_PAYLOAD,
        UNKNOWN_SCHEMA,
        INVALID_FIELDS,
        IDENTITY_MISMATCH,
        INVALID_STATE,
        INVALID_TIME,
        EXPIRED_OR_FUTURE,
        INVALID_RELEASE,
        INVALID_NOTES,
        UNTRUSTED_URL,
        INVALID_ARTIFACT,
        CERTIFICATE_MISMATCH,
        INVALID_CHECKPOINT,
        REVISION_ROLLBACK,
        REVISION_CONTENT_CHANGED,
        VERSION_ROLLBACK,
        HTTP_REJECTED,
        TIMEOUT,
        CANCELLED,
        NETWORK_ERROR
    }

    public static final class UpdateValidationException extends Exception {
        @NonNull
        public final ErrorCode code;

        public UpdateValidationException(@NonNull ErrorCode code) {
            super(code.name());
            this.code = code;
        }
    }

    public static final class UpdateConfig {
        @NonNull
        public final String softwareId;
        @NonNull
        public final String applicationId;
        @NonNull
        public final String channel;
        @NonNull
        public final String certificateSha256;
        @NonNull
        public final Map<String, String> publicKeys;

        public UpdateConfig(
                @NonNull String softwareId,
                @NonNull String applicationId,
                @NonNull String channel,
                @NonNull String certificateSha256,
                @NonNull Map<String, String> publicKeys) {
            this.softwareId = softwareId;
            this.applicationId = applicationId;
            this.channel = channel;
            this.certificateSha256 = certificateSha256.toLowerCase(Locale.ROOT);
            this.publicKeys = Collections.unmodifiableMap(publicKeys);
        }

        @NonNull
        public String feedUrl() {
            return "https://haoke.org/api/client-updates/v1/" + applicationId + "/" + channel;
        }

        @NonNull
        public String storageScopeKey() {
            return softwareId + "|" + applicationId + "|" + channel + "|" + certificateSha256;
        }
    }

    public static final class DeviceRuntime {
        public final int versionCode;
        public final int sdkInt;
        @NonNull
        public final List<String> supportedAbis;

        public DeviceRuntime(int versionCode, int sdkInt, @NonNull List<String> supportedAbis) {
            this.versionCode = versionCode;
            this.sdkInt = sdkInt;
            this.supportedAbis = Collections.unmodifiableList(supportedAbis);
        }
    }

    public static final class Checkpoint {
        public final long revision;
        @NonNull
        public final String digest;
        public final int maxVersionCode;

        public Checkpoint(long revision, @NonNull String digest, int maxVersionCode) {
            this.revision = revision;
            this.digest = digest;
            this.maxVersionCode = maxVersionCode;
        }
    }

    public static final class ReleaseInfo {
        @NonNull
        public final String releaseId;
        @NonNull
        public final String softwareId;
        public final int versionCode;
        @NonNull
        public final String versionName;
        @NonNull
        public final String publishedAt;
        @NonNull
        public final String notesZh;
        @NonNull
        public final String notesEn;
        @NonNull
        public final String pageUrl;
        @NonNull
        public final String apkSha256;
        @NonNull
        public final String certificateSha256;
        public final long sizeBytes;
        public final int minSdk;
        @NonNull
        public final List<String> abis;

        public ReleaseInfo(
                @NonNull String releaseId,
                @NonNull String softwareId,
                int versionCode,
                @NonNull String versionName,
                @NonNull String publishedAt,
                @NonNull String notesZh,
                @NonNull String notesEn,
                @NonNull String pageUrl,
                @NonNull String apkSha256,
                @NonNull String certificateSha256,
                long sizeBytes,
                int minSdk,
                @NonNull List<String> abis) {
            this.releaseId = releaseId;
            this.softwareId = softwareId;
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.publishedAt = publishedAt;
            this.notesZh = notesZh;
            this.notesEn = notesEn;
            this.pageUrl = pageUrl;
            this.apkSha256 = apkSha256;
            this.certificateSha256 = certificateSha256;
            this.sizeBytes = sizeBytes;
            this.minSdk = minSdk;
            this.abis = Collections.unmodifiableList(abis);
        }

        @NonNull
        public String localizedNotes(boolean chinesePrimary) {
            if (chinesePrimary) {
                return !notesZh.isEmpty() ? notesZh : notesEn;
            }
            return !notesEn.isEmpty() ? notesEn : notesZh;
        }
    }

    public static final class VerificationResult {
        @NonNull
        public final Availability availability;
        public final long revision;
        public final long expiresAtMs;
        @Nullable
        public final ReleaseInfo release;
        @NonNull
        public final Checkpoint checkpoint;

        public VerificationResult(
                @NonNull Availability availability,
                long revision,
                long expiresAtMs,
                @Nullable ReleaseInfo release,
                @NonNull Checkpoint checkpoint) {
            this.availability = availability;
            this.revision = revision;
            this.expiresAtMs = expiresAtMs;
            this.release = release;
            this.checkpoint = checkpoint;
        }
    }
}

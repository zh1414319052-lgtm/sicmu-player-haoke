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
package souch.smp;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import souch.smp.update.Ed25519Verifier;
import souch.smp.update.HaokeUpdateModels.Availability;
import souch.smp.update.HaokeUpdateModels.Checkpoint;
import souch.smp.update.HaokeUpdateModels.DeviceRuntime;
import souch.smp.update.HaokeUpdateModels.ErrorCode;
import souch.smp.update.HaokeUpdateModels.UpdateConfig;
import souch.smp.update.HaokeUpdateModels.UpdateValidationException;
import souch.smp.update.HaokeUpdateModels.VerificationResult;
import souch.smp.update.HaokeUpdatePolicyStore;
import souch.smp.update.HaokeUpdateVerifier;
import souch.smp.update.StrictJson;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Exhaustive unit tests for SicMu Player Haoke Android v1 signed client updates.
 */
public class HaokeUpdateClientTest {

    private static final String SICMU_SOFTWARE_ID = "6434af9c49df5e34";
    private static final String SICMU_APP_ID = "souch.smp.haoke";
    private static final String SICMU_CERT = "56ea9a2a0064de4b7c897eb33000ae6f57722b08dce206bd3e89a47c2932d48a";
    private static final String TEST_APK_SHA = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final long FIXED_NOW_MS = 1797336000000L; // 2026-12-15T12:00:00.000Z

    @Test
    public void rfc8032TestVectorsAndTamperRejection() {
        byte[] pub = hexToBytes("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a");
        byte[] msg = new byte[0];
        byte[] sig = hexToBytes(
                "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155"
                        + "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b");
        assertTrue(Ed25519Verifier.verify(pub, msg, sig));

        byte[] badSig = sig.clone();
        badSig[0] ^= 0x01;
        assertFalse(Ed25519Verifier.verify(pub, msg, badSig));
        assertFalse(Ed25519Verifier.verify(pub, new byte[]{0x01}, sig));

        byte[] pub2 = hexToBytes("3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c");
        byte[] msg2 = new byte[]{0x72};
        byte[] sig2 = hexToBytes(
                "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da"
                        + "085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00");
        assertTrue(Ed25519Verifier.verify(pub2, msg2, sig2));
    }

    @Test
    public void liveHaokeServerEnvelopeVerifiesAndRejectsCrossProduct() throws Exception {
        String liveEnvelope = readResource("/haoke_live_v1_fixture.json");
        assertNotNull("Live public fixture must exist", liveEnvelope);

        // 1. Exact-byte verification against real live haoke.org AnxReader envelope -> PASS
        UpdateConfig anxConfig = new UpdateConfig(
                "cb0f1ec12d427d53",
                "org.haoke.anxreader",
                "stable",
                "3a46de0b586d87838ceb39490061952a588870cd0d19ae31d872321abbdb43bc",
                Collections.singletonMap(
                        "haoke-updates-000ef7a45a5a58d5",
                        "+8cSV1C+t+6GipgPi3a2zjZ4T3W/Z+tZDKzzO4tQXOY="));
        DeviceRuntime anxDevice = new DeviceRuntime(6, 35, Arrays.asList("arm64-v8a", "armeabi-v7a"));
        VerificationResult res = HaokeUpdateVerifier.verifyEnvelope(
                liveEnvelope, anxConfig, anxDevice, null, FIXED_NOW_MS);
        assertEquals(Availability.AVAILABLE, res.availability);
        assertNotNull(res.release);
        assertEquals("cb0f1ec12d427d53", res.release.softwareId);

        // 2. Feeding AnxReader's REAL valid live signed envelope into SicMu Player MUST fail IDENTITY_MISMATCH
        UpdateConfig sicmuConfig = new UpdateConfig(
                SICMU_SOFTWARE_ID,
                SICMU_APP_ID,
                "stable",
                SICMU_CERT,
                Collections.singletonMap(
                        "haoke-updates-000ef7a45a5a58d5",
                        "+8cSV1C+t+6GipgPi3a2zjZ4T3W/Z+tZDKzzO4tQXOY="));
        DeviceRuntime sicmuDevice = new DeviceRuntime(20401, 35, Collections.singletonList("arm64-v8a"));
        expectError(() -> HaokeUpdateVerifier.verifyEnvelope(
                liveEnvelope, sicmuConfig, sicmuDevice, null, FIXED_NOW_MS), ErrorCode.IDENTITY_MISMATCH);
    }

    @Test
    public void fullProtocolValidationStatesSecurityAndRollback() throws Exception {
        TestSigner signer = new TestSigner();
        UpdateConfig config = new UpdateConfig(
                SICMU_SOFTWARE_ID,
                SICMU_APP_ID,
                "stable",
                SICMU_CERT,
                Collections.singletonMap(signer.keyId, signer.pubB64));
        DeviceRuntime device = new DeviceRuntime(20401, 35, Arrays.asList("arm64-v8a", "armeabi-v7a"));

        // 1. Signed NONE (revision 0)
        String noneEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 0, "2026-12-15T11:00:00.000Z", "2026-12-16T11:00:00.000Z", "none", null));
        VerificationResult noneRes = HaokeUpdateVerifier.verifyEnvelope(noneEnv, config, device, null, FIXED_NOW_MS);
        assertEquals(Availability.NONE, noneRes.availability);
        assertNull(noneRes.release);
        assertEquals(0L, noneRes.checkpoint.revision);

        // 2. Signed PUBLISHED newer version (20402 > 20401)
        Map<String, Object> rel1 = buildRelease("sicmu-haoke-2", SICMU_SOFTWARE_ID, 20402, "2.4-haoke.2",
                "2026-12-15T10:30:00.000Z", "工业风细节打磨与修复", "Industrial UI polish & fixes", SICMU_CERT, 14,
                Collections.singletonList("universal"));
        String pubEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 1, "2026-12-15T11:00:00.000Z", "2026-12-16T11:00:00.000Z", "published", rel1));
        VerificationResult pubRes = HaokeUpdateVerifier.verifyEnvelope(
                pubEnv, config, device, noneRes.checkpoint, FIXED_NOW_MS);
        assertEquals(Availability.AVAILABLE, pubRes.availability);
        assertNotNull(pubRes.release);
        assertEquals(20402, pubRes.release.versionCode);
        assertEquals("工业风细节打磨与修复", pubRes.release.localizedNotes(true));
        assertEquals("Industrial UI polish & fixes", pubRes.release.localizedNotes(false));

        // 3. Hourly re-sign of SAME revision (changed issuedAt/expiresAt only) -> ACCEPTED
        String renewedEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 1, "2026-12-15T12:00:00.000Z", "2026-12-16T12:00:00.000Z", "published", rel1));
        VerificationResult renewedRes = HaokeUpdateVerifier.verifyEnvelope(
                renewedEnv, config, device, pubRes.checkpoint, FIXED_NOW_MS);
        assertEquals(Availability.AVAILABLE, renewedRes.availability);

        // 4. Same revision with tampered content -> REVISION_CONTENT_CHANGED
        Map<String, Object> rel1Altered = buildRelease("sicmu-haoke-2", SICMU_SOFTWARE_ID, 20402, "2.4-haoke.2",
                "2026-12-15T10:30:00.000Z", "篡改说明", "Tampered", SICMU_CERT, 14,
                Collections.singletonList("universal"));
        String alteredEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 1, "2026-12-15T12:00:00.000Z", "2026-12-16T12:00:00.000Z", "published", rel1Altered));
        expectError(() -> HaokeUpdateVerifier.verifyEnvelope(
                alteredEnv, config, device, pubRes.checkpoint, FIXED_NOW_MS), ErrorCode.REVISION_CONTENT_CHANGED);

        // 5. Revision rollback -> REVISION_ROLLBACK
        expectError(() -> HaokeUpdateVerifier.verifyEnvelope(
                noneEnv, config, device, pubRes.checkpoint, FIXED_NOW_MS), ErrorCode.REVISION_ROLLBACK);

        // 6. Version rollback -> VERSION_ROLLBACK
        Map<String, Object> relRollback = buildRelease("sicmu-haoke-1", SICMU_SOFTWARE_ID, 20401, "2.4-haoke.1",
                "2026-12-15T10:30:00.000Z", "旧版", "Old", SICMU_CERT, 14,
                Collections.singletonList("universal"));
        String rbEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 2, "2026-12-15T11:00:00.000Z", "2026-12-16T11:00:00.000Z", "published", relRollback));
        expectError(() -> HaokeUpdateVerifier.verifyEnvelope(
                rbEnv, config, device, pubRes.checkpoint, FIXED_NOW_MS), ErrorCode.VERSION_ROLLBACK);

        // 7. Signed WITHDRAWN -> WITHDRAWN
        String wdEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 2, "2026-12-15T11:00:00.000Z", "2026-12-16T11:00:00.000Z", "withdrawn", null));
        VerificationResult wdRes = HaokeUpdateVerifier.verifyEnvelope(
                wdEnv, config, device, pubRes.checkpoint, FIXED_NOW_MS);
        assertEquals(Availability.WITHDRAWN, wdRes.availability);
        assertNull(wdRes.release);

        // 8. Incompatible minSdk & ABI
        Map<String, Object> relHighSdk = buildRelease("sicmu-haoke-3", SICMU_SOFTWARE_ID, 20403, "2.4-haoke.3",
                "2026-12-15T10:30:00.000Z", "新版", "New", SICMU_CERT, 38,
                Collections.singletonList("arm64-v8a"));
        String highSdkEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 3, "2026-12-15T11:00:00.000Z", "2026-12-16T11:00:00.000Z", "published", relHighSdk));
        VerificationResult incRes = HaokeUpdateVerifier.verifyEnvelope(
                highSdkEnv, config, device, wdRes.checkpoint, FIXED_NOW_MS);
        assertEquals(Availability.INCOMPATIBLE, incRes.availability);

        // 9. Current version (device already at 20402)
        DeviceRuntime upToDateDev = new DeviceRuntime(20402, 35, Collections.singletonList("arm64-v8a"));
        VerificationResult curRes = HaokeUpdateVerifier.verifyEnvelope(pubEnv, config, upToDateDev, null, FIXED_NOW_MS);
        assertEquals(Availability.CURRENT, curRes.availability);

        // 10. Wrong certificateSha256 -> CERTIFICATE_MISMATCH
        Map<String, Object> wrongCertRel = buildRelease("sicmu-haoke-2", SICMU_SOFTWARE_ID, 20402, "2.4-haoke.2",
                "2026-12-15T10:30:00.000Z", "新版", "New",
                "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff", 14,
                Collections.singletonList("universal"));
        String wrongCertEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 1, "2026-12-15T11:00:00.000Z", "2026-12-16T11:00:00.000Z", "published", wrongCertRel));
        expectError(() -> HaokeUpdateVerifier.verifyEnvelope(
                wrongCertEnv, config, device, null, FIXED_NOW_MS), ErrorCode.CERTIFICATE_MISMATCH);

        // 11. HTML injection in notes -> INVALID_NOTES
        Map<String, Object> htmlRel = buildRelease("sicmu-haoke-2", SICMU_SOFTWARE_ID, 20402, "2.4-haoke.2",
                "2026-12-15T10:30:00.000Z", "<script>alert(1)</script>", "Clean", SICMU_CERT, 14,
                Collections.singletonList("universal"));
        String htmlEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 1, "2026-12-15T11:00:00.000Z", "2026-12-16T11:00:00.000Z", "published", htmlRel));
        expectError(() -> HaokeUpdateVerifier.verifyEnvelope(
                htmlEnv, config, device, null, FIXED_NOW_MS), ErrorCode.INVALID_NOTES);

        // 12. Expired & >48h lifetime -> EXPIRED_OR_FUTURE
        String expiredEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 0, "2026-12-13T10:00:00.000Z", "2026-12-14T10:00:00.000Z", "none", null));
        expectError(() -> HaokeUpdateVerifier.verifyEnvelope(
                expiredEnv, config, device, null, FIXED_NOW_MS), ErrorCode.EXPIRED_OR_FUTURE);

        String longLifeEnv = signer.signPayload(buildPayload(
                SICMU_APP_ID, "stable", 0, "2026-12-15T11:00:00.000Z", "2026-12-18T11:00:00.000Z", "none", null));
        expectError(() -> HaokeUpdateVerifier.verifyEnvelope(
                longLifeEnv, config, device, null, FIXED_NOW_MS), ErrorCode.EXPIRED_OR_FUTURE);

        // 13. Channel isolation (stable envelope fed to qa config) -> IDENTITY_MISMATCH
        UpdateConfig qaConfig = new UpdateConfig(
                SICMU_SOFTWARE_ID, SICMU_APP_ID, "qa", SICMU_CERT,
                Collections.singletonMap(signer.keyId, signer.pubB64));
        expectError(() -> HaokeUpdateVerifier.verifyEnvelope(
                pubEnv, qaConfig, device, null, FIXED_NOW_MS), ErrorCode.IDENTITY_MISMATCH);

        // 14. Feed URL strict guard
        HaokeUpdateVerifier.validateFeedUrl("https://haoke.org/api/client-updates/v1/souch.smp.haoke/stable");
        expectError(() -> HaokeUpdateVerifier.validateFeedUrl("http://haoke.org/api/client-updates/v1/a/stable"), ErrorCode.UNTRUSTED_URL);
        expectError(() -> HaokeUpdateVerifier.validateFeedUrl("https://evil.example/api/client-updates/v1/a/stable"), ErrorCode.UNTRUSTED_URL);
        expectError(() -> HaokeUpdateVerifier.validateFeedUrl("https://haoke.org/api/client-updates/v1/a/stable?x=1"), ErrorCode.UNTRUSTED_URL);
    }

    @Test
    public void reminderPolicyDebounceAckLaterIgnoreAndScopeIsolation() {
        InMemoryBackend backend = new InMemoryBackend();
        HaokeUpdatePolicyStore stableStore = new HaokeUpdatePolicyStore("sw1|app|stable|certA", backend);
        HaokeUpdatePolicyStore qaStore = new HaokeUpdatePolicyStore("sw1|app|qa|certB", backend);

        assertFalse(stableStore.shouldDebounceAutoCheck(FIXED_NOW_MS));
        assertTrue(stableStore.recordCheckAttempt(FIXED_NOW_MS));
        assertTrue(stableStore.shouldDebounceAutoCheck(FIXED_NOW_MS + 30_000L));
        assertFalse(stableStore.shouldDebounceAutoCheck(FIXED_NOW_MS + 60_000L));
        assertFalse(stableStore.shouldDebounceAutoCheck(FIXED_NOW_MS - 10_000L));

        assertTrue(stableStore.canAutoPrompt(20402, FIXED_NOW_MS));
        assertTrue(stableStore.markPresented(20402));
        assertFalse(stableStore.canAutoPrompt(20402, FIXED_NOW_MS + 500_000L));
        assertTrue(stableStore.canAutoPrompt(20403, FIXED_NOW_MS + 500_000L));

        assertTrue(stableStore.snoozeLater(20403, FIXED_NOW_MS));
        assertFalse(stableStore.canAutoPrompt(20403, FIXED_NOW_MS + HaokeUpdatePolicyStore.LATER_SNOOZE_MS - 1_000L));
        assertTrue(stableStore.canAutoPrompt(20403, FIXED_NOW_MS + HaokeUpdatePolicyStore.LATER_SNOOZE_MS));
        assertTrue(stableStore.canAutoPrompt(20404, FIXED_NOW_MS + 1_000L));

        assertTrue(stableStore.ignoreVersion(20404));
        assertFalse(stableStore.canAutoPrompt(20404, FIXED_NOW_MS + 365L * HaokeUpdatePolicyStore.LATER_SNOOZE_MS));
        assertTrue(stableStore.canAutoPrompt(20405, FIXED_NOW_MS + 1_000L));

        assertTrue(qaStore.canAutoPrompt(20402, FIXED_NOW_MS));
        assertNull(qaStore.loadCheckpoint());

        backend.failWrites = true;
        assertFalse(stableStore.markPresented(20405));
        assertFalse(stableStore.saveCheckpoint(new Checkpoint(5L, TEST_APK_SHA, 20405)));
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void expectError(ThrowingRunnable fn, ErrorCode expected) throws Exception {
        try {
            fn.run();
            fail("Expected error " + expected + " but succeeded");
        } catch (UpdateValidationException e) {
            assertEquals(expected, e.code);
        }
    }

    private static Map<String, Object> buildPayload(
            String appId, String channel, long rev, String issued, String expires, String status, Object release) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schemaVersion", 1L);
        m.put("applicationId", appId);
        m.put("channel", channel);
        m.put("revision", rev);
        m.put("issuedAt", issued);
        m.put("expiresAt", expires);
        m.put("status", status);
        m.put("release", release);
        return m;
    }

    private static Map<String, Object> buildRelease(
            String releaseId, String softwareId, int versionCode, String versionName,
            String publishedAt, String notesZh, String notesEn, String certSha, int minSdk, List<String> abis) {
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("zh", notesZh);
        notes.put("en", notesEn);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("releaseId", releaseId);
        r.put("softwareId", softwareId);
        r.put("versionCode", (long) versionCode);
        r.put("versionName", versionName);
        r.put("publishedAt", publishedAt);
        r.put("notes", notes);
        r.put("pageUrl", "https://haoke.org/software/" + softwareId + "/releases/" + releaseId);
        r.put("apkSha256", TEST_APK_SHA);
        r.put("certificateSha256", certSha);
        r.put("sizeBytes", 3_500_000L);
        r.put("minSdk", (long) minSdk);
        r.put("abis", abis);
        return r;
    }

    private static final class TestSigner {
        final String keyId = "test-ephemeral-key";
        final KeyPair kp;
        final String pubB64;

        TestSigner() throws Exception {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519");
            this.kp = kpg.generateKeyPair();
            byte[] spki = kp.getPublic().getEncoded();
            byte[] raw32 = new byte[32];
            System.arraycopy(spki, spki.length - 32, raw32, 0, 32);
            this.pubB64 = HaokeUpdateVerifier.encodeBase64(raw32);
        }

        String signPayload(Map<String, Object> payloadMap) throws Exception {
            byte[] payloadBytes = StrictJson.toCanonicalJson(payloadMap).getBytes(StandardCharsets.UTF_8);
            Signature sig = Signature.getInstance("Ed25519");
            sig.initSign(kp.getPrivate());
            sig.update(payloadBytes);
            byte[] sigBytes = sig.sign();

            Map<String, Object> env = new LinkedHashMap<>();
            env.put("algorithm", "Ed25519");
            env.put("keyId", keyId);
            env.put("payload", HaokeUpdateVerifier.encodeBase64(payloadBytes));
            env.put("signature", HaokeUpdateVerifier.encodeBase64(sigBytes));
            return StrictJson.toCanonicalJson(env);
        }
    }

    private static final class InMemoryBackend implements HaokeUpdatePolicyStore.KeyValueBackend {
        final Map<String, Object> data = new HashMap<>();
        boolean failWrites = false;

        @Override
        public String getString(String key) {
            Object v = data.get(key);
            return v instanceof String ? (String) v : null;
        }

        @Override
        public long getLong(String key, long defValue) {
            Object v = data.get(key);
            return v instanceof Long ? (Long) v : defValue;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object v = data.get(key);
            return v instanceof Integer ? (Integer) v : defValue;
        }

        @Override
        public boolean putAll(String dk, String dv, String lk1, long lv1, String lk2, long lv2, String ik1, int iv1, String ik2, int iv2) {
            if (failWrites) return false;
            if (dk != null) data.put(dk, dv);
            if (lk1 != null) data.put(lk1, lv1);
            if (lk2 != null) data.put(lk2, lv2);
            if (ik1 != null) data.put(ik1, iv1);
            if (ik2 != null) data.put(ik2, iv2);
            return true;
        }
    }

    private static byte[] hexToBytes(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String readResource(String path) throws Exception {
        try (InputStream in = HaokeUpdateClientTest.class.getResourceAsStream(path)) {
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}

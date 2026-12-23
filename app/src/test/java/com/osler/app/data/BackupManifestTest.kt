package com.osler.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM tests for encrypted backup manifest parsing and payload integrity. */
class BackupManifestTest {

    private fun manifest(vararg overrides: Pair<String, Any>): String {
        val m = JSONObject()
            .put("format", BackupManifest.FORMAT)
            .put("version", BackupManifest.VERSION)
            .put("alg", "AES-256-GCM")
            .put("mode", "passphrase")
            .put("iv", "AAAAAAAAAAAAAAAA") // 12 bytes
            .put("salt", "AAAAAAAAAAAAAAAAAAAAAA==") // 16 bytes
            .put("iterations", 120_000)
            .put("wrapIv", "AAAAAAAAAAAAAAAA") // 12 bytes
            .put("wrappedKey", "A".repeat(64)) // 48 bytes
            .put("payloadSha256", BackupManifest.sha256Hex("backup".toByteArray()))
            .put("payloadBytes", 6)
        overrides.forEach { (k, v) -> m.put(k, v) }
        return m.toString()
    }

    @Test
    fun parse_acceptsValidPassphraseAndKeystoreManifests() {
        val pw = BackupManifest.parse(manifest())
        assertEquals("passphrase", pw.mode)
        assertEquals(120_000, pw.iterations)
        assertEquals(6, pw.payloadBytes)

        val ks = JSONObject(manifest("mode" to "keystore"))
        ks.remove("salt")
        val parsed = BackupManifest.parse(ks.toString())
        assertEquals("keystore", parsed.mode)
        assertEquals("", parsed.salt)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsWrongFormat() {
        BackupManifest.parse(manifest("format" to "other"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsFutureVersion() {
        BackupManifest.parse(manifest("version" to BackupManifest.VERSION + 1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsUnsupportedMode() {
        BackupManifest.parse(manifest("mode" to "plaintext"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsMalformedChecksum() {
        BackupManifest.parse(manifest("payloadSha256" to "not-a-sha256"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsOversizedPayloadLength() {
        BackupManifest.parse(manifest("payloadBytes" to StudyBackup.BACKUP_MAX_BYTES + 1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsMissingWrappedKey() {
        val m = JSONObject(manifest())
        m.remove("wrappedKey")
        BackupManifest.parse(m.toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsOversizedManifest() {
        BackupManifest.parse("x".repeat(16 * 1024 + 1))
    }

    @Test
    fun parse_clampsIterationsToSafeRange() {
        assertEquals(50_000, BackupManifest.parse(manifest("iterations" to 1)).iterations)
        assertEquals(1_000_000, BackupManifest.parse(manifest("iterations" to 99_999_999)).iterations)
    }

    @Test
    fun verifyPayload_checksSizeAndShaAndAcceptsLegacyFields() {
        val payload = "backup".toByteArray()
        val sha = BackupManifest.sha256Hex(payload)
        BackupManifest.verifyPayload(payload, sha, payload.size)
        BackupManifest.verifyPayload(payload, "", -1) // legacy v1 fields absent
        assertFalse(runCatching { BackupManifest.verifyPayload("tampered".toByteArray(), sha, 6) }.isSuccess)
        assertFalse(runCatching { BackupManifest.verifyPayload(payload, sha, 7) }.isSuccess)
    }

    @Test
    fun sha256_matchesKnownVector_andHexValidation() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            BackupManifest.sha256Hex("abc".toByteArray()),
        )
        assertTrue(BackupManifest.validSha256(BackupManifest.sha256Hex("abc".toByteArray())))
        assertFalse(BackupManifest.validSha256("ABC"))
    }
}

package com.osler.app.data

import org.json.JSONObject
import java.security.MessageDigest

/**
 * Manifest format and payload checksum rules for encrypted Osler backups (.zip). Pure JVM (no
 * Android classes) so the parsing and integrity checks are unit-testable.
 *
 * GCM authenticates the payload and the wrapped data key; the manifest fields are additionally
 * validated for format, size and a SHA-256 payload checksum so a damaged file is reported clearly
 * before decryption. Older v1 files created without checksum/size fields are still readable.
 */
object BackupManifest {
    const val FORMAT = "osler-backup-encrypted"
    const val VERSION = 1
    const val DEFAULT_PBKDF2_ITERATIONS = 120_000
    const val IV_BYTES = 12
    const val SALT_BYTES = 16
    /** 32-byte AES data key plus the 16-byte GCM authentication tag. */
    const val WRAPPED_KEY_BYTES = 48

    private const val MAX_MANIFEST_CHARS = 16 * 1024
    private const val MAX_BASE64_CHARS = 512
    private const val MIN_PBKDF2_ITERATIONS = 50_000
    private const val MAX_PBKDF2_ITERATIONS = 1_000_000

    data class Encrypted(
        val mode: String,
        val iv: String,
        val payloadSha256: String,
        val payloadBytes: Int,
        val salt: String = "",
        val iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
        val wrapIv: String = "",
        val wrappedKey: String = "",
    )

    /** True when the manifest parses and passes validation. */
    fun isValid(json: String): Boolean = runCatching { parse(json) }.isSuccess

    /** Parses and bounds-checks a backup manifest; throws [IllegalArgumentException] on bad input. */
    fun parse(json: String): Encrypted {
        require(json.length <= MAX_MANIFEST_CHARS) { "Backup manifest is too large" }
        val m = runCatching { JSONObject(json) }.getOrElse { throw IllegalArgumentException("Invalid backup manifest") }
        require(m.optString("format") == FORMAT) { "Not an Osler encrypted backup" }
        require(m.optInt("version") == VERSION) { "Unsupported backup version" }
        val mode = m.optString("mode")
        require(mode == "passphrase" || mode == "keystore") { "Unsupported backup mode" }
        val sha = m.optString("payloadSha256", "")
        val bytes = m.optInt("payloadBytes", -1)
        require(sha.isEmpty() || validSha256(sha)) { "Invalid backup checksum" }
        require(bytes == -1 || bytes in 0..StudyBackup.BACKUP_MAX_BYTES) { "Invalid backup payload size" }
        val keys = if (mode == "passphrase") listOf("iv", "wrapIv", "wrappedKey", "salt") else listOf("iv", "wrapIv", "wrappedKey")
        keys.forEach { key ->
            val value = m.optString(key, "")
            require(value.isNotEmpty() && value.length <= MAX_BASE64_CHARS) { "Invalid backup manifest field: $key" }
        }
        return Encrypted(
            mode = mode,
            iv = m.getString("iv"),
            payloadSha256 = sha,
            payloadBytes = bytes,
            salt = m.optString("salt", ""),
            iterations = m.optInt("iterations", DEFAULT_PBKDF2_ITERATIONS).coerceIn(MIN_PBKDF2_ITERATIONS, MAX_PBKDF2_ITERATIONS),
            wrapIv = m.getString("wrapIv"),
            wrappedKey = m.getString("wrappedKey"),
        )
    }

    /** Verifies the optional size and SHA-256 payload fields; legacy files without them are accepted. */
    fun verifyPayload(payload: ByteArray, expectedSha: String, expectedBytes: Int) {
        if (expectedBytes >= 0) require(payload.size == expectedBytes) { "Backup payload size mismatch" }
        if (expectedSha.isNotBlank()) {
            require(sha256Hex(payload).equals(expectedSha, ignoreCase = true)) { "Backup payload checksum mismatch" }
        }
    }

    fun validSha256(hex: String): Boolean =
        hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

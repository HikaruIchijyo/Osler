package com.osler.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.security.MessageDigest

/**
 * Encrypted backup container (.zip). Default: AES-256-GCM data key wrapped by an Android
 * Keystore key (seamless on same device). Optional passphrase mode: PBKDF2-derived key for
 * portability. Never exports plaintext by default.
 */
object BackupCrypto {
    private const val MANIFEST = "manifest.json"
    private const val PAYLOAD = "payload.enc"
    private const val ANDROID_KEY_ALIAS = "osler_backup_wrap_v1"
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 120_000
    private const val KEY_BYTES = 32

    data class BackupBlob(val bytes: ByteArray, val fileName: String)

    fun exportEncrypted(payloadJson: String, passphrase: CharArray? = null): BackupBlob {
        val plain = payloadJson.toByteArray(Charsets.UTF_8)
        val dataKey = randomBytes(KEY_BYTES)
        val iv = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(dataKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plain)

        val manifest = JSONObject()
        manifest.put("format", "osler-backup-encrypted")
        manifest.put("version", 1)
        manifest.put("alg", "AES-256-GCM")
        manifest.put("iv", b64(iv))
        manifest.put("payloadSha256", sha256Hex(encrypted))
        manifest.put("payloadBytes", encrypted.size)

        if (passphrase != null && passphrase.isNotEmpty()) {
            val salt = randomBytes(16)
            val derived = pbkdf2(passphrase, salt)
            val wrapIv = randomBytes(12)
            val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
            wrapCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(derived, "AES"), GCMParameterSpec(GCM_TAG_BITS, wrapIv))
            val wrappedKey = wrapCipher.doFinal(dataKey)
            manifest.put("mode", "passphrase")
            manifest.put("salt", b64(salt))
            manifest.put("iterations", PBKDF2_ITERATIONS)
            manifest.put("wrapIv", b64(wrapIv))
            manifest.put("wrappedKey", b64(wrappedKey))
        } else {
            val wrapIv = randomBytes(12)
            val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
            wrapCipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreKey(), GCMParameterSpec(GCM_TAG_BITS, wrapIv))
            val wrappedKey = wrapCipher.doFinal(dataKey)
            manifest.put("mode", "keystore")
            manifest.put("wrapIv", b64(wrapIv))
            manifest.put("wrappedKey", b64(wrappedKey))
        }

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(PAYLOAD))
            zip.write(encrypted)
            zip.closeEntry()
        }
        return BackupBlob(out.toByteArray(), "osler-backup.zip")
    }

    /**
     * Decrypts an encrypted .zip backup. For passphrase mode [passphrase] is required.
     * Throws [IllegalArgumentException] on bad format/password.
     */
    fun importEncrypted(bytes: ByteArray, passphrase: CharArray? = null): String {
        val entries = readZip(bytes)
        val manifestBytes = entries[MANIFEST] ?: throw IllegalArgumentException("Backup is missing manifest")
        val payload = entries[PAYLOAD] ?: throw IllegalArgumentException("Backup is missing payload")
        val manifest = JSONObject(String(manifestBytes, Charsets.UTF_8))
        require(manifest.optString("format") == "osler-backup-encrypted") { "Not an Osler encrypted backup" }
        require(manifest.optInt("version") == 1) { "Unsupported backup version" }

        val dataKey = when (manifest.optString("mode")) {
            "passphrase" -> {
                val pw = passphrase?.takeIf { it.isNotEmpty() } ?: throw IllegalArgumentException("Passphrase required")
                val salt = b64d(manifest.getString("salt"))
                val iterations = manifest.optInt("iterations", PBKDF2_ITERATIONS).coerceIn(50_000, 1_000_000)
                val derived = pbkdf2(pw, salt, iterations)
                val wrapIv = b64d(manifest.getString("wrapIv"))
                val wrappedKey = b64d(manifest.getString("wrappedKey"))
                unwrap(derived, wrapIv, wrappedKey, "Wrong passphrase or damaged backup")
            }
            "keystore" -> {
                val wrapIv = b64d(manifest.getString("wrapIv"))
                val wrappedKey = b64d(manifest.getString("wrappedKey"))
                unwrapKeyStore(wrapIv, wrappedKey)
            }
            else -> throw IllegalArgumentException("Unsupported backup mode")
        }
        val expectedSha = manifest.optString("payloadSha256", "")
        val expectedBytes = manifest.optInt("payloadBytes", -1)
        if (expectedBytes >= 0 && payload.size != expectedBytes) throw IllegalArgumentException("Backup payload size mismatch")
        if (expectedSha.isNotBlank() && !sha256Hex(payload).equals(expectedSha, ignoreCase = true)) {
            throw IllegalArgumentException("Backup payload checksum mismatch")
        }
        val iv = b64d(manifest.getString("iv"))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(dataKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = runCatching { cipher.doFinal(payload) }.getOrElse {
            throw IllegalArgumentException("Could not decrypt backup")
        }
        return String(plain, Charsets.UTF_8)
    }

    /** Returns true if bytes look like our encrypted zip backup. */
    fun isEncryptedBackup(bytes: ByteArray): Boolean {
        if (bytes.size < 4 || bytes[0] != 'P'.code.toByte() || bytes[1] != 'K'.code.toByte()) return false
        return runCatching {
            val entries = readZip(bytes)
            val m = entries[MANIFEST] ?: return@runCatching false
            JSONObject(String(m, Charsets.UTF_8)).optString("format") == "osler-backup-encrypted"
        }.getOrDefault(false)
    }

    private fun readZip(bytes: ByteArray): Map<String, ByteArray> {
        val out = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                if (!e.isDirectory) {
                    val bos = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = zip.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > StudyBackup.BACKUP_MAX_BYTES) throw IllegalArgumentException("Backup is too large")
                        bos.write(buf, 0, n)
                    }
                    out[e.name] = bos.toByteArray()
                }
                zip.closeEntry()
                e = zip.nextEntry
            }
        }
        return out
    }

    private fun unwrap(derived: ByteArray, iv: ByteArray, wrapped: ByteArray, badPw: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(derived, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        return runCatching { cipher.doFinal(wrapped) }.getOrElse { throw IllegalArgumentException(badPw) }
    }

    private fun unwrapKeyStore(iv: ByteArray, wrapped: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKeystoreKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return runCatching { cipher.doFinal(wrapped) }.getOrElse {
            throw IllegalArgumentException("This backup can only be restored on the device that created it. Use a passphrase backup for portability.")
        }
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ANDROID_KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ANDROID_KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun pbkdf2(passphrase: CharArray, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BYTES * 8)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }
    private fun b64(bytes: ByteArray): String = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    private fun b64d(s: String): ByteArray = android.util.Base64.decode(s, android.util.Base64.DEFAULT)
    private fun sha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256").digest(bytes)
        return md.joinToString("") { "%02x".format(it) }
    }
}

package com.osler.app.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Holds the user's own Gemini API keys in Android Keystore and only ever writes encrypted
 * ciphertext plus IVs to ordinary preferences. No key material is logged, put in AppSettings,
 * or included in a study backup. A masked label (last four characters) is derived at read time.
 *
 * Multiple keys are supported so a second key can take over when the first hits its quota.
 * The old single-key format (`cipher` / `iv`) is migrated in place on first use.
 */
class AiKeyStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("osler_ai_key", Context.MODE_PRIVATE)

    init { migrateLegacy() }

    data class KeyInfo(val id: String, val label: String, val exhaustedUntil: Long = 0L) {
        val isExhausted: Boolean get() = exhaustedUntil > System.currentTimeMillis()
    }

    fun hasKey(): Boolean = ids().isNotEmpty()

    fun listKeys(): List<KeyInfo> = ids().map { id ->
        KeyInfo(
            id = id,
            label = mask(loadKey(id).orEmpty()),
            exhaustedUntil = prefs.getLong(keyName(id, EXHAUSTED), 0L),
        )
    }

    /** Plaintext keys in index order, for a chat that can retry the next key on quota errors. */
    fun loadKeys(): List<Pair<String, String>> = ids().mapNotNull { id ->
        loadKey(id)?.let { id to it }
    }

    fun loadFirstKey(): String? = ids().firstNotNullOfOrNull { loadKey(it) }

    fun loadKey(id: String): String? {
        val cipherText = prefs.getString(keyName(id, CIPHER), null) ?: return null
        val iv = prefs.getString(keyName(id, IV), null) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(TAG_BITS, Base64.decode(iv, Base64.NO_WRAP)),
            )
            String(cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (t: Throwable) {
            AppLog.e("AI", "Could not read stored API key", "reason=${t.javaClass.simpleName}")
            null
        }
    }

    /** Returns false for an invalid key or a keystore failure; never throws. */
    fun addKey(apiKey: String): Boolean {
        val trimmed = apiKey.trim()
        if (trimmed.length !in 8..256) return false
        val current = ids()
        if (current.any { loadKey(it) == trimmed }) return true
        if (current.size >= 10) return false
        val encrypted = encrypt(trimmed) ?: return false
        val next = prefs.getInt(NEXT_ID, 1)
        val id = next.toString()
        prefs.edit()
            .putString(keyName(id, CIPHER), encrypted.first)
            .putString(keyName(id, IV), encrypted.second)
            .putString(IDS, (current + id).joinToString(","))
            .putInt(NEXT_ID, next + 1)
            .commit()
        AppLog.i("AI", "Stored API key on this device")
        return true
    }

    fun removeKey(id: String) {
        prefs.edit()
            .remove(keyName(id, CIPHER))
            .remove(keyName(id, IV))
            .remove(keyName(id, EXHAUSTED))
            .putString(IDS, ids().filter { it != id }.joinToString(","))
            .commit()
        AppLog.i("AI", "Removed stored API key")
    }

    fun isExhausted(id: String): Boolean =
        prefs.getLong(keyName(id, EXHAUSTED), 0L) > System.currentTimeMillis()

    fun markExhausted(id: String, untilMs: Long) {
        prefs.edit().putLong(keyName(id, EXHAUSTED), untilMs).commit()
    }

    fun clearExhausted(id: String) {
        if (prefs.contains(keyName(id, EXHAUSTED))) {
            prefs.edit().remove(keyName(id, EXHAUSTED)).commit()
        }
    }

    private fun ids(): List<String> =
        prefs.getString(IDS, null).orEmpty().split(',').filter { it.isNotBlank() }

    private fun keyName(id: String, suffix: String) = "key_${id}_$suffix"

    private fun mask(plain: String): String = "••••" + plain.takeLast(4)

    private fun encrypt(plain: String): Pair<String, String>? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP) to
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
    } catch (t: Throwable) {
        AppLog.e("AI", "Could not store API key", "reason=${t.javaClass.simpleName}")
        null
    }

    private fun migrateLegacy() {
        val oldCipher = prefs.getString(LEGACY_CIPHER, null)
        val oldIv = prefs.getString(LEGACY_IV, null)
        if (oldCipher.isNullOrBlank() || oldIv.isNullOrBlank()) return
        val editor = prefs.edit().remove(LEGACY_CIPHER).remove(LEGACY_IV)
        if (ids().isEmpty()) {
            val plain = try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    getOrCreateKey(),
                    GCMParameterSpec(TAG_BITS, Base64.decode(oldIv, Base64.NO_WRAP)),
                )
                String(cipher.doFinal(Base64.decode(oldCipher, Base64.NO_WRAP)), Charsets.UTF_8)
            } catch (t: Throwable) {
                null
            }
            if (!plain.isNullOrBlank() && plain.length in 8..256) {
                encrypt(plain)?.let { (c, iv) ->
                    editor.putString(keyName("1", CIPHER), c)
                        .putString(keyName("1", IV), iv)
                        .putString(IDS, "1")
                        .putInt(NEXT_ID, 2)
                }
            }
        }
        editor.commit()
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    private companion object {
        const val IDS = "key_ids"
        const val NEXT_ID = "next_key_id"
        const val CIPHER = "cipher"
        const val IV = "iv"
        const val EXHAUSTED = "exhausted"
        const val LEGACY_CIPHER = "cipher"
        const val LEGACY_IV = "iv"
        const val ALIAS = "osler_ai_api_key"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}

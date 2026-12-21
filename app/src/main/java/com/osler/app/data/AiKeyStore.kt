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
 * Holds the user's own Gemini API key in Android Keystore and only ever writes the
 * encrypted ciphertext plus IV to ordinary preferences. No key material is logged,
 * put in AppSettings, or included in a study backup.
 */
class AiKeyStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("osler_ai_key", Context.MODE_PRIVATE)

    fun hasKey(): Boolean =
        !prefs.getString(PREF_CIPHER, null).isNullOrBlank() &&
            !prefs.getString(PREF_IV, null).isNullOrBlank()

    fun saveKey(apiKey: String) {
        val trimmed = apiKey.trim()
        require(trimmed.length in 8..256) { "API key must be 8-256 characters" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
        // commit(): the key must be on disk before we report success to the user.
        prefs.edit()
            .putString(PREF_CIPHER, Base64.encodeToString(cipherText, Base64.NO_WRAP))
            .putString(PREF_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            .commit()
        AppLog.i("AI", "Stored API key on this device")
    }

    /** Returns null on any failure (wrong key, cleared keystore, corrupt prefs) — never throws. */
    fun loadKey(): String? {
        val cipherText = prefs.getString(PREF_CIPHER, null) ?: return null
        val iv = prefs.getString(PREF_IV, null) ?: return null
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

    fun clearKey() {
        prefs.edit().remove(PREF_CIPHER).remove(PREF_IV).commit()
        AppLog.i("AI", "Removed stored API key")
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
        const val PREF_CIPHER = "cipher"
        const val PREF_IV = "iv"
        const val ALIAS = "osler_ai_api_key"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}

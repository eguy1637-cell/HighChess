package com.zetro.highchess.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Шифрованное хранилище секретов (токен Lichess, PKCE verifier).
 * AES-256-GCM, ключ хранится в Android Keystore и не покидает устройство.
 */
class SecureStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("highchess_secure", Context.MODE_PRIVATE)

    private fun key(): SecretKey? = try {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: run {
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            gen.init(
                KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            gen.generateKey()
        }
    } catch (e: Exception) {
        Log.w(TAG, "Keystore unavailable: ${e.message}")
        null
    }

    fun put(name: String, value: String?) {
        if (value == null) {
            sp.edit().remove(name).apply()
            return
        }
        val k = key()
        if (k == null) {
            sp.edit().putString(name, "plain:$value").apply()
            return
        }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, k)
            val iv = cipher.iv
            val enc = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val blob = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(enc, Base64.NO_WRAP)
            sp.edit().putString(name, blob).apply()
        } catch (e: Exception) {
            Log.w(TAG, "Encrypt failed: ${e.message}")
        }
    }

    fun get(name: String): String? {
        val raw = sp.getString(name, null) ?: return null
        if (raw.startsWith("plain:")) return raw.removePrefix("plain:")
        val parts = raw.split(":", limit = 2)
        if (parts.size != 2) return null
        val k = key() ?: return null
        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val enc = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv))
            String(cipher.doFinal(enc), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Decrypt failed: ${e.message}")
            null
        }
    }

    fun remove(name: String) {
        sp.edit().remove(name).apply()
    }

    companion object {
        private const val TAG = "HighChess.SecureStore"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "highchess_secrets_v1"
    }
}

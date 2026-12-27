package com.focusisle.timer.system

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.focusisle.timer.bridge.PairingTokenStore
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the Operit pairing token encrypted with a non-exportable AES-GCM key in Android Keystore.
 * Only ciphertext and IV live in app-private SharedPreferences. Token rotation deletes both.
 */
class KeystorePairingTokenStore(context: Context) : PairingTokenStore {
    private val preferences = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    override fun token(): String? {
        val encodedCipher = preferences.getString(KEY_CIPHER, null) ?: return null
        val encodedIv = preferences.getString(KEY_IV, null) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(128, Base64.decode(encodedIv, Base64.NO_WRAP)),
            )
            val plain = cipher.doFinal(Base64.decode(encodedCipher, Base64.NO_WRAP))
            String(plain, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            // A rotated or invalid Keystore key makes old ciphertext unusable; forget the pairing.
            preferences.edit().clear().commit()
            null
        }
    }

    @Synchronized
    override fun saveToken(token: String, clientName: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(token.toByteArray(StandardCharsets.UTF_8))
        val saved = preferences.edit()
            .putString(KEY_CIPHER, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(KEY_CLIENT, clientName)
            .commit()
        check(saved) { "无法保存配对令牌" }
    }

    @Synchronized
    override fun clearToken() {
        preferences.edit().clear().commit()
    }

    @Synchronized
    override fun clientName(): String? {
        val name = preferences.getString(KEY_CLIENT, null)?.trim()
        return name?.takeIf { it.isNotEmpty() }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "focus_isle_pairing"
        private const val KEY_CIPHER = "token_cipher"
        private const val KEY_IV = "token_iv"
        private const val KEY_CLIENT = "client_name"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "focus_isle_pairing_token_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

package com.example.data.prefs

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Pure-Kotlin helpers for masking saved keys and resolving key priority
 * (on-device saved key -> build variable -> none).
 */
object SecureKeyMasker {
    private const val PLACEHOLDER_KEY = "MY_GEMINI_API_KEY"
    private val QUOTE_CHARS = setOf('"', '\'', '`', '“', '”', '‘', '’')

    /**
     * Trims spaces, line breaks, tabs, and quote marks from both ends of a key.
     */
    fun cleanKey(raw: String): String = raw.trim { ch ->
        ch.isWhitespace() || ch in QUOTE_CHARS
    }

    fun maskKey(raw: String): String {
        val cleaned = cleanKey(raw)
        if (cleaned.isEmpty()) return ""
        if (cleaned.length <= 4) return "••••"
        return "••••••••••••${cleaned.takeLast(4)}"
    }

    fun resolveEffectiveKey(savedPhoneKey: String, buildConfigKey: String): String {
        val saved = cleanKey(savedPhoneKey)
        if (saved.isNotEmpty()) return saved
        val fromBuild = cleanKey(buildConfigKey)
        if (fromBuild.isNotEmpty() && fromBuild != PLACEHOLDER_KEY) return fromBuild
        return ""
    }
}

/**
 * Stores the user's Gemini reading key strictly on this phone using the Android Keystore
 * (AES-256-GCM) and MODE_PRIVATE SharedPreferences excluded from cloud backup.
 * Also stores the active discovered Gemini model name locally on this phone.
 * Never logs or exposes the raw key.
 */
class SecureKeyStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_FILE_NAME,
        Context.MODE_PRIVATE,
    )

    fun saveKey(rawKey: String) {
        val cleaned = SecureKeyMasker.cleanKey(rawKey)
        if (cleaned.isEmpty()) {
            clearKey()
            return
        }
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(cleaned.toByteArray(Charsets.UTF_8))
            prefs.edit()
                .putString(KEY_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .apply()
        }
    }

    fun getSavedKey(): String {
        val cipherB64 = prefs.getString(KEY_CIPHERTEXT, null) ?: return ""
        val ivB64 = prefs.getString(KEY_IV, null) ?: return ""
        return runCatching {
            val secretKey = getExistingSecretKey() ?: return ""
            val cipherBytes = Base64.decode(cipherB64, Base64.NO_WRAP)
            val ivBytes = Base64.decode(ivB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, ivBytes))
            SecureKeyMasker.cleanKey(String(cipher.doFinal(cipherBytes), Charsets.UTF_8))
        }.getOrDefault("")
    }

    fun clearKey() {
        prefs.edit()
            .remove(KEY_CIPHERTEXT)
            .remove(KEY_IV)
            .apply()
    }

    fun getMaskedSavedKey(): String = SecureKeyMasker.maskKey(getSavedKey())

    fun getSavedModelName(defaultModel: String): String {
        val stored = prefs.getString(KEY_MODEL_NAME, null)?.trim().orEmpty()
        return stored.ifEmpty { defaultModel }
    }

    fun saveModelName(modelName: String) {
        val cleaned = modelName.trim().removePrefix("models/")
        if (cleaned.isEmpty()) return
        prefs.edit().putString(KEY_MODEL_NAME, cleaned).apply()
    }

    private fun getExistingSecretKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateSecretKey(): SecretKey {
        getExistingSecretKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        const val PREFS_FILE_NAME = "datewise_secure_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "datewise_reading_key_aes_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val KEY_CIPHERTEXT = "rk_c"
        private const val KEY_IV = "rk_i"
        private const val KEY_MODEL_NAME = "active_model_name"
    }
}

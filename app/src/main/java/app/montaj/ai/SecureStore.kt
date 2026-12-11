package app.montaj.ai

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
 * Stores the user's Anthropic API key encrypted with a key that lives in the
 * Android Keystore, so it never sits in plain text on the device and is never
 * part of the app's source code.
 */
class SecureStore(context: Context) {
    private val prefs = context.getSharedPreferences("montaj_secure", Context.MODE_PRIVATE)
    private val alias = "montaj_api_key"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun saveApiKey(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val enc = cipher.doFinal(value.trim().toByteArray())
        prefs.edit()
            .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("key", Base64.encodeToString(enc, Base64.NO_WRAP))
            .apply()
    }

    fun apiKey(): String? = runCatching {
        val iv = prefs.getString("iv", null) ?: return null
        val data = prefs.getString("key", null) ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)))
    }.getOrNull()

    fun clearApiKey() {
        prefs.edit().remove("iv").remove("key").apply()
    }

    var model: String
        get() = prefs.getString("model", ClaudeModels.DEFAULT) ?: ClaudeModels.DEFAULT
        set(v) { prefs.edit().putString("model", v).apply() }

    var assistantEnabled: Boolean
        get() = prefs.getBoolean("assistant_enabled", false)
        set(v) { prefs.edit().putBoolean("assistant_enabled", v).apply() }

    /** Standing instructions the user gives Claude for every edit (style, taste, rules). */
    var customInstructions: String
        get() = prefs.getString("custom_instructions", "") ?: ""
        set(v) { prefs.edit().putString("custom_instructions", v).apply() }

    /** Whether Claude may look at small previews of the picked photos and videos. */
    var shareThumbnails: Boolean
        get() = prefs.getBoolean("share_thumbs", true)
        set(v) { prefs.edit().putBoolean("share_thumbs", v).apply() }
}

object ClaudeModels {
    const val OPUS = "claude-opus-5-5"
    const val SONNET = "claude-sonnet-5-5"
    const val DEFAULT = OPUS

    val all = listOf(
        OPUS to "Claude Opus 5.5 (best results)",
        SONNET to "Claude Sonnet 5.5 (faster, cheaper)",
    )
}

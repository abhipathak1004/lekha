package app.lekha

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import app.lekha.core.gemini.Gemini
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEYSTORE = "AndroidKeyStore"
private const val ALIAS = "lekha.gemini"
private const val CIPHER = "AES/GCM/NoPadding"
private const val TAG_BITS = 128

/**
 * User settings. The API key is encrypted with a key that never leaves the
 * Android Keystore, is excluded from backups and is never logged.
 */
class Settings(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var model: String
        get() = preferences.getString("model", null) ?: Gemini.DEFAULT_MODEL
        set(value) = preferences.edit { putString("model", value.trim()) }

    /** The user's name and aliases, comma separated, to recognise their own tasks. */
    var myNames: String
        get() = preferences.getString("my_names", "").orEmpty()
        set(value) = preferences.edit { putString("my_names", value) }

    fun myNameList(): List<String> = myNames.split(',').map(String::trim).filter(String::isNotEmpty)

    val hasApiKey get() = apiKey() != null

    fun apiKey(): String? {
        val stored = preferences.getString("api_key", null) ?: return null
        return try {
            val (iv, data) = stored.split(':', limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(data))
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun saveApiKey(key: String) {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val data = cipher.doFinal(key.trim().toByteArray())
        val encoded = listOf(cipher.iv, data).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }
        preferences.edit { putString("api_key", encoded) }
    }

    fun removeApiKey() {
        preferences.edit { remove("api_key") }
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, purposes)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }
    }
}

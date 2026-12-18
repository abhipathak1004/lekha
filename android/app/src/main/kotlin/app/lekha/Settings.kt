package app.lekha

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import app.lekha.core.RecordingMode
import app.lekha.core.ai.Gemini
import app.lekha.core.ai.OpenAiCompatible
import app.lekha.core.mac.MacAddress
import app.lekha.core.today.DailyReminders
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEYSTORE = "AndroidKeyStore"
private const val ALIAS = "lekha.gemini"
private const val CIPHER = "AES/GCM/NoPadding"
private const val TAG_BITS = 128

/**
 * User settings. API keys are encrypted with a key that never leaves the Android
 * Keystore, are excluded from backups and are never logged.
 */
class Settings(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** The user's name and aliases, comma separated, to recognise their own tasks. */
    var myNames: String
        get() = preferences.getString("my_names", "").orEmpty()
        set(value) = preferences.edit { putString("my_names", value) }

    fun myNameList(): List<String> = myNames.split(',').map(String::trim).filter(String::isNotEmpty)

    /** Words the speech model gets wrong, one `heard=correct` per line. */
    var wordFixes: String
        get() = preferences.getString("fixes", "").orEmpty()
        set(value) = preferences.edit { putString("fixes", value) }

    /** How the phone listens: Online call, Room or Just me. The last pick is remembered. */
    var recordingMode: RecordingMode
        get() = RecordingMode.fromId(preferences.getString("recording_mode", null))
        set(value) = preferences.edit { putString("recording_mode", value.id) }

    /** The project new recordings are filed under, or -1 for none. Can be changed later per meeting. */
    var currentProject: Long
        get() = preferences.getLong("current_project", -1L)
        set(value) = preferences.edit { putLong("current_project", value) }

    /** The day the user last ticked off Learn's "today" card, so it starts fresh each day. */
    var learnDoneDay: String
        get() = preferences.getString("learn_done_day", "").orEmpty()
        set(value) = preferences.edit { putString("learn_done_day", value) }

    /**
     * Quiet recording: no sounds, no vibration and no pop-ups from the app while it records, and
     * nothing that takes over the screen. Android's own notification and microphone dot stay.
     */
    var quiet: Boolean
        get() = preferences.getBoolean("quiet", true)
        set(value) = preferences.edit { putBoolean("quiet", value) }

    /** Show Hindi transcripts in Roman letters. */
    var roman: Boolean
        get() = preferences.getBoolean("roman", false)
        set(value) = preferences.edit { putBoolean("roman", value) }

    /** Which note style is chosen, by id. */
    var styleId: String?
        get() = preferences.getString("style", null)
        set(value) = preferences.edit { putString("style", value) }

    /** The two daily nudges. A switch and a time each, as `HH:mm`. */
    var morningOn: Boolean
        get() = preferences.getBoolean("morning_on", true)
        set(value) = preferences.edit { putBoolean("morning_on", value) }
    var morningTime: String
        get() = preferences.getString("morning_time", null) ?: "09:00"
        set(value) = preferences.edit { putString("morning_time", value) }
    var eveningOn: Boolean
        get() = preferences.getBoolean("evening_on", true)
        set(value) = preferences.edit { putBoolean("evening_on", value) }
    var eveningTime: String
        get() = preferences.getString("evening_time", null) ?: "18:00"
        set(value) = preferences.edit { putString("evening_time", value) }

    /** `null` when [text] is not a valid `HH:mm`. */
    fun parseTime(text: String): LocalTime? = try {
        LocalTime.parse(text.trim().padStart(5, '0'))
    } catch (_: DateTimeParseException) {
        null
    }

    fun dailyReminders() = DailyReminders(
        morning = if (morningOn) parseTime(morningTime) else null,
        evening = if (eveningOn) parseTime(eveningTime) else null
    )

    /** The day each daily nudge was last posted, so it is not posted twice. */
    fun lastPosted(slot: String): LocalDate? = preferences.getString("last_$slot", null)?.let(LocalDate::parse)

    fun setLastPosted(slot: String, day: LocalDate) = preferences.edit { putString("last_$slot", day.toString()) }

    fun model(provider: Provider): String = preferences.getString("model_${provider.id}", null)
        // Before there were several providers, this held Gemini's model.
        ?: preferences.getString("model", null).takeIf { provider == Provider.GEMINI }
        ?: provider.defaultModel

    fun setModel(provider: Provider, model: String) {
        preferences.edit { putString("model_${provider.id}", model.trim()) }
    }

    var openAiAddress: String
        get() = preferences.getString("openai_url", null) ?: OpenAiCompatible.DEFAULT_BASE_URL
        set(value) = preferences.edit { putString("openai_url", value.trim()) }

    fun isValidModel(provider: Provider, model: String): Boolean = if (provider == Provider.OPENAI) {
        OpenAiCompatible.isValidModel(model.trim())
    } else {
        Gemini.isValidModel(model.trim())
    }

    /** The host that would receive the transcript, as shown in the confirmation. */
    fun host(provider: Provider): String = when (provider) {
        Provider.GEMINI -> "generativelanguage.googleapis.com"
        Provider.CLAUDE -> "api.anthropic.com"
        Provider.OPENAI -> OpenAiCompatible.host(openAiAddress).orEmpty()
    }

    fun hasApiKey(provider: Provider) = apiKey(provider) != null

    /** Send recordings to the developer's own Mac over Tailscale. Off until turned on here. */
    var macOn: Boolean
        get() = preferences.getBoolean("mac_on", false)
        set(value) = preferences.edit { putBoolean("mac_on", value) }

    /** The Mac's Tailscale name, e.g. `my-mac.tail1234.ts.net`, with an optional port. */
    var macAddress: String
        get() = preferences.getString("mac_address", "").orEmpty()
        set(value) = preferences.edit { putString("mac_address", value.trim()) }

    /** The Mac's address on the home network, tried first. Optional. */
    var macLocal: String
        get() = preferences.getString("mac_local", "").orEmpty()
        set(value) = preferences.edit { putString("mac_local", value.trim()) }

    fun mac(): MacAddress? = MacAddress.parse(macAddress)

    fun macLocalAddress(): MacAddress? = MacAddress.parseLocal(macLocal)

    /** Whether the switch is on and there is an address and a token to use. */
    fun macReady(): Boolean = macOn && (mac() != null || macLocalAddress() != null) && macToken() != null

    /** Where to ask the Mac for results next: the Mac's own clock at the last answer. */
    var macSince: Double
        get() = java.lang.Double.longBitsToDouble(preferences.getLong("mac_since", 0L))
        set(value) = preferences.edit { putLong("mac_since", java.lang.Double.doubleToRawLongBits(value)) }

    fun saveMacToken(token: String) = preferences.edit { putString("mac_token", encrypt(token.trim())) }

    fun removeMacToken() = preferences.edit { remove("mac_token") }

    fun macToken(): String? = preferences.getString("mac_token", null)?.let(::decrypt)?.takeIf { it.isNotEmpty() }

    /** A key is saved and the model and address (if any) are usable. */
    fun isReady(provider: Provider): Boolean = hasApiKey(provider) &&
        isValidModel(provider, model(provider)) &&
        (provider != Provider.OPENAI || OpenAiCompatible.endpoint(openAiAddress) != null)

    fun readyProviders(): List<Provider> = Provider.entries.filter(::isReady)

    var chosenProvider: Provider?
        get() = Provider.entries.firstOrNull { it.id == preferences.getString("provider", null) }
        set(value) = preferences.edit { putString("provider", value?.id) }

    /** The chosen provider if it still works, otherwise the first that does. */
    fun defaultProvider(): Provider? = readyProviders().let { ready ->
        ready.firstOrNull { it == chosenProvider } ?: ready.firstOrNull()
    }

    fun apiKey(provider: Provider): String? {
        val stored = preferences.getString(keyName(provider), null)
            // Before there were several providers, the single key was Gemini's.
            ?: preferences.getString("api_key", null).takeIf { provider == Provider.GEMINI }
            ?: return null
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

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val data = cipher.doFinal(text.toByteArray())
        return listOf(cipher.iv, data).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }
    }

    private fun decrypt(stored: String): String? = try {
        val (iv, data) = stored.split(':', limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        String(cipher.doFinal(data))
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun saveApiKey(provider: Provider, key: String) {
        val encoded = encrypt(key.trim())
        preferences.edit {
            putString(keyName(provider), encoded)
            if (provider == Provider.GEMINI) remove("api_key")
        }
    }

    fun removeApiKey(provider: Provider) {
        preferences.edit {
            remove(keyName(provider))
            if (provider == Provider.GEMINI) remove("api_key")
        }
    }

    private fun keyName(provider: Provider) = "api_key_${provider.id}"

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

package fr.pmognolle.boutonsecours

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A relative warned by SMS when the button is used. */
data class AlertContact(val name: String, val number: String)

/** App settings, stored locally on the phone (nothing leaves the device except the alert SMS). */
class Settings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Number opened by the widget. Digits only, never empty: falls back to 112. */
    var emergencyNumber: String
        get() = prefs.getString(KEY_NUMBER, null)?.takeIf { isValidNumber(it) } ?: DEFAULT_NUMBER
        set(value) = prefs.edit().putString(KEY_NUMBER, value.takeIf { isValidNumber(it) } ?: DEFAULT_NUMBER).apply()

    var alertEnabled: Boolean
        get() = prefs.getBoolean(KEY_ALERT_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ALERT_ENABLED, value).apply()

    /** First name of the phone owner, quoted in the SMS. */
    var ownerName: String
        get() = prefs.getString(KEY_OWNER, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_OWNER, value.trim()).apply()

    var contacts: List<AlertContact>
        get() {
            val raw = prefs.getString(KEY_CONTACTS, null) ?: return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                (0 until array.length()).map { i ->
                    val item = array.getJSONObject(i)
                    AlertContact(item.getString("name"), item.getString("number"))
                }
            }.getOrDefault(emptyList())
        }
        set(value) {
            val array = JSONArray()
            value.forEach { array.put(JSONObject().put("name", it.name).put("number", it.number)) }
            prefs.edit().putString(KEY_CONTACTS, array.toString()).apply()
        }

    companion object {
        const val DEFAULT_NUMBER = "112"
        private const val PREFS_NAME = "settings"
        private const val KEY_NUMBER = "emergency_number"
        private const val KEY_ALERT_ENABLED = "alert_enabled"
        private const val KEY_OWNER = "owner_name"
        private const val KEY_CONTACTS = "contacts"

        fun isValidNumber(value: String): Boolean = value.length in 2..6 && value.all { it.isDigit() }
    }
}

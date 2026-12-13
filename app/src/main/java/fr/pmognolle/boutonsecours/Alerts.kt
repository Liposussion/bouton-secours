package fr.pmognolle.boutonsecours

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import android.util.Log

/** Shared helpers: opening the emergency number and sending the alert SMS. */
object Alerts {

    private const val TAG = "BoutonSecours"

    /** Intent that opens the phone app with the emergency number typed in (the user presses the green button). */
    fun dialIntent(number: String): Intent =
        Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun hasSmsPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasLocationPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Owner name for the SMS, with a neutral fallback when not set. */
    fun ownerLabel(context: Context, settings: Settings): String =
        settings.ownerName.ifBlank { context.getString(R.string.owner_default) }

    /** First SMS: the alert. [trial] adds a visible "trial" prefix, the rest is word for word the real message. */
    fun alertText(context: Context, settings: Settings, trial: Boolean): String =
        prefix(context, trial) + context.getString(R.string.sms_alert, ownerLabel(context, settings), settings.emergencyNumber)

    /** Second SMS: the position, or "not found". */
    fun positionText(context: Context, settings: Settings, location: android.location.Location?, trial: Boolean): String {
        val owner = ownerLabel(context, settings)
        val text = if (location != null) {
            context.getString(
                R.string.sms_location,
                owner,
                String.format(java.util.Locale.US, "%.6f", location.latitude),
                String.format(java.util.Locale.US, "%.6f", location.longitude),
                location.accuracy.toInt().coerceAtLeast(1),
            )
        } else {
            context.getString(R.string.sms_no_location, owner)
        }
        return prefix(context, trial) + text
    }

    private fun prefix(context: Context, trial: Boolean): String =
        if (trial) context.getString(R.string.sms_trial_prefix) + " " else ""

    /**
     * Sends [text] to every contact. Never throws: a failing contact must not stop the others
     * (and must never stop the emergency call). Returns how many sends were handed to the system.
     */
    @SuppressLint("MissingPermission") // checked first line
    fun sendSms(context: Context, contacts: List<AlertContact>, text: String): Int {
        if (!hasSmsPermission(context) || contacts.isEmpty()) return 0
        val sms = smsManager(context) ?: return 0
        // Own split, not SmsManager.divideMessage(): on some phones (Samsung) it reads SIM details that need
        // READ_PHONE_STATE as soon as the text has a non-GSM character (é is GSM, ê is not) and throws.
        val parts = ArrayList(SmsSplitter.split(text))
        var sent = 0
        contacts.forEach { contact ->
            try {
                sms.sendMultipartTextMessage(contact.number, null, parts, null, null)
                sent++
            } catch (e: Exception) {
                Log.e(TAG, "SMS to ${contact.name} failed", e)
            }
        }
        return sent
    }

    private fun smsManager(context: Context): SmsManager? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
}

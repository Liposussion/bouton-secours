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

    /**
     * Sends [text] to every contact. Never throws: a failing contact must not stop the others
     * (and must never stop the emergency call). Returns how many sends were handed to the system.
     */
    @SuppressLint("MissingPermission") // checked first line
    fun sendSms(context: Context, contacts: List<AlertContact>, text: String): Int {
        if (!hasSmsPermission(context) || contacts.isEmpty()) return 0
        val sms = smsManager(context) ?: return 0
        val parts = sms.divideMessage(text)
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

package fr.pmognolle.boutonsecours

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast

/**
 * Invisible screen started by the widget.
 * - Opens the phone app with the emergency number typed in. Android forbids apps from placing an emergency
 *   call themselves: pressing the green button stays on the user.
 * - If set up: SMS to the relatives right away, then a second SMS with the position.
 * Every alert step is guarded: nothing may prevent or delay the phone app from opening.
 */
class EmergencyActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = Settings(this)
        val alert = !intent.getBooleanExtra(EXTRA_TRIAL, false) && shouldWarnRelatives(settings)

        // Position service first, while this screen is still in the foreground (Android only grants
        // "while in use" location access to a foreground service started from a visible app).
        val locating = alert && guarded("Location service") {
            Alerts.hasLocationPermission(this) &&
                startForegroundService(Intent(this, LocationAlertService::class.java)) != null
        }

        try {
            startActivity(Alerts.dialIntent(settings.emergencyNumber))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_dialer, Toast.LENGTH_LONG).show()
        }

        if (alert) {
            guarded("Alert SMS") {
                val owner = Alerts.ownerLabel(this, settings)
                Alerts.sendSms(this, settings.contacts, getString(R.string.sms_alert, owner, settings.emergencyNumber))
                if (!locating) Alerts.sendSms(this, settings.contacts, getString(R.string.sms_no_location, owner))
                true
            }
        }
        finish()
    }

    private fun shouldWarnRelatives(settings: Settings): Boolean =
        settings.alertEnabled && settings.contacts.isNotEmpty() && Alerts.hasSmsPermission(this)

    private inline fun guarded(step: String, block: () -> Boolean): Boolean =
        try {
            block()
        } catch (e: Exception) {
            Log.e("BoutonSecours", "$step failed", e)
            false
        }

    companion object {
        /** Trial from the settings screen: opens the number only, no SMS. */
        const val EXTRA_TRIAL = "trial"
    }
}

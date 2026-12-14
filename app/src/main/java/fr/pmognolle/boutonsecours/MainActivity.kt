package fr.pmognolle.boutonsecours

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings as SystemSettings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Settings screen for the parent: widget, emergency number, relatives warned by SMS, permissions. */
class MainActivity : Activity() {

    private lateinit var settings: Settings
    private lateinit var numberField: EditText
    private lateinit var ownerField: EditText
    private lateinit var alertSwitch: Switch
    private lateinit var contactsList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        settings = Settings(this)

        numberField = findViewById(R.id.emergency_number)
        ownerField = findViewById(R.id.owner_name)
        alertSwitch = findViewById(R.id.alert_switch)
        contactsList = findViewById(R.id.contacts_list)

        numberField.setText(settings.emergencyNumber)
        ownerField.setText(settings.ownerName)
        alertSwitch.isChecked = settings.alertEnabled
        alertSwitch.setOnCheckedChangeListener { _, checked ->
            settings.alertEnabled = checked
            if (checked && !Alerts.hasSmsPermission(this)) requestSms()
        }

        findViewById<Button>(R.id.add_widget).setOnClickListener { pinWidget(SosWidgetProvider::class.java) }
        findViewById<Button>(R.id.add_icon_widget).setOnClickListener { pinWidget(SosIconWidgetProvider::class.java) }
        findViewById<Button>(R.id.try_button).setOnClickListener {
            saveFields()
            startActivity(Intent(this, EmergencyActivity::class.java).putExtra(EmergencyActivity.EXTRA_TRIAL, true))
        }
        findViewById<Button>(R.id.add_contact).setOnClickListener {
            @Suppress("DEPRECATION")
            startActivityForResult(
                Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI),
                REQUEST_PICK_CONTACT,
            )
        }
        findViewById<Button>(R.id.send_test).setOnClickListener { sendTest() }
        findViewById<Button>(R.id.perm_sms_button).setOnClickListener { requestSms() }
        findViewById<Button>(R.id.perm_location_button).setOnClickListener { requestLocation() }

        renderContacts()
        renderCrash()
    }

    private fun renderCrash() {
        val crash = CrashLog.read(this)
        findViewById<View>(R.id.crash_panel).visibility = if (crash != null) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.crash_text).text = crash.orEmpty()
        findViewById<Button>(R.id.crash_clear).setOnClickListener {
            CrashLog.clear(this)
            renderCrash()
        }
    }

    override fun onResume() {
        super.onResume()
        renderPermissions()
    }

    override fun onPause() {
        saveFields()
        super.onPause()
    }

    private fun saveFields() {
        val number = numberField.text.toString().trim()
        if (!Settings.isValidNumber(number)) {
            if (number != settings.emergencyNumber) {
                Toast.makeText(this, R.string.emergency_number_invalid, Toast.LENGTH_SHORT).show()
            }
            numberField.setText(Settings.DEFAULT_NUMBER)
        }
        settings.emergencyNumber = numberField.text.toString().trim()
        settings.ownerName = ownerField.text.toString()
    }

    // --- Widget ---

    private fun pinWidget(provider: Class<out EmergencyWidgetProvider>) {
        val manager = AppWidgetManager.getInstance(this)
        if (manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(ComponentName(this, provider), null, null)
        } else {
            Toast.makeText(this, R.string.add_widget_unsupported, Toast.LENGTH_LONG).show()
        }
    }

    // --- Relatives ---

    @Deprecated("Framework Activity API, kept on purpose: no AndroidX dependency in this app")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK_CONTACT || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        addPickedContact(uri)
    }

    private fun addPickedContact(uri: Uri) {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return
            val name = cursor.getString(0).orEmpty()
            val number = cursor.getString(1)?.filter { it.isDigit() || it == '+' }.orEmpty()
            if (number.isEmpty()) {
                Toast.makeText(this, R.string.contact_no_number, Toast.LENGTH_SHORT).show()
                return
            }
            val contacts = settings.contacts
            if (contacts.none { it.number == number }) {
                settings.contacts = contacts + AlertContact(name.ifBlank { number }, number)
            }
            renderContacts()
        }
    }

    private fun renderContacts() {
        contactsList.removeAllViews()
        val contacts = settings.contacts
        if (contacts.isEmpty()) {
            contactsList.addView(TextView(this).apply { setText(R.string.contacts_empty) })
            return
        }
        contacts.forEach { contact ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(
                TextView(this).apply { text = "${contact.name}  ·  ${contact.number}" },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            row.addView(Button(this).apply {
                setText(R.string.remove_contact)
                setOnClickListener {
                    settings.contacts = settings.contacts.filterNot { it.number == contact.number }
                    renderContacts()
                }
            })
            contactsList.addView(row)
        }
    }

    private fun sendTest() {
        try {
            sendTrialMessages()
        } catch (e: Exception) {
            CrashLog.save(this, e)
            renderCrash()
            Toast.makeText(this, getString(R.string.test_error, e.toString()), Toast.LENGTH_LONG).show()
        }
    }

    private fun sendTrialMessages() {
        saveFields()
        val contacts = settings.contacts
        if (contacts.isEmpty() || !Alerts.hasSmsPermission(this)) {
            Toast.makeText(this, R.string.test_impossible, Toast.LENGTH_LONG).show()
            return
        }
        // Same two messages as a real alert (alert, then position), each with a visible "trial" prefix
        val sent = Alerts.sendSms(this, contacts, Alerts.alertText(this, settings, trial = true))
        if (Alerts.hasLocationPermission(this)) {
            startForegroundService(
                Intent(this, LocationAlertService::class.java).putExtra(LocationAlertService.EXTRA_TRIAL, true),
            )
        } else {
            Alerts.sendSms(this, contacts, Alerts.positionText(this, settings, null, trial = true))
        }
        Toast.makeText(this, getString(R.string.test_sent, sent), Toast.LENGTH_LONG).show()
    }

    // --- Permissions ---

    private fun requestSms() = requestOrOpenSettings(arrayOf(Manifest.permission.SEND_SMS), REQUEST_SMS)

    private fun requestLocation() = requestOrOpenSettings(
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
        REQUEST_LOCATION,
    )

    /** Asks the permission; after a permanent refusal Android shows nothing, so open the app settings instead. */
    private fun requestOrOpenSettings(permissions: Array<String>, requestCode: Int) {
        val prefs = getSharedPreferences(PERMISSION_PREFS, MODE_PRIVATE)
        val askedBefore = prefs.getBoolean(permissions[0], false)
        val blocked = askedBefore && permissions.none { shouldShowRequestPermissionRationale(it) } &&
            permissions.none { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (blocked) {
            startActivity(
                Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            )
        } else {
            prefs.edit().putBoolean(permissions[0], true).apply()
            requestPermissions(permissions, requestCode)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        renderPermissions()
    }

    private fun renderPermissions() {
        val sms = Alerts.hasSmsPermission(this)
        renderPermission(R.id.perm_sms_status, R.id.perm_sms_button, R.string.perm_sms, sms)
        // Sideloaded apps: Android blocks SMS until "restricted settings" are allowed for the app
        findViewById<TextView>(R.id.perm_sms_hint).visibility = if (sms) View.GONE else View.VISIBLE
        renderPermission(
            R.id.perm_location_status,
            R.id.perm_location_button,
            R.string.perm_location,
            Alerts.hasLocationPermission(this),
        )
    }

    private fun renderPermission(statusId: Int, buttonId: Int, labelRes: Int, granted: Boolean) {
        val status = findViewById<TextView>(statusId)
        status.text = getString(labelRes) + " : " + getString(if (granted) R.string.perm_granted else R.string.perm_denied)
        status.setTextColor(getColor(if (granted) R.color.ok_green else R.color.sos_red))
        findViewById<Button>(buttonId).visibility = if (granted) View.GONE else View.VISIBLE
    }

    companion object {
        private const val REQUEST_PICK_CONTACT = 1
        private const val REQUEST_SMS = 2
        private const val REQUEST_LOCATION = 3
        private const val PERMISSION_PREFS = "permissions_asked"
    }
}

package fr.pmognolle.boutonsecours

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log

/**
 * Short foreground service: gets the phone position (up to [TIMEOUT_MS]), sends it by SMS to the relatives, stops.
 * Falls back to the last known position, then to a "position not found" SMS: the relatives always get an answer.
 */
class LocationAlertService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val cancellation = CancellationSignal()
    private var delivered = false
    private var trial = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        trial = intent?.getBooleanExtra(EXTRA_TRIAL, false) ?: false
        val locationAllowed = startInForeground()
        if (!locationAllowed || !Alerts.hasLocationPermission(this)) {
            deliver(null)
            return START_NOT_STICKY
        }
        handler.postDelayed({
            cancellation.cancel()
            deliver(lastKnownLocation())
        }, TIMEOUT_MS)
        try {
            requestCurrentLocation()
        } catch (e: Exception) {
            CrashLog.save(this, e)
            deliver(null)
        }
        return START_NOT_STICKY
    }

    /**
     * Android requires startForeground() after startForegroundService(), otherwise it kills the app.
     * First as a location service; if Android refuses, as a short service (no position, but the SMS still goes out).
     * Returns true when running as a location service.
     */
    private fun startInForeground(): Boolean {
        val notification = buildNotification()
        try {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Location foreground start refused", e)
            CrashLog.save(this, e)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Short foreground start refused", e)
        }
        return false
    }

    @SuppressLint("MissingPermission") // checked in onStartCommand
    private fun requestCurrentLocation() {
        val manager = getSystemService(LocationManager::class.java)
        val provider = bestProvider(manager)
        if (provider == null) {
            deliver(lastKnownLocation())
            return
        }
        try {
            manager.getCurrentLocation(provider, cancellation, mainExecutor) { location ->
                deliver(location ?: lastKnownLocation())
            }
        } catch (e: Exception) {
            Log.e(TAG, "Current location failed", e)
            deliver(lastKnownLocation())
        }
    }

    private fun bestProvider(manager: LocationManager): String? {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        return candidates.firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
    }

    @SuppressLint("MissingPermission") // only called once the permission is checked
    private fun lastKnownLocation(): Location? {
        if (!Alerts.hasLocationPermission(this)) return null
        val manager = getSystemService(LocationManager::class.java)
        return manager.getProviders(true)
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.elapsedRealtimeNanos }
    }

    private fun deliver(location: Location?) {
        if (delivered) return
        delivered = true
        handler.removeCallbacksAndMessages(null)

        val settings = Settings(this)
        Alerts.sendSms(this, settings.contacts, Alerts.positionText(this, settings, location, trial))

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW),
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_location))
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        cancellation.cancel()
        super.onDestroy()
    }

    companion object {
        /** Trial from the settings screen: same messages, with a "trial" prefix. */
        const val EXTRA_TRIAL = "trial"
        private const val TAG = "BoutonSecours"
        private const val CHANNEL_ID = "alert"
        private const val NOTIFICATION_ID = 1
        private const val TIMEOUT_MS = 45_000L
    }
}

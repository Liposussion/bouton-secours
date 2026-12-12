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
import java.util.Locale

/**
 * Short foreground service: gets the phone position (up to [TIMEOUT_MS]), sends it by SMS to the relatives, stops.
 * Falls back to the last known position, then to a "position not found" SMS: the relatives always get an answer.
 */
class LocationAlertService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val cancellation = CancellationSignal()
    private var delivered = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val started = try {
            startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Foreground start refused", e)
            false
        }
        if (!started || !Alerts.hasLocationPermission(this)) {
            deliver(null)
            return START_NOT_STICKY
        }
        handler.postDelayed({
            cancellation.cancel()
            deliver(lastKnownLocation())
        }, TIMEOUT_MS)
        requestCurrentLocation()
        return START_NOT_STICKY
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
        val owner = Alerts.ownerLabel(this, settings)
        val text = if (location != null) {
            getString(
                R.string.sms_location,
                owner,
                String.format(Locale.US, "%.6f", location.latitude),
                String.format(Locale.US, "%.6f", location.longitude),
                location.accuracy.toInt().coerceAtLeast(1),
            )
        } else {
            getString(R.string.sms_no_location, owner)
        }
        Alerts.sendSms(this, settings.contacts, text)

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
        private const val TAG = "BoutonSecours"
        private const val CHANNEL_ID = "alert"
        private const val NOTIFICATION_ID = 1
        private const val TIMEOUT_MS = 45_000L
    }
}

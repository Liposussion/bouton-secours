package fr.pmognolle.boutonsecours

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Common base of the home-screen buttons: the whole widget (view id `widget_root`) opens [EmergencyActivity].
 * Each size is its own provider so the launcher lists them separately; add a new size by subclassing.
 */
abstract class EmergencyWidgetProvider(private val layoutRes: Int) : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = buildViews(context, layoutRes)
        appWidgetIds.forEach { manager.updateAppWidget(it, views) }
    }

    companion object {
        fun buildViews(context: Context, layoutRes: Int): RemoteViews {
            val intent = Intent(context, EmergencyActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            val pending = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return RemoteViews(context.packageName, layoutRes).apply {
                setOnClickPendingIntent(R.id.widget_root, pending)
            }
        }
    }
}

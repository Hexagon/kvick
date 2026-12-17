package io.github.hexagon.kvick

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * A search bar for the home screen, to use in place of the phone's own: a tap opens the input box. The bar shows a
 * greyed command, picked like the placeholder in the box. It changes when Kvick has been used and when the system
 * updates the widget; there is no timer of its own.
 */
class SearchWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Reading the rules and the history takes longer than a receiver should block the main thread.
        val pending = goAsync()
        Thread {
            try {
                manager.updateAppWidget(ids, views(context))
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION = "io.github.hexagon.kvick.WIDGET"

        private fun views(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_search)
            views.setTextViewText(R.id.widget_text, Store.get(context).hint() ?: context.getString(R.string.widget_hint))
            views.setOnClickPendingIntent(R.id.widget_root, openIntent(context))
            return views
        }

        /** Picks a new command for the widgets on the home screen, off the main thread. Does nothing without one. */
        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = runCatching { manager.getAppWidgetIds(ComponentName(app, SearchWidget::class.java)) }.getOrNull()
            if (ids == null || ids.isEmpty()) return
            Thread { runCatching { manager.updateAppWidget(ids, views(app)) } }.start()
        }

        private fun openIntent(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, LaunchActivity::class.java).setAction(ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** Asks the launcher to place the widget; false if it cannot (then the user adds it from the widget list). */
        fun requestPin(context: Context): Boolean {
            val manager = context.getSystemService(AppWidgetManager::class.java) ?: return false
            if (!manager.isRequestPinAppWidgetSupported) return false
            return manager.requestPinAppWidget(ComponentName(context, SearchWidget::class.java), null, null)
        }
    }
}

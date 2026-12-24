package io.github.hexagon.kvick

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.widget.Toast
import androidx.core.net.toUri
import io.github.hexagon.kvick.core.Links
import io.github.hexagon.kvick.core.Target

/** Does what a candidate says: opens a link (the app that handles it, or the browser), starts an app, a timer or an
 * alarm (in the phone's clock app; without one that can, it says so), opens a page of the settings, or copies an answer. */
object Runner {
    fun run(context: Context, target: Target): Boolean {
        val intent = when (target) {
            is Target.App -> context.packageManager.getLaunchIntentForPackage(target.id)
                ?: return false.also { Toast.makeText(context, R.string.no_app, Toast.LENGTH_SHORT).show() }
            is Target.Notice -> return false.also { Toast.makeText(context, target.message, Toast.LENGTH_LONG).show() }
            is Target.AddAlias, is Target.Configure -> return false // The input box does these: see LaunchActivity.
            is Target.Copy -> {
                val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                clip?.setPrimaryClip(android.content.ClipData.newPlainText("Kvick", target.text))
                // Android 13+ shows its own confirmation.
                if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, context.getString(R.string.copied, target.text), Toast.LENGTH_SHORT).show()
                return true
            }
            is Target.Settings -> return SettingsScreens.intents(target.page).any { start(context, it) }
                .also { if (!it) Toast.makeText(context, R.string.no_app, Toast.LENGTH_SHORT).show() }
            is Target.Open -> if (Links.kind(target.uri) == Links.Kind.BLOCKED) {
                return false.also { Toast.makeText(context, Links.BLOCKED_MESSAGE, Toast.LENGTH_LONG).show() }
            } else Intent(Intent.ACTION_VIEW, target.uri.toUri())
            is Target.Alarm -> Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, target.hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, target.minute)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .apply { target.label?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) } }
            is Target.Timer -> Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, target.seconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: RuntimeException) {
            // No app for it, or the system or that app refuses the link: say so instead of closing Kvick.
            Toast.makeText(context, R.string.no_app, Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

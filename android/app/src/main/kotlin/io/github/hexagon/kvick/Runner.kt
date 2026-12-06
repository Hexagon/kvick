package io.github.hexagon.kvick

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.widget.Toast
import androidx.core.net.toUri
import io.github.hexagon.kvick.core.Target

/** Does what a candidate says: opens a link (the app that handles it, or the browser) or starts a timer. */
object Runner {
    fun run(context: Context, target: Target): Boolean {
        val intent = when (target) {
            is Target.Open -> Intent(Intent.ACTION_VIEW, target.uri.toUri())
            is Target.Timer -> Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, target.seconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.no_app, Toast.LENGTH_SHORT).show()
            false
        }
    }
}

package ch.danny.shiftalarm

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Plans the next alarm with Android's alarm clock, so it rings on time even with the screen off. */
object Alarms {
    const val CHANNEL = "shift_alarms_v1"
    private const val REQUEST_ALARM = 1
    private const val REQUEST_SHOW = 2
    private val clock = SimpleDateFormat("HH:mm", Locale.GERMANY)

    fun time(ms: Long): String = clock.format(Date(ms))

    /** The next moment that should ring, with its warning offset in minutes, or null. */
    fun next(ctx: Context, after: Long = System.currentTimeMillis()): Pair<ShiftEvent, Int>? {
        var best: Pair<ShiftEvent, Int>? = null
        var bestAt = Long.MAX_VALUE
        for (e in Plan.events(ctx, 3)) {
            for (off in AlarmSettings.offsets(ctx, e.type)) {
                val t = e.at - off * 60_000L
                if (t > after + 1000 && t < bestAt) {
                    bestAt = t
                    best = e to off
                }
            }
        }
        return best
    }

    fun scheduleNext(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val found = next(ctx)
        val fire = PendingIntent.getBroadcast(
            ctx, REQUEST_ALARM, Intent(ctx, AlarmReceiver::class.java).also { i ->
                found?.let { (e, off) ->
                    i.putExtra("type", e.type)
                    i.putExtra("label", Plan.eventName(e))
                    i.putExtra("at", e.at)
                    i.putExtra("until", e.until ?: 0L)
                    i.putExtra("offset", off)
                }
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (found == null) {
            am.cancel(fire)
            return
        }
        val (e, off) = found
        val t = e.at - off * 60_000L
        val show = PendingIntent.getActivity(
            ctx, REQUEST_SHOW, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, fire)
        } else {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(t, show), fire)
        }
    }

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(CHANNEL, "Schicht-Alarme", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "THD, Pause, Meeting und THD Ende"
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 500)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    const val QUIET_CHANNEL = "shift_quiet_v1"
    const val BLINK_MS = 60_000L

    /** One alarm: quiet or loud, as set in the app. */
    fun alert(ctx: Context, type: String, label: String, at: Long, until: Long, offset: Int) {
        if (AlarmSettings.isLoud(ctx)) notify(ctx, type, label, at, until, offset) else quiet(ctx, type, label, at, until, offset)
    }

    /** Quiet: a silent note on the lock screen, the screen on for a few seconds, a short rumble, and the widget blinks for a minute. */
    fun quiet(ctx: Context, type: String, label: String, at: Long, until: Long, offset: Int) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(QUIET_CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(QUIET_CHANNEL, "Schicht-Hinweise (leise)", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Ohne Ton und ohne Vibration"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
        }
        val open = PendingIntent.getActivity(
            ctx, 4, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        nm.notify(42, Notification.Builder(ctx, QUIET_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(headline(label, offset))
            .setContentText(time(at) + if (until > 0) " – " + time(until) else "")
            .setColor(colorOf(type))
            .setTimeoutAfter(BLINK_MS * 5)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build())

        // The screen comes on for 8 seconds.
        try {
            @Suppress("DEPRECATION")
            val wake = ctx.getSystemService(PowerManager::class.java).newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "shiftalarm:wake"
            )
            wake.acquire(8_000L)
        } catch (e: Exception) {
        }

        // Two short pulses.
        try {
            val vib = ctx.getSystemService(Vibrator::class.java)
            val effect = VibrationEffect.createWaveform(longArrayOf(0, 120, 120, 120), -1)
            if (Build.VERSION.SDK_INT >= 33) {
                vib.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
        } catch (e: Exception) {
        }

        // The widget blinks in the colour of the moment for a minute.
        ctx.getSharedPreferences("blink", Context.MODE_PRIVATE).edit()
            .putString("type", type).putLong("until", System.currentTimeMillis() + BLINK_MS).apply()
    }

    /** The type whose colour the widget blinks in now, or null. */
    fun blinking(ctx: Context): String? {
        val p = ctx.getSharedPreferences("blink", Context.MODE_PRIVATE)
        return if (System.currentTimeMillis() < p.getLong("until", 0L)) p.getString("type", null) else null
    }

    fun blinkUntil(ctx: Context): Long = ctx.getSharedPreferences("blink", Context.MODE_PRIVATE).getLong("until", 0L)

    fun stopBlinking(ctx: Context) {
        ctx.getSharedPreferences("blink", Context.MODE_PRIVATE).edit().putLong("until", 0L).apply()
    }

    /** "Pause in 5 Min." or "THD jetzt". */
    fun headline(label: String, offset: Int) = if (offset > 0) "$label in $offset Min." else "$label jetzt"

    fun notify(ctx: Context, type: String, label: String, at: Long, until: Long, offset: Int) {
        ensureChannel(ctx)
        val screen = Intent(ctx, AlarmActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            putExtra("type", type)
            putExtra("label", label)
            putExtra("at", at)
            putExtra("until", until)
            putExtra("offset", offset)
        }
        val pi = PendingIntent.getActivity(
            ctx, 3, screen, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = time(at) + if (until > 0) " – " + time(until) else ""
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(headline(label, offset))
            .setContentText(text)
            .setCategory(Notification.CATEGORY_ALARM)
            .setColor(colorOf(type))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(42, n)
    }

    fun colorOf(type: String): Int = when (type) {
        Plan.BREAK -> 0xFF2E8B4E.toInt()
        Plan.MEETING -> 0xFF7B3FC6.toInt()
        Plan.END -> 0xFFD9412F.toInt()
        else -> 0xFF3D63B8.toInt()
    }
}

/** Rings: shows the alarm, then plans the next one and refreshes the widget. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val type = intent.getStringExtra("type")
        if (type != null) {
            Alarms.alert(
                ctx, type, intent.getStringExtra("label") ?: Plan.typeName(type),
                intent.getLongExtra("at", 0L), intent.getLongExtra("until", 0L), intent.getIntExtra("offset", 0)
            )
        }
        Alarms.scheduleNext(ctx)
        ShiftWidget.updateAll(ctx)
    }
}

/** Redraws the widget at each change of the shift and at midnight, and loads the plan again every 6 hours. */
class RefreshReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                ShiftWidget.refresh(ctx, fetchIfOld = true)
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** After a restart, an update or a change of the clock, the alarms are planned again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                ShiftWidget.refresh(ctx, fetchIfOld = true)
            } finally {
                pending.finish()
            }
        }.start()
    }
}

package ch.danny.shiftalarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** The home screen watch: time large, day and date, and a thin line with the next change and the shift's blocks. No background. */
class ShiftWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Thread {
            try {
                refresh(ctx, fetchIfOld = true)
            } finally {
                pending.finish()
            }
        }.start()
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) {
        mgr.updateAppWidget(id, build(ctx, options))
    }

    companion object {
        private const val HOUR = 3_600_000L
        private val dayFormat = SimpleDateFormat("EE d.M.", Locale.GERMANY)

        /** Loads the plan if it is older than 6 hours, plans the next alarm and redraws. Call it off the main thread. */
        fun refresh(ctx: Context, fetchIfOld: Boolean) {
            if (fetchIfOld && System.currentTimeMillis() - Plan.loadedAt(ctx) > 6 * HOUR) Plan.fetch(ctx)
            Alarms.scheduleNext(ctx)
            updateAll(ctx)
        }

        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, ShiftWidget::class.java))
            for (id in ids) mgr.updateAppWidget(id, build(ctx, mgr.getAppWidgetOptions(id)))
            scheduleRefresh(ctx)
        }

        private fun build(ctx: Context, options: Bundle): RemoteViews {
            val views = RemoteViews(ctx.packageName, R.layout.widget_shift)
            // Size the time by the room the launcher gives (in dp, portrait: min width, max height).
            val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceAtLeast(100)
            val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 160).coerceAtLeast(80)
            val roomW = w - 32f
            val roomH = h - 32f
            val dateSize = if (roomH > 250 && roomW > 280) 20f else 17f
            val timeSize = minOf(roomW / 2.8f, (roomH - dateSize * 1.4f - 40f) / 1.2f).coerceIn(32f, 160f)
            views.setTextViewTextSize(R.id.time, TypedValue.COMPLEX_UNIT_DIP, timeSize)
            views.setTextViewTextSize(R.id.date, TypedValue.COMPLEX_UNIT_DIP, dateSize)

            // During a quiet alarm the glow behind the watch blinks in the colour of the moment.
            val blink = Alarms.blinking(ctx)
            if (blink == null) {
                views.setViewVisibility(R.id.blink, View.GONE)
            } else {
                views.setViewVisibility(R.id.blink, View.VISIBLE)
                views.setInt(R.id.glow, "setColorFilter", Alarms.colorOf(blink))
            }

            val now = System.currentTimeMillis()
            val next = Plan.events(ctx, 40).firstOrNull { it.at > now }
            if (next == null) {
                views.setTextViewText(R.id.next, "Kein Plan – tippen zum Laden")
                views.setTextViewText(R.id.dayText, "")
                views.setViewVisibility(R.id.mark, View.GONE)
                views.setViewVisibility(R.id.count, View.GONE)
                views.setViewVisibility(R.id.lane, View.GONE)
            } else {
                views.setViewVisibility(R.id.mark, View.VISIBLE)
                views.setInt(R.id.mark, "setColorFilter", laneColor(next.type))
                views.setTextViewText(R.id.next, Plan.eventName(next) + " " + Alarms.time(next.at))
                val rest = next.at - now
                if (rest <= 12 * HOUR) {
                    // Counts down by itself, with no update needed.
                    views.setViewVisibility(R.id.dayText, View.GONE)
                    views.setViewVisibility(R.id.count, View.VISIBLE)
                    views.setChronometer(R.id.count, SystemClock.elapsedRealtime() + rest, "in %s", true)
                    views.setChronometerCountDown(R.id.count, true)
                } else {
                    views.setViewVisibility(R.id.count, View.GONE)
                    views.setViewVisibility(R.id.dayText, View.VISIBLE)
                    views.setTextViewText(R.id.dayText, whenText(next.at))
                }
                val date = Instant.ofEpochMilli(next.at).atZone(ZoneId.systemDefault()).toLocalDate()
                val segs = Plan.daySegments(ctx, date)
                if (segs.isEmpty()) {
                    views.setViewVisibility(R.id.lane, View.GONE)
                } else {
                    views.setViewVisibility(R.id.lane, View.VISIBLE)
                    views.setImageViewBitmap(R.id.lane, lane(segs, date, now))
                }
            }
            val open = PendingIntent.getActivity(
                ctx, 10, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.root, open)
            return views
        }

        /** "morgen" or "Mo 28.12." for a moment that is more than 12 hours away. */
        private fun whenText(at: Long): String {
            val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
            val today = LocalDate.now()
            return when (day) {
                today -> "heute"
                today.plusDays(1) -> "morgen"
                // German short weekdays end in a dot ("Mo."): drop that one, keep the dots of the date.
                else -> dayFormat.format(Date(at)).replaceFirst(". ", " ")
            }
        }

        /** Bright colours so the blocks read on any wallpaper; what has passed is a faint white. */
        private fun laneColor(type: String): Int = when (type) {
            Plan.BREAK, "break" -> 0xFF4CC477.toInt()
            Plan.MEETING, "meet" -> 0xFFB58CF2.toInt()
            Plan.END -> 0xFF8FA9E6.toInt()
            else -> 0xFF8FA9E6.toInt()
        }

        private fun lane(segs: List<Segment>, date: LocalDate, now: Long): Bitmap {
            val width = 600
            val height = 12
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val start = segs.first().start
            val total = (segs.last().end - start).coerceAtLeast(1)
            val gap = 4f
            val midnight = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            for (s in segs) {
                val left = (s.start - start) * width.toFloat() / total
                val right = (s.end - start) * width.toFloat() / total - gap
                val past = midnight + s.end * 60_000L <= now
                paint.color = if (past) 0x55FFFFFF else laneColor(Plan.kind(s.label))
                canvas.drawRoundRect(RectF(left, 0f, maxOf(right, left + 4f), height.toFloat()), 6f, 6f, paint)
            }
            return bmp
        }

        /** The next moment the picture changes: a change of the shift, 12 hours before one (the countdown starts), or midnight. */
        private fun scheduleRefresh(ctx: Context) {
            val now = System.currentTimeMillis()
            val times = mutableListOf(now + 6 * HOUR, Alarms.blinkUntil(ctx) + 500)
            Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 5); set(Calendar.MILLISECOND, 0)
                times += timeInMillis
            }
            for (e in Plan.events(ctx, 3)) {
                times += e.at + 1000
                times += e.at - 12 * HOUR
            }
            val t = times.filter { it > now + 1000 }.minOrNull() ?: return
            val pi = PendingIntent.getBroadcast(
                ctx, 11, Intent(ctx, RefreshReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC, t, pi)
        }
    }
}

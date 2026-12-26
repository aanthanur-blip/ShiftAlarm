package ch.danny.shiftalarm

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId

/** One moment of a shift that can ring: THD starts, a Pause starts, a Meeting starts, or THD ends. */
data class ShiftEvent(val at: Long, val type: String, val label: String, val until: Long?)

/** One block of a day as the plan lists it, in minutes since midnight. */
data class Segment(val label: String, val start: Int, val end: Int)

/** The plan comes from GitHub (plan.json, written by the Shift Alarm page) and is kept on the phone for offline use. */
object Plan {
    const val SOURCE = "https://raw.githubusercontent.com/aanthanur-blip/ShiftAlarm/main/plan.json"
    const val START = "start"
    const val BREAK = "breakStart"
    const val MEETING = "meeting"
    const val END = "end"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("plan", Context.MODE_PRIVATE)

    /** Loads plan.json from GitHub. Call it off the main thread. Returns true when a valid plan was saved. */
    fun fetch(ctx: Context): Boolean = try {
        val conn = URL(SOURCE).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.setRequestProperty("Cache-Control", "no-cache")
        if (conn.responseCode != 200) {
            false
        } else {
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            JSONObject(text).getJSONObject("days") // throws if the shape is wrong
            prefs(ctx).edit().putString("json", text).putLong("loaded", System.currentTimeMillis()).apply()
            true
        }
    } catch (e: Exception) {
        false
    }

    fun loadedAt(ctx: Context): Long = prefs(ctx).getLong("loaded", 0L)

    /** All days of the saved plan: "2026-12-28" to "THD 08:00-10:45, Pause 10:45-11:00, …" or "frei". */
    fun days(ctx: Context): Map<String, String> {
        val text = prefs(ctx).getString("json", null) ?: return emptyMap()
        return try {
            val days = JSONObject(text).getJSONObject("days")
            days.keys().asSequence().associateWith { days.getString(it) }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun lastDay(ctx: Context): String? = days(ctx).keys.maxOrNull()

    private val segmentPattern = Regex("""([A-Za-zÄÖÜäöüß]+)?\s*(\d{1,2}):(\d{2})\s*[-–]\s*(\d{1,2}):(\d{2})""")

    fun segments(text: String): List<Segment> {
        val list = segmentPattern.findAll(text).map { m ->
            val label = m.groupValues[1].ifEmpty { "THD" }
            val start = m.groupValues[2].toInt() * 60 + m.groupValues[3].toInt()
            var end = m.groupValues[4].toInt() * 60 + m.groupValues[5].toInt()
            if (end <= start) end += 1440
            Segment(label, start, end)
        }.toList()
        return list.sortedBy { it.start }
    }

    /** "break", "meet" or "work". */
    fun kind(label: String): String {
        val l = label.lowercase()
        return when {
            l.startsWith("pause") -> "break"
            l.startsWith("meeting") -> "meet"
            else -> "work"
        }
    }

    fun isFree(text: String) = text.trim().equals("frei", ignoreCase = true)

    /** The moments of one day, the same way the Shift Alarm page finds them. */
    fun dayEvents(date: LocalDate, text: String): List<ShiftEvent> {
        if (isFree(text)) return emptyList()
        val segs = segments(text)
        if (segs.isEmpty()) return emptyList()
        val midnight = date.atStartOfDay(ZoneId.systemDefault())
        fun at(min: Int) = midnight.plusMinutes(min.toLong()).toInstant().toEpochMilli()
        val out = mutableListOf<ShiftEvent>()
        val first = segs[0]
        out += ShiftEvent(at(first.start), if (kind(first.label) == "meet") MEETING else START, first.label, at(first.end))
        for (i in 1 until segs.size) {
            val g = segs[i]
            val k = kind(g.label)
            val prev = kind(segs[i - 1].label)
            when {
                k == "break" -> out += ShiftEvent(at(g.start), BREAK, g.label, at(g.end))
                k == "meet" -> out += ShiftEvent(at(g.start), MEETING, g.label, at(g.end))
                prev == "break" -> out += ShiftEvent(at(g.start), START, g.label, at(g.end))
            }
        }
        out += ShiftEvent(at(segs.last().end), END, "THD Ende", null)
        return out
    }

    /** The moments from yesterday until `daysAhead` days from now, sorted. */
    fun events(ctx: Context, daysAhead: Int = 3): List<ShiftEvent> {
        val all = days(ctx)
        val today = LocalDate.now()
        return (-1..daysAhead).flatMap { d ->
            val date = today.plusDays(d.toLong())
            all[date.toString()]?.let { dayEvents(date, it) } ?: emptyList()
        }.sortedBy { it.at }
    }

    /** The segments of a day, for the thin bar of the shift. */
    fun daySegments(ctx: Context, date: LocalDate): List<Segment> {
        val text = days(ctx)[date.toString()] ?: return emptyList()
        return if (isFree(text)) emptyList() else segments(text)
    }

    fun typeName(type: String) = when (type) {
        START -> "THD Beginn"
        BREAK -> "Pause"
        MEETING -> "Meeting"
        else -> "THD Ende"
    }

    /** The word shown for a moment: its own label (THD, Pause, Meeting) or "THD Ende". */
    fun eventName(e: ShiftEvent) = if (e.type == END) "THD Ende" else e.label
}

package ch.danny.shiftalarm

import android.content.Context

/** Per type: on (rings on time) plus optional warnings 15, 10 or 5 minutes before. Default: on, with 10 and 5. */
object AlarmSettings {
    val TYPES = listOf(Plan.START, Plan.BREAK, Plan.MEETING, Plan.END)
    val WARNINGS = listOf(15, 10, 5)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("alarms", Context.MODE_PRIVATE)

    fun isOn(ctx: Context, type: String) = prefs(ctx).getBoolean("on_$type", true)
    fun setOn(ctx: Context, type: String, on: Boolean) = prefs(ctx).edit().putBoolean("on_$type", on).apply()

    fun hasWarning(ctx: Context, type: String, min: Int) = prefs(ctx).getBoolean("pre_${type}_$min", min != 15)
    fun setWarning(ctx: Context, type: String, min: Int, on: Boolean) =
        prefs(ctx).edit().putBoolean("pre_${type}_$min", on).apply()

    /** Quiet (default): the screen turns on, the widget blinks, a short rumble. Loud: sound and a full-screen alarm. */
    fun isLoud(ctx: Context) = prefs(ctx).getBoolean("loud", false)
    fun setLoud(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("loud", on).apply()

    /** Minutes before the moment at which this type rings: 0 is on time. Empty when the type is off. */
    fun offsets(ctx: Context, type: String): List<Int> =
        if (!isOn(ctx, type)) emptyList() else listOf(0) + WARNINGS.filter { hasWarning(ctx, type, it) }
}

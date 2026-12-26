package ch.danny.shiftalarm

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/** Settings and status: the plan, the next alarm, alarm times per type, and the permissions the alarms need. */
class MainActivity : Activity() {
    private lateinit var content: LinearLayout
    private val dayTime = SimpleDateFormat("EE d.M. HH:mm", Locale.GERMANY)
    private val stamp = SimpleDateFormat("d.M. HH:mm", Locale.GERMANY)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(20)
            setPadding(pad, pad, pad, pad)
        }
        setContentView(ScrollView(this).apply { addView(content) })
        Alarms.ensureChannel(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        if (Plan.days(this).isEmpty()) reload()
    }

    override fun onResume() {
        super.onResume()
        Alarms.stopBlinking(this) // tapping the blinking widget opens the app and stops the blink
        Alarms.scheduleNext(this)
        ShiftWidget.updateAll(this)
        render()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun reload() {
        Thread {
            val ok = Plan.fetch(this)
            runOnUiThread {
                Toast.makeText(this, if (ok) "Plan geladen" else "Plan konnte nicht geladen werden", Toast.LENGTH_SHORT).show()
                Alarms.scheduleNext(this)
                ShiftWidget.updateAll(this)
                render()
            }
        }.start()
    }

    private fun heading(text: String) = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(24), 0, dp(6))
        isAllCaps = true
    }

    private fun line(text: String, size: Float = 16f) = TextView(this).apply {
        this.text = text
        textSize = size
        setPadding(0, dp(2), 0, dp(2))
    }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun render() {
        content.removeAllViews()
        content.addView(TextView(this).apply {
            text = "Shift Alarm"
            textSize = 30f
            setTypeface(typeface, Typeface.BOLD)
        })

        // Plan and next alarm.
        content.addView(heading("Plan"))
        val last = Plan.lastDay(this)
        val loaded = Plan.loadedAt(this)
        content.addView(line(
            if (last == null) "Noch kein Plan geladen."
            else "Plan bis ${LocalDate.parse(last).let { "${it.dayOfMonth}.${it.monthValue}.${it.year}" }}" +
                if (loaded > 0) " · geladen ${stamp.format(Date(loaded))}" else ""
        ))
        val next = Alarms.next(this)
        content.addView(line(
            if (next == null) "Kein Alarm geplant."
            else "Nächster Alarm: " + Alarms.headline(Plan.eventName(next.first), next.second) +
                " – " + dayTime.format(Date(next.first.at - next.second * 60_000L))
        ))
        content.addView(button("Plan neu laden") { reload() })

        // Coming up.
        content.addView(heading("Als Nächstes"))
        val now = System.currentTimeMillis()
        val coming = Plan.events(this, 7).filter { it.at > now }.take(8)
        if (coming.isEmpty()) content.addView(line("Nichts geplant."))
        for (e in coming) content.addView(line(dayTime.format(Date(e.at)) + "   " + Plan.eventName(e), 15f))

        // Alarm times per type.
        content.addView(heading("Alarme"))
        content.addView(line("Eingeschaltet = Alarm zur Zeit. Dazu Vorwarnungen 15, 10 oder 5 Min. vorher.", 14f))
        for (type in AlarmSettings.TYPES) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val warnings = AlarmSettings.WARNINGS.map { min ->
                CheckBox(this).apply {
                    text = "$min"
                    isChecked = AlarmSettings.hasWarning(this@MainActivity, type, min)
                    isEnabled = AlarmSettings.isOn(this@MainActivity, type)
                    setOnCheckedChangeListener { _, on ->
                        AlarmSettings.setWarning(this@MainActivity, type, min, on)
                        Alarms.scheduleNext(this@MainActivity)
                    }
                }
            }
            row.addView(CheckBox(this).apply {
                text = Plan.typeName(type)
                isChecked = AlarmSettings.isOn(this@MainActivity, type)
                setOnCheckedChangeListener { _, on ->
                    AlarmSettings.setOn(this@MainActivity, type, on)
                    warnings.forEach { it.isEnabled = on }
                    Alarms.scheduleNext(this@MainActivity)
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            warnings.forEach { row.addView(it) }
            content.addView(row)
        }
        content.addView(CheckBox(this).apply {
            text = "Laut: mit Ton und Vollbild-Alarm"
            isChecked = AlarmSettings.isLoud(this@MainActivity)
            setOnCheckedChangeListener { _, on -> AlarmSettings.setLoud(this@MainActivity, on) }
        })
        content.addView(line("Aus (Standard): Bildschirm geht an, das Widget blinkt eine Minute, kurzes Vibrieren. Kein Ton.", 14f))
        content.addView(button("Alarm testen (in 5 Sek., zum Startbildschirm wechseln)") {
            val t = System.currentTimeMillis() + 5 * 60_000L
            android.os.Handler(mainLooper).postDelayed({
                Alarms.alert(this, Plan.BREAK, "Pause", t, t + 15 * 60_000L, 5)
                ShiftWidget.updateAll(this)
            }, 5_000L)
        })

        // What the alarms need on this phone.
        content.addView(heading("Damit die Alarme sicher kommen"))
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            content.addView(button("Benachrichtigungen erlauben") {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            })
        }
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) {
            content.addView(button("Alarm als Vollbild erlauben") {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            })
        }
        val pm = getSystemService(PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            content.addView(button("Akku-Optimierung ausschalten") {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            })
        }
        content.addView(line("Auf Xiaomi/Redmi zusätzlich: App-Info → Autostart einschalten und Energiesparen → Keine Einschränkungen.", 14f))
        content.addView(button("App-Info öffnen") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        content.addView(View(this), LinearLayout.LayoutParams(1, dp(40)))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }
}

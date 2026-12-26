package ch.danny.shiftalarm

import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** The full-screen alarm, also over the lock screen. On time it rings until you tap OK (at most one minute). */
class AlarmActivity : Activity() {
    private var ringtone: Ringtone? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        show(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        stopSound()
        show(intent)
    }

    private fun show(i: Intent) {
        val type = i.getStringExtra("type") ?: Plan.START
        val label = i.getStringExtra("label") ?: Plan.typeName(type)
        val at = i.getLongExtra("at", System.currentTimeMillis())
        val until = i.getLongExtra("until", 0L)
        val offset = i.getIntExtra("offset", 0)
        val dp = resources.displayMetrics.density

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Alarms.colorOf(type))
            val pad = (32 * dp).toInt()
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = Alarms.headline(label, offset)
            textSize = 44f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = Alarms.time(at) + if (until > 0) " – " + Alarms.time(until) else ""
            textSize = 28f
            setTextColor(0xEEFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, (12 * dp).toInt(), 0, (32 * dp).toInt())
        })
        root.addView(Button(this).apply {
            text = "OK"
            textSize = 22f
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams((200 * dp).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT))
        setContentView(root)

        getSystemService(NotificationManager::class.java).cancel(42)
        vibrate(offset)
        if (offset == 0) ring()
    }

    private fun ring() {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ringtone = RingtoneManager.getRingtone(this, uri)?.apply {
            audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            if (Build.VERSION.SDK_INT >= 28) isLooping = true
            play()
        }
        handler.postDelayed({ stopSound() }, 60_000L)
    }

    private fun vibrate(offset: Int) {
        val v = getSystemService(Vibrator::class.java) ?: return
        val pattern = if (offset > 0) longArrayOf(0, 300, 150, 300) else longArrayOf(0, 600, 200, 600, 200, 600)
        v.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private fun stopSound() {
        handler.removeCallbacksAndMessages(null)
        ringtone?.stop()
        ringtone = null
    }

    override fun onDestroy() {
        stopSound()
        super.onDestroy()
    }
}


package com.focusguard.app

import android.app.Activity
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import android.app.usage.UsageStatsManager
import android.app.usage.UsageEvents
import android.os.Handler
import android.os.Looper
import android.os.PowerManager

class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var interruptionHandled = false

    private var timer: CountDownTimer? = null
    private var remaining = 25 * 60 * 1000L
    private var selectedMinutes = 25
    private var running = false
    private var interruptions = 0

    private lateinit var display: TextView
    private lateinit var interruptionText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER
        layout.setPadding(30, 40, 30, 30)
        layout.setBackgroundColor(Color.rgb(18, 24, 38))

        fun makeText(value: String, size: Float): TextView {
            return TextView(this).apply {
                text = value
                textSize = size
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(8, 14, 8, 14)
            }
        }

        layout.addView(makeText("FOCUSGUARD", 28f))
        layout.addView(makeText("YOUR FOCUS, YOUR FUTURE", 13f))

        display = makeText("25:00", 52f)
        layout.addView(display)

        layout.addView(makeText("PILIH DURASI (MENIT)", 15f))

        val choices = LinearLayout(this)
        choices.gravity = Gravity.CENTER

        listOf(25, 45, 60, 90).forEach { minutes ->
            val button = Button(this)
            button.text = "$minutes"

            button.setOnClickListener {
                if (!running) {
                    selectedMinutes = minutes
                    remaining = minutes * 60 * 1000L
                    updateDisplay()
                }
            }

            choices.addView(button)
        }

        layout.addView(choices)

        interruptionText = makeText("Interupsi: 0", 17f)
        layout.addView(interruptionText)

        val start = Button(this)
        start.text = "MULAI"
        start.setOnClickListener {
            if (!running && remaining > 0) {
                startTimer()
            }
        }
        layout.addView(start)

        val pause = Button(this)
        pause.text = "PAUSE"
        pause.setOnClickListener {
            timer?.cancel()
            running = false
        }
        layout.addView(pause)

        val reset = Button(this)
        reset.text = "RESET"
        reset.setOnClickListener {
            timer?.cancel()
            running = false
            remaining = selectedMinutes * 60 * 1000L
            interruptions = 0
            interruptionHandled = false
            updateDisplay()
            updateInterruptions()
        }
        layout.addView(reset)

        setContentView(layout)

        updateDisplay()
        updateInterruptions()
    }

    private fun startTimer() {
        running = true

        timer = object : CountDownTimer(remaining, 1000) {

            override fun onTick(millisUntilFinished: Long) {
                remaining = millisUntilFinished
                updateDisplay()
            }

            override fun onFinish() {
                remaining = 0
                running = false
                updateDisplay()

                Toast.makeText(
                    this@MainActivity,
                    "Sesi belajar selesai!",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    override fun onPause() {
        super.onPause()

        handler.postDelayed({
            checkFocusStatus()
        }, 1200)
    }

    override fun onResume() {
        super.onResume()

        handler.removeCallbacksAndMessages(null)
        interruptionHandled = false
    }

    private fun checkFocusStatus() {
        val power = getSystemService(POWER_SERVICE) as PowerManager

        if (!power.isInteractive) {
            pauseForInterruption()
            return
        }

        val usage = getSystemService(USAGE_STATS_SERVICE)
                as UsageStatsManager

        val end = System.currentTimeMillis()
        val events = usage.queryEvents(end - 10000, end)

        val event = UsageEvents.Event()
        var latestPackage: String? = null

        while (events.hasNextEvent()) {
            events.getNextEvent(event)

            if (event.eventType ==
                UsageEvents.Event.MOVE_TO_FOREGROUND) {
                latestPackage = event.packageName
            }
        }

        if (latestPackage != null &&
            latestPackage != packageName) {
            pauseForInterruption()
        }
    }

    private fun pauseForInterruption() {
        if (running) {
            timer?.cancel()
            running = false

            if (!interruptionHandled) {
                interruptions++
                updateInterruptions()
                interruptionHandled = true

                Toast.makeText(
                    this,
                    "Fokus terjeda!",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun updateDisplay() {
        val minutes = remaining / 60000
        val seconds = (remaining % 60000) / 1000
        display.text = String.format("%02d:%02d", minutes, seconds)
    }

    private fun updateInterruptions() {
        interruptionText.text = "Interupsi: $interruptions"
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        timer?.cancel()
        super.onDestroy()
    }
}

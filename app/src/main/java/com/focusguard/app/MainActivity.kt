
package com.focusguard.app

import android.app.Activity
import android.app.AlertDialog
import android.app.usage.UsageStatsManager
import android.app.usage.UsageEvents
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.graphics.Color
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var activityPaused = false
    private var interruptionHandled = false

    private var timer: CountDownTimer? = null
    private var remaining = 25 * 60 * 1000L
    private var selectedMinutes = 25
    private var running = false
    private var interruptions = 0

    private var allowedApps: MutableSet<String> = mutableSetOf()

    private lateinit var display: TextView
    private lateinit var interruptionText: TextView

    private val monitorRunnable = object : Runnable {
        override fun run() {
            if (activityPaused) {
                checkFocusStatus()
                handler.postDelayed(this, 1000)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        loadAllowedApps()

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

        val allowedButton = Button(this)
        allowedButton.text = "ATUR APLIKASI YANG DIIZINKAN"
        allowedButton.setOnClickListener {
            showAllowedAppsDialog()
        }
        layout.addView(allowedButton)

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

    private fun isDefaultAllowed(label: String): Boolean {
        val name = label.lowercase()

        return name.contains("chatgpt") ||
            name == "google" ||
            name.contains("gemini") ||
            name.contains("whatsapp") ||
            name.contains("wps") ||
            name == "drive" ||
            name.contains("grok") ||
            name.contains("auralypse") ||
            name.contains("file manager") ||
            name == "files" ||
            name == "my files" ||
            name.contains("documents")
    }

    private fun loadAllowedApps() {
        val prefs = getSharedPreferences(
            "focusguard_settings",
            MODE_PRIVATE
        )

        if (prefs.contains("allowed_apps")) {
            allowedApps = (
                prefs.getStringSet("allowed_apps", emptySet())
                    ?: emptySet()
            ).toMutableSet()
            return
        }

        val installed = packageManager.getInstalledApplications(0)

        allowedApps = installed.filter { app ->
            val label = packageManager
                .getApplicationLabel(app).toString()

            isDefaultAllowed(label)
        }.map { it.packageName }.toMutableSet()

        // Pemilih dokumen Android
        allowedApps.add("com.google.android.documentsui")
        allowedApps.add("com.android.documentsui")

        prefs.edit()
            .putStringSet("allowed_apps", allowedApps)
            .apply()
    }

    private fun showAllowedAppsDialog() {
        val apps = packageManager
            .getInstalledApplications(0)
            .filter {
                it.packageName != packageName &&
                packageManager.getLaunchIntentForPackage(
                    it.packageName
                ) != null
            }
            .sortedBy {
                packageManager.getApplicationLabel(it)
                    .toString().lowercase()
            }

        val labels = apps.map {
            packageManager.getApplicationLabel(it).toString()
        }.toTypedArray()

        val selected = allowedApps.toMutableSet()

        val checked = BooleanArray(apps.size) { index ->
            selected.contains(apps[index].packageName)
        }

        AlertDialog.Builder(this)
            .setTitle("Aplikasi yang Diizinkan")
            .setMultiChoiceItems(
                labels,
                checked
            ) { _, which, isChecked ->
                val packageName = apps[which].packageName

                if (isChecked) {
                    selected.add(packageName)
                } else {
                    selected.remove(packageName)
                }
            }
            .setPositiveButton("SIMPAN") { _, _ ->
                allowedApps = selected

                getSharedPreferences(
                    "focusguard_settings",
                    MODE_PRIVATE
                ).edit()
                    .putStringSet(
                        "allowed_apps",
                        allowedApps
                    )
                    .apply()

                Toast.makeText(
                    this,
                    "Daftar aplikasi disimpan",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("BATAL", null)
            .show()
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

        activityPaused = true
        handler.removeCallbacks(monitorRunnable)
        handler.postDelayed(monitorRunnable, 1500)
    }

    override fun onResume() {
        super.onResume()

        activityPaused = false
        handler.removeCallbacks(monitorRunnable)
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
        val events = usage.queryEvents(end - 15000, end)

        val event = UsageEvents.Event()
        var latestPackage: String? = null
        var latestTime = 0L

        while (events.hasNextEvent()) {
            events.getNextEvent(event)

            if (event.eventType ==
                UsageEvents.Event.MOVE_TO_FOREGROUND &&
                event.timeStamp >= latestTime
            ) {
                latestTime = event.timeStamp
                latestPackage = event.packageName
            }
        }

        if (latestPackage != null &&
            latestPackage != packageName &&
            !allowedApps.contains(latestPackage)
        ) {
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
        activityPaused = false
        handler.removeCallbacksAndMessages(null)
        timer?.cancel()
        super.onDestroy()
    }
}

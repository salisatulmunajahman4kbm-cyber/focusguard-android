
package com.focusguard.app

import android.app.Activity
import android.app.AlertDialog
import android.app.usage.UsageStatsManager
import android.app.usage.UsageEvents
import android.content.Intent
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
    private var endTime = 0L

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
        restoreTimer()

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
                    saveTimer()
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
            pauseTimer()
        }
        layout.addView(pause)

        val reset = Button(this)
        reset.text = "RESET"
        reset.setOnClickListener {
            resetTimer()
        }
        layout.addView(reset)

        setContentView(layout)

        updateDisplay()
        updateInterruptions()
    }

    private fun loadAllowedApps() {
        val prefs = getSharedPreferences(
            "focusguard_settings",
            MODE_PRIVATE
        )

        allowedApps = (
            prefs.getStringSet("allowed_apps", emptySet())
                ?: emptySet()
        ).toMutableSet()

        allowedApps.add("com.sec.android.app.launcher")
        allowedApps.add("com.android.systemui")
        allowedApps.add("com.whatsapp")
        allowedApps.add("com.whatsapp.w4b")
        allowedApps.add("com.google.android.documentsui")
        allowedApps.add("com.android.documentsui")

        saveAllowedApps()
    }

    private fun saveAllowedApps() {
        getSharedPreferences(
            "focusguard_settings",
            MODE_PRIVATE
        ).edit()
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
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val appPackage = apps[which].packageName

                if (isChecked) selected.add(appPackage)
                else selected.remove(appPackage)
            }
            .setPositiveButton("SIMPAN") { _, _ ->
                allowedApps = selected

                allowedApps.add("com.sec.android.app.launcher")
                allowedApps.add("com.android.systemui")
                allowedApps.add("com.whatsapp")
                allowedApps.add("com.whatsapp.w4b")

                saveAllowedApps()

                Toast.makeText(
                    this,
                    "Daftar aplikasi disimpan",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("BATAL", null)
            .show()
    }

    private fun saveTimer() {
        getSharedPreferences(
            "focusguard_settings",
            MODE_PRIVATE
        ).edit()
            .putLong("service_remaining", remaining)
            .putBoolean("service_running", running)
            .putLong("service_end_time", if (running) endTime else 0L)
            .putInt("interruptions", interruptions)
            .putInt("selected_minutes", selectedMinutes)
            .apply()
    }

    private fun restoreTimer() {
        val prefs = getSharedPreferences(
            "focusguard_settings",
            MODE_PRIVATE
        )

        selectedMinutes = prefs.getInt("selected_minutes", 25)
        interruptions = prefs.getInt("interruptions", 0)

        val wasRunning = prefs.getBoolean("service_running", false)
        endTime = prefs.getLong("service_end_time", 0L)

        remaining = if (wasRunning && endTime > 0L) {
            (endTime - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        } else {
            prefs.getLong(
                "service_remaining",
                selectedMinutes * 60 * 1000L
            )
        }

        running = false

        if (wasRunning && remaining > 0) {
            startTimer()
        } else if (wasRunning && remaining == 0L) {
            remaining = 0
            saveTimer()
        }
    }

    private fun startTimer() {
        running = true
        endTime = SystemClock.elapsedRealtime() + remaining

        val serviceIntent = Intent(
            this,
            FocusTimerService::class.java
        ).apply {
            action = FocusTimerService.ACTION_START
            putExtra(
                FocusTimerService.EXTRA_DURATION,
                remaining
            )
        }

        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        } catch (e: Exception) {
            running = false
            Toast.makeText(
                this,
                "Gagal menjalankan timer latar belakang: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        timer?.cancel()

        timer = object : CountDownTimer(remaining, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                remaining = millisUntilFinished
                saveTimer()
                updateDisplay()
            }

            override fun onFinish() {
                remaining = 0
                running = false
                saveTimer()
                updateDisplay()

                Toast.makeText(
                    this@MainActivity,
                    "Sesi belajar selesai!",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    private fun pauseTimer() {
        if (!running) return

        remaining = (endTime -
            SystemClock.elapsedRealtime()).coerceAtLeast(0)

        timer?.cancel()
        running = false

        val intent = Intent(this, FocusTimerService::class.java)
        intent.action = FocusTimerService.ACTION_PAUSE
        startService(intent)

        saveTimer()
        updateDisplay()
    }

    private fun resetTimer() {
        timer?.cancel()
        running = false
        remaining = selectedMinutes * 60 * 1000L
        interruptions = 0
        interruptionHandled = false
        endTime = 0L

        val intent = Intent(this, FocusTimerService::class.java)
        intent.action = FocusTimerService.ACTION_RESET
        startService(intent)

        saveTimer()
        updateDisplay()
        updateInterruptions()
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

        if (running) {
            remaining = (endTime -
                SystemClock.elapsedRealtime()).coerceAtLeast(0)

            if (remaining == 0L) {
                running = false
                timer?.cancel()
                saveTimer()
            }
        }

        updateDisplay()
    }

    private fun checkFocusStatus() {
        val usage = getSystemService(USAGE_STATS_SERVICE)
                as UsageStatsManager

        val end = System.currentTimeMillis()
        val events = usage.queryEvents(end - 8000, end)

        val event = UsageEvents.Event()
        var latestPackage: String? = null
        var latestTime = 0L
        var latestIsForeground = false

        while (events.hasNextEvent()) {
            events.getNextEvent(event)

            val isForeground =
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED

            val isBackground =
                event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND ||
                event.eventType == UsageEvents.Event.ACTIVITY_PAUSED

            if (event.timeStamp >= latestTime) {
                if (isForeground) {
                    latestTime = event.timeStamp
                    latestPackage = event.packageName
                    latestIsForeground = true
                } else if (
                    isBackground &&
                    event.packageName == latestPackage
                ) {
                    latestTime = event.timeStamp
                    latestPackage = null
                    latestIsForeground = false
                }
            }
        }

        val recentEvent = latestTime >= end - 5000

        if (
            running &&
            recentEvent &&
            latestIsForeground &&
            latestPackage != null &&
            latestPackage != packageName &&
            !allowedApps.contains(latestPackage)
        ) {
            pauseForInterruption()
        }
    }

    private fun pauseForInterruption() {
        if (!running) return

        remaining = (endTime -
            SystemClock.elapsedRealtime()).coerceAtLeast(0)

        timer?.cancel()
        running = false

        val intent = Intent(this, FocusTimerService::class.java)
        intent.action = FocusTimerService.ACTION_PAUSE
        startService(intent)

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

        saveTimer()
        updateDisplay()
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

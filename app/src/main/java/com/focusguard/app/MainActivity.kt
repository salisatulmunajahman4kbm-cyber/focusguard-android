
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
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var display: TextView
    private lateinit var interruptionText: TextView

    private var currentPage = 0
    private var themeIndex = 0

    private val themeNames = arrayOf(
        "Midnight Blue",
        "Galaxy Purple",
        "Emerald Dark",
        "Crimson Black",
        "Clean Light",
        "Deep Space"
    )

    private val themeColors = arrayOf(
        intArrayOf(0xFF101A30.toInt(), 0xFF172D50.toInt()),
        intArrayOf(0xFF211638.toInt(), 0xFF45266C.toInt()),
        intArrayOf(0xFF102A26.toInt(), 0xFF1B5141.toInt()),
        intArrayOf(0xFF21151B.toInt(), 0xFF54202B.toInt()),
        intArrayOf(0xFFF0F4FA.toInt(), 0xFFDCE8F7.toInt()),
        intArrayOf(0xFF080D20.toInt(), 0xFF17234A.toInt())
    )

    private val textColor: Int
        get() = if (themeIndex == 4) {
            Color.rgb(25, 38, 60)
        } else {
            Color.WHITE
        }

    private val secondaryColor: Int
        get() = if (themeIndex == 4) {
            Color.rgb(80, 100, 125)
        } else {
            Color.rgb(185, 205, 235)
        }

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

        themeIndex = getSharedPreferences(
            "focusguard_settings",
            MODE_PRIVATE
        ).getInt("theme_index", 0).coerceIn(0, 5)

        buildLayout()
        showPage(0)
    }

    private fun buildLayout() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 18, 20, 0)
        }

        setContentView(root)
    }

    private fun makeText(
        value: String,
        size: Float,
        bold: Boolean = false,
        color: Int = textColor
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL

            if (bold) {
                setTypeface(null, Typeface.BOLD)
            }

            setPadding(5, 10, 5, 10)
        }
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 15, 18, 15)

            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE

                setColor(
                    if (themeIndex == 4) {
                        0xFFFFFFFF.toInt()
                    } else {
                        0x33FFFFFF
                    }
                )

                cornerRadius = 24f

                setStroke(
                    1,
                    if (themeIndex == 4) {
                        0xFFD0DCEC.toInt()
                    } else {
                        0x447CAEFF
                    }
                )
            }

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 14
            }
        }
    }

    private fun makeButton(
        label: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            setOnClickListener {
                action()
            }
        }
    }

    private fun showPage(page: Int) {
        currentPage = page

        root.removeAllViews()

        val colors = themeColors[themeIndex]

        root.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            colors
        )

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(5, 0, 5, 12)
        }

        header.addView(
            makeText("FOCUSGUARD", 25f, true)
        )

        header.addView(
            makeText(
                "YOUR FOCUS, YOUR FUTURE",
                11f,
                false,
                secondaryColor
            )
        )

        root.addView(header)

        val scroll = ScrollView(this)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(2, 5, 2, 15)
        }

        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        when (page) {
            0 -> showHome()
            1 -> showTimer()
            2 -> showAppControl()
            3 -> showStatistics()
            4 -> showSettings()
        }

        showNavigation()
    }

    private fun showHome() {
        content.addView(
            makeText("Selamat belajar!", 25f, true)
        )

        content.addView(
            makeText(
                "Tetap fokus, capai tujuanmu.",
                14f,
                false,
                secondaryColor
            )
        )

        val timerCard = card()

        timerCard.addView(
            makeText(
                "WAKTU FOKUS",
                14f,
                true,
                secondaryColor
            )
        )

        val time = makeText("25:00", 42f, true)
        timerCard.addView(time)

        timerCard.addView(
            makeText(
                if (running) {
                    "Sesi sedang berjalan"
                } else {
                    "Siap memulai sesi belajar"
                },
                13f,
                false,
                secondaryColor
            )
        )

        display = time
        updateDisplay()

        timerCard.addView(
            makeButton("BUKA FOCUS TIMER") {
                showPage(1)
            }
        )

        content.addView(timerCard)

        val stats = card()

        stats.addView(
            makeText("RINGKASAN", 16f, true)
        )

        stats.addView(
            makeText("Interupsi: $interruptions", 17f)
        )

        stats.addView(
            makeText(
                "Durasi pilihan: $selectedMinutes menit",
                14f,
                false,
                secondaryColor
            )
        )

        content.addView(stats)

        val appCard = card()

        appCard.addView(
            makeText("PERLINDUNGAN FOKUS", 16f, true)
        )

        appCard.addView(
            makeText(
                "Atur aplikasi yang boleh dibuka saat belajar.",
                13f,
                false,
                secondaryColor
            )
        )

        appCard.addView(
            makeButton("ATUR APLIKASI") {
                showPage(2)
            }
        )

        content.addView(appCard)
    }

    private fun showTimer() {
        content.addView(
            makeText("Focus Timer", 25f, true)
        )

        content.addView(
            makeText(
                "Pilih durasi belajar dan mulai fokus.",
                13f,
                false,
                secondaryColor
            )
        )

        val timerCard = card()

        timerCard.addView(
            makeText(
                "WAKTU TERSISA",
                14f,
                true,
                secondaryColor
            )
        )

        display = makeText("25:00", 48f, true)
        display.gravity = Gravity.CENTER
        timerCard.addView(display)

        timerCard.addView(
            makeText("PILIH DURASI (MENIT)", 14f, true)
        )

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

            choices.addView(
                button,
                LinearLayout.LayoutParams(0, 55, 1f)
            )
        }

        timerCard.addView(choices)

        timerCard.addView(
            makeButton("MULAI") {
                if (!running && remaining > 0) {
                    startTimer()
                }
            }
        )

        timerCard.addView(
            makeButton("PAUSE") {
                pauseTimer()
            }
        )

        timerCard.addView(
            makeButton("RESET") {
                resetTimer()
            }
        )

        content.addView(timerCard)

        val interruptCard = card()

        interruptionText = makeText(
            "Interupsi: $interruptions",
            18f,
            true
        )

        interruptCard.addView(interruptionText)
        content.addView(interruptCard)

        updateDisplay()
        updateInterruptions()
    }

    private fun showAppControl() {
        content.addView(
            makeText("App Control", 25f, true)
        )

        content.addView(
            makeText(
                "Kelola aplikasi yang diizinkan selama sesi belajar.",
                13f,
                false,
                secondaryColor
            )
        )

        val appCard = card()

        appCard.addView(
            makeText("APLIKASI YANG DIIZINKAN", 15f, true)
        )

        appCard.addView(
            makeText(
                "${allowedApps.size} aplikasi tersimpan",
                14f,
                false,
                secondaryColor
            )
        )

        appCard.addView(
            makeButton("ATUR DAFTAR APLIKASI") {
                showAllowedAppsDialog()
            }
        )

        content.addView(appCard)

        val info = card()

        info.addView(
            makeText("CARA KERJA", 15f, true)
        )

        info.addView(
            makeText(
                "Jika aplikasi yang tidak diizinkan dibuka " +
                    "saat sesi berlangsung, timer akan dijeda.",
                14f,
                false,
                secondaryColor
            )
        )

        content.addView(info)
    }

    private fun showStatistics() {
        content.addView(
            makeText("Statistik", 25f, true)
        )

        val statsCard = card()

        statsCard.addView(
            makeText("RINGKASAN SESI", 16f, true)
        )

        statsCard.addView(
            makeText(
                "Total interupsi: $interruptions",
                20f,
                true
            )
        )

        statsCard.addView(
            makeText(
                "Durasi pilihan: $selectedMinutes menit",
                15f,
                false,
                secondaryColor
            )
        )

        val elapsed = if (running) {
            (SystemClock.elapsedRealtime() - endTime + remaining)
                .coerceAtLeast(0)
        } else {
            (selectedMinutes * 60 * 1000L - remaining)
                .coerceAtLeast(0)
        }

        val minutes = elapsed / 60000

        statsCard.addView(
            makeText(
                "Perkiraan waktu sesi berjalan: $minutes menit",
                14f,
                false,
                secondaryColor
            )
        )

        content.addView(statsCard)

        val note = card()

        note.addView(
            makeText("TETAP KONSISTEN", 15f, true)
        )

        note.addView(
            makeText(
                "Bangun kebiasaan belajar sedikit demi sedikit.",
                14f,
                false,
                secondaryColor
            )
        )

        content.addView(note)
    }

    private fun showSettings() {
        content.addView(
            makeText("Pengaturan", 25f, true)
        )

        content.addView(
            makeText(
                "Atur tampilan FOCUSGUARD sesuai seleramu.",
                13f,
                false,
                secondaryColor
            )
        )

        val themeCard = card()

        themeCard.addView(
            makeText("BACKGROUND & THEME", 16f, true)
        )

        themeNames.forEachIndexed { index, name ->

            val button = Button(this)

            button.text = if (themeIndex == index) {
                "✓ $name"
            } else {
                name
            }

            button.setOnClickListener {
                themeIndex = index

                getSharedPreferences(
                    "focusguard_settings",
                    MODE_PRIVATE
                ).edit()
                    .putInt("theme_index", themeIndex)
                    .apply()

                showPage(4)

                Toast.makeText(
                    this,
                    "$name diterapkan",
                    Toast.LENGTH_SHORT
                ).show()
            }

            themeCard.addView(button)
        }

        content.addView(themeCard)

        val about = card()

        about.addView(
            makeText("TENTANG APLIKASI", 15f, true)
        )

        about.addView(
            makeText(
                "FOCUSGUARD 2.0\nYour Focus, Your Future",
                14f,
                false,
                secondaryColor
            )
        )

        content.addView(about)
    }

    private fun showNavigation() {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 5, 0, 10)
        }

        val names = arrayOf(
            "⌂\nHome",
            "◷\nTimer",
            "▣\nApps",
            "▤\nStats",
            "⚙\nSet"
        )

        names.forEachIndexed { index, name ->

            val button = TextView(this)

            button.text = name
            button.textSize = 12f
            button.gravity = Gravity.CENTER
            button.setPadding(2, 8, 2, 8)

            button.setTextColor(
                if (currentPage == index) {
                    0xFF55C8FF.toInt()
                } else {
                    secondaryColor
                }
            )

            button.setOnClickListener {
                showPage(index)
            }

            nav.addView(
                button,
                LinearLayout.LayoutParams(0, 58, 1f)
            )
        }

        root.addView(nav)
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
            .setMultiChoiceItems(
                labels,
                checked
            ) { _, which, isChecked ->

                val appPackage = apps[which].packageName

                if (isChecked) {
                    selected.add(appPackage)
                } else {
                    selected.remove(appPackage)
                }
            }
            .setPositiveButton("SIMPAN") { _, _ ->

                allowedApps = selected

                allowedApps.add("com.sec.android.app.launcher")
                allowedApps.add("com.android.systemui")
                allowedApps.add("com.whatsapp")
                allowedApps.add("com.whatsapp.w4b")
                allowedApps.add("com.google.android.documentsui")
                allowedApps.add("com.android.documentsui")

                saveAllowedApps()

                Toast.makeText(
                    this,
                    "Daftar aplikasi disimpan",
                    Toast.LENGTH_SHORT
                ).show()

                showPage(2)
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
            .putLong(
                "service_end_time",
                if (running) endTime else 0L
            )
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

        val wasRunning = prefs.getBoolean(
            "service_running",
            false
        )

        endTime = prefs.getLong("service_end_time", 0L)

        remaining = if (wasRunning && endTime > 0L) {
            (endTime - SystemClock.elapsedRealtime())
                .coerceAtLeast(0)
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
                "Gagal menjalankan timer: ${e.message}",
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

        remaining = (
            endTime - SystemClock.elapsedRealtime()
        ).coerceAtLeast(0)

        timer?.cancel()
        running = false

        val intent = Intent(
            this,
            FocusTimerService::class.java
        )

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

        val intent = Intent(
            this,
            FocusTimerService::class.java
        )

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
            remaining = (
                endTime - SystemClock.elapsedRealtime()
            ).coerceAtLeast(0)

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
                event.eventType ==
                    UsageEvents.Event.MOVE_TO_FOREGROUND ||
                event.eventType ==
                    UsageEvents.Event.ACTIVITY_RESUMED

            val isBackground =
                event.eventType ==
                    UsageEvents.Event.MOVE_TO_BACKGROUND ||
                event.eventType ==
                    UsageEvents.Event.ACTIVITY_PAUSED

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

        remaining = (
            endTime - SystemClock.elapsedRealtime()
        ).coerceAtLeast(0)

        timer?.cancel()
        running = false

        val intent = Intent(
            this,
            FocusTimerService::class.java
        )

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
        if (!::display.isInitialized) return

        val minutes = remaining / 60000
        val seconds = (remaining % 60000) / 1000

        display.text = String.format(
            "%02d:%02d",
            minutes,
            seconds
        )
    }

    private fun updateInterruptions() {
        if (!::interruptionText.isInitialized) return

        interruptionText.text = "Interupsi: $interruptions"
    }

    override fun onDestroy() {
        activityPaused = false

        handler.removeCallbacksAndMessages(null)
        timer?.cancel()

        super.onDestroy()
    }
}

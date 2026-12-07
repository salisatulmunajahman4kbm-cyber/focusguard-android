
package com.focusguard.app

import android.Manifest
import android.app.AlertDialog
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val prefs by lazy {
        getSharedPreferences("focusguard_settings", MODE_PRIVATE)
    }

    private val handler = Handler(Looper.getMainLooper())

    private var timer: CountDownTimer? = null
    private var remaining = 25 * 60 * 1000L
    private var selectedMinutes = 25
    private var running = false
    private var sessionActive = false
    private var interruptions = 0
    private var endTime = 0L

    private var sessionId = ""
    private var sessionStartTime = 0L

    private var activityPaused = false
    private var interruptionHandled = false

    private var allowedApps = mutableSetOf<String>()

    private var themeIndex = 0
    private var currentPage = 0

    private var presenceDetection: PresenceDetection? = null
    private var pausedByPresence = false
    private var faceAbsent = false

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var display: TextView
    private lateinit var interruptionText: TextView

    private val themeNames = arrayOf(
        "Sunset",
        "Forest",
        "Ocean",
        "Space",
        "Nature"
    )

    private val themePrimary: Int
        get() = when (themeIndex) {
            0 -> Color.rgb(232, 137, 50)
            1 -> Color.rgb(36, 91, 54)
            2 -> Color.rgb(8, 125, 181)
            3 -> Color.rgb(91, 57, 145)
            else -> Color.rgb(142, 189, 101)
        }

    private val themeAccent: Int
        get() = when (themeIndex) {
            0 -> Color.rgb(255, 205, 105)
            1 -> Color.rgb(151, 205, 151)
            2 -> Color.rgb(128, 222, 234)
            3 -> Color.rgb(190, 155, 255)
            else -> Color.rgb(210, 235, 160)
        }

    private val themeButtonText: Int
        get() = if (themeIndex == 4) {
            Color.rgb(25, 55, 25)
        } else {
            Color.WHITE
        }

    private val secondaryColor: Int
        get() = Color.rgb(220, 230, 240)

    private val monitorRunnable = object : Runnable {
        override fun run() {
            if (activityPaused) {
                checkFocusStatus()
                handler.postDelayed(this, 1000)
            }
        }
    }

    // =====================================
    // ON CREATE
    // =====================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        themeIndex = prefs.getInt("theme_index", 0).coerceIn(0, 4)

        loadAllowedApps()
        restoreTimer()

        buildLayout()
        showPage(0)

        requestCameraPermissionIfNeeded()
    }

    private fun requestCameraPermissionIfNeeded() {
        if (
            Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.CAMERA),
                200
            )
        }
    }

    // =====================================
    // THEME AND UI
    // =====================================

    private fun buildLayout() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 10, 12, 0)
        }

        setContentView(root)
    }

    private fun makeText(
        value: String,
        size: Float,
        bold: Boolean = false,
        color: Int = Color.WHITE
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(5, 8, 5, 8)

            if (bold) {
                setTypeface(null, Typeface.BOLD)
            }
        }
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 14, 16, 14)

            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(0x44303030)
                cornerRadius = 22f
                setStroke(1, 0x77FFFFFF)
            }

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 12
            }
        }
    }

    private fun makeButton(
        label: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(themeButtonText)
            minHeight = 50

            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(themePrimary)
                cornerRadius = 15f
                setStroke(2, themeAccent)
            }

            stateListAnimator = null
            setOnClickListener { action() }
        }
    }

    private fun showPage(page: Int) {
        currentPage = page
        root.removeAllViews()

        val backgroundIds = intArrayOf(
            R.drawable.quality_restoration_20261206125450732,
            R.drawable.quality_restoration_20261206130111118,
            R.drawable.ocean,
            R.drawable.quality_restoration_20261206125906560,
            R.drawable.quality_restoration_20261206130050095
        )

        val backgroundImage = resources.getDrawable(
            backgroundIds[themeIndex],
            theme
        )

        val overlay = ColorDrawable(
            Color.argb(105, 0, 0, 0)
        )

        val layers = LayerDrawable(
            arrayOf(backgroundImage, overlay)
        )

        layers.setLayerGravity(0, Gravity.FILL)
        layers.setLayerGravity(1, Gravity.FILL)
        root.background = layers

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 0, 4, 8)
        }

        header.addView(
            makeText("FOCUSGUARD", 24f, true)
        )

        header.addView(
            makeText(
                "YOUR FOCUS, YOUR FUTURE",
                10f,
                false,
                secondaryColor
            )
        )

        root.addView(header)

        val scroll = ScrollView(this)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(2, 4, 2, 12)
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
            4 -> showHistory()
            5 -> showSettings()
        }

        showNavigation()
    }

    // =====================================
    // HOME
    // =====================================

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
            makeText("WAKTU FOKUS", 14f, true, secondaryColor)
        )

        display = makeText("25:00", 42f, true)
        timerCard.addView(display)

        timerCard.addView(
            makeText(
                when {
                    running -> "Sesi sedang berjalan"
                    sessionActive -> "Sesi sedang terjeda"
                    else -> "Siap memulai sesi belajar"
                },
                13f,
                false,
                secondaryColor
            )
        )

        timerCard.addView(
            makeButton("BUKA FOCUS TIMER") {
                showPage(1)
            }
        )

        content.addView(timerCard)
        updateDisplay()

        val stats = card()

        stats.addView(
            makeText("RINGKASAN BELAJAR", 16f, true)
        )

        stats.addView(
            makeText("Total sesi: ${getHistory().length()}", 15f)
        )

        stats.addView(
            makeText(
                "Total interupsi: ${getTotalInterruptions()}",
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
                "Atur aplikasi yang boleh dibuka selama belajar.",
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

    // =====================================
    // TIMER PAGE
    // =====================================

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
            makeText("WAKTU TERSISA", 14f, true, secondaryColor)
        )

        display = makeText("25:00", 48f, true)
        display.gravity = Gravity.CENTER
        timerCard.addView(display)

        timerCard.addView(
            makeText("PILIH DURASI (MENIT)", 14f, true)
        )

        val choices = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        listOf(25, 45, 60, 90).forEach { minutes ->
            val button = Button(this).apply {
                text = "$minutes"
                textSize = 16f
                isAllCaps = false
                setTextColor(themeButtonText)
                minHeight = 52

                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(themePrimary)
                    cornerRadius = 12f
                    setStroke(2, themeAccent)
                }

                stateListAnimator = null

                setOnClickListener {
                    if (!running && !sessionActive) {
                        selectedMinutes = minutes
                        remaining = minutes * 60 * 1000L
                        saveTimer()
                        updateDisplay()
                    }
                }
            }

            choices.addView(
                button,
                LinearLayout.LayoutParams(0, 55, 1f).apply {
                    setMargins(4, 4, 4, 4)
                }
            )
        }

        timerCard.addView(choices)

        timerCard.addView(
            makeButton(
                if (sessionActive && !running) "LANJUTKAN" else "MULAI"
            ) {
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

        val presenceCard = card()

        presenceCard.addView(
            makeText("SMART PRESENCE", 16f, true)
        )

        presenceCard.addView(
            makeText(
                "Timer dapat dijeda saat wajah tidak terdeteksi.",
                13f,
                false,
                secondaryColor
            )
        )

        presenceCard.addView(
            makeButton("AKTIFKAN SMART PRESENCE") {
                startPresenceDetection()
            }
        )

        presenceCard.addView(
            makeButton("MATIKAN SMART PRESENCE") {
                stopPresenceDetection()
            }
        )

        content.addView(presenceCard)

        updateDisplay()
        updateInterruptions()
    }

    // =====================================
    // APP CONTROL
    // =====================================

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
                "Aplikasi yang tidak diizinkan akan dibatasi selama sesi fokus jika layanan pembatasan aktif.",
                14f,
                false,
                secondaryColor
            )
        )

        content.addView(info)
    }

    // =====================================
    // STATISTICS
    // =====================================

    private fun showStatistics() {
        content.addView(
            makeText("Statistik Belajar", 25f, true)
        )

        val history = getHistory()

        var totalTime = 0L
        var totalBreaks = 0
        var longest = 0L

        for (i in 0 until history.length()) {
            val item = history.optJSONObject(i) ?: continue

            val duration = item.optLong("duration", 0L)

            totalTime += duration
            totalBreaks += item.optInt("interruptions", 0)

            if (duration > longest) {
                longest = duration
            }
        }

        val sessions = history.length()

        val average = if (sessions > 0) {
            totalTime / sessions
        } else {
            0L
        }

        val statsCard = card()

        statsCard.addView(
            makeText("TOTAL WAKTU BELAJAR", 14f, true, secondaryColor)
        )

        statsCard.addView(
            makeText(formatDuration(totalTime), 29f, true)
        )

        statsCard.addView(
            makeText("Jumlah sesi: $sessions", 17f)
        )

        statsCard.addView(
            makeText(
                "Rata-rata durasi: ${formatDuration(average)}",
                16f
            )
        )

        statsCard.addView(
            makeText("Jumlah interupsi: $totalBreaks", 16f)
        )

        statsCard.addView(
            makeText(
                "Rekor belajar terlama: ${formatDuration(longest)}",
                16f
            )
        )

        content.addView(statsCard)
    }

    // =====================================
    // HISTORY PAGE
    // =====================================

    private fun showHistory() {
        content.addView(
            makeText("Riwayat Belajar", 25f, true)
        )

        content.addView(
            makeText(
                "Catatan sesi belajar yang tersimpan.",
                13f,
                false,
                secondaryColor
            )
        )

        val history = getHistory()

        if (history.length() == 0) {
            val emptyCard = card()

            emptyCard.addView(
                makeText("Belum ada riwayat belajar.", 16f, true)
            )

            content.addView(emptyCard)
            return
        }

        for (i in history.length() - 1 downTo 0) {
            val item = history.optJSONObject(i) ?: continue
            val historyCard = card()

            val date = item.optString("date", "-")
            val start = item.optString("start", "-")
            val duration = item.optLong("duration", 0L)
            val breaks = item.optInt("interruptions", 0)
            val status = item.optString("status", "Terjeda")

            historyCard.addView(
                makeText(date, 17f, true)
            )

            historyCard.addView(
                makeText("Jam mulai: $start", 14f, false, secondaryColor)
            )

            historyCard.addView(
                makeText("Durasi: ${formatDuration(duration)}", 14f)
            )

            historyCard.addView(
                makeText("Interupsi: $breaks kali", 14f)
            )

            historyCard.addView(
                makeText(
                    "Status: $status",
                    14f,
                    true,
                    if (status == "Selesai") {
                        0xFF8EF0B0.toInt()
                    } else {
                        0xFFFFD27D.toInt()
                    }
                )
            )

            content.addView(historyCard)
        }
    }

    // =====================================
    // SETTINGS
    // =====================================

    private fun showSettings() {
        content.addView(
            makeText("Pengaturan", 25f, true)
        )

        content.addView(
            makeText(
                "Pilih suasana background FOCUSGUARD.",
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
            themeCard.addView(
                makeButton(
                    if (themeIndex == index) "✓ $name" else name
                ) {
                    themeIndex = index

                    prefs.edit()
                        .putInt("theme_index", themeIndex)
                        .apply()

                    showPage(5)

                    Toast.makeText(
                        this,
                        "$name diterapkan",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }

        content.addView(themeCard)

        val about = card()

        about.addView(
            makeText("TENTANG APLIKASI", 15f, true)
        )

        about.addView(
            makeText(
                "FOCUSGUARD 3.0\nYour Focus, Your Future",
                14f,
                fa

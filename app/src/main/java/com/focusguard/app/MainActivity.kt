
package com.focusguard.app

import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import android.app.AlertDialog
import android.app.TimePickerDialog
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
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.widget.*
import android.text.InputType
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Calendar

class MainActivity : ComponentActivity() {

    // =====================================
    // VARIABLES
    // =====================================

    private val handler = Handler(Looper.getMainLooper())

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                enableStudyReminder()
            } else {
                Toast.makeText(
                    this,
                    "Izin notifikasi diperlukan untuk pengingat.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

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

    private var dailyTargetMinutes = 120
    private var dailyTargetProgress: ProgressBar? = null
    private var dailyTargetInfo: TextView? = null
    private var dailyTargetPercent: TextView? = null

    private var presenceDetection: PresenceDetection? = null
    private var faceAbsent = false
    private var pausedByPresence = false

    private var sessionActive = false
    private var sessionId = ""
    private var sessionStartTime = 0L
    private var studySubject = ""
    private lateinit var subjectInput: EditText

    private val themeNames = arrayOf(
        "Sunset",
        "Forest",
        "Ocean",
        "Space",
        "Nature"
    )

    private val textColor: Int
        get() = Color.WHITE

    private val secondaryColor: Int
        get() = Color.rgb(235, 235, 235)

    // Urutan tema: Sunset, Forest, Ocean, Space, Nature
    private val themePrimary: Int
        get() = when (themeIndex) {
            0 -> Color.rgb(232, 105, 18)   // Sunset: orange
            1 -> Color.rgb(18, 65, 36)     // Forest: dark green
            2 -> Color.rgb(0, 105, 190)    // Ocean: blue
            3 -> Color.rgb(20, 20, 24)     // Space: near black
            else -> Color.rgb(165, 218, 105) // Nature: light green
        }

    private val themeAccent: Int
        get() = when (themeIndex) {
            0 -> Color.rgb(255, 211, 55)   // yellow
            1 -> Color.rgb(65, 135, 78)
            2 -> Color.rgb(55, 185, 245)
            3 -> Color.WHITE
            else -> Color.rgb(211, 242, 163)
        }

    private val themeButtonText: Int
        get() = if (themeIndex == 4) Color.rgb(25, 55, 20) else Color.WHITE

    private val prefs by lazy {
        getSharedPreferences(
            "focusguard_settings",
            MODE_PRIVATE
        )
    }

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

        // Hindari konten aplikasi tertutup status bar/navigation bar pada Android baru.
        WindowCompat.setDecorFitsSystemWindows(window, true)

        loadAllowedApps()

        themeIndex = prefs.getInt(
            "theme_index",
            0
        ).coerceIn(0, 4)

        restoreTimer()

        dailyTargetMinutes = prefs.getInt(
            "daily_target_minutes",
            120
        ).coerceIn(15, 1440)

        buildLayout()
        // Buka halaman Timer agar tampilan awal sesuai desain preview.
        showPage(1)

        requestCameraPermissionIfNeeded()
        createStudyNotificationChannel()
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
    // INTERFACE
    // =====================================

    private fun buildLayout() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 12, 16, 0)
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

            setPadding(5, 9, 5, 9)
        }
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 13, 16, 13)

            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(0x33FFFFFF)
                cornerRadius = 22f
                setStroke(2, themeAccent)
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
        // Semua tombol aksi memakai warna dasar tema yang sama.
        val fillColor = themePrimary
        val textColor = themeButtonText

        return Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(textColor)
            setPadding(12, 10, 12, 10)
            minHeight = 52
            backgroundTintList = null
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(fillColor)
                cornerRadius = 18f
                setStroke(2, themeAccent)
            }
            stateListAnimator = null
            setOnClickListener { action() }
        }
    }

    // =====================================
    // PAGE CONTROLLER
    // =====================================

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

        val darkOverlay = ColorDrawable(
            Color.argb(105, 0, 0, 0)
        )

        val backgroundLayers = LayerDrawable(
            arrayOf(backgroundImage, darkOverlay)
        )

        backgroundLayers.setLayerGravity(0, Gravity.FILL)
        backgroundLayers.setLayerGravity(1, Gravity.FILL)

        root.background = backgroundLayers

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
                if (running) "Sesi sedang berjalan"
                else if (sessionActive) "Sesi sedang terjeda"
                else "Siap memulai sesi belajar",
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
            makeText(
                "Total sesi: ${getHistory().length()}",
                15f
            )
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

        // TARGET BELAJAR HARIAN
        val targetCard = card()
        targetCard.addView(
            makeText("TARGET BELAJAR HARIAN", 16f, true)
        )
        dailyTargetPercent = makeText("0% tercapai", 14f, true, themeAccent)
        targetCard.addView(dailyTargetPercent)
        dailyTargetProgress = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 1000
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(themeAccent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x55FFFFFF)
        }
        targetCard.addView(
            dailyTargetProgress,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                14
            ).apply {
                topMargin = 8
                bottomMargin = 8
            }
        )
        dailyTargetInfo = makeText("0 menit / $dailyTargetMinutes menit", 13f, false, secondaryColor)
        targetCard.addView(dailyTargetInfo)
        targetCard.addView(
            makeButton("ATUR TARGET") {
                showDailyTargetDialog()
            }
        )
        content.addView(targetCard)
        updateDailyTargetDisplay()

        // PENGINGAT BELAJAR
        val reminderCard = card()
        reminderCard.addView(
            makeText("PENGINGAT BELAJAR", 16f, true)
        )
        val reminderEnabled = prefs.getBoolean("study_reminder_enabled", false)
        val reminderHour = prefs.getInt("study_reminder_hour", 14)
        val reminderMinute = prefs.getInt("study_reminder_minute", 0)
        reminderCard.addView(
            makeText(
                "Jadwal: " + String.format(Locale.getDefault(), "%02d:%02d", reminderHour, reminderMinute),
                14f,
                false,
                secondaryColor
            )
        )
        reminderCard.addView(
            makeButton("ATUR JAM PENGINGAT") {
                showReminderTimePicker()
            }
        )
        reminderCard.addView(
            makeButton(
                if (reminderEnabled) "MATIKAN PENGINGAT" else "AKTIFKAN PENGINGAT"
            ) {
                toggleStudyReminder()
            }
        )
        content.addView(reminderCard)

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
    // TIMER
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

        val choices = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        listOf(25, 45, 60, 90).forEach { minutes ->
            val button = Button(this)
            val selected = selectedMinutes == minutes
            button.text = minutes.toString()
            button.textSize = 16f
            button.isAllCaps = false
            button.setTextColor(themeButtonText)
            button.minHeight = 52
            button.setPadding(4, 4, 4, 4)
            button.backgroundTintList = null
            button.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(themePrimary)
                cornerRadius = 14f
                setStroke(2, themeAccent)
            }
            button.stateListAnimator = null
            button.setOnClickListener {
                if (!running && !sessionActive) {
                    selectedMinutes = minutes
                    remaining = minutes * 60 * 1000L
                    saveTimer()
                    showPage(1)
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
            makeText("MATA PELAJARAN / MATERI", 14f, true)
        )

        subjectInput = EditText(this).apply {
            setTextColor(textColor)
            setHintTextColor(0xFFDDDDDD.toInt())
            hint = "Contoh: Matematika - Integral"
            textSize = 15f
            isSingleLine = true
            setPadding(14, 10, 14, 10)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(0x22FFFFFF)
                cornerRadius = 14f
                setStroke(2, themeAccent)
            }
            setText(studySubject)
            isEnabled = !sessionActive
            alpha = if (sessionActive) 0.75f else 1f
        }
        timerCard.addView(
            subjectInput,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 12
            }
        )

        if (sessionActive && studySubject.isNotBlank()) {
            timerCard.addView(
                makeText("Mata pelajaran sesi ini: $studySubject", 12f, false, secondaryColor)
            )
        }

        timerCard.addView(
            makeButton(
                if (sessionActive && !running) "LANJUTKAN"
                else "MULAI"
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
                "Jeda timer otomatis jika wajah tidak terdeteksi selama 30 detik.",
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
                "Jika aplikasi yang tidak diizinkan dibuka saat sesi berlangsung, timer akan dijeda.",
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
    content.addView(makeText("Statistik Belajar", 25f, true))
    content.addView(
        makeText(
            "Pantau perkembangan fokus belajarmu.",
            13f,
            false,
            secondaryColor
        )
    )

    val periods = arrayOf("7 Hari", "Sebulan", "Setahun")

    val filterBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    val statsContainer = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }

    fun renderStatistics(period: String) {
        statsContainer.removeAllViews()

        val history = getHistory()
        val calendar = java.util.Calendar.getInstance()

        val daily = period != "Setahun"
        val count = when (period) {
            "7 Hari" -> 7
            "Sebulan" -> 30
            else -> 12
        }

        val keyFormat = SimpleDateFormat(
            if (daily) "yyyy-MM-dd" else "yyyy-MM",
            Locale.getDefault()
        )

        val labelFormat = SimpleDateFormat(
            if (period == "Setahun") "MMM yy"
            else if (period == "Sebulan") "dd/MM" else "EEE",
            Locale("id", "ID")
        )

        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
        calendar.set(java.util.Calendar.MINUTE, 0)
        calendar.set(java.util.Calendar.SECOND, 0)
        calendar.set(java.util.Calendar.MILLISECOND, 0)

        if (period == "Setahun") {
            calendar.set(java.util.Calendar.DAY_OF_MONTH, 1)
        }

        val buckets = mutableListOf<Pair<String, String>>()

        for (i in count - 1 downTo 0) {
            val date = calendar.clone() as java.util.Calendar

            if (period == "Setahun") {
                date.add(java.util.Calendar.MONTH, -i)
            } else {
                date.add(java.util.Calendar.DAY_OF_MONTH, -i)
            }

            buckets.add(
                Pair(
                    keyFormat.format(date.time),
                    labelFormat.format(date.time)
                )
            )
        }

        val timeData = mutableMapOf<String, Long>()
        val sessionData = mutableMapOf<String, Long>()

        buckets.forEach {
            timeData[it.first] = 0L
            sessionData[it.first] = 0L
        }

        val parser = SimpleDateFormat(
            "dd MMMM yyyy",
            Locale("id", "ID")
        )

        for (i in 0 until history.length()) {
            val item = history.optJSONObject(i) ?: continue

            val dateText = item.optString("date", "")
            val date = try {
                parser.parse(dateText)
            } catch (e: Exception) {
                null
            } ?: continue

            val key = keyFormat.format(date)

            if (timeData.containsKey(key)) {
                timeData[key] =
                    (timeData[key] ?: 0L) +
                    item.optLong("duration", 0L).coerceAtLeast(0L)

                sessionData[key] =
                    (sessionData[key] ?: 0L) + 1L
            }
        }

        val totalTime = timeData.values.sum()
        val totalSessions = sessionData.values.sum()
        val average = if (totalSessions > 0) {
            totalTime / totalSessions
        } else {
            0L
        }

        // RINGKASAN
        val summary = card()

        summary.addView(
            makeText("TOTAL WAKTU FOKUS", 13f, true, secondaryColor)
        )

        summary.addView(
            makeText(formatDuration(totalTime), 29f, true)
        )

        summary.addView(
            makeText("Jumlah sesi: $totalSessions", 15f)
        )

        summary.addView(
            makeText(
                "Rata-rata per sesi: ${formatDuration(average)}",
                14f,
                false,
                secondaryColor
            )
        )

        statsContainer.addView(summary)

        // GRAFIK
        fun addChart(
            title: String,
            data: Map<String, Long>,
            isTime: Boolean
        ) {
            val chartCard = card()

            chartCard.addView(
                makeText(title, 16f, true)
            )

            val maximum = (data.values.maxOrNull() ?: 0L)
                .coerceAtLeast(1L)

            buckets.forEach { bucket ->
                val value = data[bucket.first] ?: 0L

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 7, 0, 7)
                }

                val label = makeText(
                    bucket.second,
                    11f,
                    false,
                    secondaryColor
                )

                row.addView(
                    label,
                    LinearLayout.LayoutParams(65, 42)
                )

                val progress = ProgressBar(
                    this,
                    null,
                    android.R.attr.progressBarStyleHorizontal
                ).apply {
                    max = 1000
                    progress = (
                        value.toDouble() / maximum * 1000
                    ).toInt().coerceIn(0, 1000)

                    progressTintList =
                        android.content.res.ColorStateList.valueOf(themeAccent)

                    progressBackgroundTintList =
                        android.content.res.ColorStateList.valueOf(0x44FFFFFF)
                }

                row.addView(
                    progress,
                    LinearLayout.LayoutParams(
                        0,
                        12,
                        1f
                    )
                )

                val valueText = if (isTime) {
                    formatDuration(value)
                } else {
                    "$value sesi"
                }

                row.addView(
                    makeText(
                        valueText,
                        10f,
                        true
                    ),
                    LinearLayout.LayoutParams(65, 42).apply {
                        leftMargin = 5
                    }
                )

                chartCard.addView(row)
            }

            statsContainer.addView(chartCard)
        }

        addChart(
            "WAKTU BELAJAR",
            timeData,
            true
        )

        addChart(
            "JUMLAH SESI BELAJAR",
            sessionData,
            false
        )

        val note = card()

        note.addView(
            makeText("TETAP KONSISTEN", 15f, true)
        )

        note.addView(
            makeText(
                "Terus tingkatkan kebiasaan belajar setiap hari!",
                13f,
                false,
                secondaryColor
            )
        )

        statsContainer.addView(note)
    }

    periods.forEach { period ->
        filterBar.addView(
            makeButton(period) {
                renderStatistics(period)
            },
            LinearLayout.LayoutParams(0, 55, 1f).apply {
                setMargins(3, 5, 3, 8)
            }
        )
    }

    content.addView(filterBar)
    content.addView(statsContainer)

    renderStatistics("7 Hari")
}
    // =====================================
    // HISTORY
    // =====================================

    private fun showHistory() {
        content.addView(makeText("Riwayat Belajar", 25f, true))
        content.addView(
            makeText(
                "Lihat catatan sesi dan mata pelajaran yang sudah dipelajari.",
                13f, false, secondaryColor
            )
        )

        val history = getHistory()
        var totalDuration = 0L
        var completedCount = 0

        for (i in 0 until history.length()) {
            val item = history.optJSONObject(i) ?: continue
            totalDuration += item.optLong("duration", 0L)
            if (item.optString("status", "") == "Selesai") completedCount++
        }

        val summary = card()
        summary.addView(makeText("TOTAL WAKTU BELAJAR", 13f, true, secondaryColor))
        summary.addView(makeText(formatDuration(totalDuration), 28f, true))
        summary.addView(
            makeText("${history.length()} sesi tersimpan • $completedCount selesai", 13f, false, secondaryColor)
        )
        content.addView(summary)

        if (history.length() == 0) {
            val emptyCard = card()
            emptyCard.addView(makeText("Belum ada riwayat belajar.", 16f, true))
            emptyCard.addView(
                makeText("Isi mata pelajaran sebelum memulai timer agar tercatat di sini.", 13f, false, secondaryColor)
            )
            content.addView(emptyCard)
            return
        }

        val filterBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun renderRecords(filter: String) {
            listContainer.removeAllViews()
            var shown = 0

            for (i in history.length() - 1 downTo 0) {
                val item = history.optJSONObject(i) ?: continue
                val status = item.optString("status", "Terjeda")
                if (filter == "Selesai" && status != "Selesai") continue
                if (filter == "Terjeda" && status != "Terjeda") continue

                val subject = item.optString("subject", "Belajar umum").ifBlank { "Belajar umum" }
                val date = item.optString("date", "-")
                val startTime = item.optString("start", "-")
                val duration = item.optLong("duration", 0L)
                val breaks = item.optInt("interruptions", 0)

                val historyCard = card()
                historyCard.addView(makeText(subject, 17f, true))
                historyCard.addView(makeText(date, 12f, false, secondaryColor))
                historyCard.addView(
                    makeText("Mulai $startTime  •  ${formatDuration(duration)}", 14f, true)
                )
                historyCard.addView(makeText("Interupsi: $breaks kali", 13f, false, secondaryColor))
                historyCard.addView(
                    makeText(
                        if (status == "Selesai") "● Selesai" else "● Terjeda",
                        13f, true,
                        if (status == "Selesai") 0xFF8EF0B0.toInt() else 0xFFFFD27D.toInt()
                    )
                )
                listContainer.addView(historyCard)
                shown++
            }

            if (shown == 0) {
                val empty = card()
                empty.addView(makeText("Tidak ada sesi dengan filter ini.", 14f, false, secondaryColor))
                listContainer.addView(empty)
            }
        }

        val filters = arrayOf("Semua", "Selesai", "Terjeda")
        filters.forEach { filter ->
            val button = Button(this).apply {
                minHeight = 56
minimumHeight = 56
gravity = Gravity.CENTER
setPadding(2, 0, 2, 0)
                text = filter
                textSize = 11f
                isAllCaps = false
                setTextColor(themeButtonText)
                backgroundTintList = null
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(themePrimary)
                    cornerRadius = 14f
                    setStroke(1, themeAccent)
                }
                stateListAnimator = null
                setOnClickListener { renderRecords(filter) }
            }
            filterBar.addView(
    button,
    LinearLayout.LayoutParams(0, 56, 1f).apply {
        setMargins(3, 4, 3, 8)
    }
)
        }

        content.addView(filterBar)
        content.addView(listContainer)
        renderRecords("Semua")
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
            val button = Button(this)

            button.text = if (themeIndex == index) {
                "✓ $name"
            } else {
                name
            }

            button.isAllCaps = false
            button.setTextColor(if (index == 4) Color.rgb(25, 55, 20) else Color.WHITE)
            button.backgroundTintList = null
            button.background = GradientDrawable().apply {
                setColor(when (index) {
                    0 -> Color.rgb(232, 105, 18)
                    1 -> Color.rgb(18, 65, 36)
                    2 -> Color.rgb(0, 105, 190)
                    3 -> Color.rgb(20, 20, 24)
                    else -> Color.rgb(165, 218, 105)
                })
                cornerRadius = 14f
                setStroke(2, when (index) {
                    0 -> Color.rgb(255, 211, 55)
                    1 -> Color.rgb(65, 135, 78)
                    2 -> Color.rgb(55, 185, 245)
                    3 -> Color.WHITE
                    else -> Color.rgb(211, 242, 163)
                })
            }
            button.stateListAnimator = null

            button.setOnClickListener {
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

            themeCard.addView(button)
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
                false,
                secondaryColor
            )
        )

        content.addView(about)
    }
    
private fun showStudySchedule() {
    val day = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
    val today = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())

    val dayName = when (day) {
        Calendar.MONDAY -> "Senin"
        Calendar.TUESDAY -> "Selasa"
        Calendar.WEDNESDAY -> "Rabu"
        Calendar.THURSDAY -> "Kamis"
        Calendar.FRIDAY -> "Jumat"
        Calendar.SATURDAY -> "Sabtu"
        else -> "Minggu"
    }

    val subjects = when (day) {
        Calendar.MONDAY -> listOf(
            "PJOK", "Fisika", "PPKN", "SKI"
        )
        Calendar.TUESDAY -> listOf(
            "Matematika", "Kimia", "Biologi", "QH"
        )
        Calendar.WEDNESDAY -> listOf(
            "Bahasa Arab", "Fikih", "DQQ", "Bahasa Indonesia"
        )
        Calendar.THURSDAY -> listOf(
            "Sejarah", "PKWU", "Bahasa Jawa",
            "Matematika", "Kimia"
        )
        Calendar.FRIDAY -> listOf(
            "Bahasa Inggris", "Matematika", "Riset"
        )
        Calendar.SATURDAY -> listOf(
            "Biologi", "AA", "Kimia", "Fisika"
        )
        else -> listOf(
            "Review OSN Ekonomi",
            "Latihan soal OSN",
            "Evaluasi kesalahan OSN",
            "Persiapan ulangan",
            "Latihan soal sekolah",
            "Review materi sekolah",
            "Evaluasi dan rencana minggu depan"
        )
    }

    content.addView(
        makeText("Jadwal Belajar", 25f, true)
    )

    content.addView(
        makeText(dayName, 17f, true, themeAccent)
    )

    val scheduleCard = card()
    val progressText = makeText(
        "",
        14f,
        true,
        themeAccent
    )

    scheduleCard.addView(progressText)

    val keys = subjects.indices.map {
        "schedule_done_${today}_$it"
    }

    fun updateProgress() {
        val done = keys.count {
            prefs.getBoolean(it, false)
        }

        progressText.text =
            "$done/${subjects.size} tugas selesai"
    }

    subjects.forEachIndexed { index, subject ->

        val taskLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 12, 0, 12)
        }

        val checkBox = CheckBox(this).apply {
            text = subject
            textSize = 15f
            setTextColor(textColor)
            isChecked = prefs.getBoolean(keys[index], false)

            setOnCheckedChangeListener { _, checked ->
                prefs.edit()
                    .putBoolean(keys[index], checked)
                    .apply()

                updateProgress()
            }
        }

        taskLayout.addView(checkBox)

        val startButton = makeButton("MULAI BELAJAR") {
            if (sessionActive || running) {
                Toast.makeText(
                    this,
                    "Selesaikan atau reset sesi aktif terlebih dahulu.",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                studySubject = subject
                selectedMinutes = 25
                remaining = 25 * 60 * 1000L
                saveTimer()
                showPage(1)
            }
        }

        taskLayout.addView(startButton)
        scheduleCard.addView(taskLayout)
    }

    updateProgress()

    content.addView(scheduleCard)

    content.addView(
        makeText(
            "Setiap tugas bisa dimulai dengan sesi 25 menit. Centang tugas setelah selesai.",
            13f,
            false
        )
    )
}


    // =====================================
    // NAVIGATION
    // =====================================

    
private fun showNavigation() {
    val nav = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(3, 5, 3, 5)

        background = GradientDrawable().apply {
            setColor(Color.argb(220, Color.red(themePrimary) / 3, Color.green(themePrimary) / 3, Color.blue(themePrimary) / 3))
            cornerRadius = 18f
        }
    }

val icons = arrayOf("⌂", "◷", "▣", "▤", "▤", "⚙", "▦")
val names = arrayOf(
    "Home",
    "Timer",
    "Apps",
    "Stats",
    "Riwayat",
    "jadwal",
    "sett"
)

    names.forEachIndexed { index, name ->
        val button = TextView(this)

        button.text = "${icons[index]}\n$name"
        button.textSize = 10f
        button.gravity = Gravity.CENTER
        button.setPadding(2, 5, 2, 5)

        button.setTextColor(
            if (currentPage == index) {
                themeAccent
            } else {
                Color.LTGRAY
            }
        )

        if (currentPage == index) {
            button.background = GradientDrawable().apply {
                setColor(themePrimary)
                cornerRadius = 13f
            }
            button.setTextColor(themeButtonText)
        }

        button.setOnClickListener {
            showPage(index)
        }

        nav.addView(
            button,
            LinearLayout.LayoutParams(
                0,
                58,
                1f
            )
        )
    }

    root.addView(
        nav,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            66
        )
    )
}


    // =====================================
    // ALLOWED APPS
    // =====================================

    private fun loadAllowedApps() {
        allowedApps = (
            prefs.getStringSet(
                "allowed_apps",
                emptySet()
            ) ?: emptySet()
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
        prefs.edit()
            .putStringSet("allowed_apps", allowedApps.toSet())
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

    // =====================================
    // HISTORY STORAGE
    // =====================================

    private fun getHistory(): JSONArray {
        return try {
            JSONArray(
                prefs.getString("study_history", "[]")
            )
        } catch (e: Exception) {
            JSONArray()
        }
    }

    private fun saveHistory(history: JSONArray) {
        prefs.edit()
            .putString("study_history", history.toString())
            .apply()
    }

    private fun saveSessionRecord(status: String) {
        if (!sessionActive || sessionId.isEmpty()) return

        val history = getHistory()
        val now = System.currentTimeMillis()

        val totalDuration = selectedMinutes * 60 * 1000L
        val studied = (
            totalDuration - remaining
        ).coerceAtLeast(0)

        val dateFormat = SimpleDateFormat(
            "dd MMMM yyyy",
            Locale("id", "ID")
        )

        val timeFormat = SimpleDateFormat(
            "HH:mm",
            Locale.getDefault()
        )

        val record = JSONObject().apply {
            put("id", sessionId)
            put("subject", studySubject.ifBlank { "Belajar umum" })
            put(
                "date",
                dateFormat.format(Date(sessionStartTime))
            )
            put(
                "start",
                timeFormat.format(Date(sessionStartTime))
            )
            put("duration", studied)
            put("interruptions", interruptions)
            put("status", status)
            put("updated", now)
        }

        var found = false

        for (i in 0 until history.length()) {
            val old = history.optJSONObject(i) ?: continue

            if (old.optString("id") == sessionId) {
                history.put(i, record)
                found = true
                break
            }
        }

        if (!found) {
            history.put(record)
        }

        saveHistory(history)
    }

    private fun getTotalInterruptions(): Int {
        val history = getHistory()
        var total = 0

        for (i in 0 until history.length()) {
            total += history.optJSONObject(i)
                ?.optInt("interruptions", 0) ?: 0
        }

        return total
    }

    private fun formatDuration(milliseconds: Long): String {
        val totalMinutes = milliseconds / 60000
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60

        return if (hours > 0) {
            "$hours jam $minutes menit"
        } else {
            "$minutes menit"
        }
    }

    // =====================================
    // DAILY TARGET
    // =====================================

    private fun getTodayStudiedMillis(): Long {
        val history = getHistory()
        val today = SimpleDateFormat(
            "dd MMMM yyyy",
            Locale("id", "ID")
        ).format(Date())

        var total = 0L
        var savedCurrentSession = 0L

        for (i in 0 until history.length()) {
            val item = history.optJSONObject(i) ?: continue
            if (item.optString("date") == today) {
                val duration = item.optLong("duration", 0L).coerceAtLeast(0L)
                total += duration
                if (item.optString("id") == sessionId) {
                    savedCurrentSession = duration
                }
            }
        }

        // Tambahkan perkembangan sesi yang sedang berjalan tanpa menghitung ganda.
        val sessionDate = if (sessionStartTime > 0L) {
            SimpleDateFormat("dd MMMM yyyy", Locale("id", "ID"))
                .format(Date(sessionStartTime))
        } else {
            ""
        }

        if (sessionActive && running && sessionDate == today) {
            val totalDuration = selectedMinutes * 60 * 1000L
            val liveRemaining = (endTime - SystemClock.elapsedRealtime())
                .coerceIn(0L, totalDuration)
            val liveStudied = (totalDuration - liveRemaining).coerceAtLeast(0L)
            total += (liveStudied - savedCurrentSession).coerceAtLeast(0L)
        }

        return total
    }

    private fun updateDailyTargetDisplay() {
        val progressView = dailyTargetProgress ?: return
        val infoView = dailyTargetInfo ?: return
        val percentView = dailyTargetPercent ?: return

        val studied = getTodayStudiedMillis()
        val targetMillis = dailyTargetMinutes * 60 * 1000L
        val percent = ((studied * 100L) / targetMillis).toInt()
        val barValue = ((studied * 1000L) / targetMillis)
            .coerceIn(0L, 1000L)
            .toInt()

        progressView.progress = barValue
        percentView.text = if (percent >= 100) {
            "Target tercapai! (${percent}%)"
        } else {
            "$percent% tercapai"
        }
        infoView.text = "${formatDuration(studied)} / $dailyTargetMinutes menit"
    }

    private fun showDailyTargetDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(dailyTargetMinutes.toString())
            selectAll()
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 8, 24, 0)
            addView(input)
        }

        AlertDialog.Builder(this)
            .setTitle("Target belajar harian")
            .setMessage("Masukkan target dalam menit (15–1440).")
            .setView(container)
            .setNegativeButton("BATAL", null)
            .setPositiveButton("SIMPAN") { _, _ ->
                val value = input.text.toString().toIntOrNull()
                if (value == null || value !in 15..1440) {
                    Toast.makeText(
                        this,
                        "Masukkan angka 15 sampai 1440.",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    dailyTargetMinutes = value
                    prefs.edit()
                        .putInt("daily_target_minutes", value)
                        .apply()
                    updateDailyTargetDisplay()
                    if (currentPage == 0) showPage(0)
                }
            }
            .show()
    }

    // =====================================
    // STUDY REMINDER
    // =====================================

    private fun createStudyNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                StudyReminderReceiver.CHANNEL_ID,
                "Pengingat Belajar",
                android.app.NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifikasi jadwal belajar FOCUSGUARD"
            }

            getSystemService(android.app.NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun showReminderTimePicker() {
        val hour = prefs.getInt("study_reminder_hour", 14)
        val minute = prefs.getInt("study_reminder_minute", 0)

        TimePickerDialog(
            this,
            { _, selectedHour, selectedMinute ->
                prefs.edit()
                    .putInt("study_reminder_hour", selectedHour)
                    .putInt("study_reminder_minute", selectedMinute)
                    .apply()

                if (prefs.getBoolean("study_reminder_enabled", false)) {
                    StudyReminderScheduler.schedule(
                        this,
                        selectedHour,
                        selectedMinute
                    )
                }

                showPage(0)
                Toast.makeText(
                    this,
                    "Jadwal pengingat disimpan.",
                    Toast.LENGTH_SHORT
                ).show()
            },
            hour,
            minute,
            true
        ).show()
    }

    
private fun toggleStudyReminder() {
    val enabled = prefs.getBoolean("study_reminder_enabled", false)

    if (enabled) {
        StudyReminderScheduler.cancel(this)
        prefs.edit()
            .putBoolean("study_reminder_enabled", false)
            .apply()

        showPage(0)
        Toast.makeText(
            this,
            "Pengingat dimatikan.",
            Toast.LENGTH_SHORT
        ).show()
        return
    }

    if (
        Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        notificationPermissionLauncher.launch(
    Manifest.permission.POST_NOTIFICATIONS
)
        return
    }

    activateStudyReminder()
}

private fun activateStudyReminder() {
    createStudyNotificationChannel()

    val hour = prefs.getInt("study_reminder_hour", 14)
    val minute = prefs.getInt("study_reminder_minute", 0)

    prefs.edit()
        .putBoolean("study_reminder_enabled", true)
        .apply()

    StudyReminderScheduler.schedule(this, hour, minute)

    showPage(0)

    Toast.makeText(
        this,
        "Pengingat aktif pukul %02d:%02d".format(hour, minute),
        Toast.LENGTH_LONG
    ).show()
}

    private fun enableStudyReminder() {
        val hour = prefs.getInt("study_reminder_hour", 14)
        val minute = prefs.getInt("study_reminder_minute", 0)
        prefs.edit().putBoolean("study_reminder_enabled", true).apply()
        StudyReminderScheduler.schedule(this, hour, minute)
        showPage(0)
        Toast.makeText(this, "Pengingat belajar diaktifkan.", Toast.LENGTH_SHORT).show()
    }

    // =====================================
    // TIMER STORAGE
    // =====================================

    private fun saveTimer() {
        prefs.edit()
            .putLong("service_remaining", remaining)
            .putBoolean("service_running", running)
            .putLong(
                "service_end_time",
                if (running) endTime else 0L
            )
            .putInt("interruptions", interruptions)
            .putInt("selected_minutes", selectedMinutes)
            .putBoolean("session_active", sessionActive)
            .putString("session_id", sessionId)
            .putLong("session_start_time", sessionStartTime)
            .putString("session_subject", studySubject)
            .apply()
    }

    private fun restoreTimer() {
        selectedMinutes = prefs.getInt(
            "selected_minutes",
            25
        ).coerceIn(1, 90)

        interruptions = prefs.getInt(
            "interruptions",
            0
        )

        sessionActive = prefs.getBoolean(
            "session_active",
            false
        )

        sessionId = prefs.getString(
            "session_id",
            ""
        ) ?: ""

        sessionStartTime = prefs.getLong(
            "session_start_time",
            0L
        )

        studySubject = prefs.getString("session_subject", "") ?: ""

        val wasRunning = prefs.getBoolean(
            "service_running",
            false
        )

        endTime = prefs.getLong(
            "service_end_time",
            0L
        )

        remaining = prefs.getLong(
            "service_remaining",
            selectedMinutes * 60 * 1000L
        )

        if (wasRunning && endTime > 0L) {
            val candidate = endTime -
                SystemClock.elapsedRealtime()

            val maxDuration = selectedMinutes * 60 * 1000L

            if (candidate in 1..maxDuration) {
                remaining = candidate
                running = false
                startTimer()
                return
            }

            remaining = remaining.coerceIn(0L, maxDuration)
            running = false

            if (sessionActive) {
                saveSessionRecord("Terjeda")
            }

            saveTimer()
            return
        }

        running = false

        if (sessionActive) {
            saveSessionRecord("Terjeda")
        }
    }

    // =====================================
    // START TIMER
    // =====================================

    private fun startTimer() {
        if (remaining <= 0L) return

        if (!sessionActive) {
            sessionActive = true
            sessionId = System.currentTimeMillis().toString()
            sessionStartTime = System.currentTimeMillis()
            interruptions = 0
            interruptionHandled = false
            studySubject = if (::subjectInput.isInitialized) {
                subjectInput.text.toString().trim()
            } else {
                ""
            }
            if (studySubject.isBlank()) {
                studySubject = "Belajar umum"
            }
        }

        running = true
        endTime = SystemClock.elapsedRealtime() + remaining

        saveTimer()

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
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        } catch (e: Exception) {
            running = false
            saveSessionRecord("Terjeda")
            saveTimer()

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

                saveSessionRecord("Selesai")

                sessionActive = false
                saveTimer()

                updateDisplay()

                Toast.makeText(
                    this@MainActivity,
                    "Sesi belajar selesai!",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()

        updateDisplay()
    }

    // =====================================
    // PAUSE TIMER
    // =====================================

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
        ).apply {
            action = FocusTimerService.ACTION_PAUSE
        }

        startService(intent)

        saveSessionRecord("Terjeda")
        saveTimer()

        updateDisplay()
        updateInterruptions()
    }

    // =====================================
    // RESET TIMER
    // =====================================

    private fun resetTimer() {
        timer?.cancel()

        if (sessionActive) {
            saveSessionRecord("Terjeda")
        }

        running = false
        sessionActive = false
        sessionId = ""
        sessionStartTime = 0L
        studySubject = ""

        remaining = selectedMinutes * 60 * 1000L
        interruptions = 0
        interruptionHandled = false
        endTime = 0L

        val intent = Intent(
            this,
            FocusTimerService::class.java
        ).apply {
            action = FocusTimerService.ACTION_RESET
        }

        startService(intent)

        saveTimer()

        updateDisplay()
        updateInterruptions()
    }

    // =====================================
    // APP MONITOR
    // =====================================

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

                saveSessionRecord("Selesai")
                sessionActive = false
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

    // =====================================
    // INTERRUPTION
    // =====================================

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
        ).apply {
            action = FocusTimerService.ACTION_PAUSE
        }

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

        saveSessionRecord("Terjeda")
        saveTimer()
        updateDisplay()
    }

    // =====================================
    // UPDATE DISPLAY
    // =====================================

    private fun updateDisplay() {
        if (!::display.isInitialized) return

        val minutes = remaining / 60000
        val seconds = (remaining % 60000) / 1000

        display.text = String.format(
            Locale.getDefault(),
            "%02d:%02d",
            minutes,
            seconds
        )

        updateDailyTargetDisplay()
    }

    private fun updateInterruptions() {
        if (!::interruptionText.isInitialized) return

        interruptionText.text = "Interupsi: $interruptions"
    }

    // =====================================
    // SMART PRESENCE
    // =====================================

    private fun startPresenceDetection() {
        if (!running) {
            Toast.makeText(
                this,
                "Mulai timer belajar terlebih dahulu.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (
            checkSelfPermission(Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.CAMERA),
                200
            )
            return
        }

        presenceDetection?.release()

        presenceDetection = PresenceDetection(this) { present ->

            if (!present && running) {
                faceAbsent = true
                pausedByPresence = true

                pauseTimer()

                Toast.makeText(
                    this,
                    "Timer dijeda: wajah tidak terdeteksi.",
                    Toast.LENGTH_LONG
                ).show()
            }

            if (present && pausedByPresence) {
                faceAbsent = false

                AlertDialog.Builder(this)
                    .setTitle("Wajah terdeteksi")
                    .setMessage(
                        "Apakah kamu ingin melanjutkan sesi belajar?"
                    )
                    .setPositiveButton("LANJUTKAN") { _, _ ->
                        pausedByPresence = false
                        startTimer()
                    }
                    .setNegativeButton("NANTI", null)
                    .show()
            }
        }

        presenceDetection?.start(this)

        Toast.makeText(
            this,
            "Smart Presence diaktifkan.",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun stopPresenceDetection() {
        presenceDetection?.release()
        presenceDetection = null

        faceAbsent = false
        pausedByPresence = false

        Toast.makeText(
            this,
            "Smart Presence dimatikan.",
            Toast.LENGTH_SHORT
        ).show()
    }

    // =====================================
    // DESTROY
    // =====================================
    
    override fun onDestroy() {
        activityPaused = false

        handler.removeCallbacksAndMessages(null)

        timer?.cancel()

        if (sessionActive && !running) {
            saveSessionRecord("Terjeda")
        }

        presenceDetection?.release()
        presenceDetection = null

        super.onDestroy()
    }
}


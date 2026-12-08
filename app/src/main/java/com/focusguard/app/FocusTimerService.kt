package com.focusguard.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock

class FocusTimerService : Service() {

    companion object {
        const val ACTION_START = "com.focusguard.app.FOCUS_START"
        const val ACTION_PAUSE = "com.focusguard.app.FOCUS_PAUSE"
        const val ACTION_RESET = "com.focusguard.app.FOCUS_RESET"
        const val EXTRA_DURATION = "duration"

        private const val CHANNEL_ID = "focus_timer"
        private const val NOTIFICATION_ID = 1001
        private const val PREFS_NAME = "focusguard_settings"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private var endTime = 0L
    private var remainingTime = 0L
    private var timerRunning = false

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (!timerRunning) return

            remainingTime = (endTime - SystemClock.elapsedRealtime())
                .coerceAtLeast(0L)

            saveTimerState()
            updateForegroundNotification()

            if (remainingTime <= 0L) {
                finishTimer()
            } else {
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val requestedDuration = intent.getLongExtra(
                    EXTRA_DURATION,
                    prefs.getLong("service_remaining", 0L)
                )

                if (requestedDuration <= 0L) {
                    stopTimerService()
                    return START_NOT_STICKY
                }

                startTimer(requestedDuration)
            }

            ACTION_PAUSE -> pauseTimer()

            ACTION_RESET -> resetTimer()

            else -> {
                // No action: do not restart an old countdown unexpectedly.
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    private fun startTimer(duration: Long) {
        handler.removeCallbacks(timerRunnable)

        remainingTime = duration.coerceAtLeast(0L)
        endTime = SystemClock.elapsedRealtime() + remainingTime
        timerRunning = true

        saveTimerState()
        startForegroundCompat(buildNotification())

        handler.post(timerRunnable)
    }

    private fun pauseTimer() {
        if (timerRunning) {
            remainingTime = (endTime - SystemClock.elapsedRealtime())
                .coerceAtLeast(0L)
        }

        timerRunning = false
        handler.removeCallbacks(timerRunnable)
        saveTimerState()
        stopTimerService()
    }

    private fun resetTimer() {
        timerRunning = false
        remainingTime = 0L
        endTime = 0L

        handler.removeCallbacks(timerRunnable)
        saveTimerState()
        stopTimerService()
    }

    private fun finishTimer() {
        timerRunning = false
        remainingTime = 0L
        endTime = 0L

        handler.removeCallbacks(timerRunnable)
        saveTimerState()

        val notification = buildFinishedNotification()

        stopForegroundCompat()

        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)

        stopSelf()
    }

    private fun saveTimerState() {
        prefs.edit()
            .putLong("service_remaining", remainingTime)
            .putBoolean("service_running", timerRunning)
            .putLong("service_end_time", if (timerRunning) endTime else 0L)
            .apply()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Timer Belajar",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notifikasi saat timer belajar FOCUSGUARD berjalan"
                setShowBadge(false)
            }

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            1001,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    PendingIntent.FLAG_IMMUTABLE
                } else {
                    0
                }
        )

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("FOCUSGUARD")
            .setContentText("Timer belajar berjalan: ${formatTime(remainingTime)}")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
    }

    private fun buildFinishedNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            1002,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    PendingIntent.FLAG_IMMUTABLE
                } else {
                    0
                }
        )

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Waktu belajar selesai!")
            .setContentText("Sesi belajarmu di FOCUSGUARD sudah selesai.")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_EVENT)
            .build()
    }

    private fun updateForegroundNotification() {
        if (timerRunning) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun stopTimerService() {
        stopForegroundCompat()
        stopSelf()
    }

    private fun formatTime(milliseconds: Long): String {
        val totalSeconds = (milliseconds / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        return if (hours > 0L) {
            String.format("%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    override fun onDestroy() {
        timerRunning = false
        handler.removeCallbacks(timerRunnable)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

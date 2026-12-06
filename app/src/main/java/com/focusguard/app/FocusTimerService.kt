
package com.focusguard.app

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.content.Context
import android.content.pm.ServiceInfo

class FocusTimerService : Service() {

    companion object {
        const val ACTION_START = "FOCUS_START"
        const val ACTION_PAUSE = "FOCUS_PAUSE"
        const val ACTION_RESET = "FOCUS_RESET"
        const val EXTRA_DURATION = "duration"

        private const val CHANNEL_ID = "focus_timer"
        private const val NOTIFICATION_ID = 1001
    }

    private val handler = Handler(Looper.getMainLooper())
    private var endTime = 0L
    private var running = false

    private val updateTask = object : Runnable {
        override fun run() {
            if (!running) return

            val remaining = endTime - SystemClock.elapsedRealtime()

            if (remaining <= 0) {
                running = false
                showNotification(0, false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }

            showNotification(remaining, true)
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        when (intent?.action) {

            ACTION_START -> {
                val duration = intent.getLongExtra(
                    EXTRA_DURATION, 25 * 60 * 1000L
                )

                endTime = SystemClock.elapsedRealtime() + duration
                running = true

                saveState(duration, true)

                showNotification(duration, true)

                handler.removeCallbacks(updateTask)
                handler.post(updateTask)
            }

            ACTION_PAUSE -> {
                val remaining = (endTime -
                    SystemClock.elapsedRealtime()).coerceAtLeast(0)

                running = false
                handler.removeCallbacks(updateTask)
                saveState(remaining, false)

                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }

            ACTION_RESET -> {
                running = false
                handler.removeCallbacks(updateTask)
                saveState(0, false)

                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }

        return START_NOT_STICKY
    }

    private fun saveState(remaining: Long, active: Boolean) {
        getSharedPreferences(
            "focusguard_settings",
            Context.MODE_PRIVATE
        ).edit()
            .putLong("service_remaining", remaining)
            .putBoolean("service_running", active)
            .putLong(
                "service_end_time",
                if (active) endTime else 0L
            )
            .apply()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Timer Belajar",
                NotificationManager.IMPORTANCE_LOW
            )

            channel.description = "Pengingat waktu belajar FOCUSGUARD"

            val manager = getSystemService(
                NotificationManager::class.java
            )

            manager.createNotificationChannel(channel)
        }
    }

    private fun showNotification(
        remaining: Long,
        active: Boolean
    ) {
        val minutes = remaining / 60000
        val seconds = (remaining % 60000) / 1000

        val openApp = Intent(this, MainActivity::class.java)

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        val notification = builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("FOCUSGUARD")
            .setContentText(
                if (active) {
                    "Waktu tersisa: %02d:%02d".format(minutes, seconds)
                } else {
                    "Sesi belajar selesai!"
                }
            )
            .setContentIntent(pendingIntent)
            .setOngoing(active)
            .setOnlyAlertOnce(true)
            .build()

        val manager = getSystemService(
            NotificationManager::class.java
        )

        manager.notify(NOTIFICATION_ID, notification)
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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}

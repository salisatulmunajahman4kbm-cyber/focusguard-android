
package com.focusguard.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast

class AppBlockAccessibilityService : AccessibilityService() {

    private var lastBlockedPackage = ""
    private var lastBlockedTime = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }

        val prefs = getSharedPreferences(
            "focusguard_settings",
            Context.MODE_PRIVATE
        )

        // Pemblokiran hanya aktif saat timer berjalan
        if (!prefs.getBoolean("service_running", false)) {
            return
        }

        val currentPackage = event.packageName?.toString() ?: return

        // Jangan blokir FOCUSGUARD sendiri
        if (currentPackage == packageName) return

        val allowedApps = prefs.getStringSet(
            "allowed_apps",
            emptySet()
        ) ?: emptySet()

        // Aplikasi yang diizinkan tetap bisa dibuka
        if (allowedApps.contains(currentPackage)) return

        // Lindungi keyboard yang sedang digunakan
        val inputMethodManager =
            getSystemService(Context.INPUT_METHOD_SERVICE)
                as InputMethodManager

        val keyboardPackages = inputMethodManager.inputMethodList
            .map { it.packageName }

        if (keyboardPackages.contains(currentPackage)) return

        // Hindari pemanggilan berulang terlalu cepat
        val now = SystemClock.elapsedRealtime()

        if (
            currentPackage == lastBlockedPackage &&
            now - lastBlockedTime < 1200
        ) {
            return
        }

        lastBlockedPackage = currentPackage
        lastBlockedTime = now

        // Keluarkan pengguna dari aplikasi yang dibatasi
        performGlobalAction(GLOBAL_ACTION_HOME)

        Toast.makeText(
            this,
            "Aplikasi ini dibatasi selama sesi fokus.",
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onInterrupt() {
        // Tidak ada tindakan khusus
    }
}

package com.flowtv.launcher.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.flowtv.launcher.ui.MainActivity

/**
 * Handles the Wanbo T6 Max firmware quirk where PhoneWindowManager.interceptKeyTi
 * sends a hardcoded explicit Intent to `com.google.android.tvlauncher/.MainActivity`
 * instead of resolving `CATEGORY_HOME`.
 *
 * 1) `onKeyEvent` intercepts KEYCODE_HOME directly before interceptKeyTi and routes to Flow TV.
 * 2) `onAccessibilityEvent` remains as a fallback if any stock launcher ever appears.
 */
class HomeInterceptService : AccessibilityService() {

    private val stockLauncherHints = setOf(
        "com.google.android.tvlauncher",
        "com.google.android.leanbacklauncher",
        "com.google.android.apps.tv.launcherx",
        "com.wanbo.launcher",
        "com.zeasn.whaleos.launcher",
        "com.droidlogic.launcher",
        "com.droidlogic.mboxlauncher",
        "com.android.launcher3"
    )

    private var lastRedirectMs = 0L

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        if (event.keyCode == KeyEvent.KEYCODE_HOME) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                launchFlowHome()
            }
            return true
        }
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (pkg in stockLauncherHints) {
            val now = System.currentTimeMillis()
            if (now - lastRedirectMs < 400L) return
            lastRedirectMs = now
            launchFlowHome()
        }
    }

    private fun launchFlowHome() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        startActivity(intent)
    }

    override fun onInterrupt() = Unit
}

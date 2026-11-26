package com.busycall.app.home

import android.os.Process
import android.os.SystemClock
import android.util.Log

/**
 * One log line per process start, so a logcat filtered to the app shows where opening time goes:
 * `Start: first frame +X ms, service ready +Y ms, log shown +Z ms` (from process start).
 * Nothing about numbers or names (AGENTS §10).
 */
object StartTiming {
    private var firstFrame = -1L
    private var serviceReady = -1L
    private var done = false

    private fun sinceStart() = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()

    fun firstFrame() { if (firstFrame < 0) firstFrame = sinceStart() }

    fun serviceReady() { if (serviceReady < 0) serviceReady = sinceStart() }

    fun logShown() {
        if (done) return
        done = true
        Log.i("BusyCall", "Start: first frame +$firstFrame ms, service ready +$serviceReady ms, log shown +${sinceStart()} ms")
    }
}

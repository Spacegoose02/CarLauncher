package com.spacegoose.carlauncher.system

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.spacegoose.carlauncher.DashboardActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The launcher's safety net. A crash is written to a log that settings can show, and the dashboard comes
 * back by itself. Several crashes in a row start it in safe mode: the built-in layout, the map as a plain
 * button, no OBD-II and no hosted widget, so a bad setting or module can't leave the car without a home screen.
 */
object CrashGuard {
    private const val PREFS = "crash_guard"
    private const val KEY_TIMES = "times"
    private const val LOG_FILE = "last_crash.txt"
    /** This many crashes within [WINDOW_MS] and the next start is in safe mode. */
    private const val CRASHES_FOR_SAFE_MODE = 3
    /** Past this many, stop restarting: something outside the launcher is wrong. */
    private const val MAX_RESTARTS = 6
    private const val WINDOW_MS = 3 * 60_000L
    /** Running this long without a crash forgets the earlier ones. */
    private const val STEADY_MS = 5 * 60_000L
    private const val RESTART_DELAY_MS = 1500L

    /** Started in safe mode after repeated crashes; cleared from settings. */
    @Volatile
    var safeMode = false
        private set

    fun install(app: Application) {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        safeMode = recent(prefs.getString(KEY_TIMES, null), now).size >= CRASHES_FOR_SAFE_MODE
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val at = System.currentTimeMillis()
                val times = recent(prefs.getString(KEY_TIMES, null), at) + at
                // commit, not apply: the process is about to die.
                prefs.edit().putString(KEY_TIMES, times.joinToString(",")).commit()
                File(app.filesDir, LOG_FILE).writeText(report(app, thread, error, at))
                if (times.size <= MAX_RESTARTS) scheduleRestart(app)
            } catch (t: Throwable) {
                // never let the safety net throw
            }
            previous?.uncaughtException(thread, error)
        }
        Handler(Looper.getMainLooper()).postDelayed({ prefs.edit().remove(KEY_TIMES).apply() }, STEADY_MS)
    }

    /** The last crash's report, or null when there's none. */
    fun lastCrash(context: Context): String? =
        File(context.filesDir, LOG_FILE).takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }

    fun clearLog(context: Context) {
        File(context.filesDir, LOG_FILE).delete()
    }

    fun exitSafeMode(context: Context) {
        safeMode = false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_TIMES).apply()
    }

    private fun recent(stored: String?, now: Long): List<Long> =
        stored.orEmpty().split(',').mapNotNull { it.toLongOrNull() }.filter { now - it in 0 until WINDOW_MS }

    private fun report(context: Context, thread: Thread, error: Throwable, at: Long): String {
        val version = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(at))
        return buildString {
            appendLine("Car Launcher $version crashed at $time")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(Log.getStackTraceString(error).take(16_000))
        }
    }

    /** Brings the dashboard back shortly after the process dies (allowed with "Display over other apps"). */
    private fun scheduleRestart(context: Context) {
        val intent = Intent(context, DashboardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(context, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
        context.getSystemService(AlarmManager::class.java)
            ?.set(AlarmManager.RTC, System.currentTimeMillis() + RESTART_DELAY_MS, pending)
    }
}

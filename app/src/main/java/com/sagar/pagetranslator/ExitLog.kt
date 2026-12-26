package com.sagar.pagetranslator

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import java.io.File

/**
 * Writes down why the app last stopped (crash, out of memory, closed by the user) next to the page
 * records: the glasses' firmware does not let a computer read the system log.
 */
object ExitLog {
    fun save(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val prefs = context.getSharedPreferences("exits", Context.MODE_PRIVATE)
        val seen = prefs.getLong("seen", 0)
        val exits = context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 10).filter { it.timestamp > seen }
        for (exit in exits) {
            val trace = if (exit.reason == ApplicationExitInfo.REASON_CRASH) "" else
                runCatching { exit.traceInputStream?.bufferedReader()?.use { it.readText().take(MAX_TRACE) } }.getOrNull().orEmpty()
            File(context.getExternalFilesDir("pages"), "page_exit_${exit.timestamp}.txt").writeText(
                "app ${BuildConfig.VERSION_NAME} reason=${exit.reason} status=${exit.status} importance=${exit.importance} " +
                    "pss=${exit.pss}kB rss=${exit.rss}kB\n${exit.description}\n$trace\n",
            )
        }
        exits.maxOfOrNull { it.timestamp }?.let { prefs.edit { putLong("seen", it) } }

        val system = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                File(context.getExternalFilesDir("pages"), "page_crash_${System.currentTimeMillis()}.txt")
                    .writeText("app ${BuildConfig.VERSION_NAME}\n${error.stackTraceToString()}")
            }
            system?.uncaughtException(thread, error)
        }
    }

    private const val MAX_TRACE = 20_000
}

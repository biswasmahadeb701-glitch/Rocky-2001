package com.example

import android.app.Application
import android.os.Looper
import com.example.util.AppHealthMonitor
import com.example.website.ExpiryMonitorJobService
import com.example.website.VoiceAlertNotifier
import java.io.File

class SubhomApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        installGlobalRecoveryHandler()
        VoiceAlertNotifier.ensureNotificationChannel(this)
        ExpiryMonitorJobService.scheduleDaily(this)
    }

    private fun installGlobalRecoveryHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val isMainThread = thread == Looper.getMainLooper().thread
            AppHealthMonitor.recordRecovered(
                source = if (isMainThread) "MainThread" else "Worker:${thread.name}",
                issue = throwable.message ?: throwable::class.java.simpleName,
                recoveryAction = if (isMainThread) "Logged diagnostics before system restart" else "Isolated background exception"
            )
            // Clean up any partial update files that may have triggered an I/O issue
            try {
                File(cacheDir, "updates").listFiles()?.forEach { f ->
                    if (f.name.endsWith(".part")) f.delete()
                }
            } catch (_: Throwable) {
            }

            if (isMainThread) {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }
}

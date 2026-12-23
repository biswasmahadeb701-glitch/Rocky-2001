package com.example.website

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.example.data.local.AppPreferences
import com.example.data.local.ExpiryAlertEntity
import com.example.data.local.SubhomDatabase
import com.example.data.local.SystemHealthLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Daily background expiry monitoring job (built-in Android JobScheduler — no restricted alarms needed).
 * Inspects domain, hosting, and SSL expiry dates, deduplicates alerts per threshold period
 * (30/15/7/3/1/0 days), posts high-priority notifications, and speaks Bengali/English warnings.
 */
class ExpiryMonitorJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        serviceScope.launch {
            try {
                runExpiryCheckNow(applicationContext)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        private const val JOB_ID = 70411
        private const val ONE_DAY_MS = 24L * 60L * 60L * 1000L

        fun scheduleDaily(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val existing = scheduler.allPendingJobs.any { it.id == JOB_ID }
            if (existing) return
            val component = ComponentName(context, ExpiryMonitorJobService::class.java)
            val info = JobInfo.Builder(JOB_ID, component)
                .setPeriodic(ONE_DAY_MS)
                .setPersisted(false)
                .setRequiresBatteryNotLow(true)
                .build()
            scheduler.schedule(info)
        }

        fun cancel(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            scheduler.cancel(JOB_ID)
        }

        /**
         * Executes a single deduplicated expiry scan and triggers push + voice notifications
         * for newly crossed thresholds. Safe to call from both JobService and foreground ViewModel.
         */
        suspend fun runExpiryCheckNow(context: Context): Int {
            val db = SubhomDatabase.getInstance(context)
            val wDao = db.websiteControlDao()
            val sDao = db.subhomDao()
            val prefs = AppPreferences(context)
            val settings = prefs.settingsFlow.first()

            if (!settings.expiryCronEnabled) return 0
            val records = wDao.getAllInfraRecords()
            var newAlertsCount = 0

            for (record in records) {
                val eval = ExpiryAlertEngine.evaluate(record)
                val threshold = eval.matchedThreshold ?: continue
                val dedupKey = eval.dedupKey ?: continue
                val days = eval.daysRemaining ?: continue

                if (wDao.countAlertByDedupKey(dedupKey) > 0) continue

                val alert = ExpiryAlertEntity(
                    dedupKey = dedupKey,
                    infraId = record.id,
                    serviceType = record.recordType,
                    serviceName = record.serviceName,
                    thresholdDays = threshold,
                    daysRemaining = days,
                    messageEn = eval.messageEn,
                    messageBn = eval.messageBn,
                    channel = if (settings.voiceAlertEnabled) "PUSH+VOICE" else "PUSH"
                )
                val rowId = wDao.insertExpiryAlert(alert)
                if (rowId <= 0L) continue
                newAlertsCount++

                val useBn = settings.voiceAlertLanguage == "bn"
                val notifTitle = if (useBn) {
                    "মেয়াদ সতর্কতা: ${record.serviceName}"
                } else {
                    "Expiry Alert: ${record.serviceName} (${record.recordType})"
                }
                val notifBody = if (useBn) eval.messageBn else eval.messageEn

                VoiceAlertNotifier.postExpiryNotification(
                    context = context,
                    notificationId = (3000 + (record.id.toInt() % 500) + threshold),
                    title = notifTitle,
                    body = notifBody
                )

                if (settings.voiceAlertEnabled) {
                    VoiceAlertNotifier.speakAlert(
                        context = context,
                        message = notifBody,
                        languageCode = settings.voiceAlertLanguage,
                        speechRate = settings.voiceSpeechRate,
                        playSoundFirst = settings.alarmSoundEnabled,
                        alarmTone = settings.alarmSoundTone
                    )
                }

                sDao.insertSystemHealthLog(
                    SystemHealthLogEntity(
                        severity = if (days <= 3) "CRITICAL" else "WARNING",
                        category = "ALERT",
                        source = "ExpiryMonitorJob",
                        issue = "${record.recordType} '${record.serviceName}' ${ExpiryAlertEngine.formatCountdownLabel(days)}",
                        rootCause = "Automated threshold check (${threshold}d window)",
                        repairAction = "Dispatched high-priority alert (${if (settings.voiceAlertEnabled) "Push + Voice" else "Push"})",
                        verificationStatus = "VERIFIED"
                    )
                )
            }

            prefs.setLastExpiryCheck(System.currentTimeMillis())
            return newAlertsCount
        }
    }
}

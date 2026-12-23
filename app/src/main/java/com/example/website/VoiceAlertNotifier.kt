package com.example.website

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Handles high-priority Android expiry notifications, audible alarm tones,
 * and bilingual Bengali/English Text-to-Speech (TTS) voice warnings.
 */
object VoiceAlertNotifier {
    const val CHANNEL_ID = "website_expiry_alerts"
    private const val CHANNEL_NAME = "Website Expiry & Security Alerts"

    @Volatile
    private var ttsInstance: TextToSpeech? = null

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "High-priority alerts for Domain, Hosting, and SSL expiry (30/15/7/3/1 days)"
                    enableVibration(true)
                    setSound(
                        alarmSound,
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun postExpiryNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String
    ): Boolean {
        ensureNotificationChannel(context)
        if (!hasNotificationPermission(context)) return false
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(context, notificationId, openIntent, piFlags)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun playAlarmTone(context: Context, toneType: String) {
        try {
            if (toneType.equals("BEEP", ignoreCase = true)) {
                val tg = ToneGenerator(AudioManager.STREAM_ALARM, 90)
                tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 650)
                return
            }
            val type = when (toneType.uppercase(Locale.ROOT)) {
                "NOTIFICATION" -> RingtoneManager.TYPE_NOTIFICATION
                "RINGTONE" -> RingtoneManager.TYPE_RINGTONE
                else -> RingtoneManager.TYPE_ALARM
            }
            val uri = RingtoneManager.getDefaultUri(type)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = RingtoneManager.getRingtone(context.applicationContext, uri)
            ringtone?.play()
        } catch (_: Exception) {
        }
    }

    suspend fun speakAlert(
        context: Context,
        message: String,
        languageCode: String,
        speechRate: Float = 1.0f,
        playSoundFirst: Boolean = false,
        alarmTone: String = "ALARM"
    ) = withContext(Dispatchers.Main) {
        if (playSoundFirst) {
            playAlarmTone(context, alarmTone)
        }
        val appCtx = context.applicationContext
        val existing = ttsInstance
        if (existing != null) {
            configureAndSpeak(existing, message, languageCode, speechRate)
            return@withContext
        }
        var created: TextToSpeech? = null
        created = TextToSpeech(appCtx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                created?.let {
                    ttsInstance = it
                    configureAndSpeak(it, message, languageCode, speechRate)
                }
            }
        }
    }

    private fun configureAndSpeak(
        tts: TextToSpeech,
        message: String,
        languageCode: String,
        speechRate: Float
    ) {
        try {
            val preferredLocale = if (languageCode == "en") {
                Locale.US
            } else {
                Locale.forLanguageTag("bn-IN")
            }
            var res = tts.setLanguage(preferredLocale)
            if (languageCode != "en" && (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED)) {
                res = tts.setLanguage(Locale.forLanguageTag("bn-BD"))
            }
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.US)
            }
            tts.setSpeechRate(speechRate.coerceIn(0.6f, 1.5f))
            tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "expiry_alert_${System.currentTimeMillis()}")
        } catch (_: Exception) {
        }
    }

    fun release() {
        try {
            ttsInstance?.stop()
            ttsInstance?.shutdown()
        } catch (_: Exception) {
        } finally {
            ttsInstance = null
        }
    }
}

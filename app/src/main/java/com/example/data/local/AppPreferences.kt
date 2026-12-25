package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.update.AppUpdateVerifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "subhom_bazaar_prefs")

data class UserSettingsState(
    val languageCode: String = "bn",
    val userName: String = "Mahadeb Biswas",
    val userPhone: String = "9073858424",
    val userEmail: String = "Biswasmhadeb701@gmail.com",
    val userAvatarUri: String? = null,
    val savedDeliveryAddress: String = "Salt Lake Sector V, Kolkata, West Bengal 700091",
    val isLoggedIn: Boolean = true,
    val walletBalanceInr: Double = 0.0,
    val creditsBalanceInr: Double = 150.0,
    val businessName: String = "Mahadeb Rajlakshi Biswas Subhom",
    val businessPhone: String = "9073858424",
    val businessEmail: String = "Biswasmhadeb701@gmail.com",
    val businessWebsite: String = "mahadebrajlakshibiswassubhom.com",
    val businessLogoUri: String? = null,
    val logoShape: String = "CIRCLE", // CIRCLE, ROUNDED, BADGE
    val launcherPreset: String = "DEFAULT", // DEFAULT, CLASSIC, FESTIVE, ROYAL
    val codEnabled: Boolean = true,
    val onlinePaymentEnabled: Boolean = true,
    val defaultDropshipMargin: Double = 0.0,
    val upiSoundEnabled: Boolean = true,
    val codSoundEnabled: Boolean = true,
    val orderConfirmNotif: Boolean = true,
    val dispatchNotif: Boolean = true,
    val discountNotif: Boolean = true,
    val liveSaleNotif: Boolean = true,
    val liveVideoNotif: Boolean = true,
    val youtubeNotif: Boolean = true,
    val facebookNotif: Boolean = true,
    val instagramNotif: Boolean = true,
    val telegramXNotif: Boolean = false,
    val soundTone: String = "CHIME", // CHIME, BELL, CLASSIC
    val bankHolderName: String = "Mahadeb Rajlakshi Biswas Subhom",
    val bankAccountLast4: String = "",
    val bankIfsc: String = "SBIN0001234",
    val savedUpiId: String = "9073858424@upi",
    val updateFeedUrl: String = AppUpdateVerifier.DEFAULT_VERSION_JSON_URL,
    val autoCheckUpdates: Boolean = false,
    val facebookUrl: String = "",
    val instagramUrl: String = "",
    val whatsappUrl: String = "",
    val xTwitterUrl: String = "",
    val youtubeUrl: String = "",
    val telegramUrl: String = "",
    val accountDeleted: Boolean = false,
    val mediaCameraEnabled: Boolean = true,
    val mediaGalleryEnabled: Boolean = true,
    val mediaFileManagerEnabled: Boolean = true,
    val mediaVideoRecordEnabled: Boolean = true,
    val mediaAudioRecordEnabled: Boolean = true,
    val permCameraRequested: Boolean = false,
    val permMicRequested: Boolean = false,
    val runtimeConfigJson: String = "",
    val adminPinHash: String = "",
    val autoHealEnabled: Boolean = true,
    val websiteMaintenanceMode: Boolean = false,
    val websiteMaintenanceMessage: String = "Scheduled maintenance in progress. We will be back shortly.",
    val websiteHeroTitle: String = "",
    val websiteHeroSubtitle: String = "",
    val websiteHeroBannerUrl: String = "",
    val websitePricingAnnouncement: String = "",
    val websiteAboutText: String = "",
    val websiteFooterText: String = "",
    val websiteFeaturesJson: String = "",
    val websiteApiBaseUrl: String = "",
    val encryptedApiToken: String = "",
    val encryptedGithubToken: String = "",
    val encryptedTotpSecret: String = "",
    val adminTwoFactorEnabled: Boolean = false,
    val sessionTimeoutMinutes: Int = 15,
    val githubRepoOwner: String = "biswasmahadeb701-glitch",
    val githubRepoName: String = "ROCKY-shopping-app",
    val voiceAlertEnabled: Boolean = true,
    val voiceAlertLanguage: String = "bn", // "bn" or "en"
    val alarmSoundEnabled: Boolean = true,
    val alarmSoundTone: String = "ALARM", // "ALARM", "NOTIFICATION", "RINGTONE", "BEEP"
    val voiceSpeechRate: Float = 1.0f,
    val expiryCronEnabled: Boolean = true,
    val lastCacheClearedMillis: Long = 0L,
    val lastExpiryCheckMillis: Long = 0L,
    val userRole: String = "customer",
    val showWebsiteControlFlag: Boolean = false,
    val allowedOwnerEmailsCsv: String = "",
    val allowedOwnerDeviceIdsCsv: String = ""
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val LANG = stringPreferencesKey("language_code")
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_PHONE = stringPreferencesKey("user_phone")
        val USER_EMAIL = stringPreferencesKey("user_email")
        val USER_AVATAR = stringPreferencesKey("user_avatar_uri")
        val SAVED_ADDRESS = stringPreferencesKey("saved_delivery_address")
        val LOGGED_IN = booleanPreferencesKey("is_logged_in")
        val WALLET = doublePreferencesKey("wallet_balance")
        val CREDITS = doublePreferencesKey("credits_balance")
        val BIZ_NAME = stringPreferencesKey("biz_name")
        val BIZ_PHONE = stringPreferencesKey("biz_phone")
        val BIZ_EMAIL = stringPreferencesKey("biz_email")
        val BIZ_LOGO = stringPreferencesKey("biz_logo_uri")
        val LOGO_SHAPE = stringPreferencesKey("logo_shape")
        val LAUNCHER_PRESET = stringPreferencesKey("launcher_preset")
        val COD_ENABLED = booleanPreferencesKey("cod_enabled")
        val ONLINE_ENABLED = booleanPreferencesKey("online_payment_enabled")
        val DEFAULT_MARGIN = doublePreferencesKey("default_dropship_margin")
        val UPI_SOUND = booleanPreferencesKey("upi_sound_enabled")
        val COD_SOUND = booleanPreferencesKey("cod_sound_enabled")
        val ORDER_NOTIF = booleanPreferencesKey("order_confirm_notif")
        val DISPATCH_NOTIF = booleanPreferencesKey("dispatch_notif")
        val DISCOUNT_NOTIF = booleanPreferencesKey("discount_notif")
        val LIVE_SALE_NOTIF = booleanPreferencesKey("live_sale_notif")
        val LIVE_VIDEO_NOTIF = booleanPreferencesKey("live_video_notif")
        val YT_NOTIF = booleanPreferencesKey("youtube_notif")
        val FB_NOTIF = booleanPreferencesKey("facebook_notif")
        val IG_NOTIF = booleanPreferencesKey("instagram_notif")
        val TG_X_NOTIF = booleanPreferencesKey("telegram_x_notif")
        val SOUND_TONE = stringPreferencesKey("sound_tone")
        val BANK_HOLDER = stringPreferencesKey("bank_holder")
        val BANK_ACC = stringPreferencesKey("bank_acc_last4")
        val BANK_IFSC = stringPreferencesKey("bank_ifsc")
        val UPI_ID = stringPreferencesKey("saved_upi_id")
        val UPDATE_FEED_URL = stringPreferencesKey("update_feed_url")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val FACEBOOK_URL = stringPreferencesKey("social_facebook_url")
        val INSTAGRAM_URL = stringPreferencesKey("social_instagram_url")
        val WHATSAPP_URL = stringPreferencesKey("social_whatsapp_url")
        val X_TWITTER_URL = stringPreferencesKey("social_x_twitter_url")
        val YOUTUBE_URL = stringPreferencesKey("social_youtube_url")
        val TELEGRAM_URL = stringPreferencesKey("social_telegram_url")
        val ACCOUNT_DELETED = booleanPreferencesKey("account_deleted")
        val MEDIA_CAMERA = booleanPreferencesKey("media_camera_enabled")
        val MEDIA_GALLERY = booleanPreferencesKey("media_gallery_enabled")
        val MEDIA_FILE_MANAGER = booleanPreferencesKey("media_file_manager_enabled")
        val MEDIA_VIDEO_RECORD = booleanPreferencesKey("media_video_record_enabled")
        val MEDIA_AUDIO_RECORD = booleanPreferencesKey("media_audio_record_enabled")
        val PERM_CAM_REQUESTED = booleanPreferencesKey("perm_camera_requested")
        val PERM_MIC_REQUESTED = booleanPreferencesKey("perm_mic_requested")
        val RUNTIME_CONFIG_JSON = stringPreferencesKey("runtime_config_json")
        val ADMIN_PIN_HASH = stringPreferencesKey("admin_pin_hash")
        val AUTO_HEAL_ENABLED = booleanPreferencesKey("auto_heal_enabled")
        val WEB_MAINTENANCE = booleanPreferencesKey("web_maintenance_mode")
        val WEB_MAINTENANCE_MSG = stringPreferencesKey("web_maintenance_msg")
        val WEB_HERO_TITLE = stringPreferencesKey("web_hero_title")
        val WEB_HERO_SUBTITLE = stringPreferencesKey("web_hero_subtitle")
        val WEB_HERO_BANNER = stringPreferencesKey("web_hero_banner_url")
        val WEB_PRICING_NOTE = stringPreferencesKey("web_pricing_announcement")
        val WEB_ABOUT = stringPreferencesKey("web_about_text")
        val WEB_FOOTER = stringPreferencesKey("web_footer_text")
        val WEB_FEATURES_JSON = stringPreferencesKey("web_features_json")
        val WEB_API_URL = stringPreferencesKey("web_api_base_url")
        val ENC_API_TOKEN = stringPreferencesKey("enc_web_api_token")
        val ENC_GH_TOKEN = stringPreferencesKey("enc_github_token")
        val ENC_TOTP_SECRET = stringPreferencesKey("enc_totp_secret")
        val ADMIN_2FA = booleanPreferencesKey("admin_2fa_enabled")
        val SESSION_TIMEOUT = androidx.datastore.preferences.core.intPreferencesKey("admin_session_timeout_min")
        val GH_OWNER = stringPreferencesKey("github_repo_owner")
        val GH_REPO = stringPreferencesKey("github_repo_name")
        val VOICE_ALERT_ON = booleanPreferencesKey("voice_alert_enabled")
        val VOICE_ALERT_LANG = stringPreferencesKey("voice_alert_lang")
        val ALARM_SOUND_ON = booleanPreferencesKey("alarm_sound_enabled")
        val ALARM_SOUND_TONE = stringPreferencesKey("alarm_sound_tone")
        val VOICE_SPEECH_RATE = androidx.datastore.preferences.core.floatPreferencesKey("voice_speech_rate")
        val EXPIRY_CRON_ON = booleanPreferencesKey("expiry_cron_enabled")
        val LAST_CACHE_CLEAR = androidx.datastore.preferences.core.longPreferencesKey("last_cache_cleared_ms")
        val LAST_EXPIRY_CHECK = androidx.datastore.preferences.core.longPreferencesKey("last_expiry_check_ms")
        val USER_ROLE = stringPreferencesKey("user_role")
        val SHOW_WEB_CONTROL = booleanPreferencesKey("show_website_control_flag")
        val ALLOWED_OWNER_EMAILS = stringPreferencesKey("allowed_owner_emails_csv")
        val ALLOWED_OWNER_DEVICES = stringPreferencesKey("allowed_owner_devices_csv")
    }

    val settingsFlow: Flow<UserSettingsState> = context.dataStore.data.map { prefs ->
        UserSettingsState(
            languageCode = prefs[Keys.LANG] ?: "bn",
            userName = prefs[Keys.USER_NAME] ?: "Mahadeb Biswas",
            userPhone = prefs[Keys.USER_PHONE] ?: "9073858424",
            userEmail = prefs[Keys.USER_EMAIL] ?: "Biswasmhadeb701@gmail.com",
            userAvatarUri = prefs[Keys.USER_AVATAR],
            savedDeliveryAddress = prefs[Keys.SAVED_ADDRESS] ?: "Salt Lake Sector V, Kolkata, West Bengal 700091",
            isLoggedIn = prefs[Keys.LOGGED_IN] ?: true,
            walletBalanceInr = prefs[Keys.WALLET] ?: 0.0,
            creditsBalanceInr = prefs[Keys.CREDITS] ?: 150.0,
            businessName = prefs[Keys.BIZ_NAME] ?: "Mahadeb Rajlakshi Biswas Subhom",
            businessPhone = prefs[Keys.BIZ_PHONE] ?: "9073858424",
            businessEmail = prefs[Keys.BIZ_EMAIL] ?: "Biswasmhadeb701@gmail.com",
            businessLogoUri = prefs[Keys.BIZ_LOGO],
            logoShape = prefs[Keys.LOGO_SHAPE] ?: "CIRCLE",
            launcherPreset = prefs[Keys.LAUNCHER_PRESET] ?: "DEFAULT",
            codEnabled = prefs[Keys.COD_ENABLED] ?: true,
            onlinePaymentEnabled = prefs[Keys.ONLINE_ENABLED] ?: true,
            defaultDropshipMargin = prefs[Keys.DEFAULT_MARGIN] ?: 0.0,
            upiSoundEnabled = prefs[Keys.UPI_SOUND] ?: true,
            codSoundEnabled = prefs[Keys.COD_SOUND] ?: true,
            orderConfirmNotif = prefs[Keys.ORDER_NOTIF] ?: true,
            dispatchNotif = prefs[Keys.DISPATCH_NOTIF] ?: true,
            discountNotif = prefs[Keys.DISCOUNT_NOTIF] ?: true,
            liveSaleNotif = prefs[Keys.LIVE_SALE_NOTIF] ?: true,
            liveVideoNotif = prefs[Keys.LIVE_VIDEO_NOTIF] ?: true,
            youtubeNotif = prefs[Keys.YT_NOTIF] ?: true,
            facebookNotif = prefs[Keys.FB_NOTIF] ?: true,
            instagramNotif = prefs[Keys.IG_NOTIF] ?: true,
            telegramXNotif = prefs[Keys.TG_X_NOTIF] ?: false,
            soundTone = prefs[Keys.SOUND_TONE] ?: "CHIME",
            bankHolderName = prefs[Keys.BANK_HOLDER] ?: "Mahadeb Rajlakshi Biswas Subhom",
            bankAccountLast4 = prefs[Keys.BANK_ACC] ?: "",
            bankIfsc = prefs[Keys.BANK_IFSC] ?: "SBIN0001234",
            savedUpiId = prefs[Keys.UPI_ID] ?: "9073858424@upi",
            updateFeedUrl = prefs[Keys.UPDATE_FEED_URL] ?: AppUpdateVerifier.DEFAULT_VERSION_JSON_URL,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: false,
            facebookUrl = prefs[Keys.FACEBOOK_URL] ?: "",
            instagramUrl = prefs[Keys.INSTAGRAM_URL] ?: "",
            whatsappUrl = prefs[Keys.WHATSAPP_URL] ?: "",
            xTwitterUrl = prefs[Keys.X_TWITTER_URL] ?: "",
            youtubeUrl = prefs[Keys.YOUTUBE_URL] ?: "",
            telegramUrl = prefs[Keys.TELEGRAM_URL] ?: "",
            accountDeleted = prefs[Keys.ACCOUNT_DELETED] ?: false,
            mediaCameraEnabled = prefs[Keys.MEDIA_CAMERA] ?: true,
            mediaGalleryEnabled = prefs[Keys.MEDIA_GALLERY] ?: true,
            mediaFileManagerEnabled = prefs[Keys.MEDIA_FILE_MANAGER] ?: true,
            mediaVideoRecordEnabled = prefs[Keys.MEDIA_VIDEO_RECORD] ?: true,
            mediaAudioRecordEnabled = prefs[Keys.MEDIA_AUDIO_RECORD] ?: true,
            permCameraRequested = prefs[Keys.PERM_CAM_REQUESTED] ?: false,
            permMicRequested = prefs[Keys.PERM_MIC_REQUESTED] ?: false,
            runtimeConfigJson = prefs[Keys.RUNTIME_CONFIG_JSON] ?: "",
            adminPinHash = prefs[Keys.ADMIN_PIN_HASH] ?: "",
            autoHealEnabled = prefs[Keys.AUTO_HEAL_ENABLED] ?: true,
            websiteMaintenanceMode = prefs[Keys.WEB_MAINTENANCE] ?: false,
            websiteMaintenanceMessage = prefs[Keys.WEB_MAINTENANCE_MSG] ?: "Scheduled maintenance in progress. We will be back shortly.",
            websiteHeroTitle = prefs[Keys.WEB_HERO_TITLE] ?: "",
            websiteHeroSubtitle = prefs[Keys.WEB_HERO_SUBTITLE] ?: "",
            websiteHeroBannerUrl = prefs[Keys.WEB_HERO_BANNER] ?: "",
            websitePricingAnnouncement = prefs[Keys.WEB_PRICING_NOTE] ?: "",
            websiteAboutText = prefs[Keys.WEB_ABOUT] ?: "",
            websiteFooterText = prefs[Keys.WEB_FOOTER] ?: "",
            websiteFeaturesJson = prefs[Keys.WEB_FEATURES_JSON] ?: "",
            websiteApiBaseUrl = prefs[Keys.WEB_API_URL] ?: "",
            encryptedApiToken = prefs[Keys.ENC_API_TOKEN] ?: "",
            encryptedGithubToken = prefs[Keys.ENC_GH_TOKEN] ?: "",
            encryptedTotpSecret = prefs[Keys.ENC_TOTP_SECRET] ?: "",
            adminTwoFactorEnabled = prefs[Keys.ADMIN_2FA] ?: false,
            sessionTimeoutMinutes = prefs[Keys.SESSION_TIMEOUT] ?: 15,
            githubRepoOwner = prefs[Keys.GH_OWNER] ?: "biswasmahadeb701-glitch",
            githubRepoName = prefs[Keys.GH_REPO] ?: "ROCKY-shopping-app",
            voiceAlertEnabled = prefs[Keys.VOICE_ALERT_ON] ?: true,
            voiceAlertLanguage = prefs[Keys.VOICE_ALERT_LANG] ?: "bn",
            alarmSoundEnabled = prefs[Keys.ALARM_SOUND_ON] ?: true,
            alarmSoundTone = prefs[Keys.ALARM_SOUND_TONE] ?: "ALARM",
            voiceSpeechRate = prefs[Keys.VOICE_SPEECH_RATE] ?: 1.0f,
            expiryCronEnabled = prefs[Keys.EXPIRY_CRON_ON] ?: true,
            lastCacheClearedMillis = prefs[Keys.LAST_CACHE_CLEAR] ?: 0L,
            lastExpiryCheckMillis = prefs[Keys.LAST_EXPIRY_CHECK] ?: 0L,
            userRole = prefs[Keys.USER_ROLE] ?: "customer",
            showWebsiteControlFlag = prefs[Keys.SHOW_WEB_CONTROL] ?: false,
            allowedOwnerEmailsCsv = prefs[Keys.ALLOWED_OWNER_EMAILS] ?: "",
            allowedOwnerDeviceIdsCsv = prefs[Keys.ALLOWED_OWNER_DEVICES] ?: ""
        )
    }

    suspend fun setLanguage(code: String) = context.dataStore.edit { it[Keys.LANG] = code }
    suspend fun setLoggedIn(loggedIn: Boolean) = context.dataStore.edit {
        it[Keys.LOGGED_IN] = loggedIn
        if (loggedIn) {
            it[Keys.ACCOUNT_DELETED] = false
        }
    }
    suspend fun setUserAvatar(uri: String?) = context.dataStore.edit {
        if (uri == null) it.remove(Keys.USER_AVATAR) else it[Keys.USER_AVATAR] = uri
    }
    suspend fun updateProfile(name: String, phone: String, email: String) = context.dataStore.edit {
        it[Keys.USER_NAME] = name
        it[Keys.USER_PHONE] = phone
        it[Keys.USER_EMAIL] = email
    }
    suspend fun saveDeliveryAddress(address: String) = context.dataStore.edit {
        it[Keys.SAVED_ADDRESS] = address
    }
    suspend fun registerAccount(name: String, phone: String, email: String, address: String) = context.dataStore.edit {
        it[Keys.USER_NAME] = name
        it[Keys.USER_PHONE] = phone
        it[Keys.USER_EMAIL] = email
        if (address.isNotBlank()) it[Keys.SAVED_ADDRESS] = address
        it[Keys.LOGGED_IN] = true
        it[Keys.ACCOUNT_DELETED] = false
        it[Keys.USER_ROLE] = "customer"
        it[Keys.SHOW_WEB_CONTROL] = false
    }
    suspend fun updateBusinessContact(name: String, phone: String, email: String) = context.dataStore.edit {
        it[Keys.BIZ_NAME] = name
        it[Keys.BIZ_PHONE] = phone
        it[Keys.BIZ_EMAIL] = email
    }
    suspend fun setBusinessLogo(uri: String?, shape: String) = context.dataStore.edit {
        if (uri == null) it.remove(Keys.BIZ_LOGO) else it[Keys.BIZ_LOGO] = uri
        it[Keys.LOGO_SHAPE] = shape
    }
    suspend fun setLauncherPreset(preset: String) = context.dataStore.edit { it[Keys.LAUNCHER_PRESET] = preset }
    suspend fun setPaymentToggles(cod: Boolean, online: Boolean) = context.dataStore.edit {
        it[Keys.COD_ENABLED] = cod
        it[Keys.ONLINE_ENABLED] = online
    }
    suspend fun updateBankUpi(holder: String, accLast4: String, ifsc: String, upiId: String) = context.dataStore.edit {
        it[Keys.BANK_HOLDER] = holder
        it[Keys.BANK_ACC] = accLast4
        it[Keys.BANK_IFSC] = ifsc
        it[Keys.UPI_ID] = upiId
    }
    suspend fun updateNotificationSetting(keyName: String, value: Boolean) = context.dataStore.edit { prefs ->
        when (keyName) {
            "upi_sound" -> prefs[Keys.UPI_SOUND] = value
            "cod_sound" -> prefs[Keys.COD_SOUND] = value
            "order_confirm" -> prefs[Keys.ORDER_NOTIF] = value
            "dispatch" -> prefs[Keys.DISPATCH_NOTIF] = value
            "discount" -> prefs[Keys.DISCOUNT_NOTIF] = value
            "live_sale" -> prefs[Keys.LIVE_SALE_NOTIF] = value
            "live_video" -> prefs[Keys.LIVE_VIDEO_NOTIF] = value
            "youtube" -> prefs[Keys.YT_NOTIF] = value
            "facebook" -> prefs[Keys.FB_NOTIF] = value
            "instagram" -> prefs[Keys.IG_NOTIF] = value
            "telegram_x" -> prefs[Keys.TG_X_NOTIF] = value
        }
    }
    suspend fun setSoundTone(tone: String) = context.dataStore.edit { it[Keys.SOUND_TONE] = tone }
    suspend fun addWalletCredit(amount: Double) = context.dataStore.edit {
        it[Keys.WALLET] = (it[Keys.WALLET] ?: 0.0) + amount
    }
    suspend fun withdrawWalletBalance(amount: Double): Boolean {
        if (amount <= 0.0) return false
        var succeeded = false
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.WALLET] ?: 0.0
            if (current + 0.001 >= amount) {
                prefs[Keys.WALLET] = (current - amount).coerceAtLeast(0.0)
                succeeded = true
            }
        }
        return succeeded
    }
    suspend fun setUpdateFeedUrl(url: String) = context.dataStore.edit {
        it[Keys.UPDATE_FEED_URL] = url.trim().ifEmpty { AppUpdateVerifier.DEFAULT_VERSION_JSON_URL }
    }
    suspend fun setAutoCheckUpdates(enabled: Boolean) = context.dataStore.edit {
        it[Keys.AUTO_CHECK_UPDATES] = enabled
    }
    suspend fun updateSocialPlatformLinks(
        facebook: String,
        instagram: String,
        whatsapp: String,
        xTwitter: String,
        youtube: String,
        telegram: String
    ) = context.dataStore.edit {
        it[Keys.FACEBOOK_URL] = facebook.trim()
        it[Keys.INSTAGRAM_URL] = instagram.trim()
        it[Keys.WHATSAPP_URL] = whatsapp.trim()
        it[Keys.X_TWITTER_URL] = xTwitter.trim()
        it[Keys.YOUTUBE_URL] = youtube.trim()
        it[Keys.TELEGRAM_URL] = telegram.trim()
    }

    suspend fun updateMediaOptionToggle(keyName: String, enabled: Boolean) = context.dataStore.edit { prefs ->
        when (keyName) {
            "camera" -> prefs[Keys.MEDIA_CAMERA] = enabled
            "gallery" -> prefs[Keys.MEDIA_GALLERY] = enabled
            "file_manager" -> prefs[Keys.MEDIA_FILE_MANAGER] = enabled
            "video_record" -> prefs[Keys.MEDIA_VIDEO_RECORD] = enabled
            "audio_record" -> prefs[Keys.MEDIA_AUDIO_RECORD] = enabled
        }
    }

    suspend fun markPermissionRequested(camera: Boolean = false, mic: Boolean = false) = context.dataStore.edit { prefs ->
        if (camera) prefs[Keys.PERM_CAM_REQUESTED] = true
        if (mic) prefs[Keys.PERM_MIC_REQUESTED] = true
    }

    suspend fun setRuntimeConfigJson(json: String) = context.dataStore.edit { prefs ->
        prefs[Keys.RUNTIME_CONFIG_JSON] = json
    }

    suspend fun setAdminPinHash(hash: String) = context.dataStore.edit { prefs ->
        prefs[Keys.ADMIN_PIN_HASH] = hash
    }

    suspend fun setAutoHealEnabled(enabled: Boolean) = context.dataStore.edit { prefs ->
        prefs[Keys.AUTO_HEAL_ENABLED] = enabled
    }

    suspend fun setWebsiteMaintenance(enabled: Boolean, message: String) = context.dataStore.edit { prefs ->
        prefs[Keys.WEB_MAINTENANCE] = enabled
        prefs[Keys.WEB_MAINTENANCE_MSG] = message
    }

    suspend fun saveWebsiteContent(
        heroTitle: String,
        heroSubtitle: String,
        heroBannerUrl: String,
        pricingAnnouncement: String,
        aboutText: String,
        footerText: String
    ) = context.dataStore.edit { prefs ->
        prefs[Keys.WEB_HERO_TITLE] = heroTitle
        prefs[Keys.WEB_HERO_SUBTITLE] = heroSubtitle
        prefs[Keys.WEB_HERO_BANNER] = heroBannerUrl
        prefs[Keys.WEB_PRICING_NOTE] = pricingAnnouncement
        prefs[Keys.WEB_ABOUT] = aboutText
        prefs[Keys.WEB_FOOTER] = footerText
    }

    suspend fun setWebsiteFeaturesJson(json: String) = context.dataStore.edit { prefs ->
        prefs[Keys.WEB_FEATURES_JSON] = json
    }

    suspend fun saveWebsiteApiConfig(baseUrl: String, encryptedToken: String?) = context.dataStore.edit { prefs ->
        prefs[Keys.WEB_API_URL] = baseUrl.trim()
        if (encryptedToken != null) prefs[Keys.ENC_API_TOKEN] = encryptedToken
    }

    suspend fun saveGithubConfig(owner: String, repo: String, encryptedToken: String?) = context.dataStore.edit { prefs ->
        prefs[Keys.GH_OWNER] = owner.trim()
        prefs[Keys.GH_REPO] = repo.trim()
        if (encryptedToken != null) prefs[Keys.ENC_GH_TOKEN] = encryptedToken
    }

    suspend fun saveTwoFactorConfig(enabled: Boolean, encryptedSecret: String?) = context.dataStore.edit { prefs ->
        prefs[Keys.ADMIN_2FA] = enabled
        if (encryptedSecret != null) prefs[Keys.ENC_TOTP_SECRET] = encryptedSecret
    }

    suspend fun setSessionTimeoutMinutes(minutes: Int) = context.dataStore.edit { prefs ->
        prefs[Keys.SESSION_TIMEOUT] = minutes.coerceIn(5, 60)
    }

    suspend fun saveVoiceAlertSettings(
        voiceEnabled: Boolean,
        language: String,
        alarmSoundEnabled: Boolean,
        alarmTone: String,
        speechRate: Float,
        cronEnabled: Boolean
    ) = context.dataStore.edit { prefs ->
        prefs[Keys.VOICE_ALERT_ON] = voiceEnabled
        prefs[Keys.VOICE_ALERT_LANG] = if (language == "en") "en" else "bn"
        prefs[Keys.ALARM_SOUND_ON] = alarmSoundEnabled
        prefs[Keys.ALARM_SOUND_TONE] = alarmTone
        prefs[Keys.VOICE_SPEECH_RATE] = speechRate.coerceIn(0.6f, 1.5f)
        prefs[Keys.EXPIRY_CRON_ON] = cronEnabled
    }

    suspend fun setLastCacheCleared(millis: Long) = context.dataStore.edit { prefs ->
        prefs[Keys.LAST_CACHE_CLEAR] = millis
    }

    suspend fun setLastExpiryCheck(millis: Long) = context.dataStore.edit { prefs ->
        prefs[Keys.LAST_EXPIRY_CHECK] = millis
    }

    suspend fun saveRemoteAccessPolicy(
        role: String,
        showWebsiteControl: Boolean,
        allowedOwnerEmailsCsv: String,
        allowedOwnerDeviceIdsCsv: String
    ) = context.dataStore.edit { prefs ->
        val safeRole = if (role.trim().equals("owner", ignoreCase = true)) "owner" else "customer"
        prefs[Keys.USER_ROLE] = safeRole
        prefs[Keys.SHOW_WEB_CONTROL] = showWebsiteControl && safeRole == "owner"
        prefs[Keys.ALLOWED_OWNER_EMAILS] = allowedOwnerEmailsCsv.trim()
        prefs[Keys.ALLOWED_OWNER_DEVICES] = allowedOwnerDeviceIdsCsv.trim()
    }

    suspend fun clearAllPersonalAccountData() = context.dataStore.edit {
        it[Keys.USER_NAME] = ""
        it[Keys.USER_PHONE] = ""
        it[Keys.USER_EMAIL] = ""
        it.remove(Keys.USER_AVATAR)
        it[Keys.SAVED_ADDRESS] = ""
        it[Keys.LOGGED_IN] = false
        it[Keys.ACCOUNT_DELETED] = true
        it[Keys.WALLET] = 0.0
        it[Keys.CREDITS] = 0.0
        it[Keys.BANK_HOLDER] = ""
        it[Keys.BANK_ACC] = ""
        it[Keys.BANK_IFSC] = ""
        it[Keys.UPI_ID] = ""
        it[Keys.FACEBOOK_URL] = ""
        it[Keys.INSTAGRAM_URL] = ""
        it[Keys.WHATSAPP_URL] = ""
        it[Keys.X_TWITTER_URL] = ""
        it[Keys.YOUTUBE_URL] = ""
        it[Keys.TELEGRAM_URL] = ""
        it.remove(Keys.RUNTIME_CONFIG_JSON)
        it.remove(Keys.ADMIN_PIN_HASH)
        it.remove(Keys.ENC_API_TOKEN)
        it.remove(Keys.ENC_GH_TOKEN)
        it.remove(Keys.ENC_TOTP_SECRET)
        it[Keys.ADMIN_2FA] = false
        it[Keys.USER_ROLE] = "customer"
        it[Keys.SHOW_WEB_CONTROL] = false
        it.remove(Keys.ALLOWED_OWNER_EMAILS)
        it.remove(Keys.ALLOWED_OWNER_DEVICES)
    }
}

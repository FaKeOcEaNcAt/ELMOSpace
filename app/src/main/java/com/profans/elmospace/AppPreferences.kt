package com.profans.elmospace

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object AppPreferences {
    private const val FILE_NAME = "app_settings"
    private const val KEY_COMMUNITY_NOTIFICATIONS = "community_notifications"
    private const val KEY_COMMUNITY_MESSAGE_DEDUPE = "community_message_dedupe"
    private const val KEY_COMMUNITY_BACKGROUND = "community_background"
    private const val KEY_COMMUNITY_INTERVAL = "community_background_minutes"
    private const val KEY_COMMUNITY_FOREGROUND = "community_foreground"
    private const val KEY_COMMUNITY_FOREGROUND_INTERVAL = "community_foreground_minutes"
    private const val KEY_COMMUNITY_BANNER_TYPES = "community_banner_types"
    const val COMMUNITY_REFRESH_MIN_MINUTES = 1
    const val COMMUNITY_REFRESH_MAX_MINUTES = 1440
    private const val KEY_COMMUNITY_NOTIFICATION_TYPES = "community_notification_types"
    private const val KEY_AUTO_SIGN_IN = "auto_sign_in"
    private const val KEY_REFRESH_HOME_AFTER_SIGN_IN = "refresh_home_after_sign_in"
    private const val KEY_SIGN_REFRESH_NOTICE_ACKNOWLEDGED =
        "sign_refresh_notice_acknowledged"
    private const val KEY_SCHEDULED_SIGN_IN = "scheduled_sign_in"
    private const val KEY_SIGN_HOUR = "sign_hour"
    private const val KEY_SIGN_MINUTE = "sign_minute"
    private const val KEY_SIGN_AUTH_TOKEN = "sign_auth_token"
    private const val KEY_ENCRYPTED_SIGN_AUTH_TOKEN = "sign_auth_token_encrypted"
    private const val SIGN_AUTH_KEY_ALIAS = "com.profans.elmospace.sign_auth_token"
    private const val SIGN_AUTH_CIPHER = "AES/GCM/NoPadding"
    private const val SIGN_AUTH_TOKEN_FORMAT = "v1:"
    private const val SIGN_AUTH_IV_BYTES = 12
    private const val SIGN_AUTH_TAG_BITS = 128
    private val signAuthTokenLock = Any()
    private const val KEY_SCHEDULED_SIGN_IN_AUTO_ENABLED_ONCE =
        "scheduled_sign_in_auto_enabled_once"
    private const val KEY_AUTO_EXCHANGE_ENABLED = "auto_exchange_enabled"
    private const val KEY_AUTO_EXCHANGE_SELECTED_IDS = "auto_exchange_selected_ids"
    private const val KEY_AUTO_EXCHANGE_TARGET_COUNTS = "auto_exchange_target_counts"
    private const val KEY_AUTO_EXCHANGE_RESERVE_SCORE = "auto_exchange_reserve_score"
    private const val KEY_AUTO_EXCHANGE_LAST_SYNC_ITEMS = "auto_exchange_last_sync_items"
    private const val KEY_AUTO_EXCHANGE_LAST_SYNC_TIME = "auto_exchange_last_sync_time"
    private const val KEY_FEED_PRELOAD = "feed_preload"
    private const val KEY_FEED_PRELOAD_SCREENS = "feed_preload_screens"
    private const val KEY_MOBILE_DATA_WARNING = "mobile_data_warning"
    private const val KEY_USE_SYSTEM_PROXY = "use_system_proxy"
    private const val KEY_DARK_MODE = "dark_mode"
    private const val KEY_POST_IMAGE_DIMMING = "post_image_dimming"
    private const val KEY_SPLASH_ANIMATION = "splash_animation"
    private const val KEY_PARALLEL_BROWSING = "parallel_browsing"
    private const val KEY_HOME_FEED_RETENTION = "home_feed_retention_minutes"
    const val HOME_FEED_RETENTION_MAX_MINUTES = 5
    private const val KEY_FLOATING_BOTTOM_MENU = "floating_bottom_menu"
    private const val KEY_BOTTOM_MENU_SLIDE = "bottom_menu_slide"
    private const val KEY_SHAKE_FEEDBACK = "shake_feedback"
    private const val KEY_FEEDBACK_LOG = "feedback_log"
    private const val KEY_BOTTOM_MENU_GLASS = "bottom_menu_glass"
    private const val KEY_TABLET_MENU_RIGHT = "tablet_menu_right"
    private const val KEY_ACCENT_COLOR_MODE = "accent_color_mode"
    private const val KEY_ACCENT_COLOR = "accent_color"
    private const val KEY_ENHANCED_LIKE_INTERACTION = "enhanced_like_interaction"
    private const val KEY_LIKE_EFFECT = "like_effect"
    private const val KEY_LIKE_EFFECT_DURATION_SECONDS = "like_effect_duration_seconds"
    private const val KEY_LIKE_EFFECT_SIZE_MULTIPLIER = "like_effect_size_multiplier"
    private const val KEY_LIKE_EFFECT_ON_UNLIKE = "like_effect_on_unlike"
    private const val KEY_DEVICE_SECURITY_CHECK = "device_security_check"
    private const val KEY_STARTUP_UPDATE_CHECK = "startup_update_check"
    private const val KEY_STARTUP_UPDATE_CHECKS_PER_DAY = "startup_update_checks_per_day"
    private const val KEY_STARTUP_UPDATE_CHECK_DATE = "startup_update_check_date"
    private const val KEY_STARTUP_UPDATE_CHECK_COUNT = "startup_update_check_count"
    private const val KEY_UPDATE_DOWNLOAD_MODE = "update_download_mode"
    private const val KEY_IGNORED_UPDATE_VERSION_CODE = "ignored_update_version_code"
    private const val KEY_REMIND_UPDATE_NEXT_STARTUP_VERSION_CODE =
        "remind_update_next_startup_version_code"

    const val DARK_MODE_FOLLOW_SYSTEM = 0
    const val DARK_MODE_OFF = 1
    const val DARK_MODE_ON = 2

    const val ACCENT_COLOR_DEFAULT = 0
    const val ACCENT_COLOR_WHEEL = 1
    const val ACCENT_COLOR_HEX = 2
    const val ACCENT_COLOR_RGB = 3

    const val UPDATE_DOWNLOAD_MODE_BUILT_IN = 0
    const val UPDATE_DOWNLOAD_MODE_BROWSER = 1

    private fun preferences(context: Context) =
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun isAutoSignInEnabled(context: Context) =
        preferences(context).getBoolean(KEY_AUTO_SIGN_IN, true)

    fun setAutoSignInEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_AUTO_SIGN_IN, enabled).apply()
    }

    fun isRefreshHomeAfterSignInEnabled(context: Context) =
        preferences(context).getBoolean(KEY_REFRESH_HOME_AFTER_SIGN_IN, true)

    fun setRefreshHomeAfterSignInEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(KEY_REFRESH_HOME_AFTER_SIGN_IN, enabled)
            .apply()
    }

    fun isSignRefreshNoticeAcknowledged(context: Context) =
        preferences(context).getBoolean(KEY_SIGN_REFRESH_NOTICE_ACKNOWLEDGED, false)

    fun acknowledgeSignRefreshNotice(context: Context) {
        preferences(context).edit()
            .putBoolean(KEY_SIGN_REFRESH_NOTICE_ACKNOWLEDGED, true)
            .apply()
    }

    fun isScheduledSignInEnabled(context: Context) =
        preferences(context).getBoolean(KEY_SCHEDULED_SIGN_IN, false)

    fun setScheduledSignInEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_SCHEDULED_SIGN_IN, enabled).apply()
    }

    fun getSignHour(context: Context) = preferences(context).getInt(KEY_SIGN_HOUR, 8)

    fun getSignMinute(context: Context) = preferences(context).getInt(KEY_SIGN_MINUTE, 0)

    fun setSignTime(context: Context, hour: Int, minute: Int) {
        preferences(context).edit()
            .putInt(KEY_SIGN_HOUR, hour)
            .putInt(KEY_SIGN_MINUTE, minute)
            .apply()
    }

    fun getSignAuthToken(context: Context): String = synchronized(signAuthTokenLock) {
        val prefs = preferences(context)
        val encrypted = prefs.getString(KEY_ENCRYPTED_SIGN_AUTH_TOKEN, null)
        if (encrypted != null) {
            return@synchronized runCatching { decryptSignAuthToken(encrypted) }.getOrDefault("")
        }

        val legacyToken = prefs.getString(KEY_SIGN_AUTH_TOKEN, null).orEmpty()
        if (legacyToken.isBlank()) return@synchronized ""
        if (storeEncryptedSignAuthToken(context, legacyToken)) legacyToken else ""
    }

    fun setSignAuthToken(context: Context, token: String): Boolean =
        synchronized(signAuthTokenLock) {
            token.isNotBlank() && storeEncryptedSignAuthToken(context, token)
        }

    fun clearSignAuthToken(context: Context) {
        synchronized(signAuthTokenLock) {
            preferences(context).edit()
                .remove(KEY_SIGN_AUTH_TOKEN)
                .remove(KEY_ENCRYPTED_SIGN_AUTH_TOKEN)
                .commit()
        }
    }

    private fun storeEncryptedSignAuthToken(context: Context, token: String): Boolean {
        val encrypted = runCatching { encryptSignAuthToken(token) }.getOrNull() ?: return false
        return preferences(context).edit()
            .putString(KEY_ENCRYPTED_SIGN_AUTH_TOKEN, encrypted)
            .remove(KEY_SIGN_AUTH_TOKEN)
            .commit()
    }

    private fun encryptSignAuthToken(token: String): String {
        val cipher = Cipher.getInstance(SIGN_AUTH_CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, signAuthKey())
        val payload = cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        return SIGN_AUTH_TOKEN_FORMAT + Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    private fun decryptSignAuthToken(value: String): String {
        require(value.startsWith(SIGN_AUTH_TOKEN_FORMAT))
        val payload = Base64.decode(value.removePrefix(SIGN_AUTH_TOKEN_FORMAT), Base64.NO_WRAP)
        require(payload.size > SIGN_AUTH_IV_BYTES + SIGN_AUTH_TAG_BITS / 8)
        val cipher = Cipher.getInstance(SIGN_AUTH_CIPHER)
        cipher.init(
            Cipher.DECRYPT_MODE,
            signAuthKey(),
            GCMParameterSpec(SIGN_AUTH_TAG_BITS, payload.copyOfRange(0, SIGN_AUTH_IV_BYTES))
        )
        return String(cipher.doFinal(payload.copyOfRange(SIGN_AUTH_IV_BYTES, payload.size)), Charsets.UTF_8)
    }

    private fun signAuthKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(SIGN_AUTH_KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                SIGN_AUTH_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    fun isScheduledSignInAutoEnabledOnce(context: Context) =
        preferences(context).getBoolean(KEY_SCHEDULED_SIGN_IN_AUTO_ENABLED_ONCE, false)

    fun markScheduledSignInAutoEnabledOnce(context: Context) {
        preferences(context).edit()
            .putBoolean(KEY_SCHEDULED_SIGN_IN_AUTO_ENABLED_ONCE, true)
            .apply()
    }

    fun isAutoExchangeEnabled(context: Context) =
        preferences(context).getBoolean(KEY_AUTO_EXCHANGE_ENABLED, false)

    fun setAutoExchangeEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(KEY_AUTO_EXCHANGE_ENABLED, enabled)
            .apply()
    }

    fun getAutoExchangeSelectedIds(context: Context): List<Int> =
        preferences(context).getString(KEY_AUTO_EXCHANGE_SELECTED_IDS, null)
            ?.split(",")
            ?.mapNotNull { it.toIntOrNull() }
            .orEmpty()

    fun setAutoExchangeSelectedIds(context: Context, ids: List<Int>) {
        preferences(context).edit()
            .putString(KEY_AUTO_EXCHANGE_SELECTED_IDS, ids.distinct().joinToString(","))
            .apply()
    }

    fun getAutoExchangeTargetCount(context: Context, exchangeId: Int): Int {
        if (exchangeId <= 0) return 1
        val json = preferences(context).getString(KEY_AUTO_EXCHANGE_TARGET_COUNTS, null).orEmpty()
        return runCatching { JSONObject(json).optInt(exchangeId.toString(), 1) }
            .getOrDefault(1)
            .coerceAtLeast(1)
    }

    fun setAutoExchangeTargetCount(context: Context, exchangeId: Int, count: Int) {
        if (exchangeId <= 0) return
        val prefs = preferences(context)
        val source = prefs.getString(KEY_AUTO_EXCHANGE_TARGET_COUNTS, null).orEmpty()
        val json = runCatching { JSONObject(source) }.getOrDefault(JSONObject())
        json.put(exchangeId.toString(), count.coerceAtLeast(1))
        prefs.edit()
            .putString(KEY_AUTO_EXCHANGE_TARGET_COUNTS, json.toString())
            .apply()
    }

    fun getAutoExchangeReserveScore(context: Context) =
        preferences(context).getInt(KEY_AUTO_EXCHANGE_RESERVE_SCORE, 0).coerceAtLeast(0)

    fun setAutoExchangeReserveScore(context: Context, score: Int) {
        preferences(context).edit()
            .putInt(KEY_AUTO_EXCHANGE_RESERVE_SCORE, score.coerceAtLeast(0))
            .apply()
    }

    fun getAutoExchangeLastSyncItems(context: Context) =
        preferences(context).getString(KEY_AUTO_EXCHANGE_LAST_SYNC_ITEMS, null).orEmpty()

    fun setAutoExchangeLastSyncItems(context: Context, itemsJson: String) {
        preferences(context).edit()
            .putString(KEY_AUTO_EXCHANGE_LAST_SYNC_ITEMS, itemsJson)
            .putLong(KEY_AUTO_EXCHANGE_LAST_SYNC_TIME, System.currentTimeMillis())
            .apply()
    }

    fun getAutoExchangeLastSyncTime(context: Context) =
        preferences(context).getLong(KEY_AUTO_EXCHANGE_LAST_SYNC_TIME, 0L)

    fun isFeedPreloadEnabled(context: Context) =
        preferences(context).getBoolean(KEY_FEED_PRELOAD, true)

    fun setFeedPreloadEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_FEED_PRELOAD, enabled).apply()
    }

    fun getFeedPreloadScreens(context: Context) =
        preferences(context).getInt(KEY_FEED_PRELOAD_SCREENS, 1).coerceIn(1, 10)

    fun setFeedPreloadScreens(context: Context, screens: Int) {
        preferences(context).edit()
            .putInt(KEY_FEED_PRELOAD_SCREENS, screens.coerceIn(1, 10))
            .apply()
    }

    fun isMobileDataWarningEnabled(context: Context) =
        preferences(context).getBoolean(KEY_MOBILE_DATA_WARNING, true)

    fun setMobileDataWarningEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_MOBILE_DATA_WARNING, enabled).apply()
    }

    fun isUseSystemProxyEnabled(context: Context) =
        preferences(context).getBoolean(KEY_USE_SYSTEM_PROXY, false)

    fun setUseSystemProxyEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_USE_SYSTEM_PROXY, enabled).apply()
    }

    fun getDarkMode(context: Context) =
        preferences(context).getInt(KEY_DARK_MODE, DARK_MODE_FOLLOW_SYSTEM)
            .coerceIn(DARK_MODE_FOLLOW_SYSTEM, DARK_MODE_ON)

    fun setDarkMode(context: Context, mode: Int) {
        preferences(context).edit()
            .putInt(KEY_DARK_MODE, mode.coerceIn(DARK_MODE_FOLLOW_SYSTEM, DARK_MODE_ON))
            .apply()
    }

    fun getPostImageDimming(context: Context) =
        preferences(context).getInt(KEY_POST_IMAGE_DIMMING, 36).coerceIn(0, 100)

    fun setPostImageDimming(context: Context, strength: Int) {
        preferences(context).edit().putInt(KEY_POST_IMAGE_DIMMING, strength.coerceIn(0, 100)).apply()
    }

    fun isSplashAnimationEnabled(context: Context) =
        preferences(context).getBoolean(KEY_SPLASH_ANIMATION, true)

    fun setSplashAnimationEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(KEY_SPLASH_ANIMATION, enabled)
            .apply()
    }

    fun isFloatingBottomMenuEnabled(context: Context) =
        preferences(context).getBoolean(KEY_FLOATING_BOTTOM_MENU, true)

    fun areCommunityNotificationsEnabled(context: Context) =
        preferences(context).getBoolean(KEY_COMMUNITY_NOTIFICATIONS, false)

    fun isCommunityMessageDedupeEnabled(context: Context) =
        preferences(context).getBoolean(KEY_COMMUNITY_MESSAGE_DEDUPE, false)

    fun setCommunityMessageDedupeEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_COMMUNITY_MESSAGE_DEDUPE, enabled).apply()
    }

    fun isCommunityBackgroundEnabled(context: Context) =
        preferences(context).getBoolean(KEY_COMMUNITY_BACKGROUND, false)

    fun setCommunityBackgroundEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_COMMUNITY_BACKGROUND, enabled).apply()
    }

    fun getCommunityRefreshMinutes(context: Context) =
        preferences(context).getInt(KEY_COMMUNITY_INTERVAL, 60)
            .coerceIn(COMMUNITY_REFRESH_MIN_MINUTES, COMMUNITY_REFRESH_MAX_MINUTES)

    fun setCommunityRefreshMinutes(context: Context, minutes: Int) {
        require(minutes in COMMUNITY_REFRESH_MIN_MINUTES..COMMUNITY_REFRESH_MAX_MINUTES)
        preferences(context).edit().putInt(KEY_COMMUNITY_INTERVAL, minutes).apply()
    }

    fun isCommunityForegroundEnabled(context: Context) =
        preferences(context).getBoolean(KEY_COMMUNITY_FOREGROUND, true)

    fun setCommunityForegroundEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_COMMUNITY_FOREGROUND, enabled).apply()
    }

    fun getCommunityForegroundMinutes(context: Context) =
        preferences(context).getInt(KEY_COMMUNITY_FOREGROUND_INTERVAL, COMMUNITY_REFRESH_MIN_MINUTES)
            .coerceIn(COMMUNITY_REFRESH_MIN_MINUTES, COMMUNITY_REFRESH_MAX_MINUTES)

    fun setCommunityForegroundMinutes(context: Context, minutes: Int) {
        require(minutes in COMMUNITY_REFRESH_MIN_MINUTES..COMMUNITY_REFRESH_MAX_MINUTES)
        preferences(context).edit().putInt(KEY_COMMUNITY_FOREGROUND_INTERVAL, minutes).apply()
    }

    fun isCommunityBannerTypeEnabled(context: Context, type: CommunityMessageType) =
        preferences(context).getInt(KEY_COMMUNITY_BANNER_TYPES, 0) and type.flag != 0

    fun setCommunityBannerTypeEnabled(context: Context, type: CommunityMessageType, enabled: Boolean) {
        val prefs = preferences(context)
        val previous = prefs.getInt(KEY_COMMUNITY_BANNER_TYPES, 0)
        val updated = if (enabled) previous or type.flag else previous and type.flag.inv()
        prefs.edit().putInt(KEY_COMMUNITY_BANNER_TYPES, updated).apply()
    }

    fun setCommunityNotificationsEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_COMMUNITY_NOTIFICATIONS, enabled).apply()
    }

    fun isCommunityNotificationTypeEnabled(context: Context, type: CommunityMessageType) =
        preferences(context).getInt(KEY_COMMUNITY_NOTIFICATION_TYPES, -1) and type.flag != 0

    fun setCommunityNotificationTypeEnabled(context: Context, type: CommunityMessageType, enabled: Boolean) {
        val prefs = preferences(context)
        val previous = prefs.getInt(KEY_COMMUNITY_NOTIFICATION_TYPES, -1)
        val updated = if (enabled) previous or type.flag else previous and type.flag.inv()
        prefs.edit().putInt(KEY_COMMUNITY_NOTIFICATION_TYPES, updated).apply()
    }

    fun setFloatingBottomMenuEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_FLOATING_BOTTOM_MENU, enabled).apply()
    }

    fun isShakeFeedbackEnabled(context: Context) =
        preferences(context).getBoolean(KEY_SHAKE_FEEDBACK, true)

    fun setShakeFeedbackEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_SHAKE_FEEDBACK, enabled).apply()
    }

    fun isFeedbackLogEnabled(context: Context): Boolean =
        preferences(context).getBoolean(KEY_FEEDBACK_LOG, true)

    fun setFeedbackLogEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_FEEDBACK_LOG, enabled).apply()
        if (!enabled) FeedbackLog.clear()
    }

    fun isBottomMenuSlideEnabled(context: Context) =
        preferences(context).getBoolean(KEY_BOTTOM_MENU_SLIDE, false)

    fun setBottomMenuSlideEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_BOTTOM_MENU_SLIDE, enabled).apply()
    }

    fun isBottomMenuGlassEnabled(context: Context) =
        preferences(context).getBoolean(KEY_BOTTOM_MENU_GLASS, false)

    fun isTabletMenuOnRight(context: Context) =
        preferences(context).getBoolean(KEY_TABLET_MENU_RIGHT, false)

    fun setTabletMenuOnRight(context: Context, right: Boolean) {
        preferences(context).edit().putBoolean(KEY_TABLET_MENU_RIGHT, right).apply()
    }

    fun setBottomMenuGlassEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_BOTTOM_MENU_GLASS, enabled).apply()
    }

    fun usesDiffusionThreadAnimation(context: Context): Boolean =
        preferences(context).getBoolean("thread_animation_diffusion", false)

    fun setDiffusionThreadAnimation(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean("thread_animation_diffusion", enabled).apply()
    }

    fun isParallelBrowsingEnabled(context: Context) =
        preferences(context).getBoolean(KEY_PARALLEL_BROWSING, true)

    fun getHomeFeedRetentionMinutes(context: Context): Int =
        preferences(context).getInt(KEY_HOME_FEED_RETENTION, 2).coerceIn(0, HOME_FEED_RETENTION_MAX_MINUTES)

    fun setHomeFeedRetentionMinutes(context: Context, minutes: Int) {
        preferences(context).edit()
            .putInt(KEY_HOME_FEED_RETENTION, minutes.coerceIn(0, HOME_FEED_RETENTION_MAX_MINUTES))
            .apply()
    }

    fun setParallelBrowsingEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(KEY_PARALLEL_BROWSING, enabled)
            .apply()
    }

    fun getAccentColorMode(context: Context) =
        preferences(context).getInt(KEY_ACCENT_COLOR_MODE, ACCENT_COLOR_DEFAULT)
            .coerceIn(ACCENT_COLOR_DEFAULT, ACCENT_COLOR_RGB)

    fun getAccentColor(context: Context) =
        preferences(context).getInt(KEY_ACCENT_COLOR, AppAccentColor.DEFAULT_COLOR)

    fun setDefaultAccentColor(context: Context) {
        preferences(context).edit()
            .putInt(KEY_ACCENT_COLOR_MODE, ACCENT_COLOR_DEFAULT)
            .putInt(KEY_ACCENT_COLOR, AppAccentColor.DEFAULT_COLOR)
            .apply()
    }

    fun setCustomAccentColor(context: Context, mode: Int, color: Int) {
        preferences(context).edit()
            .putInt(KEY_ACCENT_COLOR_MODE, mode.coerceIn(ACCENT_COLOR_WHEEL, ACCENT_COLOR_RGB))
            .putInt(KEY_ACCENT_COLOR, AppAccentColor.normalizeColor(color))
            .apply()
    }

    fun isEnhancedLikeInteractionEnabled(context: Context) =
        preferences(context).getBoolean(KEY_ENHANCED_LIKE_INTERACTION, false)

    fun setEnhancedLikeInteractionEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(KEY_ENHANCED_LIKE_INTERACTION, enabled).apply()
    }

    fun getLikeEffect(context: Context) =
        preferences(context).getString(KEY_LIKE_EFFECT, LikeEffectAssets.DEFAULT_ID)
            ?: LikeEffectAssets.DEFAULT_ID

    fun setLikeEffect(context: Context, effectId: String) {
        preferences(context).edit().putString(KEY_LIKE_EFFECT, effectId).apply()
    }

    fun getLikeEffectDurationSeconds(context: Context) =
        preferences(context).getInt(KEY_LIKE_EFFECT_DURATION_SECONDS, 2).coerceIn(1, 10)

    fun setLikeEffectDurationSeconds(context: Context, seconds: Int) {
        preferences(context).edit()
            .putInt(KEY_LIKE_EFFECT_DURATION_SECONDS, seconds.coerceIn(1, 10))
            .apply()
    }

    fun getLikeEffectSizeMultiplier(context: Context) =
        preferences(context).getFloat(KEY_LIKE_EFFECT_SIZE_MULTIPLIER, 1.5f)
            .coerceIn(1f, 5f)

    fun setLikeEffectSizeMultiplier(context: Context, multiplier: Float) {
        val halfStepValue = (multiplier * 2).toInt().coerceIn(2, 10) / 2f
        preferences(context).edit()
            .putFloat(KEY_LIKE_EFFECT_SIZE_MULTIPLIER, halfStepValue)
            .apply()
    }

    fun isLikeEffectOnUnlikeEnabled(context: Context) =
        preferences(context).getBoolean(KEY_LIKE_EFFECT_ON_UNLIKE, false)

    fun setLikeEffectOnUnlikeEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(KEY_LIKE_EFFECT_ON_UNLIKE, enabled)
            .apply()
    }

    fun isDeviceSecurityCheckEnabled(context: Context) =
        preferences(context).getBoolean(KEY_DEVICE_SECURITY_CHECK, true)

    fun setDeviceSecurityCheckEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(KEY_DEVICE_SECURITY_CHECK, enabled)
            .apply()
    }

    fun isStartupUpdateCheckEnabled(context: Context) =
        preferences(context).getBoolean(KEY_STARTUP_UPDATE_CHECK, false)

    fun setStartupUpdateCheckEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(KEY_STARTUP_UPDATE_CHECK, enabled)
            .apply()
    }

    fun getStartupUpdateChecksPerDay(context: Context) =
        preferences(context).getInt(KEY_STARTUP_UPDATE_CHECKS_PER_DAY, 1).coerceIn(1, 3)

    fun setStartupUpdateChecksPerDay(context: Context, count: Int) {
        preferences(context).edit()
            .putInt(KEY_STARTUP_UPDATE_CHECKS_PER_DAY, count.coerceIn(1, 3))
            .apply()
    }

    fun getUpdateDownloadMode(context: Context) =
        preferences(context).getInt(KEY_UPDATE_DOWNLOAD_MODE, UPDATE_DOWNLOAD_MODE_BUILT_IN)
            .coerceIn(UPDATE_DOWNLOAD_MODE_BUILT_IN, UPDATE_DOWNLOAD_MODE_BROWSER)

    fun setUpdateDownloadMode(context: Context, mode: Int) {
        preferences(context).edit()
            .putInt(
                KEY_UPDATE_DOWNLOAD_MODE,
                mode.coerceIn(UPDATE_DOWNLOAD_MODE_BUILT_IN, UPDATE_DOWNLOAD_MODE_BROWSER)
            )
            .apply()
    }

    fun canConsumeStartupUpdateCheck(context: Context): Boolean {
        val prefs = preferences(context)
        val today = todayKey()
        val savedDate = prefs.getString(KEY_STARTUP_UPDATE_CHECK_DATE, null)
        val currentCount = if (savedDate == today) {
            prefs.getInt(KEY_STARTUP_UPDATE_CHECK_COUNT, 0)
        } else {
            0
        }
        return currentCount < getStartupUpdateChecksPerDay(context)
    }

    fun consumeStartupUpdateCheck(context: Context): Boolean {
        if (consumeRemindUpdateNextStartup(context)) return true
        if (!canConsumeStartupUpdateCheck(context)) return false
        val prefs = preferences(context)
        val today = todayKey()
        val savedDate = prefs.getString(KEY_STARTUP_UPDATE_CHECK_DATE, null)
        val currentCount = if (savedDate == today) {
            prefs.getInt(KEY_STARTUP_UPDATE_CHECK_COUNT, 0)
        } else {
            0
        }
        prefs.edit()
            .putString(KEY_STARTUP_UPDATE_CHECK_DATE, today)
            .putInt(KEY_STARTUP_UPDATE_CHECK_COUNT, currentCount + 1)
            .apply()
        return true
    }

    fun getIgnoredUpdateVersionCode(context: Context) =
        preferences(context).getInt(KEY_IGNORED_UPDATE_VERSION_CODE, 0)

    fun setIgnoredUpdateVersionCode(context: Context, versionCode: Int) {
        preferences(context).edit()
            .putInt(KEY_IGNORED_UPDATE_VERSION_CODE, versionCode.coerceAtLeast(0))
            .apply()
    }

    fun remindUpdateNextStartup(context: Context, versionCode: Int) {
        preferences(context).edit()
            .putInt(KEY_REMIND_UPDATE_NEXT_STARTUP_VERSION_CODE, versionCode.coerceAtLeast(0))
            .apply()
    }

    private fun consumeRemindUpdateNextStartup(context: Context): Boolean {
        val prefs = preferences(context)
        val versionCode = prefs.getInt(KEY_REMIND_UPDATE_NEXT_STARTUP_VERSION_CODE, 0)
        if (versionCode <= 0) return false
        prefs.edit()
            .remove(KEY_REMIND_UPDATE_NEXT_STARTUP_VERSION_CODE)
            .apply()
        return true
    }

    private fun todayKey(): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
}

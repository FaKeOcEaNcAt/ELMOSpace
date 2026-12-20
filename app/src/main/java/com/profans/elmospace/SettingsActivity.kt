package com.profans.elmospace

import android.Manifest
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.Dialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.content.Intent
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.LinearInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.animation.addListener
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnNextLayout
import androidx.lifecycle.Lifecycle
import java.util.Locale

class SettingsActivity : ComponentActivity() {
    internal fun shakeFeedbackScreenLabel(): String = getString(currentSettingsPage.titleRes)

    private lateinit var settingsTitle: TextView
    private lateinit var settingsContent: LinearLayout
    private lateinit var settingsContentScroll: ScrollView
    private var settingsSidebarScroll: ScrollView? = null
    private var categoryScrollY = 0
    private val settingsPages = mutableMapOf<SettingsPage, View>()
    private val settingsHelp by lazy { SettingsHelpBubble(this) }
    private var currentSettingsPage = SettingsPage.CATEGORIES
    private var settingsPageTransitionRunning = false
    private var useSettingsSidebar = false
    private lateinit var scheduledSwitch: Switch
    private lateinit var timeRow: LinearLayout
    private lateinit var timeValue: TextView
    private lateinit var autoExchangeRow: LinearLayout
    private lateinit var autoExchangeSwitch: Switch
    private lateinit var autoExchangeDivider: View
    private lateinit var autoExchangeResourceRow: LinearLayout
    private lateinit var autoExchangeResourceDivider: View
    private lateinit var autoExchangeReserveRow: LinearLayout
    private lateinit var autoExchangeReserveDivider: View
    private lateinit var autoExchangeReserveValue: TextView
    private lateinit var cacheSizeValue: TextView
    private lateinit var storageSpaceValue: TextView
    private lateinit var storageSpaceProgress: ProgressBar
    private lateinit var preloadScreensRow: LinearLayout
    private lateinit var preloadScreensValue: TextView
    private lateinit var darkModeValue: TextView
    private lateinit var accentColorRow: View
    private lateinit var accentColorSwatch: View
    private lateinit var accentColorName: TextView
    private lateinit var accentColorValue: TextView
    private lateinit var accentCustomContainer: LinearLayout
    private lateinit var accentColorWheel: AccentColorWheelView
    private lateinit var accentHexContainer: LinearLayout
    private lateinit var accentHexInput: EditText
    private lateinit var accentHexConfirm: TextView
    private lateinit var accentRgbContainer: LinearLayout
    private lateinit var accentRgbConfirm: TextView
    private lateinit var accentRedSeek: SeekBar
    private lateinit var accentGreenSeek: SeekBar
    private lateinit var accentBlueSeek: SeekBar
    private lateinit var accentRedInput: EditText
    private lateinit var accentGreenInput: EditText
    private lateinit var accentBlueInput: EditText
    private lateinit var likeEffectRow: LinearLayout
    private lateinit var likeEffectDivider: View
    private lateinit var likeEffectManagerRow: LinearLayout
    private lateinit var likeEffectManagerDivider: View
    private lateinit var likeEffectOnUnlikeRow: LinearLayout
    private lateinit var likeEffectOnUnlikeDivider: View
    private lateinit var likeEffectValue: TextView
    private lateinit var likeEffectDurationDivider: View
    private lateinit var likeEffectDurationRow: LinearLayout
    private lateinit var likeEffectDurationValue: TextView
    private lateinit var likeEffectSizeDivider: View
    private lateinit var likeEffectSizeRow: LinearLayout
    private lateinit var likeEffectSizeValue: TextView
    private lateinit var likeEffectPreviewDivider: View
    private lateinit var likeEffectPreviewRow: LinearLayout
    private lateinit var likeEffectPreviewButton: ImageView
    private lateinit var notificationPermissionStatus: TextView
    private lateinit var exactAlarmPermissionStatus: TextView
    private lateinit var cameraPermissionStatus: TextView
    private lateinit var locationPermissionStatus: TextView
    private lateinit var startupUpdateCheckSwitch: Switch
    private lateinit var startupUpdateCheckFrequencyRow: LinearLayout
    private lateinit var startupUpdateCheckFrequencyValue: TextView
    private lateinit var updateDownloadModeValue: TextView
    private var runTestAfterNotificationPermission = false
    private var updatingAccentControls = false
    private var lastAppliedAccentColor: Int? = null
    private val themeFade by lazy { ThemeFade(this) }
    private var pendingThemeCover: Int? = null
    private var browseDataProgressDialog: AlertDialog? = null
    private var browseDataProgressText: TextView? = null
    private var browseDataProgressBar: ProgressBar? = null
    private val consumedBrowseDataEventIds = mutableSetOf<Long>()
    private val browseDataTaskListener: (BrowsingHistoryDataTaskManager.State) -> Unit = {
        handleBrowseDataTaskState(it)
    }
    private val likeEffectPreviewHandler = Handler(Looper.getMainLooper())
    private var likeEffectPreviewRunning = false
    private val likeEffectPreviewRunnable = object : Runnable {
        override fun run() {
            if (!likeEffectPreviewRunning) return
            spawnLikeEffectPreview()
            likeEffectPreviewHandler.postDelayed(this, LIKE_EFFECT_PREVIEW_INTERVAL_MS)
        }
    }

    private data class SettingsCategoryDefinition(
        val rowId: Int,
        val page: SettingsPage
    )

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && AppPreferences.isCommunityBackgroundEnabled(this)) {
            CommunityRefreshJob.reconfigure(this)
        }
        if (runTestAfterNotificationPermission) {
            runTestAfterNotificationPermission = false
            if (granted) {
                startTestScheduledSignIn()
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppTheme.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowLayout.lockPhonePortrait(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_settings)
        if (savedInstanceState?.containsKey(KEY_THEME_COVER) == true && ThemeFade.enabled(this)) {
            themeFade.showCover(savedInstanceState.getInt(KEY_THEME_COVER))
            themeFade.revealAfterLayout()
        }
        applyInsets()

        settingsTitle = findViewById(R.id.settingsTitle)
        settingsContent = findViewById(R.id.settingsContent)
        settingsContentScroll = findViewById(R.id.settingsContentScroll)
        // This ScrollView is shared by every page; only the category offset is restored.
        settingsContentScroll.isSaveEnabled = false
        applyTabletContentWidthWhenReady()
        initializeSettingsPages()
        configureSettingsSidebar()

        scheduledSwitch = findViewById(R.id.scheduledSignSwitch)
        timeRow = findViewById(R.id.timeRow)
        timeValue = findViewById(R.id.timeValue)
        autoExchangeRow = findViewById(R.id.autoExchangeRow)
        autoExchangeSwitch = findViewById(R.id.autoExchangeSwitch)
        autoExchangeDivider = findViewById(R.id.autoExchangeDivider)
        autoExchangeResourceRow = findViewById(R.id.autoExchangeResourceRow)
        autoExchangeResourceDivider = findViewById(R.id.autoExchangeResourceDivider)
        autoExchangeReserveRow = findViewById(R.id.autoExchangeReserveRow)
        autoExchangeReserveDivider = findViewById(R.id.autoExchangeReserveDivider)
        autoExchangeReserveValue = findViewById(R.id.autoExchangeReserveValue)
        cacheSizeValue = findViewById(R.id.cacheSizeValue)
        storageSpaceValue = findViewById(R.id.storageSpaceValue)
        storageSpaceProgress = findViewById(R.id.storageSpaceProgress)
        preloadScreensRow = findViewById(R.id.preloadScreensRow)
        preloadScreensValue = findViewById(R.id.preloadScreensValue)
        darkModeValue = findViewById(R.id.darkModeValue)
        accentColorRow = findViewById(R.id.accentColorRow)
        accentColorSwatch = findViewById(R.id.accentColorSwatch)
        accentColorName = findViewById(R.id.accentColorName)
        accentColorValue = findViewById(R.id.accentColorValue)
        accentCustomContainer = findViewById(R.id.accentCustomContainer)
        accentColorWheel = findViewById(R.id.accentColorWheel)
        accentHexContainer = findViewById(R.id.accentHexContainer)
        accentHexInput = findViewById(R.id.accentHexInput)
        accentHexConfirm = findViewById(R.id.accentHexConfirm)
        accentRgbContainer = findViewById(R.id.accentRgbContainer)
        accentRgbConfirm = findViewById(R.id.accentRgbConfirm)
        accentRedSeek = findViewById(R.id.accentRedSeek)
        accentGreenSeek = findViewById(R.id.accentGreenSeek)
        accentBlueSeek = findViewById(R.id.accentBlueSeek)
        accentRedInput = findViewById(R.id.accentRedInput)
        accentGreenInput = findViewById(R.id.accentGreenInput)
        accentBlueInput = findViewById(R.id.accentBlueInput)
        likeEffectRow = findViewById(R.id.likeEffectRow)
        likeEffectDivider = findViewById(R.id.likeEffectDivider)
        likeEffectManagerRow = findViewById(R.id.likeEffectManagerRow)
        likeEffectManagerDivider = findViewById(R.id.likeEffectManagerDivider)
        likeEffectOnUnlikeRow = findViewById(R.id.likeEffectOnUnlikeRow)
        likeEffectOnUnlikeDivider = findViewById(R.id.likeEffectOnUnlikeDivider)
        likeEffectValue = findViewById(R.id.likeEffectValue)
        likeEffectDurationDivider = findViewById(R.id.likeEffectDurationDivider)
        likeEffectDurationRow = findViewById(R.id.likeEffectDurationRow)
        likeEffectDurationValue = findViewById(R.id.likeEffectDurationValue)
        likeEffectSizeDivider = findViewById(R.id.likeEffectSizeDivider)
        likeEffectSizeRow = findViewById(R.id.likeEffectSizeRow)
        likeEffectSizeValue = findViewById(R.id.likeEffectSizeValue)
        likeEffectPreviewDivider = findViewById(R.id.likeEffectPreviewDivider)
        likeEffectPreviewRow = findViewById(R.id.likeEffectPreviewRow)
        likeEffectPreviewButton = findViewById(R.id.likeEffectPreviewButton)
        notificationPermissionStatus = findViewById(R.id.notificationPermissionStatus)
        exactAlarmPermissionStatus = findViewById(R.id.exactAlarmPermissionStatus)
        cameraPermissionStatus = findViewById(R.id.cameraPermissionStatus)
        locationPermissionStatus = findViewById(R.id.locationPermissionStatus)
        startupUpdateCheckSwitch = findViewById(R.id.startupUpdateCheckSwitch)
        startupUpdateCheckFrequencyRow = findViewById(R.id.startupUpdateCheckFrequencyRow)
        startupUpdateCheckFrequencyValue = findViewById(R.id.startupUpdateCheckFrequencyValue)
        updateDownloadModeValue = findViewById(R.id.updateDownloadModeValue)

        findViewById<View>(R.id.settingsBack).setOnClickListener { handleSettingsBack() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleSettingsBack()
        })

        bindSettingsCategoryNavigation()
        bindCommunityNotificationSettings()
        findViewById<View>(R.id.privacyRow).setOnClickListener { openOfficialPath("/m/priSet") }
        findViewById<View>(R.id.feedbackRow).setOnClickListener { openOfficialPath("/m/feedback") }
        findViewById<View>(R.id.appFeedbackCategoryRow).setOnClickListener { openAppFeedback() }
        findViewById<View>(R.id.logoutRow).setOnClickListener {
            openOfficialPath("/m/set", allowOfficialSettings = true)
        }
        findViewById<View>(R.id.aboutGithubRepoRow).setOnClickListener {
            openExternalUrl(AppUpdateManager.GITHUB_REPO_URL)
        }
        findViewById<View>(R.id.aboutGithubReleasesRow).setOnClickListener {
            openExternalUrl(AppUpdateManager.GITHUB_RELEASES_URL)
        }
        findViewById<TextView>(R.id.aboutShareAppRow).apply {
            setOnClickListener { copyAppShareText(this) }
        }
        findViewById<View>(R.id.aboutGithubIssuesRow).setOnClickListener {
            openAppFeedback()
        }
        findViewById<View>(R.id.aboutAuthorBilibiliRow).setOnClickListener {
            openExternalUrl(AUTHOR_BILIBILI_URL)
        }
        findViewById<View>(R.id.aboutOpenSourceRow).setOnClickListener {
            showOpenSourceNotices()
        }
        findViewById<View>(R.id.officialStoreRow).setOnClickListener {
            openOfficialStore()
        }
        findViewById<View>(R.id.officialGf2WebsiteRow).setOnClickListener {
            openExternalUrl(OFFICIAL_GF2_WEBSITE_URL)
        }
        findViewById<View>(R.id.officialSteamGfRow).setOnClickListener {
            openSteamGame(STEAM_GIRLS_FRONTLINE_APP_ID)
        }
        findViewById<View>(R.id.officialSteamGf2Row).setOnClickListener {
            openSteamGame(STEAM_GIRLS_FRONTLINE_2_APP_ID)
        }
        findViewById<View>(R.id.officialBilibiliGfRow).setOnClickListener {
            openBilibiliUser(OFFICIAL_BILIBILI_GF_UID)
        }
        findViewById<View>(R.id.officialBilibiliGf2Row).setOnClickListener {
            openBilibiliUser(OFFICIAL_BILIBILI_GF2_UID)
        }
        findViewById<View>(R.id.officialWeiboGfRow).setOnClickListener {
            openWeiboUser(OFFICIAL_WEIBO_GF_UID)
        }
        findViewById<View>(R.id.officialWeiboGf2Row).setOnClickListener {
            openWeiboUser(OFFICIAL_WEIBO_GF2_UID)
        }
        findViewById<View>(R.id.officialWechatGfRow).setOnClickListener {
            copyWechatAccountAndOpen(R.string.official_wechat_gf_search_name)
        }
        findViewById<View>(R.id.officialWechatGf2Row).setOnClickListener {
            copyWechatAccountAndOpen(R.string.official_wechat_gf2_search_name)
        }
        findViewById<View>(R.id.aboutVersionValue).setOnClickListener {
            val copied = copyText(getString(R.string.version_display))
            Toast.makeText(this, if (copied) R.string.about_version_copied
                else R.string.settings_copy_failed, Toast.LENGTH_SHORT).show()
        }

        val deviceSecurityCheckSwitch = findViewById<Switch>(R.id.deviceSecurityCheckSwitch)
        deviceSecurityCheckSwitch.isChecked =
            AppPreferences.isDeviceSecurityCheckEnabled(this)
        deviceSecurityCheckSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setDeviceSecurityCheckEnabled(this, checked)
        }
        findViewById<View>(R.id.deviceSecurityCheckRow).setOnClickListener {
            deviceSecurityCheckSwitch.isChecked = !deviceSecurityCheckSwitch.isChecked
        }
        credentialTarget = savedInstanceState?.takeIf { it.containsKey("unlockTarget") }
            ?.getBoolean("unlockTarget")
        configureSecurityControls()

        val autoSignSwitch = findViewById<Switch>(R.id.autoSignSwitch)
        autoSignSwitch.isChecked = AppPreferences.isAutoSignInEnabled(this)
        autoSignSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setAutoSignInEnabled(this, checked)
        }
        findViewById<View>(R.id.autoSignRow).setOnClickListener {
            autoSignSwitch.isChecked = !autoSignSwitch.isChecked
        }

        val signRefreshSwitch = findViewById<Switch>(R.id.signRefreshSwitch)
        signRefreshSwitch.isChecked = AppPreferences.isRefreshHomeAfterSignInEnabled(this)
        signRefreshSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setRefreshHomeAfterSignInEnabled(this, checked)
        }
        findViewById<View>(R.id.signRefreshRow).setOnClickListener {
            signRefreshSwitch.isChecked = !signRefreshSwitch.isChecked
        }

        scheduledSwitch.isChecked = AppPreferences.isScheduledSignInEnabled(this)
        scheduledSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setScheduledSignInEnabled(this, checked)
            updateTimeEnabledState()
            updateAutoExchangeVisibility()
            if (checked) {
                if (!SignInScheduler.scheduleNext(this)) {
                    showExactAlarmPermissionDialogIfNeeded()
                }
                showNotificationPermissionDialogIfNeeded()
            } else {
                SignInScheduler.cancel(this)
            }
        }
        findViewById<View>(R.id.scheduledSignRow).setOnClickListener {
            scheduledSwitch.isChecked = !scheduledSwitch.isChecked
        }

        timeRow.setOnClickListener { showTimePicker() }
        autoExchangeSwitch.isChecked = AppPreferences.isAutoExchangeEnabled(this)
        autoExchangeSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setAutoExchangeEnabled(this, checked)
            updateAutoExchangeVisibility()
        }
        autoExchangeRow.setOnClickListener {
            autoExchangeSwitch.isChecked = !autoExchangeSwitch.isChecked
        }
        autoExchangeResourceRow.setOnClickListener { openAutoExchangeResources() }
        autoExchangeReserveRow.setOnClickListener { showAutoExchangeReserveInput() }
        findViewById<View>(R.id.testScheduledSignRow).setOnClickListener {
            testScheduledSignIn()
        }

        val useSystemProxySwitch = findViewById<Switch>(R.id.useSystemProxySwitch)
        useSystemProxySwitch.isChecked = AppPreferences.isUseSystemProxyEnabled(this)
        useSystemProxySwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setUseSystemProxyEnabled(this, checked)
            AppNetworkProxy.applyWebViewProxyPolicy(this)
            if (!AppNetworkProxy.isWebViewProxyOverrideSupported()) {
                Toast.makeText(
                    this,
                    R.string.use_system_proxy_legacy_notice,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        findViewById<View>(R.id.useSystemProxyRow).setOnClickListener {
            useSystemProxySwitch.isChecked = !useSystemProxySwitch.isChecked
        }

        val mobileDataWarningSwitch = findViewById<Switch>(R.id.mobileDataWarningSwitch)
        mobileDataWarningSwitch.isChecked = AppPreferences.isMobileDataWarningEnabled(this)
        mobileDataWarningSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setMobileDataWarningEnabled(this, checked)
        }
        findViewById<View>(R.id.mobileDataWarningRow).setOnClickListener {
            mobileDataWarningSwitch.isChecked = !mobileDataWarningSwitch.isChecked
        }
        findViewById<View>(R.id.mobileDataUsageRow).setOnClickListener {
            openMobileDataUsage()
        }
        findViewById<View>(R.id.notificationPermissionButton).setOnClickListener {
            showPermissionChangeDialog(R.string.permission_notification_impact) {
                openNotificationSettings()
            }
        }
        findViewById<View>(R.id.exactAlarmPermissionButton).setOnClickListener {
            showPermissionChangeDialog(R.string.permission_exact_alarm_impact) {
                openExactAlarmSettings()
            }
        }
        findViewById<View>(R.id.cameraPermissionButton).setOnClickListener {
            showPermissionChangeDialog(R.string.permission_camera_impact) {
                showAppInfoRedirectDialog(R.string.permission_camera_app_info_redirect)
            }
        }
        findViewById<View>(R.id.locationPermissionButton).setOnClickListener {
            showPermissionChangeDialog(R.string.permission_location_impact) {
                showAppInfoRedirectDialog(R.string.permission_location_app_info_redirect)
            }
        }
        findViewById<View>(R.id.powerPolicyButton).setOnClickListener {
            openAppSystemSettings()
        }

        val preloadSwitch = findViewById<Switch>(R.id.feedPreloadSwitch)
        preloadSwitch.isChecked = AppPreferences.isFeedPreloadEnabled(this)
        preloadSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setFeedPreloadEnabled(this, checked)
            updatePreloadEnabledState(checked)
        }
        findViewById<View>(R.id.feedPreloadRow).setOnClickListener {
            preloadSwitch.isChecked = !preloadSwitch.isChecked
        }
        preloadScreensRow.setOnClickListener { showPreloadScreensPicker() }
        findViewById<View>(R.id.darkModeRow).setOnClickListener { showDarkModePicker() }
        bindPostImageDimming()
        bindAccentColorSettings()
        bindBottomMenuSettings()
        val splashAnimationSwitch = findViewById<Switch>(R.id.splashAnimationSwitch)
        splashAnimationSwitch.isChecked = AppPreferences.isSplashAnimationEnabled(this)
        splashAnimationSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setSplashAnimationEnabled(this, checked)
        }
        findViewById<View>(R.id.splashAnimationRow).setOnClickListener {
            splashAnimationSwitch.isChecked = !splashAnimationSwitch.isChecked
        }
        val parallelBrowsingSwitch = findViewById<Switch>(R.id.parallelBrowsingSwitch)
        val parallelBrowsingRow = findViewById<View>(R.id.parallelBrowsingRow)
        val supportsParallelBrowsing = WindowLayout.isTabletDevice(this)
        parallelBrowsingSwitch.isChecked = AppPreferences.isParallelBrowsingEnabled(this)
        parallelBrowsingSwitch.isEnabled = supportsParallelBrowsing
        parallelBrowsingSwitch.isClickable = supportsParallelBrowsing
        parallelBrowsingSwitch.setOnCheckedChangeListener { _, checked ->
            if (supportsParallelBrowsing) {
                AppPreferences.setParallelBrowsingEnabled(this, checked)
            }
        }
        parallelBrowsingRow.alpha = if (supportsParallelBrowsing) 1f else 0.45f
        parallelBrowsingRow.setOnClickListener {
            if (supportsParallelBrowsing) {
                parallelBrowsingSwitch.isChecked = !parallelBrowsingSwitch.isChecked
            } else {
                showParallelBrowsingUnavailableDialog()
            }
        }
        val enhancedLikeSwitch = findViewById<Switch>(R.id.enhancedLikeSwitch)
        enhancedLikeSwitch.isChecked = AppPreferences.isEnhancedLikeInteractionEnabled(this)
        enhancedLikeSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setEnhancedLikeInteractionEnabled(this, checked)
            updateLikeEffectVisibility(checked)
        }
        findViewById<View>(R.id.enhancedLikeRow).setOnClickListener {
            enhancedLikeSwitch.isChecked = !enhancedLikeSwitch.isChecked
        }
        val likeEffectOnUnlikeSwitch = findViewById<Switch>(R.id.likeEffectOnUnlikeSwitch)
        likeEffectOnUnlikeSwitch.isChecked =
            AppPreferences.isLikeEffectOnUnlikeEnabled(this)
        likeEffectOnUnlikeSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setLikeEffectOnUnlikeEnabled(this, checked)
        }
        likeEffectOnUnlikeRow.setOnClickListener {
            likeEffectOnUnlikeSwitch.isChecked = !likeEffectOnUnlikeSwitch.isChecked
        }
        likeEffectRow.setOnClickListener { showLikeEffectPicker() }
        likeEffectManagerRow.setOnClickListener { openLikeEffectManager() }
        likeEffectDurationRow.setOnClickListener { showLikeEffectDurationPicker() }
        likeEffectSizeRow.setOnClickListener { showLikeEffectSizePicker() }
        likeEffectPreviewRow.setOnClickListener { toggleLikeEffectPreview() }
        likeEffectPreviewButton.setOnClickListener { toggleLikeEffectPreview() }
        startupUpdateCheckSwitch.isChecked = AppPreferences.isStartupUpdateCheckEnabled(this)
        startupUpdateCheckSwitch.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setStartupUpdateCheckEnabled(this, checked)
            updateStartupUpdateCheckUi()
        }
        findViewById<View>(R.id.startupUpdateCheckRow).setOnClickListener {
            startupUpdateCheckSwitch.isChecked = !startupUpdateCheckSwitch.isChecked
        }
        startupUpdateCheckFrequencyRow.setOnClickListener {
            showStartupUpdateCheckFrequencyPicker()
        }
        findViewById<View>(R.id.updateDownloadModeRow).setOnClickListener {
            showUpdateDownloadModePicker()
        }
        findViewById<View>(R.id.checkUpdateRow).setOnClickListener {
            checkUpdateManually()
        }
        findViewById<View>(R.id.reinstallCurrentVersionRow).setOnClickListener {
            AppUpdateUi.reinstallCurrentVersion(this)
        }
        findViewById<View>(R.id.changelogRow).setOnClickListener { openChangelog() }

        findViewById<View>(R.id.clearCacheRow).setOnClickListener { clearWebCache() }
        findViewById<View>(R.id.exportBrowseHistoryRow).setOnClickListener {
            startExportBrowseHistory()
        }
        findViewById<View>(R.id.importBrowseHistoryRow).setOnClickListener {
            importBrowseHistoryLauncher.launch(
                arrayOf("application/zip", "application/octet-stream", "*/*")
            )
        }
        findViewById<View>(R.id.clearBrowseHistoryRow).setOnClickListener {
            confirmClearBrowseHistory()
        }
        updateDisplayedTime()
        updateTimeEnabledState()
        updateAutoExchangeReserveValue()
        updateAutoExchangeVisibility()
        updateDisplayedPreloadScreens()
        updatePreloadEnabledState(preloadSwitch.isChecked)
        updateDarkModeValue()
        updateAccentColorUi()
        updateLikeEffectValue()
        updateLikeEffectDurationValue()
        updateLikeEffectSizeValue()
        updateLikeEffectVisibility(enhancedLikeSwitch.isChecked)
        updateStartupUpdateCheckUi()
        updateUpdateDownloadModeValue()
        updatePermissionStatuses()
        updateCacheSize()
        updateStorageSpace()
        bindSettingsOptionHelp()
        bindThreadAnimationPicker()
        bindHomeFeedRetentionPicker()
        categoryScrollY = (savedInstanceState?.getInt(KEY_CATEGORY_SCROLL_Y)
            ?: intent.getIntExtra(MainActivity.EXTRA_SETTINGS_CATEGORY_SCROLL_Y, 0)).coerceAtLeast(0)
        settingsSidebarScroll?.doOnNextLayout { sidebar -> sidebar.scrollTo(0, categoryScrollY) }
        val restoredPage = savedInstanceState
            ?.getString(KEY_SETTINGS_PAGE)
            ?.let { runCatching { SettingsPage.valueOf(it) }.getOrNull() }
            ?: SettingsPage.CATEGORIES
        showSettingsPageImmediately(restoredPage)
    }

    override fun onStart() {
        super.onStart()
        BrowsingHistoryDataTaskManager.addListener(browseDataTaskListener)
    }

    override fun onStop() {
        settingsHelp.clear()
        if (pendingThemeCover == null) themeFade.clear()
        BrowsingHistoryDataTaskManager.removeListener(browseDataTaskListener)
        browseDataProgressDialog?.dismiss()
        browseDataProgressDialog = null
        browseDataProgressText = null
        browseDataProgressBar = null
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        credentialTarget?.let { outState.putBoolean("unlockTarget", it) }
        outState.putString(KEY_SETTINGS_PAGE, currentSettingsPage.name)
        outState.putInt(KEY_CATEGORY_SCROLL_Y, currentCategoryScrollY())
        pendingThemeCover?.let { outState.putInt(KEY_THEME_COVER, it) }
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        AppUpdateUi.resumePendingInstallIfAllowed(this)
        if (AppPreferences.isScheduledSignInEnabled(this)) {
            SignInScheduler.scheduleNext(this)
        }
        updatePermissionStatuses()
        updateLikeEffectValue()
        if (::autoExchangeSwitch.isInitialized) {
            autoExchangeSwitch.isChecked = AppPreferences.isAutoExchangeEnabled(this)
            updateAutoExchangeReserveValue()
            updateAutoExchangeVisibility()
        }
    }

    private val exportBrowseHistoryLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        uri?.let { BrowsingHistoryDataTaskManager.startExport(this, it) }
    }

    private val importBrowseHistoryLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { BrowsingHistoryDataTaskManager.startPrepareImport(this, it) }
    }

    override fun onPause() {
        super.onPause()
        stopLikeEffectPreview()
        settingsContent.animate().cancel()
        settingsContent.translationX = 0f
        settingsContent.alpha = 1f
        settingsPageTransitionRunning = false
    }

    private fun applyInsets() {
        val root = findViewById<View>(R.id.settingsRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    private fun applyTabletContentWidthWhenReady() {
        if (!WindowLayout.isTabletLayout(this)) return
        settingsContentScroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyTabletContentWidth()
        }
        settingsContentScroll.post { applyTabletContentWidth() }
    }

    private fun applyTabletContentWidth() {
        if (!WindowLayout.isTabletLayout(this)) return
        val maxWidth = resources.getDimensionPixelSize(R.dimen.settings_content_max_width)
        val availableWidth = settingsContentScroll.width -
            settingsContentScroll.paddingStart -
            settingsContentScroll.paddingEnd
        if (maxWidth <= 0 || availableWidth <= 0) return
        val targetWidth = minOf(maxWidth, availableWidth)
        val params = settingsContent.layoutParams as? FrameLayout.LayoutParams ?: return
        if (params.width == targetWidth && params.gravity == android.view.Gravity.CENTER_HORIZONTAL) {
            return
        }
        params.width = targetWidth
        params.gravity = android.view.Gravity.CENTER_HORIZONTAL
        settingsContent.layoutParams = params
    }


    private fun initializeSettingsPages() {
        SettingsPage.values().forEach { page ->
            settingsPages[page] = findViewById(page.viewId)
        }
    }

    private fun configureSettingsSidebar() {
        useSettingsSidebar = WindowLayout.isTabletDevice(this) && WindowLayout.isExpandedLayout(this)
        if (!useSettingsSidebar) return

        val root = settingsContentScroll.parent as LinearLayout
        val categories = settingsPages.getValue(SettingsPage.CATEGORIES)
        settingsContent.removeView(categories)
        val sidebar = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.app_background))
            addView(categories, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        settingsSidebarScroll = sidebar
        val split = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val index = root.indexOfChild(settingsContentScroll)
        root.removeViewAt(index)
        root.addView(split, index, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        val density = resources.displayMetrics.density
        split.addView(sidebar, LinearLayout.LayoutParams(
            (296 * density).toInt(), ViewGroup.LayoutParams.MATCH_PARENT
        ))
        split.addView(View(this).apply {
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.nav_divider))
        }, LinearLayout.LayoutParams(density.toInt().coerceAtLeast(1), ViewGroup.LayoutParams.MATCH_PARENT))
        split.addView(settingsContentScroll, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.MATCH_PARENT, 1f
        ))
    }

    private fun bindSettingsCategoryNavigation() {
        settingsCategoryDefinitions().forEach { category ->
            findViewById<View>(category.rowId).setOnClickListener {
                showSettingsPage(category.page)
            }
        }
    }

    private fun settingsCategoryDefinitions() = listOf(
        SettingsCategoryDefinition(R.id.officialSettingsCategoryRow, SettingsPage.OFFICIAL),
        SettingsCategoryDefinition(R.id.securityCategoryRow, SettingsPage.SECURITY),
        SettingsCategoryDefinition(R.id.signCategoryRow, SettingsPage.SIGN),
        SettingsCategoryDefinition(R.id.displayCategoryRow, SettingsPage.DISPLAY),
        SettingsCategoryDefinition(R.id.interactionCategoryRow, SettingsPage.INTERACTION),
        SettingsCategoryDefinition(R.id.networkCategoryRow, SettingsPage.NETWORK),
        SettingsCategoryDefinition(R.id.notificationCategoryRow, SettingsPage.NOTIFICATIONS),
        SettingsCategoryDefinition(R.id.permissionCategoryRow, SettingsPage.PERMISSION),
        SettingsCategoryDefinition(R.id.powerCategoryRow, SettingsPage.POWER),
        SettingsCategoryDefinition(R.id.storageCategoryRow, SettingsPage.STORAGE),
        SettingsCategoryDefinition(R.id.officialStoreCategoryRow, SettingsPage.OFFICIAL_LINKS),
        SettingsCategoryDefinition(R.id.versionCategoryRow, SettingsPage.VERSION),
        SettingsCategoryDefinition(R.id.aboutCategoryRow, SettingsPage.ABOUT)
    )

    private fun handleSettingsBack() {
        if (settingsHelp.dismiss()) return
        if (settingsPageTransitionRunning) return
        if (useSettingsSidebar || currentSettingsPage == SettingsPage.CATEGORIES) {
            finishWithTransition()
        } else {
            showSettingsPage(SettingsPage.CATEGORIES, forward = false)
        }
    }

    private fun openAppFeedback() = startActivity(Intent(this, FeedbackActivity::class.java))

    private fun bindSettingsOptionHelp() {
        fun help(row: Int, @StringRes vararg description: Int) {
            settingsHelp.bind(findViewById(row), description.joinToString("\n\n") { getString(it) })
        }
        help(R.id.deviceSecurityCheckRow, R.string.device_security_check_summary)
        help(R.id.deviceUnlockRow, R.string.device_unlock_help)
        help(R.id.historyProtectionRow, R.string.history_protection_help)
        help(R.id.autoSignRow, R.string.auto_sign_in_summary)
        help(R.id.signRefreshRow, R.string.sign_refresh_home_summary)
        help(R.id.scheduledSignRow, R.string.scheduled_service_notice)
        help(R.id.timeRow, R.string.sign_in_time_help)
        help(R.id.autoExchangeRow, R.string.auto_exchange_summary)
        help(R.id.autoExchangeResourceRow, R.string.auto_exchange_resources_summary)
        help(R.id.autoExchangeReserveRow, R.string.auto_exchange_reserve_score_summary)
        help(R.id.testScheduledSignRow, R.string.test_scheduled_sign_in_summary)

        help(R.id.darkModeRow, R.string.dark_mode_adaptation_notice)
        help(R.id.postImageDimmingRow, R.string.post_image_dimming_help)
        help(R.id.accentColorRow, R.string.accent_color_option_help)
        help(R.id.splashAnimationRow, R.string.splash_animation_option_help)
        help(R.id.tabletMenuSideRow, R.string.tablet_menu_side_summary)
        help(R.id.bottomMenuGlassRow, R.string.bottom_menu_glass_summary)
        help(R.id.threadAnimationRow, R.string.thread_animation_help)
        help(R.id.homeFeedRetentionRow, R.string.home_feed_retention_help)
        help(R.id.parallelBrowsingRow, R.string.parallel_browsing_summary, R.string.parallel_browsing_pc_layout_note)
        help(R.id.bottomMenuStyleRow, R.string.bottom_menu_style_option_help)
        help(R.id.bottomMenuSlideRow, R.string.bottom_menu_slide_summary)
        help(R.id.enhancedLikeRow, R.string.enhanced_like_interaction_summary)
        help(R.id.likeEffectOnUnlikeRow, R.string.like_effect_on_unlike_summary)
        help(R.id.likeEffectRow, R.string.like_effect_choice_option_help)
        help(R.id.likeEffectManagerRow, R.string.like_effect_manager_summary)
        help(R.id.likeEffectDurationRow, R.string.like_effect_duration_option_help)
        help(R.id.likeEffectSizeRow, R.string.like_effect_size_option_help)
        help(R.id.likeEffectPreviewRow, R.string.test_like_effect_summary)
        help(R.id.useSystemProxyRow, R.string.use_system_proxy_summary)
        help(R.id.mobileDataWarningRow, R.string.mobile_data_warning_summary)
        help(R.id.mobileDataUsageRow, R.string.mobile_data_usage_summary)
        help(R.id.feedPreloadRow, R.string.feed_preload_summary)
        help(R.id.preloadScreensRow, R.string.feed_preload_notice)
        help(R.id.communityNotificationsRow, R.string.community_notifications_summary)
        help(R.id.communityMessageDedupeRow, R.string.community_message_dedupe_help)
        help(R.id.communityReplyRow, R.string.community_reply_option_help)
        help(R.id.communityLikeRow, R.string.community_like_option_help)
        help(R.id.communityFollowRow, R.string.community_follow_option_help)
        help(R.id.communityNoticeRow, R.string.community_notice_option_help)
        help(R.id.communityBackgroundRow, R.string.community_background_summary)
        help(R.id.communityPlanRow, R.string.community_plan_help)
        help(R.id.communityBackgroundIntervalRow, R.string.community_interval_option_help)
        help(R.id.communityForegroundRow, R.string.community_foreground_help)
        help(R.id.communityForegroundIntervalRow, R.string.community_foreground_interval_help)
        help(R.id.communityBannerReplyRow, R.string.community_banner_help)
        help(R.id.communityBannerLikeRow, R.string.community_banner_help)
        help(R.id.communityBannerFollowRow, R.string.community_banner_help)
        help(R.id.communityBannerNoticeRow, R.string.community_banner_help)
        help(R.id.communitySystemNotificationRow, R.string.community_system_option_help)
    }

    private fun bindThreadAnimationPicker() {
        val labels = arrayOf(getString(R.string.thread_animation_classic), getString(R.string.thread_animation_diffusion))
        val value = findViewById<TextView>(R.id.threadAnimationValue)
        fun selectedIndex() = if (AppPreferences.usesDiffusionThreadAnimation(this)) 1 else 0
        value.text = labels[selectedIndex()]
        value.setTextColor(AppAccentColor.color(this))
        findViewById<View>(R.id.threadAnimationRow).setOnClickListener {
            showModernOptionPicker(R.string.thread_loading_animation, labels, selectedIndex()) { index ->
                AppPreferences.setDiffusionThreadAnimation(this, index == 1)
                value.text = labels[index]
            }
        }
    }

    private fun bindHomeFeedRetentionPicker() {
        val labels = Array(AppPreferences.HOME_FEED_RETENTION_MAX_MINUTES + 1) { minutes ->
            if (minutes == 0) getString(R.string.home_feed_retention_zero)
            else getString(R.string.home_feed_retention_minutes, minutes)
        }
        val value = findViewById<TextView>(R.id.homeFeedRetentionValue)
        fun selectedMinutes() = AppPreferences.getHomeFeedRetentionMinutes(this)
        fun showValue(minutes: Int) { value.text = getString(R.string.home_feed_retention_minutes, minutes) }
        showValue(selectedMinutes())
        value.setTextColor(AppAccentColor.color(this))
        findViewById<View>(R.id.homeFeedRetentionRow).setOnClickListener {
            showModernOptionPicker(R.string.home_feed_retention, labels, selectedMinutes()) { minutes ->
                AppPreferences.setHomeFeedRetentionMinutes(this, minutes)
                showValue(minutes)
            }
        }
    }

    private fun showSettingsPage(page: SettingsPage, forward: Boolean = true) {
        if (settingsPageTransitionRunning || page == currentSettingsPage) return
        if (currentSettingsPage == SettingsPage.CATEGORIES) {
            categoryScrollY = currentCategoryScrollY()
        }
        settingsPageTransitionRunning = true
        if (currentSettingsPage == SettingsPage.INTERACTION && page != SettingsPage.INTERACTION) {
            stopLikeEffectPreview()
        }
        if (useSettingsSidebar) {
            showSettingsPageImmediately(page)
            return
        }

        val distance = (settingsContent.width.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels) * SETTINGS_PAGE_TRANSLATION_RATIO
        val outX = if (forward) -distance else distance
        val inX = if (forward) distance else -distance

        settingsContent.animate()
            .translationX(outX)
            .alpha(SETTINGS_PAGE_FADED_ALPHA)
            .setDuration(SETTINGS_PAGE_OUT_DURATION_MS)
            .setInterpolator(LinearInterpolator())
            .withEndAction {
                showSettingsPageImmediately(page, resetTransition = false)
                settingsContent.translationX = inX
                settingsContent.alpha = SETTINGS_PAGE_FADED_ALPHA
                settingsContent.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(SETTINGS_PAGE_IN_DURATION_MS)
                    .setInterpolator(LinearInterpolator())
                    .withEndAction {
                        settingsPageTransitionRunning = false
                    }
                    .start()
            }
            .start()
    }

    private fun showSettingsPageImmediately(page: SettingsPage, resetTransition: Boolean = true) {
        if (resetTransition) {
            settingsContent.animate().cancel()
            settingsPageTransitionRunning = false
        }
        val visiblePage = if (useSettingsSidebar && page == SettingsPage.CATEGORIES) SettingsPage.DISPLAY else page
        currentSettingsPage = visiblePage
        FeedbackLog.add(this, FeedbackLog.Page.SETTINGS, FeedbackLog.Event.OPENED)
        settingsTitle.setText(visiblePage.titleRes)
        settingsPages.forEach { (settingsPage, view) ->
            view.visibility = if (settingsPage == visiblePage ||
                (useSettingsSidebar && settingsPage == SettingsPage.CATEGORIES)
            ) View.VISIBLE else View.GONE
            view.translationX = 0f
            view.alpha = 1f
        }
        if (useSettingsSidebar) {
            val accent = AppAccentColor.color(this)
            settingsCategoryDefinitions().forEach { category ->
                val row = findViewById<View>(category.rowId)
                row.isSelected = category.page == visiblePage
                row.background = if (row.isSelected) GradientDrawable().apply {
                    setColor(ColorUtils.setAlphaComponent(accent, 35))
                    cornerRadius = 12 * resources.displayMetrics.density
                } else null
            }
        }
        settingsContent.translationX = 0f
        settingsContent.alpha = 1f
        settingsContentScroll.doOnNextLayout { scroll ->
            if (currentSettingsPage == visiblePage) {
                scroll.scrollTo(0, if (visiblePage == SettingsPage.CATEGORIES) categoryScrollY else 0)
            }
        }
    }

    private fun currentCategoryScrollY(): Int = settingsSidebarScroll?.scrollY
        ?: if (currentSettingsPage == SettingsPage.CATEGORIES) settingsContentScroll.scrollY else categoryScrollY

    private fun showTimePicker() {
        if (!scheduledSwitch.isChecked) return
        TimePickerDialog(
            this,
            { _, hour, minute ->
                AppPreferences.setSignTime(this, hour, minute)
                updateDisplayedTime()
                if (!SignInScheduler.scheduleNext(this)) {
                    showExactAlarmPermissionDialogIfNeeded()
                }
            },
            AppPreferences.getSignHour(this),
            AppPreferences.getSignMinute(this),
            true
        ).show()
    }

    private fun updateDisplayedTime() {
        timeValue.text = String.format(
            Locale.getDefault(),
            "%02d:%02d",
            AppPreferences.getSignHour(this),
            AppPreferences.getSignMinute(this)
        )
    }

    private fun updateTimeEnabledState() {
        timeRow.isEnabled = scheduledSwitch.isChecked
        timeRow.alpha = if (scheduledSwitch.isChecked) 1f else 0.45f
    }

    private fun updateAutoExchangeVisibility() {
        val scheduledEnabled = scheduledSwitch.isChecked
        val exchangeEnabled = scheduledEnabled && autoExchangeSwitch.isChecked
        autoExchangeDivider.visibility = if (scheduledEnabled) View.VISIBLE else View.GONE
        autoExchangeRow.visibility = if (scheduledEnabled) View.VISIBLE else View.GONE
        autoExchangeResourceDivider.visibility = if (exchangeEnabled) View.VISIBLE else View.GONE
        autoExchangeResourceRow.visibility = if (exchangeEnabled) View.VISIBLE else View.GONE
        autoExchangeReserveDivider.visibility = if (exchangeEnabled) View.VISIBLE else View.GONE
        autoExchangeReserveRow.visibility = if (exchangeEnabled) View.VISIBLE else View.GONE
    }

    private fun showAutoExchangeReserveInput() {
        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setText(AppPreferences.getAutoExchangeReserveScore(this@SettingsActivity).toString())
            setSelectAllOnFocus(true)
        }
        val container = FrameLayout(this).apply {
            setPadding(24.dp(), 8.dp(), 24.dp(), 0)
            addView(input, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.auto_exchange_reserve_score)
            .setMessage(R.string.auto_exchange_reserve_score_summary)
            .setView(container)
            .setNegativeButton(R.string.permission_cancel, null)
            .setPositiveButton(R.string.permission_confirm, null)
            .show()
        tintDialogButtons(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val score = ExchangeReservePolicy.parse(input.text.toString())
            if (score == null) {
                input.error = getString(R.string.auto_exchange_reserve_score_invalid)
                return@setOnClickListener
            }
            AppPreferences.setAutoExchangeReserveScore(this, score)
            updateAutoExchangeReserveValue()
            dialog.dismiss()
        }
    }

    private fun updateAutoExchangeReserveValue() {
        autoExchangeReserveValue.text = getString(
            R.string.auto_exchange_reserve_score_value,
            AppPreferences.getAutoExchangeReserveScore(this)
        )
    }

    private fun testScheduledSignIn() {
        if (!SignInScheduler.canScheduleExactAlarms(this)) {
            showExactAlarmPermissionDialogIfNeeded()
            return
        }
        if (!hasNotificationPermission()) {
            runTestAfterNotificationPermission = true
            showNotificationPermissionDialogIfNeeded()
            return
        }
        if (isStrictPowerManagementRom()) {
            showStrictPowerManagementDialog()
            return
        }
        startTestScheduledSignIn()
    }

    private fun showStrictPowerManagementDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.strict_power_management_title)
            .setMessage(R.string.strict_power_management_message)
            .setPositiveButton(R.string.strict_power_management_go_settings) { _, _ ->
                openAppSystemSettings()
            }
            .setNegativeButton(R.string.strict_power_management_continue_test) { _, _ ->
                startTestScheduledSignIn()
            }
            .show()
    }

    private fun isStrictPowerManagementRom(): Boolean {
        val values = listOf(Build.MANUFACTURER, Build.BRAND)
            .map { it.lowercase(Locale.ROOT) }
        val markers = listOf(
            "xiaomi",
            "redmi",
            "poco",
            "oppo",
            "oneplus",
            "realme",
            "vivo",
            "iqoo",
            "huawei",
            "honor"
        )
        return values.any { value -> markers.any { marker -> value.contains(marker) } }
    }

    private fun openAppSystemSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:$packageName"))
        )
    }

    private fun startTestScheduledSignIn() {
        if (!SignInScheduler.scheduleTest(this)) {
            showExactAlarmPermissionDialogIfNeeded()
            return
        }
        val finishAtMillis = System.currentTimeMillis() + TestSignInCountdownService.COUNTDOWN_MS
        ContextCompat.startForegroundService(
            this,
            Intent(this, TestSignInCountdownService::class.java)
                .putExtra(TestSignInCountdownService.EXTRA_FINISH_AT_MILLIS, finishAtMillis)
        )
        AlertDialog.Builder(this)
            .setMessage(R.string.test_scheduled_sign_notice)
            .setPositiveButton(R.string.permission_confirm, null)
            .show()
    }

    private fun createScheduledSignInNotificationChannel() {
        val channel = NotificationChannel(
            ScheduledSignInService.CHANNEL_ID,
            "定时自动签到",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "显示定时自动签到执行状态和结果" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun showPreloadScreensPicker() {
        if (!preloadScreensRow.isEnabled) return
        showModernNumberPicker(
            titleRes = R.string.preload_screens,
            minValue = 1,
            maxValue = 10,
            selectedValue = AppPreferences.getFeedPreloadScreens(this),
            displayedValues = Array(10) { index ->
                getString(R.string.preload_screen_value, index + 1)
            }
        ) { value ->
                AppPreferences.setFeedPreloadScreens(this, value)
                updateDisplayedPreloadScreens()
        }
    }

    private fun updateDisplayedPreloadScreens() {
        preloadScreensValue.text = getString(
            R.string.preload_screen_value,
            AppPreferences.getFeedPreloadScreens(this)
        )
    }

    private fun showStartupUpdateCheckFrequencyPicker() {
        if (!startupUpdateCheckFrequencyRow.isEnabled) return
        val labels = Array(3) { index ->
            getString(R.string.startup_update_check_frequency_value, index + 1)
        }
        showModernNumberPicker(
            titleRes = R.string.startup_update_check_frequency,
            minValue = 1,
            maxValue = 3,
            selectedValue = AppPreferences.getStartupUpdateChecksPerDay(this),
            displayedValues = labels
        ) { value ->
            AppPreferences.setStartupUpdateChecksPerDay(this, value)
            updateStartupUpdateCheckUi()
        }
    }

    private fun updateStartupUpdateCheckUi() {
        startupUpdateCheckFrequencyValue.text = getString(
            R.string.startup_update_check_frequency_value,
            AppPreferences.getStartupUpdateChecksPerDay(this)
        )
        val enabled = startupUpdateCheckSwitch.isChecked
        startupUpdateCheckFrequencyRow.isEnabled = enabled
        startupUpdateCheckFrequencyRow.alpha = if (enabled) 1f else 0.45f
    }

    private fun bindBottomMenuSettings() {
        if (WindowLayout.isTabletDevice(this)) {
            findViewById<View>(R.id.tabletMenuSideSection).visibility = View.VISIBLE
            val sideLabels = arrayOf(getString(R.string.tablet_menu_left), getString(R.string.tablet_menu_right))
            val sideValue = findViewById<TextView>(R.id.tabletMenuSideValue)
            fun sideIndex() = if (AppPreferences.isTabletMenuOnRight(this)) 1 else 0
            sideValue.text = sideLabels[sideIndex()]
            findViewById<View>(R.id.tabletMenuSideRow).setOnClickListener {
                showModernOptionPicker(R.string.tablet_menu_side, sideLabels, sideIndex()) { index ->
                    AppPreferences.setTabletMenuOnRight(this, index == 1)
                    sideValue.text = sideLabels[index]
                }
            }
        }
        val labels = arrayOf(getString(R.string.bottom_menu_classic), getString(R.string.bottom_menu_floating))
        val value = findViewById<TextView>(R.id.bottomMenuStyleValue)
        fun updateStyleLabel() {
            value.text = labels[if (AppPreferences.isFloatingBottomMenuEnabled(this)) 1 else 0]
        }
        updateStyleLabel()
        findViewById<View>(R.id.bottomMenuStyleRow).setOnClickListener {
            showModernOptionPicker(
                titleRes = R.string.bottom_menu_style,
                labels = labels,
                selectedIndex = if (AppPreferences.isFloatingBottomMenuEnabled(this)) 1 else 0
            ) { index ->
                AppPreferences.setFloatingBottomMenuEnabled(this, index == 1)
                updateStyleLabel()
            }
        }
        val slide = findViewById<Switch>(R.id.bottomMenuSlideSwitch)
        slide.isChecked = AppPreferences.isBottomMenuSlideEnabled(this)
        slide.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setBottomMenuSlideEnabled(this, checked)
        }
        findViewById<View>(R.id.bottomMenuSlideRow).setOnClickListener { slide.toggle() }
        val glass = findViewById<Switch>(R.id.bottomMenuGlassSwitch)
        glass.isChecked = AppPreferences.isBottomMenuGlassEnabled(this)
        glass.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setBottomMenuGlassEnabled(this, checked)
        }
        findViewById<View>(R.id.bottomMenuGlassRow).setOnClickListener { glass.toggle() }
    }

    private fun showUpdateDownloadModePicker() {
        val modes = intArrayOf(
            AppPreferences.UPDATE_DOWNLOAD_MODE_BUILT_IN,
            AppPreferences.UPDATE_DOWNLOAD_MODE_BROWSER
        )
        val labels = arrayOf(
            getString(R.string.update_download_mode_builtin),
            getString(R.string.update_download_mode_browser)
        )
        val selectedMode = AppPreferences.getUpdateDownloadMode(this)
        val selectedIndex = modes.indexOf(selectedMode).coerceAtLeast(0)
        showModernOptionPicker(
            titleRes = R.string.update_download_mode,
            labels = labels,
            selectedIndex = selectedIndex
        ) { index ->
            AppPreferences.setUpdateDownloadMode(this, modes[index])
            updateUpdateDownloadModeValue()
        }
    }

    private fun updateUpdateDownloadModeValue() {
        updateDownloadModeValue.setText(
            when (AppPreferences.getUpdateDownloadMode(this)) {
                AppPreferences.UPDATE_DOWNLOAD_MODE_BROWSER ->
                    R.string.update_download_mode_browser_short
                else -> R.string.update_download_mode_builtin_short
            }
        )
        updateDownloadModeValue.setTextColor(AppAccentColor.color(this))
    }

    private fun checkUpdateManually() {
        AppUpdateUi.checkForUpdate(this, manual = true)
    }

    private fun updatePreloadEnabledState(enabled: Boolean) {
        preloadScreensRow.isEnabled = enabled
        preloadScreensRow.alpha = if (enabled) 1f else 0.45f
    }

    private fun showDarkModePicker() {
        val modes = intArrayOf(
            AppPreferences.DARK_MODE_FOLLOW_SYSTEM,
            AppPreferences.DARK_MODE_ON,
            AppPreferences.DARK_MODE_OFF
        )
        val labels = arrayOf(
            getString(R.string.dark_mode_follow_system),
            getString(R.string.dark_mode_on),
            getString(R.string.dark_mode_off)
        )
        val checked = modes.indexOf(AppPreferences.getDarkMode(this)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.dark_mode)
            .setSingleChoiceItems(labels, checked) { dialog, index ->
                dialog.dismiss()
                if (index != checked) applyDarkModeSelection(modes[index])
            }
            .setNegativeButton(R.string.permission_cancel, null)
            .show()
    }

    private fun applyDarkModeSelection(mode: Int) {
        val targetDark = AppTheme.isDarkMode(this, mode)
        if (targetDark == AppTheme.isDarkMode(this)) {
            AppPreferences.setDarkMode(this, mode)
            updateDarkModeValue()
            return
        }
        if (!ThemeFade.enabled(this)) {
            AppPreferences.setDarkMode(this, mode)
            recreate()
            return
        }
        val currentBackground = getColor(R.color.app_background)
        val targetBackground = AppTheme.wrap(this, targetDark).getColor(R.color.app_background)
        val coverColor = ColorUtils.blendARGB(currentBackground, targetBackground, 0.5f)
        themeFade.conceal(coverColor) {
            if (!isFinishing && !isDestroyed) {
                pendingThemeCover = coverColor
                AppPreferences.setDarkMode(this, mode)
                recreate()
            }
        }
    }

    private fun updateDarkModeValue() {
        darkModeValue.setText(
            when (AppPreferences.getDarkMode(this)) {
                AppPreferences.DARK_MODE_ON -> R.string.dark_mode_on
                AppPreferences.DARK_MODE_OFF -> R.string.dark_mode_off
                else -> R.string.dark_mode_follow_system
            }
        )
    }

    private fun bindPostImageDimming() {
        val slider = findViewById<SeekBar>(R.id.postImageDimmingSeek)
        val value = findViewById<TextView>(R.id.postImageDimmingValue)
        var dragging = false
        slider.progress = AppPreferences.getPostImageDimming(this)
        value.text = slider.progress.toString()
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                value.text = progress.toString()
                if (fromUser && !dragging) AppPreferences.setPostImageDimming(this@SettingsActivity, progress)
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                dragging = true
                bar.parent?.requestDisallowInterceptTouchEvent(true)
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                bar.parent?.requestDisallowInterceptTouchEvent(false)
                AppPreferences.setPostImageDimming(this@SettingsActivity, bar.progress)
            }
        })
    }

    private fun bindAccentColorSettings() {
        accentColorRow.setOnClickListener { showAccentColorPicker() }
        accentColorWheel.onColorChanged = { color ->
            if (AppPreferences.getAccentColorMode(this) == AppPreferences.ACCENT_COLOR_WHEEL) {
                AppPreferences.setCustomAccentColor(this, AppPreferences.ACCENT_COLOR_WHEEL, color)
                updateAccentColorUi(syncEditorControls = false)
            }
        }
        accentHexInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (updatingAccentControls) return
                if (AppPreferences.getAccentColorMode(this@SettingsActivity) != AppPreferences.ACCENT_COLOR_HEX) return
                AppAccentColor.parseHex(s?.toString().orEmpty())?.let { color ->
                    AppPreferences.setCustomAccentColor(this@SettingsActivity, AppPreferences.ACCENT_COLOR_HEX, color)
                    updateAccentColorUi(syncEditorControls = false)
                }
            }
        })
        accentHexInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) validateHexAccentOrReset()
        }
        accentHexConfirm.setOnClickListener { validateHexAccentOrReset() }
        bindRgbSeekBar(accentRedSeek, accentRedInput)
        bindRgbSeekBar(accentGreenSeek, accentGreenInput)
        bindRgbSeekBar(accentBlueSeek, accentBlueInput)
        bindRgbInput(accentRedInput, accentRedSeek)
        bindRgbInput(accentGreenInput, accentGreenSeek)
        bindRgbInput(accentBlueInput, accentBlueSeek)
        accentRgbConfirm.setOnClickListener { validateRgbAccentOrReset() }
    }

    private fun showAccentColorPicker() {
        val options = listOf(
            AppPreferences.ACCENT_COLOR_DEFAULT to getString(R.string.accent_color_default),
            AppPreferences.ACCENT_COLOR_WHEEL to getString(R.string.accent_color_wheel),
            AppPreferences.ACCENT_COLOR_HEX to getString(R.string.accent_color_hex),
            AppPreferences.ACCENT_COLOR_RGB to getString(R.string.accent_color_rgb)
        )
        val checkedMode = AppPreferences.getAccentColorMode(this)
        val accent = AppAccentColor.color(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 8.dp(), 0, 8.dp())
        }
        options.forEach { (mode, label) ->
            val row = LinearLayout(this).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
                setPadding(24.dp(), 12.dp(), 24.dp(), 12.dp())
                isClickable = true
                isFocusable = true
            }
            val dot = View(this).apply {
                background = AppAccentColor.circleDrawable(
                    if (mode == checkedMode) accent else Color.TRANSPARENT,
                    accent
                )
            }
            row.addView(dot, LinearLayout.LayoutParams(18.dp(), 18.dp()).apply {
                marginEnd = 14.dp()
            })
            row.addView(TextView(this).apply {
                text = label
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.error_text))
                textSize = 15f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.setOnClickListener {
                if (mode == AppPreferences.ACCENT_COLOR_DEFAULT) {
                    AppPreferences.setDefaultAccentColor(this)
                } else {
                    AppPreferences.setCustomAccentColor(this, mode, AppAccentColor.color(this))
                }
                accentPickerDialog?.dismiss()
                updateAccentColorUi()
            }
            container.addView(row)
        }
        accentPickerDialog = AlertDialog.Builder(this)
            .setTitle(R.string.accent_color_title)
            .setView(container)
            .setNegativeButton(R.string.permission_cancel, null)
            .show()
            .also { tintDialogButtons(it) }
    }

    private var accentPickerDialog: AlertDialog? = null

    private fun updateAccentColorUi(syncEditorControls: Boolean = true) {
        val color = AppAccentColor.color(this)
        val mode = AppPreferences.getAccentColorMode(this)
        accentColorSwatch.background = AppAccentColor.circleDrawable(
            color,
            ContextCompat.getColor(this, R.color.nav_divider)
        )
        accentColorName.text = AppAccentColor.displayName(this)
        accentColorValue.text = "${AppAccentColor.hex(color)}  ${AppAccentColor.rgbText(color)}"
        accentCustomContainer.visibility =
            if (mode == AppPreferences.ACCENT_COLOR_DEFAULT) View.GONE else View.VISIBLE
        accentColorWheel.visibility =
            if (mode == AppPreferences.ACCENT_COLOR_WHEEL) View.VISIBLE else View.GONE
        accentHexContainer.visibility =
            if (mode == AppPreferences.ACCENT_COLOR_HEX) View.VISIBLE else View.GONE
        accentRgbContainer.visibility =
            if (mode == AppPreferences.ACCENT_COLOR_RGB) View.VISIBLE else View.GONE

        if (syncEditorControls) {
            updatingAccentControls = true
            accentColorWheel.setColor(color)
            accentHexInput.setText(AppAccentColor.hex(color))
            setRgbControls(color)
            updatingAccentControls = false
        }
        applyDynamicAccentToSettingsUi()
    }

    private fun bindRgbSeekBar(seekBar: SeekBar, input: EditText) {
        seekBar.max = 255
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || updatingAccentControls) return
                if (AppPreferences.getAccentColorMode(this@SettingsActivity) != AppPreferences.ACCENT_COLOR_RGB) return
                updatingAccentControls = true
                input.setText(progress.toString())
                input.setSelection(input.text.length)
                updatingAccentControls = false
                applyRgbAccentFromControls()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
    }

    private fun bindRgbInput(input: EditText, seekBar: SeekBar) {
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (updatingAccentControls) return
                if (AppPreferences.getAccentColorMode(this@SettingsActivity) != AppPreferences.ACCENT_COLOR_RGB) return
                val value = s?.toString()?.toIntOrNull() ?: return
                if (value !in 0..255) return
                updatingAccentControls = true
                seekBar.progress = value
                updatingAccentControls = false
                applyRgbAccentFromControls()
            }
        })
        input.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) validateRgbAccentOrReset()
        }
    }

    private fun validateHexAccentOrReset() {
        if (AppPreferences.getAccentColorMode(this) != AppPreferences.ACCENT_COLOR_HEX) return
        val color = AppAccentColor.parseHex(accentHexInput.text?.toString().orEmpty())
        if (color == null) {
            resetAccentColorAfterFormatError()
        } else {
            AppPreferences.setCustomAccentColor(this, AppPreferences.ACCENT_COLOR_HEX, color)
            updateAccentColorUi()
        }
    }

    private fun validateRgbAccentOrReset() {
        if (AppPreferences.getAccentColorMode(this) != AppPreferences.ACCENT_COLOR_RGB) return
        val color = currentRgbColorOrNull()
        if (color == null) {
            resetAccentColorAfterFormatError()
        } else {
            AppPreferences.setCustomAccentColor(this, AppPreferences.ACCENT_COLOR_RGB, color)
            updateAccentColorUi()
        }
    }

    private fun applyRgbAccentFromControls() {
        if (AppPreferences.getAccentColorMode(this) != AppPreferences.ACCENT_COLOR_RGB) return
        currentRgbColorOrNull()?.let { color ->
            AppPreferences.setCustomAccentColor(this, AppPreferences.ACCENT_COLOR_RGB, color)
            updateAccentColorUi(syncEditorControls = false)
        }
    }

    private fun currentRgbColorOrNull(): Int? {
        val red = accentRedInput.text?.toString()?.toIntOrNull()
        val green = accentGreenInput.text?.toString()?.toIntOrNull()
        val blue = accentBlueInput.text?.toString()?.toIntOrNull()
        if (red == null || green == null || blue == null) return null
        if (red !in 0..255 || green !in 0..255 || blue !in 0..255) return null
        return Color.rgb(red, green, blue)
    }

    private fun setRgbControls(color: Int) {
        val red = Color.red(color)
        val green = Color.green(color)
        val blue = Color.blue(color)
        accentRedSeek.progress = red
        accentGreenSeek.progress = green
        accentBlueSeek.progress = blue
        accentRedInput.setText(red.toString())
        accentGreenInput.setText(green.toString())
        accentBlueInput.setText(blue.toString())
    }

    private fun resetAccentColorAfterFormatError() {
        AppPreferences.setDefaultAccentColor(this)
        updateAccentColorUi()
        AlertDialog.Builder(this)
            .setTitle(R.string.accent_color_format_error_title)
            .setMessage(R.string.accent_color_format_error_message)
            .setPositiveButton(R.string.permission_confirm, null)
            .show()
            .also { tintDialogButtons(it) }
    }

    private fun tintDialogButtons(dialog: AlertDialog) {
        val accent = AppAccentColor.color(this)
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(accent)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(accent)
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(accent)
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(accent)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(accent)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(accent)
    }

    private fun applyDynamicAccentToSettingsUi() {
        val accent = AppAccentColor.color(this)
        val defaultAccent = ContextCompat.getColor(this, R.color.nav_selected)
        val previousAccent = lastAppliedAccentColor
        applyDynamicAccentRecursively(window.decorView, accent, defaultAccent, previousAccent)
        lastAppliedAccentColor = accent
    }

    private fun applyDynamicAccentRecursively(
        view: View,
        accent: Int,
        defaultAccent: Int,
        previousAccent: Int?
    ) {
        when (view) {
            is Switch -> AppAccentColor.tintSwitch(view, this)
            is SeekBar -> {
                val list = ColorStateList.valueOf(accent)
                view.progressTintList = list
                view.thumbTintList = list
            }
            is ProgressBar -> AppAccentColor.tintProgress(view, this)
            is ImageView -> {
                val current = view.imageTintList?.defaultColor
                if (current != null && (current == defaultAccent || (previousAccent != null && current == previousAccent))) {
                    view.imageTintList = ColorStateList.valueOf(accent)
                }
            }
            is TextView -> {
                val current = view.textColors.defaultColor
                if (current == defaultAccent || current == previousAccent) {
                    view.setTextColor(accent)
                }
            }
        }
        applyDynamicAccentOutlineIfNeeded(view, accent, defaultAccent, previousAccent)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                applyDynamicAccentRecursively(view.getChildAt(index), accent, defaultAccent, previousAccent)
            }
        }
    }

    private fun applyDynamicAccentOutlineIfNeeded(
        view: View,
        accent: Int,
        defaultAccent: Int,
        previousAccent: Int?
    ) {
        if (view.getTag(R.id.accentOutlinedButtonTag) == true) {
            AppAccentColor.tintOutlinedButton(view, this)
        }
    }

    private fun Int.dp() = (this * resources.displayMetrics.density + 0.5f).toInt()

    private fun showLikeEffectPicker() {
        val options = LikeEffectAssets.pickerOptions(this)
        val selectedId = AppPreferences.getLikeEffect(this)
        val checked = options.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
        val labels = options.map { it.displayName }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.select_like_effect)
            .setSingleChoiceItems(labels, checked) { dialog, index ->
                AppPreferences.setLikeEffect(this, options[index].id)
                updateLikeEffectValue()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.permission_cancel, null)
            .show()
    }

    private fun showParallelBrowsingUnavailableDialog() {
        AlertDialog.Builder(this)
            .setMessage(R.string.parallel_browsing_unavailable_message)
            .setPositiveButton(R.string.permission_confirm, null)
            .show()
            .also { tintDialogButtons(it) }
    }

    private fun updateLikeEffectValue() {
        likeEffectValue.text = LikeEffectAssets.findSelection(
            this,
            AppPreferences.getLikeEffect(this)
        ).displayName
    }

    private fun showLikeEffectDurationPicker() {
        showModernNumberPicker(
            titleRes = R.string.like_effect_duration,
            minValue = 1,
            maxValue = 10,
            selectedValue = AppPreferences.getLikeEffectDurationSeconds(this),
            displayedValues = Array(10) { index ->
                getString(R.string.like_effect_duration_value, index + 1)
            }
        ) { value ->
            AppPreferences.setLikeEffectDurationSeconds(this, value)
            updateLikeEffectDurationValue()
        }
    }

    private fun updateLikeEffectDurationValue() {
        likeEffectDurationValue.text = getString(
            R.string.like_effect_duration_value,
            AppPreferences.getLikeEffectDurationSeconds(this)
        )
    }

    private fun showLikeEffectSizePicker() {
        val labels = Array(9) { index -> formatLikeEffectSize(1f + index * 0.5f) }
        val selectedIndex = (
            (AppPreferences.getLikeEffectSizeMultiplier(this) - 1f) * 2f + 0.5f
        ).toInt().coerceIn(0, 8)
        showModernNumberPicker(
            titleRes = R.string.like_effect_size,
            minValue = 0,
            maxValue = labels.lastIndex,
            selectedValue = selectedIndex,
            displayedValues = labels
        ) { value ->
            AppPreferences.setLikeEffectSizeMultiplier(this, 1f + value * 0.5f)
            updateLikeEffectSizeValue()
        }
    }

    private fun showModernNumberPicker(
        @StringRes titleRes: Int,
        minValue: Int,
        maxValue: Int,
        selectedValue: Int,
        displayedValues: Array<String>,
        onConfirm: (Int) -> Unit
    ) {
        val dialog = Dialog(this).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(R.layout.dialog_number_picker)
            setCanceledOnTouchOutside(true)
        }
        val picker = dialog.findViewById<NumberPicker>(R.id.modernNumberPicker).apply {
            this.displayedValues = null
            this.minValue = minValue
            this.maxValue = maxValue
            this.displayedValues = displayedValues
            value = selectedValue.coerceIn(minValue, maxValue)
            wrapSelectorWheel = false
            descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                textColor = ContextCompat.getColor(this@SettingsActivity, R.color.error_text)
            } else {
                for (index in 0 until childCount) {
                    (getChildAt(index) as? TextView)?.setTextColor(
                        ContextCompat.getColor(this@SettingsActivity, R.color.error_text)
                    )
                }
            }
        }
        dialog.findViewById<TextView>(R.id.pickerDialogTitle).setText(titleRes)
        dialog.findViewById<View>(R.id.pickerCancel).setOnClickListener { dialog.dismiss() }
        dialog.findViewById<View>(R.id.pickerConfirm).setOnClickListener {
            onConfirm(picker.value)
            dialog.dismiss()
        }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply { dimAmount = 0.48f }
        }
        dialog.show()
        val margin = (32 * resources.displayMetrics.density).toInt()
        dialog.window?.setLayout(
            resources.displayMetrics.widthPixels - margin,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun showModernOptionPicker(
        @StringRes titleRes: Int,
        labels: Array<String>,
        selectedIndex: Int,
        onConfirm: (Int) -> Unit
    ) {
        showModernNumberPicker(
            titleRes = titleRes,
            minValue = 0,
            maxValue = labels.lastIndex,
            selectedValue = selectedIndex.coerceIn(0, labels.lastIndex),
            displayedValues = labels,
            onConfirm = onConfirm
        )
    }

    private fun updateLikeEffectSizeValue() {
        likeEffectSizeValue.text = formatLikeEffectSize(
            AppPreferences.getLikeEffectSizeMultiplier(this)
        )
    }

    private fun formatLikeEffectSize(multiplier: Float): String {
        val number = if (multiplier % 1f == 0f) {
            multiplier.toInt().toString()
        } else {
            String.format(Locale.getDefault(), "%.1f", multiplier)
        }
        return getString(R.string.like_effect_size_value, number)
    }

    private fun toggleLikeEffectPreview() {
        if (likeEffectPreviewRunning) {
            stopLikeEffectPreview()
        } else {
            startLikeEffectPreview()
        }
    }

    private fun startLikeEffectPreview() {
        if (likeEffectPreviewRunning) return
        likeEffectPreviewRunning = true
        likeEffectPreviewButton.setImageResource(R.drawable.ic_pause)
        spawnLikeEffectPreview()
        likeEffectPreviewHandler.postDelayed(
            likeEffectPreviewRunnable,
            LIKE_EFFECT_PREVIEW_INTERVAL_MS
        )
    }

    private fun stopLikeEffectPreview() {
        if (!likeEffectPreviewRunning) return
        likeEffectPreviewRunning = false
        likeEffectPreviewHandler.removeCallbacks(likeEffectPreviewRunnable)
        if (::likeEffectPreviewButton.isInitialized) {
            likeEffectPreviewButton.setImageResource(R.drawable.ic_play_arrow)
        }
    }

    private fun spawnLikeEffectPreview() {
        if (!::likeEffectPreviewButton.isInitialized || !likeEffectPreviewButton.isShown) return
        val content = window.decorView.findViewById<FrameLayout>(android.R.id.content) ?: return
        val effectId = AppPreferences.getLikeEffect(this)
        val option = if (effectId == LikeEffectAssets.RANDOM_ID) {
            LikeEffectAssets.options(this).random()
        } else {
            LikeEffectAssets.find(this, effectId)
        }

        val multiplier = AppPreferences.getLikeEffectSizeMultiplier(this).coerceIn(1f, 5f)
        val duration = (AppPreferences.getLikeEffectDurationSeconds(this) * 1000L)
            .coerceIn(1000L, 10000L)
        val contentLocation = IntArray(2)
        val buttonLocation = IntArray(2)
        content.getLocationOnScreen(contentLocation)
        likeEffectPreviewButton.getLocationOnScreen(buttonLocation)

        val baseWidth = content.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val size = (
            baseWidth *
                LIKE_EFFECT_DETAIL_SIZE_RATIO *
                LIKE_EFFECT_BASE_SCALE *
                LIKE_EFFECT_PREVIEW_SIZE_CALIBRATION *
                multiplier
        ).toInt().coerceAtLeast(1)

        val startX = buttonLocation[0] - contentLocation[0] +
            likeEffectPreviewButton.width / 2f - size / 2f
        val startY = buttonLocation[1] - contentLocation[1] - size * 0.9f
        val endY = content.height + size * 1.25f
        val leftTravel = minOf(content.width * 0.28f, size * 4.2f)
        val jumpHeight = size * 2.4f

        val image = ImageView(this).apply {
            if (option.type == LikeEffectAssetType.CUSTOM) {
                setImageURI(Uri.fromFile(LikeEffectCustomAssetRepository.imageFile(this@SettingsActivity, option.fileName)))
            } else {
                setImageResource(option.drawableRes)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            isClickable = false
            isFocusable = false
            alpha = 1f
            rotation = 0f
            layoutParams = FrameLayout.LayoutParams(size, size)
            elevation = 30f
        }
        content.addView(image)

        ValueAnimator.ofFloat(0f, 1f).apply {
            interpolator = LinearInterpolator()
            this.duration = duration
            addUpdateListener { animator ->
                val t = animator.animatedValue as Float
                val x = startX - leftTravel * t
                val y = startY -
                    jumpHeight * 4f * t * (1f - t) +
                    (endY - startY) * t * t
                image.translationX = x
                image.translationY = y
                image.rotation = -35f * t
                image.alpha = if (t < 0.86f) 1f else (1f - t) / 0.14f
            }
            addListener(
                onEnd = { content.removeView(image) },
                onCancel = { content.removeView(image) }
            )
            start()
        }
    }

    private fun updateLikeEffectVisibility(enabled: Boolean) {
        if (!enabled) stopLikeEffectPreview()
        val visibility = if (enabled) View.VISIBLE else View.GONE
        listOf(
            likeEffectOnUnlikeDivider,
            likeEffectOnUnlikeRow,
            likeEffectDivider,
            likeEffectRow,
            likeEffectManagerDivider,
            likeEffectManagerRow,
            likeEffectDurationDivider,
            likeEffectDurationRow,
            likeEffectSizeDivider,
            likeEffectSizeRow,
            likeEffectPreviewDivider,
            likeEffectPreviewRow
        ).forEach { it.visibility = visibility }
    }

    private fun updateCacheSize() {
        cacheSizeValue.text = getString(R.string.cache_size_calculating)
        Thread {
            BrowsingHistoryDataTaskManager.cleanupOldImportCaches(applicationContext)
            val size = WebCacheUtils.getCacheSize(applicationContext)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    cacheSizeValue.text = WebCacheUtils.formatSize(size)
                }
            }
        }.start()
    }

    private fun updateStorageSpace() {
        storageSpaceValue.text = getString(R.string.storage_space_calculating)
        storageSpaceProgress.progress = 0
        Thread {
            val storageSpace = runCatching { DeviceStorageUtils.internalStorageSpace() }.getOrNull()
            runOnUiThread {
                if (!isFinishing && !isDestroyed && storageSpace != null) {
                    storageSpaceProgress.progress = storageSpace.usedPercent
                    storageSpaceValue.text = getString(
                        R.string.storage_space_available_format,
                        WebCacheUtils.formatSize(storageSpace.availableBytes),
                        WebCacheUtils.formatSize(storageSpace.totalBytes)
                    )
                }
            }
        }.start()
    }

    private fun startExportBrowseHistory() {
        val dialog = AlertDialog.Builder(this)
            .setTitle("导出浏览记录")
            .setMessage("导出的 ZIP 不加密，可能包含浏览记录，请妥善保管。")
            .setNegativeButton("取消", null)
            .setPositiveButton("继续") { _, _ ->
                exportBrowseHistoryLauncher.launch(
                    BrowsingHistoryDataTaskManager.defaultExportFileName(System.currentTimeMillis())
                )
            }.create()
        dialog.setOnShowListener { tintDialogButtons(dialog) }
        dialog.show()
    }

    private fun confirmClearBrowseHistory() {
        AlertDialog.Builder(this)
            .setMessage(R.string.browse_history_clear_confirm_message)
            .setPositiveButton(R.string.permission_confirm) { _, _ ->
                BrowsingHistoryDataTaskManager.clearHistory(this)
            }
            .setNegativeButton(R.string.permission_cancel, null)
            .show()
            .also { tintDialogButtons(it) }
    }

    private fun handleBrowseDataTaskState(state: BrowsingHistoryDataTaskManager.State) {
        when (state) {
            BrowsingHistoryDataTaskManager.State.Idle -> {
                setBrowseDataActionsEnabled(true)
                hideBrowseDataProgressDialog()
            }
            is BrowsingHistoryDataTaskManager.State.Progress -> {
                setBrowseDataActionsEnabled(false)
                showBrowseDataProgressDialog(state)
            }
            is BrowsingHistoryDataTaskManager.State.ExportSuccess -> {
                if (!consumeBrowseDataEventOnce(state.eventId)) return
                setBrowseDataActionsEnabled(true)
                hideBrowseDataProgressDialog()
                showExportSuccessDialog(state.uri)
                updateCacheSize()
                updateStorageSpace()
                BrowsingHistoryDataTaskManager.consumeOneShotState(state.eventId)
            }
            is BrowsingHistoryDataTaskManager.State.ImportPreview -> {
                setBrowseDataActionsEnabled(true)
                hideBrowseDataProgressDialog()
                showImportPreviewDialog(state.stats)
            }
            is BrowsingHistoryDataTaskManager.State.ImportSuccess -> {
                if (!consumeBrowseDataEventOnce(state.eventId)) return
                setBrowseDataActionsEnabled(true)
                hideBrowseDataProgressDialog()
                showImportSuccessDialog(state.result)
                updateCacheSize()
                updateStorageSpace()
                BrowsingHistoryDataTaskManager.consumeOneShotState(state.eventId)
            }
            is BrowsingHistoryDataTaskManager.State.ClearSuccess -> {
                if (!consumeBrowseDataEventOnce(state.eventId)) return
                setBrowseDataActionsEnabled(true)
                hideBrowseDataProgressDialog()
                updateCacheSize()
                Toast.makeText(this, R.string.browse_history_cleared, Toast.LENGTH_SHORT).show()
                BrowsingHistoryDataTaskManager.consumeOneShotState(state.eventId)
            }
            is BrowsingHistoryDataTaskManager.State.Error -> {
                if (!consumeBrowseDataEventOnce(state.eventId)) return
                setBrowseDataActionsEnabled(true)
                hideBrowseDataProgressDialog()
                AlertDialog.Builder(this)
                    .setMessage(state.message)
                    .setPositiveButton(R.string.permission_confirm, null)
                    .show()
                    .also { tintDialogButtons(it) }
                BrowsingHistoryDataTaskManager.consumeOneShotState(state.eventId)
            }
        }
    }

    private fun consumeBrowseDataEventOnce(eventId: Long): Boolean {
        if (consumedBrowseDataEventIds.contains(eventId)) return false
        consumedBrowseDataEventIds += eventId
        if (consumedBrowseDataEventIds.size > 32) {
            consumedBrowseDataEventIds.remove(consumedBrowseDataEventIds.first())
        }
        return true
    }

    private fun showBrowseDataProgressDialog(
        state: BrowsingHistoryDataTaskManager.State.Progress
    ) {
        val dialog = browseDataProgressDialog ?: createBrowseDataProgressDialog().also {
            browseDataProgressDialog = it
            it.show()
        }
        dialog.setTitle(state.title)
        browseDataProgressText?.text = state.message
        browseDataProgressBar?.apply {
            isIndeterminate = state.indeterminate
            progress = state.percent
        }
    }

    private fun createBrowseDataProgressDialog(): AlertDialog {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dp(), 12.dp(), 24.dp(), 8.dp())
        }
        val message = TextView(this).apply {
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.error_text))
            textSize = 14f
        }
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
            AppAccentColor.tintProgress(this, this@SettingsActivity)
        }
        content.addView(message)
        content.addView(progress, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 14.dp() })
        browseDataProgressText = message
        browseDataProgressBar = progress
        return AlertDialog.Builder(this)
            .setView(content)
            .create()
            .apply {
                setCanceledOnTouchOutside(false)
                setOnKeyListener { _, keyCode, _ ->
                    keyCode == android.view.KeyEvent.KEYCODE_BACK
                }
            }
    }

    private fun hideBrowseDataProgressDialog() {
        browseDataProgressDialog?.dismiss()
        browseDataProgressDialog = null
        browseDataProgressText = null
        browseDataProgressBar = null
    }

    private fun showExportSuccessDialog(uri: Uri) {
        AlertDialog.Builder(this)
            .setTitle(R.string.browse_history_export_done_title)
            .setPositiveButton(R.string.open_export_directory) { _, _ ->
                openExportDirectory(uri)
            }
            .setNegativeButton(R.string.permission_confirm, null)
            .show()
            .also { tintDialogButtons(it) }
    }

    private fun openExportDirectory(uri: Uri) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, uri)
        }
        runCatching { startActivity(intent) }
            .onFailure {
                Toast.makeText(
                    this,
                    R.string.cannot_open_export_directory,
                    Toast.LENGTH_SHORT
                ).show()
            }
    }

    private fun showImportPreviewDialog(stats: BrowsingHistoryDataTaskManager.ImportPreviewStats) {
        val message = getString(
            R.string.browse_history_import_preview,
            stats.backupRecords,
            stats.localRecords,
            stats.newRecords,
            stats.duplicates,
            stats.differences
        )
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dp(), 8.dp(), 24.dp(), 8.dp())
        }
        content.addView(TextView(this).apply {
            text = message
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.error_text))
            textSize = 14f
            setLineSpacing(2.dp().toFloat(), 1f)
        })
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.browse_history_import_preview_title)
            .setView(content)
            .create()
        fun addAction(label: String, action: () -> Unit) {
            content.addView(TextView(this).apply {
                text = label
                setTextColor(AppAccentColor.color(this@SettingsActivity))
                textSize = 15f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 14.dp(), 0, 14.dp())
                setOnClickListener {
                    dialog.dismiss()
                    action()
                }
            })
        }
        addAction(getString(R.string.browse_history_import_replace)) { confirmReplaceImport() }
        addAction(getString(R.string.browse_history_import_add)) {
            BrowsingHistoryDataTaskManager.applyPreparedImport(
                this,
                BrowsingHistoryDataTaskManager.ImportMode.ADD
            )
        }
        addAction(getString(R.string.browse_history_import_merge)) {
            BrowsingHistoryDataTaskManager.applyPreparedImport(
                this,
                BrowsingHistoryDataTaskManager.ImportMode.MERGE
            )
        }
        addAction(getString(R.string.permission_cancel)) {
            BrowsingHistoryDataTaskManager.discardPreparedImport()
        }
        dialog.setOnCancelListener { BrowsingHistoryDataTaskManager.discardPreparedImport() }
        dialog.show()
    }

    private fun confirmReplaceImport() {
        AlertDialog.Builder(this)
            .setTitle(R.string.browse_history_replace_confirm_title)
            .setMessage(R.string.browse_history_replace_confirm_message)
            .setPositiveButton(R.string.permission_confirm) { _, _ ->
                BrowsingHistoryDataTaskManager.applyPreparedImport(
                    this,
                    BrowsingHistoryDataTaskManager.ImportMode.REPLACE
                )
            }
            .setNegativeButton(R.string.permission_cancel) { _, _ ->
                BrowsingHistoryDataTaskManager.discardPreparedImport()
            }
            .show()
            .also {
                it.setOnCancelListener { BrowsingHistoryDataTaskManager.discardPreparedImport() }
                tintDialogButtons(it)
            }
    }

    private fun showImportSuccessDialog(result: BrowsingHistoryRepository.ImportApplyResult) {
        AlertDialog.Builder(this)
            .setTitle(R.string.browse_history_import_done_title)
            .setMessage(
                getString(
                    R.string.browse_history_import_done_message,
                    result.added,
                    result.updated,
                    result.duplicateSkipped,
                    result.diffSkipped,
                    result.failed
                )
            )
            .setPositiveButton(R.string.permission_confirm, null)
            .show()
            .also { tintDialogButtons(it) }
    }

    private fun setBrowseDataActionsEnabled(enabled: Boolean) {
        listOf(
            R.id.exportBrowseHistoryRow,
            R.id.importBrowseHistoryRow,
            R.id.clearBrowseHistoryRow,
            R.id.clearCacheRow
        ).forEach { id ->
            findViewById<View>(id).apply {
                isEnabled = enabled
                alpha = if (enabled) 1f else 0.45f
            }
        }
    }

    private fun clearWebCache() {
        if (BrowsingHistoryDataTaskManager.isTaskRunning()) {
            Toast.makeText(this, R.string.browse_history_task_running, Toast.LENGTH_SHORT).show()
            return
        }
        val cacheRow = findViewById<View>(R.id.clearCacheRow)
        cacheRow.isEnabled = false
        cacheSizeValue.text = getString(R.string.cache_clearing)

        // Resource cache is separate from cookies and DOM storage, so login state remains intact.
        WebView(this).apply {
            clearCache(true)
            destroy()
        }
        Thread {
            WebCacheUtils.clearAppCache(applicationContext)
            val size = WebCacheUtils.getCacheSize(applicationContext)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    cacheSizeValue.text = WebCacheUtils.formatSize(size)
                    updateStorageSpace()
                    cacheRow.isEnabled = true
                    Toast.makeText(this, R.string.cache_cleared, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun updatePermissionStatuses() {
        setPermissionStatus(notificationPermissionStatus, hasNotificationPermission())
        setPermissionStatus(exactAlarmPermissionStatus, SignInScheduler.canScheduleExactAlarms(this))
        setPermissionStatus(cameraPermissionStatus, hasRuntimePermission(Manifest.permission.CAMERA))
        setPermissionStatus(locationPermissionStatus, hasLocationPermission())
    }

    private fun setPermissionStatus(view: TextView, enabled: Boolean) {
        view.setText(
            if (enabled) R.string.permission_status_enabled else R.string.permission_status_disabled
        )
        view.setTextColor(
            if (enabled) AppAccentColor.color(this)
            else ContextCompat.getColor(this, R.color.nav_unselected)
        )
    }

    private fun showPermissionChangeDialog(@StringRes messageRes: Int, onContinue: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(R.string.permission_change_title)
            .setMessage(messageRes)
            .setPositiveButton(R.string.permission_continue_change) { _, _ -> onContinue() }
            .setNegativeButton(R.string.permission_cancel, null)
            .show()
    }

    private fun showAppInfoRedirectDialog(@StringRes messageRes: Int) {
        AlertDialog.Builder(this)
            .setMessage(messageRes)
            .setPositiveButton(R.string.permission_ok) { _, _ -> openAppSystemSettings() }
            .show()
    }

    private fun hasRuntimePermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasLocationPermission(): Boolean {
        return hasRuntimePermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
            hasRuntimePermission(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    private fun bindCommunityNotificationSettings() {
        val dedupe = findViewById<Switch>(R.id.communityMessageDedupeSwitch)
        dedupe.isChecked = AppPreferences.isCommunityMessageDedupeEnabled(this)
        dedupe.setOnCheckedChangeListener { _, checked -> AppPreferences.setCommunityMessageDedupeEnabled(this, checked) }
        findViewById<View>(R.id.communityMessageDedupeRow).setOnClickListener { dedupe.toggle() }
        val master = findViewById<Switch>(R.id.communityNotificationsSwitch)
        val background = findViewById<Switch>(R.id.communityBackgroundSwitch)
        val backgroundRow = findViewById<View>(R.id.communityBackgroundRow)
        val intervalRow = findViewById<View>(R.id.communityBackgroundIntervalRow)
        val planRow = findViewById<View>(R.id.communityPlanRow)
        val plan = findViewById<Switch>(R.id.communityPlanSwitch)
        plan.isChecked = CommunityPlan.enabled(this)
        val categoryControls = mutableListOf<View>()
        val foreground = findViewById<Switch>(R.id.communityForegroundSwitch)
        val foregroundRow = findViewById<View>(R.id.communityForegroundRow)
        val foregroundInterval = findViewById<View>(R.id.communityForegroundIntervalRow)
        val bannerControls = mutableListOf<View>()
        master.isChecked = AppPreferences.areCommunityNotificationsEnabled(this)
        if (!master.isChecked && AppPreferences.isCommunityBackgroundEnabled(this)) {
            AppPreferences.setCommunityBackgroundEnabled(this, false)
            CommunityRefreshJob.reconfigure(this)
        }
        background.isChecked = AppPreferences.isCommunityBackgroundEnabled(this)
        foreground.isChecked = AppPreferences.isCommunityForegroundEnabled(this)

        fun updateControls() {
            backgroundRow.isEnabled = master.isChecked
            backgroundRow.alpha = if (master.isChecked) 1f else 0.45f
            background.isEnabled = master.isChecked
            val enabled = master.isChecked && background.isChecked
            intervalRow.isEnabled = enabled
            plan.isEnabled = enabled
            planRow.isEnabled = enabled
            planRow.alpha = if (enabled) 1f else 0.45f
            intervalRow.alpha = if (enabled && !plan.isChecked) 1f else 0.45f
            categoryControls.forEach { control ->
                control.isEnabled = enabled
                if (control !is Switch) control.alpha = if (enabled) 1f else 0.45f
            }
            foreground.isEnabled = master.isChecked
            foregroundRow.isEnabled = master.isChecked
            foregroundRow.alpha = if (master.isChecked) 1f else 0.45f
            val bannersEnabled = master.isChecked && foreground.isChecked
            (bannerControls + foregroundInterval).forEach { control ->
                control.isEnabled = bannersEnabled
                if (control !is Switch) control.alpha = if (bannersEnabled) 1f else 0.45f
            }
        }

        master.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setCommunityNotificationsEnabled(this, checked)
            if (!checked) background.isChecked = false
            updateControls()
            CommunityNotificationMonitor.resetBaseline(this)
            CommunityRefreshJob.reconfigure(this)
            if (checked) {
                CommunityNotificationMonitor.createChannels(this)
                showNotificationPermissionDialogIfNeeded(R.string.community_notifications_permission_message)
            }
        }
        findViewById<View>(R.id.communityNotificationsRow).setOnClickListener { master.toggle() }

        fun bindType(type: CommunityMessageType, rowId: Int, switchId: Int) {
            val toggle = findViewById<Switch>(switchId)
            val row = findViewById<View>(rowId)
            categoryControls.add(row)
            categoryControls.add(toggle)
            toggle.isChecked = AppPreferences.isCommunityNotificationTypeEnabled(this, type)
            toggle.setOnCheckedChangeListener { _, checked ->
                AppPreferences.setCommunityNotificationTypeEnabled(this, type, checked)
                if (!AppPreferences.isCommunityBannerTypeEnabled(this, type)) {
                    CommunityNotificationMonitor.resetBaseline(this, type)
                } else if (!checked) {
                    androidx.core.app.NotificationManagerCompat.from(this).cancel(type.notificationId)
                }
                CommunityRefreshJob.reconfigure(this)
            }
            row.setOnClickListener { toggle.toggle() }
        }
        bindType(CommunityMessageType.REPLY, R.id.communityReplyRow, R.id.communityReplySwitch)
        bindType(CommunityMessageType.LIKE, R.id.communityLikeRow, R.id.communityLikeSwitch)
        bindType(CommunityMessageType.FOLLOW, R.id.communityFollowRow, R.id.communityFollowSwitch)
        bindType(CommunityMessageType.NOTICE, R.id.communityNoticeRow, R.id.communityNoticeSwitch)
        fun bindBanner(type: CommunityMessageType, rowId: Int, switchId: Int) {
            val toggle = findViewById<Switch>(switchId)
            val row = findViewById<View>(rowId)
            bannerControls.addAll(listOf(row, toggle))
            toggle.isChecked = AppPreferences.isCommunityBannerTypeEnabled(this, type)
            toggle.setOnCheckedChangeListener { _, checked ->
                AppPreferences.setCommunityBannerTypeEnabled(this, type, checked)
                if (!AppPreferences.isCommunityNotificationTypeEnabled(this, type)) {
                    CommunityNotificationMonitor.resetBaseline(this, type)
                }
            }
            row.setOnClickListener { toggle.toggle() }
        }
        bindBanner(CommunityMessageType.REPLY, R.id.communityBannerReplyRow, R.id.communityBannerReplySwitch)
        bindBanner(CommunityMessageType.LIKE, R.id.communityBannerLikeRow, R.id.communityBannerLikeSwitch)
        bindBanner(CommunityMessageType.FOLLOW, R.id.communityBannerFollowRow, R.id.communityBannerFollowSwitch)
        bindBanner(CommunityMessageType.NOTICE, R.id.communityBannerNoticeRow, R.id.communityBannerNoticeSwitch)
        foreground.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setCommunityForegroundEnabled(this, checked)
            updateControls()
        }
        foregroundRow.setOnClickListener { foreground.toggle() }
        val foregroundValue = findViewById<TextView>(R.id.communityForegroundIntervalValue)
        fun updateForegroundValue() {
            foregroundValue.text = communityIntervalLabel(AppPreferences.getCommunityForegroundMinutes(this))
        }
        updateForegroundValue()
        foregroundInterval.setOnClickListener { showCommunityIntervalDialog(foreground = true) { updateForegroundValue() } }
        background.setOnCheckedChangeListener { _, checked ->
            AppPreferences.setCommunityBackgroundEnabled(this, checked)
            updateControls()
            CommunityRefreshJob.reconfigure(this)
        }
        backgroundRow.setOnClickListener { background.toggle() }
        updateControls()
        val intervalValue = findViewById<TextView>(R.id.communityBackgroundIntervalValue)
        fun updateIntervalValue() {
            val minutes = CommunityPlan.interval(this)
            intervalValue.text = communityIntervalLabel(minutes)
        }
        planRow.setOnClickListener { plan.toggle() }
        plan.setOnCheckedChangeListener { _, checked ->
            CommunityPlan.enable(this, checked)
            updateControls()
            updateIntervalValue()
            CommunityRefreshJob.reconfigure(this)
        }
        updateIntervalValue()
        intervalRow.setOnClickListener {
            if (plan.isChecked) {
                tintDialogButtons(AlertDialog.Builder(this)
                    .setMessage(R.string.community_plan_locked)
                    .setPositiveButton(R.string.community_plan_ok, null).show())
                return@setOnClickListener
            }
            showCommunityIntervalDialog {
                updateIntervalValue()
                CommunityRefreshJob.reconfigure(this)
            }
        }
        findViewById<View>(R.id.communitySystemNotificationRow).setOnClickListener {
            CommunityNotificationMonitor.createChannels(this)
            openNotificationSettings()
        }
    }

    private fun communityIntervalLabel(minutes: Int): String =
        if (minutes == AppPreferences.COMMUNITY_REFRESH_MAX_MINUTES) getString(R.string.community_background_one_day)
        else getString(R.string.community_background_minutes, minutes)

    private fun showCommunityIntervalDialog(foreground: Boolean = false, onSaved: () -> Unit) {
        val previous = if (foreground) AppPreferences.getCommunityForegroundMinutes(this)
            else AppPreferences.getCommunityRefreshMinutes(this)
        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
            hint = getString(R.string.community_background_interval_hint)
            setText(previous.toString())
            selectAll()
        }
        val container = FrameLayout(this).apply {
            setPadding(24.dp(), 8.dp(), 24.dp(), 0)
            addView(input, FrameLayout.LayoutParams(-1, -2))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (foreground) R.string.community_foreground_interval else R.string.community_background_interval)
            .setView(container)
            .setNegativeButton(R.string.permission_cancel, null)
            .setPositiveButton(R.string.permission_confirm, null)
            .show()
        tintDialogButtons(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val minutes = input.text.toString().toIntOrNull()
            if (minutes == null ||
                minutes !in AppPreferences.COMMUNITY_REFRESH_MIN_MINUTES..AppPreferences.COMMUNITY_REFRESH_MAX_MINUTES
            ) {
                input.error = getString(R.string.community_background_interval_invalid)
                return@setOnClickListener
            }
            fun save() {
                if (foreground) AppPreferences.setCommunityForegroundMinutes(this, minutes)
                else AppPreferences.setCommunityRefreshMinutes(this, minutes)
                onSaved()
            }
            dialog.dismiss()
            if (minutes <= 5) {
                AlertDialog.Builder(this)
                    .setTitle(R.string.community_background_battery_title)
                    .setMessage(getString(if (foreground) R.string.community_foreground_battery_message
                        else R.string.community_background_battery_message, minutes))
                    .setNegativeButton(R.string.permission_cancel, null)
                    .setPositiveButton(R.string.permission_confirm) { _, _ -> save() }
                    .show()
                    .also { tintDialogButtons(it) }
            } else {
                save()
            }
        }
    }

    private fun openNotificationSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        } else {
            openAppSystemSettings()
        }
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:$packageName")
                    )
                )
            }.getOrElse {
                startActivity(Intent(Settings.ACTION_APPLICATION_SETTINGS))
            }
        } else {
            openAppSystemSettings()
        }
    }

    private fun showNotificationPermissionDialogIfNeeded(
        @StringRes messageRes: Int = R.string.notification_permission_message
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (hasNotificationPermission()) return

        AlertDialog.Builder(this)
            .setTitle(R.string.notification_permission_title)
            .setMessage(messageRes)
            .setPositiveButton(R.string.permission_confirm) { _, _ ->
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            .setNegativeButton(R.string.permission_cancel) { _, _ ->
                runTestAfterNotificationPermission = false
            }
            .setOnCancelListener {
                runTestAfterNotificationPermission = false
            }
            .show()
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun showExactAlarmPermissionDialogIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (SignInScheduler.canScheduleExactAlarms(this)) return

        AlertDialog.Builder(this)
            .setTitle(R.string.exact_alarm_permission_title)
            .setMessage(R.string.exact_alarm_permission_message)
            .setPositiveButton(R.string.exact_alarm_permission_go) { _, _ ->
                openExactAlarmSettings()
            }
            .setNegativeButton(R.string.permission_cancel, null)
            .show()
    }

    private fun openOfficialPath(path: String, allowOfficialSettings: Boolean = false) {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_OPEN_URL, WebConstants.siteUrl(path))
            .putExtra(MainActivity.EXTRA_ALLOW_OFFICIAL_SETTINGS, allowOfficialSettings)
            .putExtra(MainActivity.EXTRA_RETURN_TO_NATIVE_SETTINGS, true)
            .putExtra(MainActivity.EXTRA_SETTINGS_CATEGORY_SCROLL_Y, currentCategoryScrollY())
        val options = ActivityOptions.makeCustomAnimation(
            this,
            R.anim.settings_enter,
            R.anim.activity_hold
        )
        startActivity(intent, options.toBundle())
        finish()
    }

    private fun openChangelog() {
        val options = ActivityOptions.makeCustomAnimation(
            this,
            R.anim.settings_enter,
            R.anim.activity_hold
        )
        startActivity(Intent(this, ChangelogActivity::class.java), options.toBundle())
    }

    private fun openMobileDataUsage() {
        val options = ActivityOptions.makeCustomAnimation(
            this,
            R.anim.settings_enter,
            R.anim.activity_hold
        )
        startActivity(Intent(this, MobileDataUsageActivity::class.java), options.toBundle())
    }

    private fun openLikeEffectManager() {
        val options = ActivityOptions.makeCustomAnimation(
            this,
            R.anim.settings_enter,
            R.anim.activity_hold
        )
        startActivity(Intent(this, LikeEffectManagerActivity::class.java), options.toBundle())
    }

    private fun openAutoExchangeResources() {
        val options = ActivityOptions.makeCustomAnimation(
            this,
            R.anim.settings_enter,
            R.anim.activity_hold
        )
        startActivity(Intent(this, AutoExchangeActivity::class.java), options.toBundle())
    }

    private var credentialTarget: Boolean? = null
    private val unlockSignal = android.os.CancellationSignal()
    private val credentialLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        credentialTarget?.let { target -> finishDeviceVerification(target, it.resultCode == RESULT_OK) }
    }

    private fun configureSecurityControls() {
        val unlock = findViewById<Switch>(R.id.deviceUnlockSwitch)
        unlock.isChecked = DeviceUnlock.enabled(this)
        unlock.isEnabled = credentialTarget == null
        unlock.setOnClickListener {
            val target = unlock.isChecked
            unlock.isChecked = !target
            unlock.isEnabled = false
            DeviceUnlock.authenticate(this, unlockSignal, {
                credentialTarget = target
                credentialLauncher.launch(it)
            }) { finishDeviceVerification(target, it) }
        }

        val history = findViewById<Switch>(R.id.historyProtectionSwitch)
        refreshProtection(history)
        history.setOnClickListener {
            val target = history.isChecked
            history.isChecked = !target
            val dialog = AlertDialog.Builder(this)
                .setTitle(if (target) "开启增强安全防护" else "关闭增强安全防护")
                .setMessage(if (target) {
                    "继续后将加密本机已有及新增浏览记录的标题、作者和链接。贴文编号、阅读时间、计数和点赞状态不会加密。登录状态不变，签到凭证仍受系统密钥保护。手动导出的 ZIP 不加密，请妥善保管。"
                } else "继续后将把浏览记录恢复为未加密存储，不会删除记录或退出登录。")
                .setNegativeButton("取消", null)
                .setPositiveButton("继续") { _, _ ->
                    history.isEnabled = false
                    val app = applicationContext
                    historyProtectionExecutor.execute {
                        val success = runCatching {
                            BrowsingHistoryRepository.setProtectionEnabled(app, target)
                        }.isSuccess
                        runOnUiThread {
                            if (!isDestroyed && !isFinishing) {
                                refreshProtection(history)
                                Toast.makeText(this,
                                    if (success) "已更新浏览数据防护" else "无法切换防护，浏览记录保持原状",
                                    Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                .create()
            dialog.setOnShowListener { tintDialogButtons(dialog) }
            dialog.show()
        }
    }

    private fun refreshProtection(view: Switch) {
        view.isEnabled = false
        val app = applicationContext
        historyProtectionExecutor.execute {
            val enabled = runCatching { BrowsingHistoryRepository.isProtectionEnabled(app) }.getOrNull()
            runOnUiThread {
                if (!isDestroyed && !isFinishing && enabled != null) {
                    view.isChecked = enabled
                    view.isEnabled = true
                }
            }
        }
    }

    private fun finishDeviceVerification(target: Boolean, verified: Boolean) {
        if (isFinishing || isDestroyed || unlockSignal.isCanceled) return
        credentialTarget = null
        val saved = verified && DeviceUnlock.setEnabled(this, target)
        findViewById<Switch>(R.id.deviceUnlockSwitch).apply {
            isChecked = DeviceUnlock.enabled(this@SettingsActivity)
            isEnabled = true
        }
        if (!saved) Toast.makeText(this, "未完成验证或保存，设置未更改", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        themeFade.clear()
        unlockSignal.cancel()
        super.onDestroy()
    }

    private fun showOpenSourceNotices() {
        val notices = listOf(
            "ElmoSpace · Apache License 2.0" to "${AppUpdateManager.GITHUB_REPO_URL}/blob/main/LICENSE",
            "Bootstrap Icons · MIT License" to "https://github.com/twbs/icons/blob/main/LICENSE",
            "AndroidX（Core、Activity、WebKit 及传递依赖）· Apache License 2.0" to
                "https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt",
            "Kotlin 标准库 · Apache License 2.0" to "https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt",
            "Kotlin Coroutines（传递依赖）· Apache License 2.0" to
                "https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt"
        )
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.about_open_source)
            .setItems(notices.map { it.first }.toTypedArray()) { _, index ->
                openExternalUrl(notices[index].second)
            }
            .setNegativeButton(android.R.string.ok, null)
            .create()
        dialog.setOnShowListener { tintDialogButtons(dialog) }
        dialog.show()
    }

    private fun openExternalUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(this, R.string.cannot_open_link, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openOfficialStore() {
        if (tryOpenPackage(OFFICIAL_STORE_TAOBAO_DEEP_LINK, TAOBAO_PACKAGE)) return
        if (tryOpenPackage(OFFICIAL_STORE_URL, TMALL_PACKAGE)) return
        openExternalUrl(OFFICIAL_STORE_URL)
    }

    private fun openSteamGame(appId: Long) {
        val deepLink = "steam://store/$appId"
        val webUrl = "https://store.steampowered.com/app/$appId/"
        if (tryOpenPackage(deepLink, STEAM_PACKAGE)) return
        if (tryOpenPackage(webUrl, STEAM_PACKAGE)) return
        openExternalUrl(webUrl)
    }

    private fun openBilibiliUser(uid: Long) {
        val deepLink = "bilibili://space/$uid"
        val webUrl = "https://space.bilibili.com/$uid"
        if (tryOpenPackage(deepLink, BILIBILI_PACKAGE)) return
        if (tryOpenPackage(webUrl, BILIBILI_PACKAGE)) return
        openExternalUrl(webUrl)
    }

    private fun openWeiboUser(uid: Long) {
        val deepLink = "sinaweibo://userinfo?uid=$uid"
        val webUrl = "https://weibo.com/u/$uid"
        if (tryOpenPackage(deepLink, WEIBO_PACKAGE)) return
        if (tryOpenPackage(webUrl, WEIBO_PACKAGE)) return
        openExternalUrl(webUrl)
    }

    private fun copyText(text: String): Boolean {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return false
        return runCatching {
            clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
        }.isSuccess
    }

    private fun copyAppShareText(button: TextView) {
        if (!button.isEnabled) return
        button.isEnabled = false
        button.setText(R.string.share_app_fetching)
        val app = applicationContext
        Thread {
            val apk = runCatching { AppUpdateManager.findLatestShareApk(app) }.getOrNull()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                button.isEnabled = true
                button.setText(R.string.share_app)
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                    currentSettingsPage != SettingsPage.ABOUT || settingsPageTransitionRunning
                ) return@runOnUiThread

                val download = if (apk != null) {
                    getString(R.string.share_app_apk_link, apk.versionName, apk.downloadUrl)
                } else {
                    getString(R.string.share_app_release_link, "${AppUpdateManager.GITHUB_RELEASES_URL}/latest")
                }
                val text = getString(R.string.share_app_text, AppUpdateManager.GITHUB_REPO_URL, download)
                val message = if (copyText(text)) R.string.share_app_copied else R.string.settings_copy_failed
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun copyWechatAccountAndOpen(@StringRes name: Int) {
        val copied = copyText(getString(name))
        val opened = launchWechat()
        val message = when {
            copied && opened -> R.string.official_wechat_name_copied
            copied -> R.string.official_wechat_name_copied_unavailable
            opened -> R.string.settings_copy_failed
            else -> R.string.official_wechat_unavailable
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun launchWechat(): Boolean {
        return try {
            val launcher = packageManager.getLaunchIntentForPackage(WECHAT_PACKAGE) ?: return false
            startActivity(launcher)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun tryOpenPackage(url: String, packageName: String): Boolean {
        return try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(packageName))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun finishWithTransition() {
        finish()
        overridePendingTransition(R.anim.activity_hold, R.anim.settings_exit)
    }

    private enum class SettingsPage(@StringRes val titleRes: Int, val viewId: Int) {
        CATEGORIES(R.string.settings_title, R.id.settingsCategoryPage),
        OFFICIAL_LINKS(R.string.settings_official_links, R.id.officialLinksPage),
        OFFICIAL(R.string.settings_official_section, R.id.officialSettingsPage),
        SECURITY(R.string.settings_security_section, R.id.securitySettingsPage),
        SIGN(R.string.settings_app_section, R.id.signSettingsPage),
        DISPLAY(R.string.settings_display_section, R.id.displaySettingsPage),
        INTERACTION(R.string.settings_interaction_section, R.id.interactionSettingsPage),
        NETWORK(R.string.settings_preload_section, R.id.networkSettingsPage),
        NOTIFICATIONS(R.string.community_notifications_settings, R.id.notificationSettingsPage),
        PERMISSION(R.string.settings_permission_section, R.id.permissionSettingsPage),
        POWER(R.string.settings_power_section, R.id.powerSettingsPage),
        STORAGE(R.string.settings_storage_section, R.id.storageSettingsPage),
        ABOUT(R.string.about_title, R.id.aboutSettingsPage),
        VERSION(R.string.version_history_section, R.id.versionSettingsPage)
    }

    private companion object {
        val historyProtectionExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
        private const val KEY_SETTINGS_PAGE = "settings_page"
        private const val KEY_CATEGORY_SCROLL_Y = "settings_category_scroll_y"
        private const val KEY_THEME_COVER = "settings_theme_cover"
        private const val SETTINGS_PAGE_TRANSLATION_RATIO = 0.04f
        private const val SETTINGS_PAGE_FADED_ALPHA = 0.72f
        private const val SETTINGS_PAGE_OUT_DURATION_MS = 90L
        private const val SETTINGS_PAGE_IN_DURATION_MS = 150L
        private const val LIKE_EFFECT_PREVIEW_INTERVAL_MS = 1000L
        private const val LIKE_EFFECT_BASE_SCALE = 2.5f
        private const val LIKE_EFFECT_DETAIL_SIZE_RATIO = 0.0533333333f
        private const val LIKE_EFFECT_PREVIEW_SIZE_CALIBRATION = 0.75f
        private const val AUTHOR_BILIBILI_URL = "https://space.bilibili.com/323603999"
        private const val OFFICIAL_STORE_URL = "https://girlsfrontline.tmall.com/"
        private const val OFFICIAL_STORE_TAOBAO_DEEP_LINK =
            "tbopen://m.taobao.com/tbopen/index.html?action=ali.open.nav&module=h5&h5Url=https%3A%2F%2Fgirlsfrontline.tmall.com%2F"
        private const val TAOBAO_PACKAGE = "com.taobao.taobao"
        private const val TMALL_PACKAGE = "com.tmall.wireless"
        private const val OFFICIAL_GF2_WEBSITE_URL = "https://gf2.sunborngame.com/main"
        private const val STEAM_PACKAGE = "com.valvesoftware.android.steam.community"
        private const val STEAM_GIRLS_FRONTLINE_APP_ID = 3347970L
        private const val STEAM_GIRLS_FRONTLINE_2_APP_ID = 3308670L
        private const val BILIBILI_PACKAGE = "tv.danmaku.bili"
        private const val OFFICIAL_BILIBILI_GF_UID = 32472953L
        private const val OFFICIAL_BILIBILI_GF2_UID = 697654195L
        private const val WEIBO_PACKAGE = "com.sina.weibo"
        private const val OFFICIAL_WEIBO_GF_UID = 5611537367L
        private const val OFFICIAL_WEIBO_GF2_UID = 7367502517L
        private const val WECHAT_PACKAGE = "com.tencent.mm"
    }
}

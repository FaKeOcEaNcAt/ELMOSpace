package com.profans.elmospace

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.ActivityOptions
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.PointF
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.Executors
import org.json.JSONObject
import com.profans.elmospace.WebConstants.HOME_URL
import com.profans.elmospace.WebConstants.HOME_URL_PREFIX
import com.profans.elmospace.WebConstants.JS_BRIDGE_NAME
import com.profans.elmospace.WebConstants.RELEASE_URL
import com.profans.elmospace.WebConstants.TARGET_HOST
import com.profans.elmospace.WebRouteRules.isInternalAppUri
import com.profans.elmospace.WebRouteRules.isInternalMobileUri
import com.profans.elmospace.WebRouteRules.isRootUrl
import com.profans.elmospace.WebRouteRules.isThreadInfoUri
import com.profans.elmospace.WebRouteRules.normalizeInternalNavigationUri

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private lateinit var homePullRefresh: HomePullRefreshLayout
    private lateinit var communitySurface: CommunityBrowserSurface
    private var mainPageLoading = true
    private var feedPreloadForeground = false
    private var activeFeedPreloadScreens = 0
    private data class DarkStyleRequest(val path: String, val accent: String?, val postImageDimming: Int?)
    private val darkStyleRequests = WeakHashMap<WebView, DarkStyleRequest>()
    private lateinit var contentFrame: FrameLayout
    private lateinit var bottomNavigation: BottomMenuView
    private var bottomDivider: View? = null
    private lateinit var errorOverlay: View
    private lateinit var progressBar: ProgressBar
    private lateinit var mobileDataWarningToast: TextView
    private lateinit var navItems: List<View>
    private lateinit var tabletParallelBrowser: TabletParallelBrowserController
    private lateinit var communityNotifications: CommunityNotificationMonitor
    private val communityBanner = CommunityNotificationBanner(this, ::openForegroundNotification)
    private var pendingMessageType: CommunityMessageType? = null

    private var selectedTab = TAB_HOME
    private var pendingRootTab: Int? = null
    private var rootTabRequestId = 0
    private val homeFeedRetention = HomeFeedRetention()
    private var homeFeedRefreshRevision = 0
    private var homeFeedRefreshRunning = false
    private var tabletHomeTouchActive = false
    private var tabletHomeQuietUntil = 0L
    private val tabletHomeRefreshWhenIdle = Runnable { syncHomeFeedRetention(webView.url) }
    @androidx.annotation.VisibleForTesting
    @Volatile
    internal var tabletDetailTestResponse: ((WebResourceRequest) -> WebResourceResponse?)? = null
    private var pageHasMainFrameError = false
    private var imagePreviewVisible = false
    private var messageReplyOverlayVisible = false
    private var lastFailedUrl = HOME_URL
    private var autoSignInInFlight = false
    private var signNavigationRevision = 0L
    private var autoSignInResolvedForLaunch = false
    private var autoSignInLoggedOutNoticeShown = false
    private var signRefreshNoticePending = false
    private var signRefreshNoticeShowing = false
    private var signRefreshNoticeDialog: AlertDialog? = null
    private var openingNativeSettings = false
    private var openingBrowsingHistory = false
    private var officialSettingsVisible = false
    private var returnToNativeSettingsPending = false
    private var officialFeatureReached = false
    private var officialFeatureTargetPath: String? = null
    private var officialFeatureOriginTab = TAB_MINE
    private var officialRootIndex = -1
    private var officialFeatureTransitionPending = false
    private lateinit var homeNavigationMotion: HomeNavigationMotion
    private lateinit var pageNavigationMotion: PageNavigationMotion
    private var activeHomeShortcut: Uri? = null
    private var lastMasterUrl: String? = null
    private var homeTouchDown: PointF? = null
    private var recentHomeTap: PointF? = null
    private var recentHomeTapTime = 0L
    private var creativeShortcutTime = -10_000L
    private var appliedDarkMode = false
    private val themeFade by lazy { ThemeFade(this) }
    private var restartWithThemeFade = false
    private var awaitingThemeFrame = false
    private var themeFrameRequested = false
    private val themeFadeFallback = Runnable { finishThemeFade() }
    private var postUpdateDialog: AlertDialog? = null
    private var startupUpdateCheckPending = false
    private var anniversaryDialog: Dialog? = null
    private var startupUiResumed = false
    private var mainWindowInsets: WindowInsetsCompat? = null
    private var unlockSessionTaskId = -1
    private var cachedLikeEffectId: String? = null
    private var cachedLikeEffectDataUrl: String? = null
    private val cachedLikeEffectDataUrls = mutableMapOf<String, String>()
    private var hideMobileDataWarningRunnable: Runnable? = null
    private var mainFrameLoadGeneration = 0
    private var mainFrameAutomaticRetryCount = 0
    private var automaticRetryTargetUrl: String? = null
    private var mainFrameLoadWatchdog: Runnable? = null
    private val historyExecutor = Executors.newSingleThreadExecutor()

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var pendingAcceptTypes: Array<String> = emptyArray()
    private var pendingAllowMultiple = false
    private var cameraImageUri: Uri? = null
    private var cameraImageFile: File? = null

    private var geolocationOrigin: String? = null
    private var geolocationCallback: GeolocationPermissions.Callback? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result -> handleFileChooserResult(result.resultCode, result.data) }

    private val browsingHistoryLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        openingBrowsingHistory = false
        if (result.resultCode == RESULT_OK) openRootTab(TAB_MINE)
    }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { launchFileChooser() }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { finishGeolocationRequest(hasLocationPermission()) }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppTheme.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowLayout.lockPhonePortrait(this)
        super.onCreate(savedInstanceState)
        unlockSessionTaskId = taskId
        appliedDarkMode = AppTheme.isDarkMode(applicationContext)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        awaitingThemeFrame = savedInstanceState?.getBoolean(STATE_THEME_FADE) == true &&
            ThemeFade.enabled(this)
        if (awaitingThemeFrame) themeFade.showCover(getColor(R.color.app_background))

        bindViews()
        if (awaitingThemeFrame) webView.postDelayed(themeFadeFallback, THEME_FADE_TIMEOUT_MS)
        applyBottomMenuSettings()
        applyAccentColor()
        applySystemBarInsets()
        AppNetworkProxy.applyWebViewProxyPolicy(this)
        configureWebView()
        configureBottomNavigation()
        configureBackNavigation()
        SignInScheduler.scheduleNext(this)
        startupUpdateCheckPending = savedInstanceState?.getBoolean(STATE_STARTUP_UPDATE_CHECK_PENDING) ?: true
        if (savedInstanceState == null) {
            showMobileDataWarningIfNeeded()
            checkDeviceSecurityEnvironment()
        }

        selectedTab = savedInstanceState?.getInt(STATE_SELECTED_TAB, TAB_HOME) ?: TAB_HOME
        selectNativeTab(selectedTab)

        findViewById<View>(R.id.retryButton).setOnClickListener {
            errorOverlay.visibility = View.GONE
            mainFrameAutomaticRetryCount = 0
            automaticRetryTargetUrl = null
            resetWebViewVisualState()
            communitySurface.cancelLoading(reset = true)
            webView.loadUrl(lastFailedUrl)
        }

        val restored = savedInstanceState != null && webView.restoreState(savedInstanceState) != null
        if (restored) {
            savedInstanceState?.getBundle(STATE_OFFICIAL_VISIT)?.let { visit ->
                returnToNativeSettingsPending = true
                officialFeatureTargetPath = visit.getString("target")
                officialFeatureReached = visit.getBoolean("reached")
                officialSettingsVisible = visit.getBoolean("allowSettings")
                officialRootIndex = visit.getInt("rootIndex", -1)
                officialFeatureOriginTab = selectedTab
            }
        }
        val openedMessages = openCommunityMessageIntent(intent)
        if (!openedMessages && !restored) {
            val initialTargetUrl = getTrustedIntentTarget(intent)
            if (initialTargetUrl != null) {
                prepareIntentNavigation(intent, initialTargetUrl)
                webView.loadUrl(initialTargetUrl)
            } else {
                webView.loadUrl(HOME_URL)
            }
        } else if (!openedMessages && !returnToNativeSettingsPending && isRootUrl(webView.url) &&
            selectedTab in setOf(TAB_FOLLOW, TAB_MESSAGES, TAB_MINE)) {
            // Vue 的根页内部 Tab 不属于 WebView 历史，Activity 重建后需要主动恢复。
            pendingRootTab = selectedTab
            webView.post { clickWebNavItem(selectedTab, CLICK_RETRY_COUNT) }
        }

        if (restored) {
            webView.post {
                val restoredUrl = webView.url
                if (restoredUrl.isNullOrBlank() || restoredUrl == "about:blank") {
                    webView.loadUrl(HOME_URL)
                } else {
                    scheduleMainFrameLoadWatchdog(restoredUrl)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (openCommunityMessageIntent(intent)) return
        val targetUrl = getTrustedIntentTarget(intent) ?: return
        closeTabletDetailPane()
        prepareIntentNavigation(intent, targetUrl)
        webView.loadUrl(targetUrl)
    }

    private fun openCommunityMessageIntent(intent: Intent): Boolean {
        if (intent.action != CommunityNotificationMonitor.ACTION_OPEN_MESSAGES) return false
        intent.action = null
        openRootTab(TAB_MESSAGES)
        return true
    }

    internal fun shakeFeedbackScreenLabel(): String {
        val path = webView.url?.let { Uri.parse(it).path }?.trimEnd('/')
        return when (path) {
            "/m" -> getString(when (selectedTab) {
                TAB_FOLLOW -> R.string.nav_follow
                TAB_MESSAGES -> R.string.nav_messages
                TAB_MINE -> R.string.nav_mine
                else -> R.string.nav_home
            }).replace(" ", "").let { label ->
                if (tabletParallelBrowser.detailWebView == null) label else "$label / 平行浏览"
            }
            "/m/threadInfo" -> "贴文详情"
            "/m/release", "/m/edit" -> "发布或编辑贴文"
            "/m/login" -> "登录页"
            else -> "社区网页"
        }
    }

    internal fun isShakeFeedbackPageAvailable(): Boolean =
        ::webView.isInitialized && webView.url?.let {
            val uri = Uri.parse(it)
            isInternalAppUri(uri) && uri.path?.trimEnd('/') !in setOf("/m/login", "/m/loading")
        } == true && postUpdateDialog?.isShowing != true

    private fun feedbackPage(url: String?): FeedbackLog.Page = when (url?.let { Uri.parse(it).path?.trimEnd('/') }) {
        "/m" -> FeedbackLog.Page.HOME
        "/m/threadInfo" -> FeedbackLog.Page.THREAD
        "/m/release", "/m/edit" -> FeedbackLog.Page.EDITOR
        else -> FeedbackLog.Page.COMMUNITY
    }

    private fun prepareIntentNavigation(intent: Intent, targetUrl: String) {
        ++rootTabRequestId
        pendingRootTab = null
        pendingMessageType = null
        intent.removeExtra(EXTRA_OPEN_URL)
        officialSettingsVisible =
            intent.getBooleanExtra(EXTRA_ALLOW_OFFICIAL_SETTINGS, false) && isSettingsUrl(targetUrl)
        returnToNativeSettingsPending =
            intent.getBooleanExtra(EXTRA_RETURN_TO_NATIVE_SETTINGS, false)
        if (returnToNativeSettingsPending) {
            officialRootIndex = if (isRootUrl(webView.url)) webView.copyBackForwardList().currentIndex else -1
            officialFeatureOriginTab = selectedTab.takeIf { it != TAB_PUBLISH } ?: TAB_MINE
            prepareOfficialFeatureTransition()
        }
        officialFeatureTargetPath = Uri.parse(targetUrl).path
        officialFeatureReached = false
    }

    private fun getTrustedIntentTarget(intent: Intent): String? {
        val rawUrl = intent.getStringExtra(EXTRA_OPEN_URL) ?: return null
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return null
        if (!isInternalAppUri(uri)) return null
        return uri.toString()
    }

    override fun onResume() {
        super.onResume()
        val targetDark = AppTheme.isDarkMode(applicationContext)
        if (appliedDarkMode != targetDark) {
            restartWithThemeFade = ThemeFade.enabled(this)
            if (restartWithThemeFade) {
                themeFade.showCover(AppTheme.wrap(this, targetDark).getColor(R.color.app_background))
            }
            recreate()
            return
        }
        openingNativeSettings = false
        AppUpdateUi.resumePendingInstallIfAllowed(this)
        CommunityRefreshJob.setCommunityVisible(this, true)
        communityNotifications.start()
        feedPreloadForeground = true
        if (::webView.isInitialized) {
            applyBottomMenuSettings()
            applyAccentColor()
            watchCommunityWrites(webView)
            tabletParallelBrowser.detailWebView?.let { watchCommunityWrites(it) }
            injectDarkModeStyles(webView.url)
            injectEnhancedLikeInteraction(webView.url)
            syncTabletBrowsingMode()
            tabletParallelBrowser.detailWebView?.let { injectDarkModeStyles(it.url, it) }
            if (isRootUrl(webView.url)) {
                injectMessageListDedupe()
                injectHideWebNavCss()
                injectHomeEnhancements()
                if (selectedTab == TAB_MINE) injectNativeSettingsShortcut()
            }
            syncFeedImagePreloader()
            syncHomeFeedRetention(webView.url)
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        startupUiResumed = true
        showPendingStartupDialogs()
    }

    private fun showPendingStartupDialogs() {
        if (!startupUiResumed || isFinishing || isDestroyed ||
            appliedDarkMode != AppTheme.isDarkMode(applicationContext) ||
            DeviceUnlock.requiresUnlock(this)
        ) return
        if (anniversaryDialog?.isShowing == true || postUpdateDialog?.isShowing == true) return
        if (AnniversaryCelebration.shouldShow(this)) {
            anniversaryDialog = AnniversaryCelebration.show(this) {
                anniversaryDialog = null
                showPendingStartupDialogs()
            }
            return
        }
        val version = PostUpdateNotice.pendingVersion(this)
        if (version == null) {
            runPendingStartupUpdateCheck()
            return
        }
        postUpdateDialog = AlertDialog.Builder(this)
            .setTitle(R.string.post_update_notice_title)
            .setMessage(
                getString(
                    R.string.post_update_notice_message,
                    getString(R.string.current_version_changelog_title),
                    getString(R.string.current_version_changelog_body)
                )
            )
            .setCancelable(false)
            .setNegativeButton(R.string.post_update_view_changelog) { _, _ ->
                PostUpdateNotice.acknowledge(this, version)
                startActivity(Intent(this, ChangelogActivity::class.java))
            }
            .setPositiveButton(R.string.permission_confirm) { _, _ ->
                PostUpdateNotice.acknowledge(this, version)
                runPendingStartupUpdateCheck()
            }
            .show().apply {
                val accent = AppAccentColor.color(this@MainActivity)
                getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(accent)
                getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(accent)
            }
    }

    private fun runPendingStartupUpdateCheck() {
        if (!startupUpdateCheckPending) return
        startupUpdateCheckPending = false
        AppUpdateUi.maybeCheckOnStartup(this)
    }

    override fun onPause() {
        startupUiResumed = false
        feedPreloadForeground = false
        tabletHomeTouchActive = false
        invalidateHomeFeedRefresh()
        applyFeedPreloadScreens(0)
        homeNavigationMotion.cancel()
        pageNavigationMotion.cancel()
        homePullRefresh.cancelPull()
        communityNotifications.stop()
        communityBanner.clear()
        CommunityRefreshJob.setCommunityVisible(this, false)
        super.onPause()
    }

    private fun bindViews() {
        webView = findViewById(R.id.webView)
        homePullRefresh = findViewById<HomePullRefreshLayout>(R.id.homePullRefresh).apply {
            canRefresh = ::canPullRefreshRootTab
            onRefresh = {
                if (selectedTab == TAB_MESSAGES) {
                    webView.evaluateJavascript(WebInjectionScripts.refreshMessageCategory(), null)
                } else {
                    mainPageLoading = true
                    webView.reload()
                }
            }
        }
        communityNotifications = CommunityNotificationMonitor(this, webView, communityBanner::enqueue)
        contentFrame = findViewById(R.id.contentFrame)
        val surfacePosition = contentFrame.indexOfChild(homePullRefresh)
        val surfaceParams = homePullRefresh.layoutParams
        contentFrame.removeView(homePullRefresh)
        communitySurface = CommunityBrowserSurface(this, webView, homePullRefresh) { action ->
            performCommunityToolbarAction(webView, action)
        }
        contentFrame.addView(communitySurface, surfacePosition, surfaceParams)
        communitySurface.onPageReady = { url ->
            revealHomeNavigationWhenDrawn(url)
            syncFeedImagePreloader()
        }
        pageNavigationMotion = PageNavigationMotion(homePullRefresh)
        homeNavigationMotion = HomeNavigationMotion(contentFrame, getColor(R.color.app_background)) {
            communitySurface.headerHeight
        }
        bottomNavigation = findViewById(R.id.bottomNavigation)
        bottomDivider = findViewById(R.id.bottomDivider)
        errorOverlay = findViewById(R.id.errorOverlay)
        progressBar = findViewById(R.id.progressBar)
        mobileDataWarningToast = findViewById(R.id.mobileDataWarningToast)
        navItems = listOf(
            findViewById(R.id.navHome),
            findViewById(R.id.navFollow),
            findViewById(R.id.navPublish),
            findViewById(R.id.navMessages),
            findViewById(R.id.navMine)
        )
        tabletParallelBrowser = TabletParallelBrowserController(
            context = this,
            contentFrame = contentFrame,
            masterWebView = webView,
            masterSurface = communitySurface,
            progressBar = progressBar,
            errorOverlay = errorOverlay,
            bridgeName = JS_BRIDGE_NAME,
            isActive = ::isParallelBrowsingActive,
            onSpaceChanged = ::syncTabletBrowsingMode,
            onDetailVisibilityChanged = {
                if (bottomNavigation.isSideRail && tabletParallelBrowser.hasVisibleSplit) invalidateHomeFeedRefresh()
                setBottomMenuVisibility(bottomMenuVisibility(webView.url))
                injectHideWebNavCss()
                syncFeedImagePreloader()
                syncHomeFeedRetention(webView.url)
            },
            onDetailWorkChanged = ::syncFeedImagePreloader,
            configureWebViewSettings = ::configureWebViewSettings,
            onDetailToolbarAction = ::performCommunityToolbarAction,
            createDetailWebViewClient = ::createTabletDetailWebViewClient,
            createDetailWebChromeClient = ::createDetailWebChromeClient,
            createBridge = { source -> NativeUiBridge(detailSource = source) }
        )
        if (bottomNavigation.isSideRail) {
            tabletParallelBrowser.prepareTabletLayout()
            webView.setOnScrollChangeListener { _, _, _, _, _ ->
                if (selectedTab == TAB_HOME && isRootUrl(webView.url)) postponeTabletHomeRefresh()
            }
        }
    }

    private fun supportsPullRefresh() = selectedTab == TAB_HOME || selectedTab == TAB_MESSAGES

    private fun canPullRefreshRootTab(): Boolean = supportsPullRefresh() &&
        pendingRootTab == null && !imagePreviewVisible && !mainPageLoading &&
        (selectedTab != TAB_MESSAGES || (!messageReplyOverlayVisible && pendingMessageType == null)) &&
        !pageHasMainFrameError && !tabletParallelBrowser.isFullscreenDetail && isRootUrl(webView.url)

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                recentHomeTap = null
                creativeShortcutTime = -10_000L
                homeTouchDown = if (isRootUrl(webView.url) && !imagePreviewVisible) {
                    val position = IntArray(2)
                    webView.getLocationOnScreen(position)
                    if (event.rawX >= position[0] && event.rawX < position[0] + webView.width &&
                        event.rawY >= position[1] && event.rawY < position[1] + webView.height
                    ) PointF(event.rawX, event.rawY) else null
                } else null
                tabletHomeTouchActive = bottomNavigation.isSideRail && selectedTab == TAB_HOME &&
                    !tabletParallelBrowser.isFullscreenDetail && homeTouchDown != null
                if (tabletHomeTouchActive) postponeTabletHomeRefresh()
            }
            MotionEvent.ACTION_MOVE -> {
                val start = homeTouchDown
                if (start != null) {
                    val slop = ViewConfiguration.get(this).scaledTouchSlop
                    if (kotlin.math.abs(event.rawX - start.x) > slop ||
                        kotlin.math.abs(event.rawY - start.y) > slop
                    ) homeTouchDown = null
                }
            }
            MotionEvent.ACTION_UP -> {
                if (homeTouchDown != null) {
                    recentHomeTap = PointF(event.rawX, event.rawY)
                    recentHomeTapTime = android.os.SystemClock.uptimeMillis()
                }
                homeTouchDown = null
                endTabletHomeTouch()
            }
            MotionEvent.ACTION_CANCEL -> {
                homeTouchDown = null
                endTabletHomeTouch()
            }
            MotionEvent.ACTION_POINTER_DOWN -> homeTouchDown = null
        }
        return super.dispatchTouchEvent(event)
    }

    private fun homeTapOrigin() =
        recentHomeTap?.takeIf { android.os.SystemClock.uptimeMillis() - recentHomeTapTime <= 1_000L }

    private fun showMobileDataWarningIfNeeded() {
        if (!AppPreferences.isMobileDataWarningEnabled(this)) return
        val connectivityManager = getSystemService(ConnectivityManager::class.java) ?: return
        val activeNetwork = connectivityManager.activeNetwork ?: return
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
            showMobileDataWarningOverlay()
        }
    }

    private fun checkDeviceSecurityEnvironment() {
        if (!AppPreferences.isDeviceSecurityCheckEnabled(this)) return
        Thread {
            val mayBeCompromised = DeviceSecurityEnvironment.mayBeCompromised()
            if (!mayBeCompromised) return@Thread
            runOnUiThread {
                if (isFinishing || isDestroyed ||
                    !AppPreferences.isDeviceSecurityCheckEnabled(this)
                ) {
                    return@runOnUiThread
                }
                AlertDialog.Builder(this)
                    .setTitle(R.string.device_security_warning_title)
                    .setMessage(R.string.device_security_warning_message)
                    .setPositiveButton(R.string.permission_confirm, null)
                    .setNegativeButton(R.string.device_security_do_not_remind) { _, _ ->
                        AppPreferences.setDeviceSecurityCheckEnabled(this, false)
                    }
                    .show()
            }
        }.start()
    }

    private fun showMobileDataWarningOverlay() {
        val yOffset = resources.displayMetrics.heightPixels * -0.16f
        hideMobileDataWarningRunnable?.let { mobileDataWarningToast.removeCallbacks(it) }

        mobileDataWarningToast.apply {
            text = getString(R.string.mobile_data_warning_toast)
            visibility = View.VISIBLE
            alpha = 0f
            translationY = yOffset + 18f
            bringToFront()
            animate()
                .alpha(1f)
                .translationY(yOffset)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }

        val hideRunnable = Runnable {
            mobileDataWarningToast.animate()
                .alpha(0f)
                .translationY(yOffset + 18f)
                .setDuration(220L)
                .withEndAction { mobileDataWarningToast.visibility = View.GONE }
                .start()
        }
        hideMobileDataWarningRunnable = hideRunnable
        mobileDataWarningToast.postDelayed(hideRunnable, MOBILE_DATA_WARNING_VISIBLE_MS)
    }

    private fun applySystemBarInsets() {
        val root = findViewById<View>(R.id.rootContainer)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            if (mainWindowInsets != insets) {
                mainWindowInsets = insets
                updateBottomMenuContentInset()
                if (isRootUrl(webView.url)) injectHideWebNavCss()
            }
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun updateMainSystemBarSpacing(menu: BottomMenuView) {
        val insets = mainWindowInsets ?: return
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val navigation = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
        val tappable = insets.getInsets(WindowInsetsCompat.Type.tappableElement())
        val gestureBottom = if (Build.VERSION.SDK_INT >= 29 &&
            !menu.isSideRail && menu.isVisibilityRequested &&
            navigation.bottom > 0 && navigation.bottom == bars.bottom &&
            tappable.bottom == 0 && !insets.isVisible(WindowInsetsCompat.Type.ime())
        ) navigation.bottom else 0
        // The menu (rather than the root) now keeps actionable controls above this inset.
        menu.applyBottomGestureInset(gestureBottom)
        val root = findViewById<View>(R.id.rootContainer)
        val bottom = bars.bottom - gestureBottom
        if (root.paddingLeft != bars.left || root.paddingTop != bars.top ||
            root.paddingRight != bars.right || root.paddingBottom != bottom
        ) {
            root.setPadding(bars.left, bars.top, bars.right, bottom)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        configureWebViewSettings(webView)
        webView.webViewClient = createWebViewClient()
        webView.webChromeClient = createMainWebChromeClient()
        webView.addJavascriptInterface(NativeUiBridge(allowTabletRouting = true), JS_BRIDGE_NAME)
        webView.setBackgroundColor(ContextCompat.getColor(this, R.color.app_background))
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebViewSettings(targetWebView: WebView) {
        targetWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            builtInZoomControls = false
            displayZoomControls = false
        }
    }

    private fun isParallelBrowsingActive(): Boolean {
        return WindowLayout.isTabletLandscapeLayout(this) &&
            bottomNavigation.isSideRail &&
            tabletParallelBrowser.hasMeasuredSpace() &&
            AppPreferences.isParallelBrowsingEnabled(this)
    }

    private fun syncTabletBrowsingMode() {
        val active = isParallelBrowsingActive()
        if (!active && !tabletParallelBrowser.isFullscreenDetail) closeTabletDetailPane()
        if (selectedTab == TAB_HOME) injectTabletThreadSplitInterceptor()
        else removeTabletThreadSplitInterceptor()
        injectHideWebNavCss()
    }

    private fun configureBottomNavigation() {
        bottomNavigation.onSelectionPreviewChanged = {
            selectNativeTab(selectedTab)
            syncFeedImagePreloader()
        }
        fun bindTabClick(tab: Int, action: () -> Unit) {
            navItems[tab].setOnClickListener { if (bottomNavigation.isVisibilityRequested) action() }
        }

        bindTabClick(TAB_HOME) { openRootTab(TAB_HOME) }
        bindTabClick(TAB_FOLLOW) { openRootTab(TAB_FOLLOW) }
        bindTabClick(TAB_PUBLISH) {
            val requestId = ++rootTabRequestId
            homeNavigationMotion.cancel()
            pageNavigationMotion.cancel()
            homePullRefresh.cancelPull()
            selectedTab = TAB_PUBLISH
            closeTabletDetailPane()
            applyFeedPreloadScreens(0)
            selectNativeTab(TAB_PUBLISH)
            pendingRootTab = null
            syncHomeFeedRetention(webView.url)
            navigateRetainingHome(publish = true, requestId)
        }
        bindTabClick(TAB_MESSAGES) { openRootTab(TAB_MESSAGES) }
        bindTabClick(TAB_MINE) { openRootTab(TAB_MINE) }
    }

    internal fun openForegroundNotification(type: CommunityMessageType) {
        openRootTab(TAB_MESSAGES, type, retainTabletSplit = true)
    }

    private fun openRootTab(tab: Int, messageType: CommunityMessageType? = null, retainTabletSplit: Boolean = false) {
        if (returnToNativeSettingsPending) {
            clearOfficialVisit()
            resetWebViewVisualState()
        }
        val requestId = ++rootTabRequestId
        pendingMessageType = messageType
        homeNavigationMotion.cancel()
        pageNavigationMotion.cancel()
        homePullRefresh.cancelPull()
        selectedTab = tab
        pendingRootTab = tab
        val keepSplit = when {
            retainTabletSplit && bottomNavigation.isSideRail -> tabletParallelBrowser.suspendSplitForNotification()
            tab == TAB_HOME -> tabletParallelBrowser.hasSuspendedSplit
            else -> false
        }
        if (!keepSplit) closeTabletDetailPane()
        else if (retainTabletSplit) WindowCompat.getInsetsController(window, webView).hide(WindowInsetsCompat.Type.ime())
        selectNativeTab(tab)
        applyFeedPreloadScreens(0)
        if (messageReplyOverlayVisible) setBottomMenuVisibility(bottomMenuVisibility(webView.url))
        communitySurface.sync(webView.url, homeSelected = tab == TAB_HOME, imagePreview = imagePreviewVisible)
        if (tab == TAB_HOME) injectTabletThreadSplitInterceptor()
        else removeTabletThreadSplitInterceptor()

        syncHomeFeedRetention(webView.url)
        if (!isRootUrl(webView.url)) {
            navigateRetainingHome(publish = false, requestId)
        } else if (!mainPageLoading) {
            clickWebNavItem(tab, CLICK_RETRY_COUNT)
        }
    }

    private fun navigateRetainingHome(publish: Boolean, requestId: Int) {
        val fallback = if (publish) RELEASE_URL else HOME_URL
        val fromUrl = webView.url
        if (mainPageLoading || fromUrl == null || !isInternalMobileUri(Uri.parse(fromUrl))) {
            webView.loadUrl(fallback)
            return
        }
        webView.evaluateJavascript(WebInjectionScripts.navigateRetainingHome(publish)) { result ->
            if (result != "true" && !isDestroyed && rootTabRequestId == requestId && webView.url == fromUrl) {
                webView.loadUrl(fallback)
            }
        }
    }

    private fun syncHomeFeedRetention(url: String?) {
        if (mainPageLoading) return
        val showingHome = isRootUrl(url) && selectedTab == TAB_HOME && !tabletParallelBrowser.isFullscreenDetail
        val changed = homeFeedRetention.update(
            showingHome, android.os.SystemClock.elapsedRealtime(), AppPreferences.getHomeFeedRetentionMinutes(this)
        )
        if (!showingHome && changed) invalidateHomeFeedRefresh()
        if (showingHome && changed && bottomNavigation.isSideRail) postponeTabletHomeRefresh()
        if (showingHome && homeFeedRetention.refreshPending && !homeFeedRefreshRunning && canRefreshRetainedHome()) {
            homeFeedRefreshRunning = true
            refreshRetainedHomeFeed(++homeFeedRefreshRevision, HOME_FEED_REFRESH_ATTEMPTS)
        }
    }

    private fun canRefreshRetainedHome(): Boolean = !isDestroyed && feedPreloadForeground &&
        isRootUrl(webView.url) && selectedTab == TAB_HOME && pendingRootTab == null && !mainPageLoading &&
        !pageHasMainFrameError && !imagePreviewVisible && !tabletParallelBrowser.isFullscreenDetail &&
        (!bottomNavigation.isSideRail || (!tabletParallelBrowser.hasVisibleSplit && !tabletHomeTouchActive &&
            android.os.SystemClock.uptimeMillis() >= tabletHomeQuietUntil))

    private fun postponeTabletHomeRefresh() {
        tabletHomeQuietUntil = android.os.SystemClock.uptimeMillis() + TABLET_HOME_IDLE_MS
        scheduleTabletHomeRefreshIfIdleSoon()
    }

    private fun endTabletHomeTouch() {
        if (!tabletHomeTouchActive) return
        tabletHomeTouchActive = false
        postponeTabletHomeRefresh()
    }

    private fun invalidateHomeFeedRefresh() {
        webView.removeCallbacks(tabletHomeRefreshWhenIdle)
        homeFeedRefreshRevision++
        homeFeedRefreshRunning = false
    }

    private fun refreshRetainedHomeFeed(revision: Int, attempts: Int) {
        if (revision != homeFeedRefreshRevision) return
        if (!canRefreshRetainedHome()) {
            homeFeedRefreshRunning = false
            scheduleTabletHomeRefreshIfIdleSoon()
            return
        }
        webView.evaluateJavascript(WebInjectionScripts.refreshRetainedHomeFeed()) { result ->
            if (revision != homeFeedRefreshRevision) return@evaluateJavascript
            when {
                result == "\"refreshed\"" -> {
                    homeFeedRetention.refreshStarted()
                    homeFeedRefreshRunning = false
                }
                result == "\"reload\"" && canRefreshRetainedHome() -> {
                    homeFeedRetention.refreshStarted()
                    homeFeedRefreshRunning = false
                    mainPageLoading = true
                    webView.reload()
                }
                attempts > 1 && canRefreshRetainedHome() -> webView.postDelayed(
                    { refreshRetainedHomeFeed(revision, attempts - 1) }, CLICK_RETRY_DELAY_MS
                )
                else -> {
                    homeFeedRefreshRunning = false
                    scheduleTabletHomeRefreshIfIdleSoon()
                }
            }
        }
    }

    private fun scheduleTabletHomeRefreshIfIdleSoon() {
        val delay = tabletHomeQuietUntil - android.os.SystemClock.uptimeMillis()
        webView.removeCallbacks(tabletHomeRefreshWhenIdle)
        if (bottomNavigation.isSideRail && delay > 0 && !tabletHomeTouchActive && feedPreloadForeground &&
            homeFeedRetention.refreshPending && !tabletParallelBrowser.hasVisibleSplit && selectedTab == TAB_HOME
        ) {
            webView.postDelayed(tabletHomeRefreshWhenIdle, delay)
        }
    }

    private fun selectNativeTab(tab: Int) {
        val preview = bottomNavigation.previewItem
        navItems.forEachIndexed { index, item ->
            val selected = index == tab
            setSelectedRecursively(item, selected, if (preview == null) selected else item === preview)
        }
        bottomNavigation.invalidate()
    }

    private fun applyAccentColor() {
        progressBar.progressTintList = ColorStateList.valueOf(AppAccentColor.color(this))
        if (::navItems.isInitialized) {
            selectNativeTab(selectedTab)
        }
    }

    private fun setSelectedRecursively(view: View, selected: Boolean, highlighted: Boolean) {
        view.isSelected = selected
        val tintColor = if (highlighted) {
            AppAccentColor.color(this)
        } else {
            ContextCompat.getColor(this, R.color.nav_unselected)
        }
        when (view) {
            is TextView -> view.setTextColor(tintColor)
            is ImageView -> view.imageTintList = ColorStateList.valueOf(tintColor)
        }
        if (view is android.view.ViewGroup) {
            for (index in 0 until view.childCount) {
                setSelectedRecursively(view.getChildAt(index), selected, highlighted)
            }
        }
    }

    private fun createWebViewClient() = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            return handleMainFrameNavigation(request.url)
        }

        @Suppress("DEPRECATION")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
            return handleMainFrameNavigation(Uri.parse(url))
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            mainPageLoading = true
            homeFeedRetention.resetForNewDocument()
            invalidateHomeFeedRefresh()
            if (pendingRootTab == null && isRootUrl(url) &&
                (selectedTab == TAB_MINE || (isRootUrl(lastMasterUrl) && selectedTab in setOf(TAB_FOLLOW, TAB_MESSAGES)))
            ) {
                pendingRootTab = selectedTab
            }
            applyFeedPreloadScreens(0)
            darkStyleRequests.remove(view)
            if (url != automaticRetryTargetUrl) {
                mainFrameAutomaticRetryCount = 0
                automaticRetryTargetUrl = null
            }
            pageHasMainFrameError = false
            imagePreviewVisible = false
            messageReplyOverlayVisible = false
            errorOverlay.visibility = View.GONE
            scheduleMainFrameLoadWatchdog(url)
            markOfficialFeatureReached(url)
            updateNativeChrome(url)
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (view.url != url) return
            mainPageLoading = false
            FeedbackLog.add(this@MainActivity, feedbackPage(url), FeedbackLog.Event.OPENED)
            verifyMainFrameHasVisibleContent(url)
            updateNativeChrome(url)
            communitySurface.applyWebHeader()
            injectImagePreviewObserver()
            watchCommunityWrites(view)
            injectDarkModeStyles(url)
            injectEnhancedLikeInteraction(url)
            injectThreadShareInterceptor(url)
            injectBrowsingHistoryCollector(url)
            syncSignAuthToken()
            communityNotifications.refresh()
            finishOfficialFeatureTransitionIfNeeded(url)
            revealHomeNavigationWhenDrawn(url)
            syncAnimatedPageBack(url)
            syncSearchCancel(url)

            if (!pageHasMainFrameError) {
                errorOverlay.visibility = View.GONE
            }

            if (isRootUrl(url)) {
                injectMessageListDedupe()
                injectHideWebNavCss()
                injectNativeSettingsShortcut()
                injectHomeEnhancements()
                injectTabletThreadSplitInterceptor()
                pendingRootTab?.let { clickWebNavItem(it, CLICK_RETRY_COUNT) }
                showSignRefreshNoticeIfPending()
                attemptAutoSignIn()
            } else {
                removeHideWebNavCss()
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            injectDarkModeStyles(url)
            injectEnhancedLikeInteraction(url)
            injectThreadShareInterceptor(url)
            injectBrowsingHistoryCollector(url)
            markOfficialFeatureReached(url)
            if (shouldReturnToNativeSettings(url)) {
                // 官方“退出登录”在 /set 上 push 新首页，普通返回则回到访问设置前的历史项。
                val history = view.copyBackForwardList()
                val previous = history.currentIndex - 1
                if (officialSettingsVisible && isSettingsUrl(lastMasterUrl) &&
                    previous > officialRootIndex && isSettingsUrl(history.getItemAtIndex(previous)?.url)
                ) {
                    clearOfficialVisit()
                    restoreRootTabBehindSettings(TAB_HOME)
                    // 不清空整条历史；系统返回时跳过已退出的设置页。
                } else {
                    returnToNativeSettings(resetWebViewToHome = false)
                }
            }
            if (isSettingsUrl(url) && !officialSettingsVisible) {
                openNativeSettings()
                if (view.canGoBack()) view.goBack() else view.loadUrl(HOME_URL)
                return
            }
            // SPA 返回时由官网 keep-alive 和 hash_flag 决定实际栏目，不能强制切回“我的”。
            if (!isSettingsUrl(url) && !returnToNativeSettingsPending) officialSettingsVisible = false
            updateNativeChrome(url)
            communitySurface.applyWebHeader()
            if (!mainPageLoading) {
                pageNavigationMotion.returnCommitted(url)
                revealHomeNavigationWhenDrawn(url)
            }
            syncAnimatedPageBack(url)
            syncSearchCancel(url)
            if (isRootUrl(url)) {
                injectMessageListDedupe()
                injectHideWebNavCss()
                injectNativeSettingsShortcut()
                injectHomeEnhancements()
                injectTabletThreadSplitInterceptor()
                if (!mainPageLoading) pendingRootTab?.let { clickWebNavItem(it, CLICK_RETRY_COUNT) }
            } else {
                removeHideWebNavCss()
            }
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            injectDarkModeStyles(url)
            communitySurface.applyWebHeader()
            pageNavigationMotion.returnCommitted(url)
            if (isRootUrl(url)) injectTabletThreadSplitInterceptor()
            finishOfficialFeatureTransitionIfNeeded(url)
            revealHomeNavigationWhenDrawn(url)
            view.postDelayed(
                { verifyMainFrameHasVisibleContent(url) },
                MAIN_FRAME_RENDER_CHECK_DELAY_MS
            )
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            if (request.isForMainFrame) showLoadError(request.url.toString())
        }

        override fun onReceivedHttpError(
            view: WebView,
            request: WebResourceRequest,
            errorResponse: WebResourceResponse
        ) {
            if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                showLoadError(request.url.toString())
            }
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: android.net.http.SslError) {
            // 证书异常必须中止，不能为方便而绕过 HTTPS 校验。
            handler.cancel()
            showLoadError(error.url ?: view.url ?: HOME_URL)
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail
        ): Boolean {
            cancelMainFrameLoadWatchdog()
            FeedbackLog.add(this@MainActivity, FeedbackLog.Page.COMMUNITY, FeedbackLog.Event.RENDERER_EXITED)
            if (!isFinishing && !isDestroyed) {
                view.post { recreate() }
            }
            return true
        }
    }

    private fun createTabletDetailWebViewClient() = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            tabletDetailTestResponse?.invoke(request) ?: super.shouldInterceptRequest(view, request)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            return handleTabletDetailNavigation(view, request.url)
        }

        @Suppress("DEPRECATION")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
            return handleTabletDetailNavigation(view, Uri.parse(url))
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (view !== tabletParallelBrowser.detailWebView) return
            if (view.url != url) return
            if (closeTabletDetailPaneIfReturnedToMaster(url)) return
            tabletParallelBrowser.onLoadCommitted(view, url)
            tabletParallelBrowser.onDocumentFinished(view, url)
            injectTabletDetailScripts(view, url)
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            darkStyleRequests.remove(view)
            tabletParallelBrowser.onLoadStarted(view, url)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (view !== tabletParallelBrowser.detailWebView || view.url != url) return
            if (closeTabletDetailPaneIfReturnedToMaster(url)) return
            tabletParallelBrowser.onLoadCommitted(view, url)
            injectTabletDetailScripts(view, url)
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            if (view !== tabletParallelBrowser.detailWebView || view.url != url) return
            tabletParallelBrowser.onPageCommitVisible(view, url)
            injectDarkModeStyles(url, view)
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            if (request.isForMainFrame) {
                tabletParallelBrowser.showLoadError(view, request.url.toString())
            }
        }

        override fun onReceivedHttpError(
            view: WebView,
            request: WebResourceRequest,
            errorResponse: WebResourceResponse
        ) {
            if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                tabletParallelBrowser.showLoadError(view, request.url.toString())
            }
        }

        override fun onReceivedSslError(
            view: WebView,
            handler: SslErrorHandler,
            error: android.net.http.SslError
        ) {
            handler.cancel()
            tabletParallelBrowser.showLoadError(view, error.url)
            Toast.makeText(this@MainActivity, R.string.page_load_failed, Toast.LENGTH_SHORT).show()
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail
        ): Boolean {
            if (view === tabletParallelBrowser.detailWebView) tabletParallelBrowser.close(animate = false)
            FeedbackLog.add(this@MainActivity, FeedbackLog.Page.THREAD, FeedbackLog.Event.RENDERER_EXITED)
            return true
        }
    }

    private fun createMainWebChromeClient() = createWebChromeClient(updateMainProgress = true)

    private fun createDetailWebChromeClient() = createWebChromeClient(updateMainProgress = false)

    private fun createWebChromeClient(updateMainProgress: Boolean) = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (!updateMainProgress) return
            progressBar.progress = newProgress
            progressBar.visibility = if (newProgress in 0..99) View.VISIBLE else View.GONE
        }

        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams
        ): Boolean {
            this@MainActivity.filePathCallback?.onReceiveValue(null)
            this@MainActivity.filePathCallback = filePathCallback
            pendingAcceptTypes = fileChooserParams.acceptTypes
                .filter { it.isNotBlank() }
                .toTypedArray()
            pendingAllowMultiple = fileChooserParams.mode == FileChooserParams.MODE_OPEN_MULTIPLE

            if (acceptsImages() && !hasPermission(Manifest.permission.CAMERA)) {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            } else {
                launchFileChooser()
            }
            return true
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String,
            callback: GeolocationPermissions.Callback
        ) {
            if (!isTrustedOrigin(origin)) {
                callback.invoke(origin, false, false)
                return
            }

            geolocationCallback?.invoke(geolocationOrigin, false, false)
            geolocationOrigin = origin
            geolocationCallback = callback

            if (hasLocationPermission()) {
                finishGeolocationRequest(true)
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }

        override fun onGeolocationPermissionsHidePrompt() {
            finishGeolocationRequest(false)
        }

    }

    private fun handleTabletDetailNavigation(view: WebView, uri: Uri): Boolean {
        val normalizedInternalUri = normalizeInternalNavigationUri(uri)
        if (isRootUrl((normalizedInternalUri ?: uri).toString())) {
            closeTabletDetailPane()
            return true
        }
        if (normalizedInternalUri != null && normalizedInternalUri != uri) {
            view.loadUrl(normalizedInternalUri.toString())
            return true
        }
        if (isSettingsUrl(uri.toString())) {
            closeTabletDetailPane()
            openNativeSettings()
            return true
        }
        if (isInternalAppUri(uri) || normalizedInternalUri != null) return false
        openExternalUrl(uri)
        return true
    }

    private fun watchCommunityWrites(view: WebView) {
        if (isInternalMobileUri(Uri.parse(view.url ?: return))) {
            view.evaluateJavascript(WebInjectionScripts.watchCommunityWrites(CommunityPlan.active(this)), null)
        }
    }

    private fun injectTabletDetailScripts(targetWebView: WebView, url: String) {
        watchCommunityWrites(targetWebView)
        injectDarkModeStyles(url, targetWebView)
        injectImagePreviewObserver(targetWebView)
        injectEnhancedLikeInteraction(url, targetWebView)
        injectThreadShareInterceptor(url, targetWebView)
        injectBrowsingHistoryCollector(url, targetWebView)
    }

    private fun closeTabletDetailPaneIfReturnedToMaster(url: String?): Boolean {
        return tabletParallelBrowser.closeIfReturnedToMaster(url, ::isRootUrl)
    }

    private fun handleMainFrameNavigation(uri: Uri): Boolean {
        val normalizedInternalUri = normalizeInternalNavigationUri(uri)
        val targetUri = normalizedInternalUri ?: uri
        if (isRootUrl(webView.url)) {
            if (isThreadInfoUri(targetUri)) {
                openHomeThreadWithMotion(targetUri)
                return true
            }
            if (isHomeShortcut(targetUri)) {
                startHomeShortcutMotion(targetUri)
            }
        }
        if (normalizedInternalUri != null && normalizedInternalUri != uri) {
            webView.loadUrl(normalizedInternalUri.toString())
            return true
        }
        if (shouldReturnToNativeSettings(uri.toString())) {
            returnToNativeSettings(resetWebViewToHome = true)
            return true
        }
        if (isSettingsUrl(uri.toString())) {
            if (officialSettingsVisible) return false
            openNativeSettings()
            return true
        }
        if (!returnToNativeSettingsPending) officialSettingsVisible = false
        if (isInternalAppUri(uri) || normalizedInternalUri != null) return false
        openExternalUrl(uri)
        return true
    }

    private fun shouldOpenInTabletDetail(uri: Uri): Boolean {
        return isParallelBrowsingActive() &&
            selectedTab == TAB_HOME &&
            isRootUrl(webView.url) &&
            isThreadInfoUri(uri)
    }

    private fun isSettingsUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        return uri.scheme == "https" &&
            uri.host.equals(TARGET_HOST, ignoreCase = true) &&
            (uri.path == "/m/set" || uri.path == "/m/set/")
    }

    private fun openNativeSettings(categoryScrollY: Int = 0) {
        if (openingNativeSettings) return
        openingNativeSettings = true
        val options = ActivityOptions.makeCustomAnimation(
            this,
            R.anim.settings_enter,
            R.anim.activity_hold
        )
        val settingsIntent = Intent(this, SettingsActivity::class.java)
        if (categoryScrollY > 0) settingsIntent.putExtra(EXTRA_SETTINGS_CATEGORY_SCROLL_Y, categoryScrollY)
        startActivity(settingsIntent, options.toBundle())
    }

    private fun openBrowsingHistory() {
        if (openingBrowsingHistory) return
        openingBrowsingHistory = true
        val options = ActivityOptionsCompat.makeCustomAnimation(
            this,
            R.anim.settings_enter,
            R.anim.activity_hold
        )
        browsingHistoryLauncher.launch(Intent(this, BrowsingHistoryActivity::class.java), options)
    }

    private fun markOfficialFeatureReached(url: String?) {
        if (!returnToNativeSettingsPending || officialFeatureReached || url.isNullOrBlank()) return
        val path = runCatching { Uri.parse(url).path }.getOrNull()
        if (path == officialFeatureTargetPath) officialFeatureReached = true
    }

    private fun shouldReturnToNativeSettings(url: String?): Boolean {
        return returnToNativeSettingsPending && officialFeatureReached && isRootUrl(url)
    }

    private fun clearOfficialVisit() {
        intent.removeExtra(EXTRA_SETTINGS_CATEGORY_SCROLL_Y)
        intent.removeExtra(EXTRA_RETURN_TO_NATIVE_SETTINGS)
        intent.removeExtra(EXTRA_ALLOW_OFFICIAL_SETTINGS)
        returnToNativeSettingsPending = false
        officialFeatureReached = false
        officialFeatureTargetPath = null
        officialSettingsVisible = false
        officialRootIndex = -1
    }

    private fun returnToNativeSettings(resetWebViewToHome: Boolean) {
        val categoryScrollY = intent.getIntExtra(EXTRA_SETTINGS_CATEGORY_SCROLL_Y, 0)
        val originIndex = officialRootIndex
        clearOfficialVisit()
        if (officialFeatureTransitionPending) resetWebViewVisualState()
        restoreRootTabBehindSettings(officialFeatureOriginTab)
        if (resetWebViewToHome && !isRootUrl(webView.url)) {
            val history = webView.copyBackForwardList()
            val offset = originIndex - history.currentIndex
            if (originIndex >= 0 && offset < 0 && isRootUrl(history.getItemAtIndex(originIndex)?.url) &&
                webView.canGoBackOrForward(offset)
            ) webView.goBackOrForward(offset) else webView.loadUrl(HOME_URL)
        }
        openNativeSettings(categoryScrollY)
    }

    private fun restoreRootTabBehindSettings(tab: Int) {
        ++rootTabRequestId
        val rootTab = tab.takeIf { it in setOf(TAB_HOME, TAB_FOLLOW, TAB_MESSAGES, TAB_MINE) }
            ?: TAB_MINE
        selectedTab = rootTab
        selectNativeTab(rootTab)
        pendingRootTab = rootTab.takeUnless { it == TAB_HOME }
    }

    private fun prepareOfficialFeatureTransition() {
        officialFeatureTransitionPending = true
        webView.animate().cancel()
        webView.alpha = 0f
        webView.translationX = webTransitionDistance()
        setBottomMenuVisibility(View.GONE)
        progressBar.visibility = View.VISIBLE
    }

    private fun finishOfficialFeatureTransitionIfNeeded(url: String?) {
        if (!officialFeatureTransitionPending || url.isNullOrBlank()) return
        val path = runCatching { Uri.parse(url).path }.getOrNull()
        if (path != officialFeatureTargetPath) return
        officialFeatureTransitionPending = false
        webView.animate().cancel()
        webView.alpha = WEB_TRANSITION_DIM_ALPHA
        webView.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(SETTINGS_TRANSITION_DURATION_MS)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun openHomeThreadWithMotion(uri: Uri) {
        val url = uri.toString()
        if (homeNavigationMotion.expects(url) || pageNavigationMotion.expects(url)) return
        applyFeedPreloadScreens(0)
        val shortcut = isHomeShortcut(uri)
        val parallel = isParallelBrowsingActive()
        val tap = homeTapOrigin()
        val tappedAt = if (tap != null) recentHomeTapTime else android.os.SystemClock.uptimeMillis()
        if (shouldOpenInTabletDetail(uri) && openTabletDetailPane(uri, tappedAt = tappedAt)) return
        val diffusion = !shortcut && !parallel && AppPreferences.usesDiffusionThreadAnimation(this)
        if (selectedTab == TAB_HOME && isRootUrl(webView.url) &&
            uri.getQueryParameter("id")?.toLongOrNull()?.let { it > 0L } == true
        ) {
            if (diffusion) {
                homeNavigationMotion.startDiffusion(url, tap, holdForHandoff = true) {
                    val presented = homeNavigationMotion.handoffCompletion()
                    if (openTabletDetailPane(uri, fullScreen = true, immediateOpen = true, tappedAt = tappedAt)) {
                        tabletParallelBrowser.whenDetailPresented(presented)
                    } else {
                        presented()
                    }
                }
            } else {
                openTabletDetailPane(uri, fullScreen = true, slideIn = !shortcut, slideOut = !shortcut,
                    tappedAt = tappedAt)
            }
        } else if (parallel) {
            webView.loadUrl(url)
        } else if (shortcut) {
            startHomeShortcutMotion(uri)
            webView.loadUrl(url)
        } else if (diffusion) {
            homeNavigationMotion.startDiffusion(url, homeTapOrigin()) { webView.loadUrl(url) }
        } else {
            prepareThreadSlide(uri)
            webView.loadUrl(url)
        }
    }

    private fun prepareThreadSlide(uri: Uri) {
        val id = uri.getQueryParameter("id")
        pageNavigationMotion.prepareThreadEntry { url ->
            val destination = Uri.parse(url)
            isThreadInfoUri(destination) && destination.getQueryParameter("id") == id
        }
    }

    private fun revealHomeNavigationWhenDrawn(url: String) {
        if (communitySurface.waitingFor(url)) return
        if (!homeNavigationMotion.expects(url) && !pageNavigationMotion.expects(url)) return
        webView.postVisualStateCallback(0L, object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (isDestroyed || webView.url != url) return
                homeNavigationMotion.destinationDrawn(url)
                pageNavigationMotion.destinationDrawn(url)
            }
        })
    }

    private fun isHomeShortcut(uri: Uri): Boolean = selectedTab == TAB_HOME &&
        (WebRouteRules.isHomeShortcut(uri) ||
            ((isInternalAppUri(uri) || normalizeInternalNavigationUri(uri) != null) &&
                android.os.SystemClock.uptimeMillis() - creativeShortcutTime < 1_200L))

    private fun startHomeShortcutMotion(uri: Uri) {
        activeHomeShortcut = uri
        val path = uri.path.orEmpty()
        val wiki = path == "/wikiMobile" || path.startsWith("/wikiMobile/")
        homeNavigationMotion.start(uri.toString(), singleFade = !wiki)
    }

    private fun isShortcutPage(uri: Uri): Boolean =
        (!isThreadInfoUri(uri) && WebRouteRules.isHomeShortcut(uri)) ||
            activeHomeShortcut?.let { shortcut ->
                isInternalAppUri(uri) && uri.path == shortcut.path &&
                    uri.getQueryParameter("id") == shortcut.getQueryParameter("id")
            } == true

    private fun syncSearchCancel(url: String) {
        val uri = Uri.parse(url)
        if (isInternalMobileUri(uri) && uri.path?.trimEnd('/') == "/m/search") {
            webView.evaluateJavascript(WebInjectionScripts.searchCancelBack(), null)
        }
    }

    private fun syncAnimatedPageBack(url: String) {
        val uri = Uri.parse(url)
        if (isThreadInfoUri(uri) || isShortcutPage(uri)) {
            webView.evaluateJavascript(WebInjectionScripts.animatePageBack(), null)
        }
    }

    private fun animatePageExit(url: String, navigate: () -> Unit): Boolean {
        if (imagePreviewVisible) return false
        val uri = Uri.parse(url)
        if (isParallelBrowsingActive() && isThreadInfoUri(uri)) return false
        val shortcut = isShortcutPage(uri)
        val slide = !shortcut && isThreadInfoUri(uri)
        if (!shortcut && !slide) return false
        homeNavigationMotion.cancel()
        pageNavigationMotion.exit(url, slide, navigate)
        return true
    }

    private fun performCommunityToolbarAction(view: WebView, action: CommunityBrowserSurface.Action) {
        val url = view.url
        val detailPane = view === tabletParallelBrowser.detailWebView
        if (detailPane && action in setOf(CommunityBrowserSurface.Action.BACK, CommunityBrowserSurface.Action.HOME)) {
            if (action == CommunityBrowserSurface.Action.HOME) closeTabletDetailPane() else handleBackNavigation()
            return
        }
        if (url == null) return
        val home = isRootUrl(url)
        val thread = isThreadInfoUri(Uri.parse(url))
        if ((action == CommunityBrowserSurface.Action.SEARCH && !home) ||
            (action != CommunityBrowserSurface.Action.SEARCH && !thread)
        ) return
        val click = {
            view.evaluateJavascript(WebInjectionScripts.clickCommunityHeader(action)) { result ->
                if (isDestroyed || view.url != url) return@evaluateJavascript
                if (result != "true") when (action) {
                    CommunityBrowserSurface.Action.SEARCH -> view.loadUrl(WebConstants.siteUrl("/m/search"))
                    CommunityBrowserSurface.Action.BACK ->
                        if (view.canGoBack()) view.goBack() else view.loadUrl(HOME_URL)
                    CommunityBrowserSurface.Action.HOME -> openRootTab(TAB_HOME)
                    else -> Unit
                }
                if (action == CommunityBrowserSurface.Action.FAVORITE && result == "true") {
                    view.postDelayed({
                        if (!isDestroyed && view.url == url) {
                            if (detailPane) tabletParallelBrowser.refreshFavorite() else communitySurface.refreshFavorite()
                        }
                    }, 600L)
                }
            }
        }
        if (!detailPane && (action == CommunityBrowserSurface.Action.BACK ||
                action == CommunityBrowserSurface.Action.HOME) && animatePageExit(url, click)
        ) return
        click()
    }

    private fun webTransitionDistance(): Float {
        val ratio = if (WindowLayout.isTabletLayout(this)) {
            WEB_TRANSITION_TABLET_DISTANCE_RATIO
        } else {
            WEB_TRANSITION_DISTANCE_RATIO
        }
        return resources.displayMetrics.widthPixels * ratio
    }

    private fun openTabletDetailPane(
        uri: Uri, fullScreen: Boolean = false, slideIn: Boolean = true, slideOut: Boolean = true,
        immediateOpen: Boolean = false, tappedAt: Long
    ): Boolean {
        if (uri.getQueryParameter("id")?.toLongOrNull()?.let { it > 0L } != true) return false
        val detailUri = if (uri.getQueryParameter("back_url").isNullOrBlank()) {
            uri.buildUpon().appendQueryParameter("back_url", "/").build()
        } else uri
        return tabletParallelBrowser.open(detailUri.toString(), fullScreen, slideIn, slideOut,
            immediateOpen, tappedAt)
    }

    private fun closeTabletDetailPane() = tabletParallelBrowser.close()

    private fun updateNativeChrome(url: String?) {
        if (url != null && isRootUrl(lastMasterUrl) && !isRootUrl(url) &&
            !homeNavigationMotion.isRunning && !pageNavigationMotion.isEntering && homeTapOrigin() != null
        ) {
            val uri = Uri.parse(url)
            val shortcut = isHomeShortcut(uri)
            val thread = isThreadInfoUri(uri)
            val splitThread = thread && isParallelBrowsingActive()
            if (shortcut && !splitThread) {
                startHomeShortcutMotion(uri)
            } else if (thread && !splitThread) {
                if (AppPreferences.usesDiffusionThreadAnimation(this)) {
                    homeNavigationMotion.startDiffusion(url, homeTapOrigin())
                } else {
                    prepareThreadSlide(uri)
                }
            }
        }
        if (lastMasterUrl != url) signNavigationRevision++
        lastMasterUrl = url
        if (isRootUrl(url)) activeHomeShortcut = null
        if (!isRootUrl(url)) {
            messageReplyOverlayVisible = false
            if (!tabletParallelBrowser.hasSuspendedSplit) tabletParallelBrowser.close(animate = false)
        }
        syncPublishExitSelection(url)
        communitySurface.sync(url, homeSelected = selectedTab == TAB_HOME, imagePreview = imagePreviewVisible)
        val visibility = bottomMenuVisibility(url)
        if (visibility != View.VISIBLE || !supportsPullRefresh()) homePullRefresh.cancelPull()
        setBottomMenuVisibility(visibility)
        syncFeedImagePreloader()
        syncHomeFeedRetention(url)
    }

    private fun bottomMenuVisibility(url: String?): Int =
        if (isRootUrl(url) && !imagePreviewVisible && !tabletParallelBrowser.isFullscreenDetail &&
            !(selectedTab == TAB_MESSAGES && messageReplyOverlayVisible)
        ) View.VISIBLE
        else View.GONE

    private fun applyBottomMenuSettings() {
        val menu = bottomNavigation
        menu.applySettings(
            floating = AppPreferences.isFloatingBottomMenuEnabled(this),
            slide = AppPreferences.isBottomMenuSlideEnabled(this),
            glassEnabled = AppPreferences.isBottomMenuGlassEnabled(this),
            dark = appliedDarkMode
        )
        if (menu.isSideRail) {
            positionTabletRail(menu)
            menu.syncVisibilityDivider(bottomDivider)
        }
        updateBottomMenuContentInset()
    }

    private fun positionTabletRail(menu: BottomMenuView) {
        val root = menu.parent as LinearLayout
        val divider = bottomDivider ?: return
        val atEnd = AppPreferences.isTabletMenuOnRight(this) xor
            (root.layoutDirection == View.LAYOUT_DIRECTION_RTL)
        if ((root.indexOfChild(menu) > root.indexOfChild(contentFrame)) == atEnd) return
        root.removeView(menu)
        root.removeView(divider)
        if (atEnd) {
            root.addView(divider)
            root.addView(menu)
        } else {
            root.addView(menu, 0)
            root.addView(divider, 1)
        }
    }

    private fun setBottomMenuVisibility(visibility: Int) {
        if (!bottomNavigation.transitionVisibility(visibility == View.VISIBLE, bottomDivider)) return
        updateBottomMenuContentInset()
        if (isRootUrl(webView.url)) injectHideWebNavCss()
    }

    private fun updateBottomMenuContentInset() {
        val menu = bottomNavigation
        updateMainSystemBarSpacing(menu)
        val params = contentFrame.layoutParams as? FrameLayout.LayoutParams ?: return
        val inset = if (!menu.isFloating && menu.isVisibilityRequested) menu.layoutParams.height else 0
        if (params.bottomMargin != inset) {
            params.bottomMargin = inset
            contentFrame.layoutParams = params
        }
    }

    private fun syncPublishExitSelection(url: String?) {
        if (selectedTab != TAB_PUBLISH || pendingRootTab != null || !isRootUrl(url)) return
        selectedTab = TAB_HOME
        pendingRootTab = TAB_HOME
        selectNativeTab(TAB_HOME)
    }

    private fun injectImagePreviewObserver(targetWebView: WebView = webView) {
        if (!isInternalMobileUri(Uri.parse(targetWebView.url ?: return))) return
        targetWebView.evaluateJavascript(
            WebInjectionScripts.imagePreviewObserver(
                JS_BRIDGE_NAME,
                observeMessageReply = targetWebView === webView,
                includeLegacyReplyPopups = bottomNavigation.isSideRail,
                disableMaskLabel = getString(R.string.image_eye_mask_disable),
                restoreMaskLabel = getString(R.string.image_eye_mask_restore)
            ),
            null
        )
    }

    private fun injectMessageListDedupe() {
        if (!isRootUrl(webView.url)) return
        webView.evaluateJavascript(
            WebInjectionScripts.messageListDedupe(AppPreferences.isCommunityMessageDedupeEnabled(this)),
            null
        )
    }

    private fun injectNativeSettingsShortcut() {
        if (!isRootUrl(webView.url)) return
        webView.evaluateJavascript(
            WebInjectionScripts.nativeSettingsShortcut(JS_BRIDGE_NAME),
            null
        )
    }

    private fun injectBrowsingHistoryCollector(url: String?, targetWebView: WebView = webView) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        if (!isInternalMobileUri(uri)) return
        val topicId = uri.getQueryParameter("id")
            ?.takeIf { isThreadInfoUri(uri) && it.toLongOrNull()?.let { id -> id > 0L } == true }

        if (topicId == null) {
            targetWebView.evaluateJavascript(
                """
                (function() {
                    window.clearTimeout(window.__androidHistoryRecordTimer);
                    window.__androidHistoryRouteKey = null;
                    window.__androidHistoryRecorded = false;
                    return true;
                })();
                """.trimIndent(),
                null
            )
            return
        }

        val bridgeName = JSONObject.quote(JS_BRIDGE_NAME)
        targetWebView.evaluateJavascript(
            """
            (function() {
                const routeKey = ${JSONObject.quote(topicId)};
                if (window.__androidHistoryRouteKey === routeKey &&
                    window.__androidHistoryRecorded) return true;

                window.clearTimeout(window.__androidHistoryRecordTimer);
                if (window.__androidHistoryRouteKey !== routeKey) {
                    window.__androidHistoryRouteKey = routeKey;
                    window.__androidHistoryRecorded = false;
                }

                const readDetails = function() {
                    if (window.__androidHistoryRouteKey !== routeKey) return null;
                    const titleNode = document.querySelector(
                        '.scroll-area > .card_item .card_m1 > p'
                    );
                    const authorNode = document.querySelector(
                        '.scroll-area > .card_item .card_t .card_tm > div'
                    );
                    const viewNode = document.querySelector(
                        '.scroll-area > .card_item .card_t .card_tm > p'
                    );
                    if (!titleNode || !authorNode || !viewNode) return null;

                    const authorCopy = authorNode.cloneNode(true);
                    authorCopy.querySelectorAll('span, img').forEach(function(node) {
                        node.remove();
                    });
                    const title = (titleNode.textContent || '').replace(/\s+/g, ' ').trim();
                    const author = (authorCopy.textContent || '').replace(/\s+/g, ' ').trim();
                    const viewMatch = (viewNode.textContent || '').match(/(\d+)\s*阅读/);
                    if (!title || !author || !viewMatch) return null;
                    return { title: title, author: author, viewCount: viewMatch[1] };
                };

                const waitForDetails = function(attempt) {
                    const details = readDetails();
                    if (!details) {
                        if (attempt < 24 && window.__androidHistoryRouteKey === routeKey) {
                            window.__androidHistoryRecordTimer = window.setTimeout(function() {
                                waitForDetails(attempt + 1);
                            }, 250);
                        }
                        return;
                    }

                    const bridge = window[$bridgeName];
                    if (window.__androidHistoryRecorded ||
                        window.__androidHistoryRouteKey !== routeKey ||
                        !bridge) return;
                    window.__androidHistoryRecorded = true;
                    if (bridge.recordBrowsingHistoryFromUrl) {
                        bridge.recordBrowsingHistoryFromUrl(
                            routeKey,
                            details.title,
                            details.author,
                            details.viewCount,
                            window.location.href
                        );
                    } else {
                        bridge.recordBrowsingHistory(
                            routeKey,
                            details.title,
                            details.author,
                            details.viewCount
                        );
                    }
                };

                waitForDetails(0);
                return true;
            })();
            """.trimIndent(),
            null
        )
    }

    private fun injectEnhancedLikeInteraction(url: String?, targetWebView: WebView = webView) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        if (!isInternalMobileUri(uri)) return

        val enabled = AppPreferences.isEnhancedLikeInteractionEnabled(this)
        val effectId = AppPreferences.getLikeEffect(this)
        val durationMs = AppPreferences.getLikeEffectDurationSeconds(this) * 1000
        val sizeMultiplier = AppPreferences.getLikeEffectSizeMultiplier(this)
        val showOnUnlike = AppPreferences.isLikeEffectOnUnlikeEnabled(this)
        val randomEffect = effectId == LikeEffectAssets.RANDOM_ID
        val dataUrl = if (enabled && !randomEffect) getLikeEffectDataUrl(effectId) else ""
        val dataUrls = if (enabled && randomEffect) getLikeEffectDataUrlsJson() else "[]"
        val bridgeName = JSONObject.quote(JS_BRIDGE_NAME)

        targetWebView.evaluateJavascript(
            """
            (function() {
                const androidBridgeName = $bridgeName;
                const getAndroidBridge = function() {
                    return window[androidBridgeName];
                };
                window.__androidLikeEffectConfig = {
                    enabled: $enabled,
                    assetId: ${JSONObject.quote(effectId)},
                    imageUrl: ${JSONObject.quote(dataUrl)},
                    imageUrls: $dataUrls,
                    durationMs: $durationMs,
                    sizeMultiplier: $sizeMultiplier,
                    showOnUnlike: $showOnUnlike
                };
                if (window.__androidLikeEffectInstalled) return true;
                window.__androidLikeEffectInstalled = true;

                const removeEffect = function(element) {
                    if (element && element.parentNode) element.parentNode.removeChild(element);
                };

                const readCardText = function(card) {
                    if (!card) return { title: '', author: '' };
                    const titleNode = card.querySelector('.card_tit p, .card_m1 > p');
                    const authorNode = card.querySelector('.card_t .card_tm > div');
                    const authorCopy = authorNode ? authorNode.cloneNode(true) : null;
                    if (authorCopy) {
                        authorCopy.querySelectorAll('span, img').forEach(function(node) {
                            node.remove();
                        });
                    }
                    return {
                        title: (
                            card.getAttribute('title') ||
                            (titleNode && titleNode.textContent) ||
                            ''
                        ).replace(/\s+/g, ' ').trim(),
                        author: authorCopy
                            ? (authorCopy.textContent || '').replace(/\s+/g, ' ').trim()
                            : ''
                    };
                };

                const collectTopicModels = function(value, results, visited, depth) {
                    if (!value || typeof value !== 'object' || depth > 5) return;
                    if (visited.indexOf(value) >= 0) return;
                    visited.push(value);
                    if (value.topic_id) results.push(value);
                    if (Array.isArray(value)) {
                        value.forEach(function(item) {
                            collectTopicModels(item, results, visited, depth + 1);
                        });
                        return;
                    }
                    Object.keys(value).slice(0, 80).forEach(function(key) {
                        collectTopicModels(value[key], results, visited, depth + 1);
                    });
                };

                const findPostModel = function(card) {
                    if (!card) return null;
                    const cardText = readCardText(card);
                    const title = cardText.title;
                    const author = cardText.author;

                    let node = card;
                    const visited = [];
                    while (node) {
                        let vm = node.__vue__;
                        let depth = 0;
                        while (vm && depth < 10) {
                            if (visited.indexOf(vm) >= 0) break;
                            visited.push(vm);
                            const candidates = [];
                            collectTopicModels(vm.${'$'}data || vm, candidates, [], 0);
                            const match = candidates.find(function(item) {
                                if (!item || !item.topic_id) return false;
                                if (title && String(item.title || '').trim() !== title) return false;
                                return !author ||
                                    String(item.user_nick_name || '').trim() === author;
                            }) || candidates.find(function(item) {
                                return item && item.topic_id && title &&
                                    String(item.title || '').trim() === title;
                            });
                            if (match) return match;
                            vm = vm.${'$'}parent;
                            depth++;
                        }
                        node = node.parentElement;
                    }
                    return null;
                };

                const isPostLiked = function(post) {
                    if (!post) return false;
                    return post.is_like === true ||
                        post.is_like === 1 ||
                        post.is_like === '1' ||
                        post.is_like === 'true';
                };

                const hasLikeField = function(value) {
                    return !!value &&
                        typeof value === 'object' &&
                        Object.prototype.hasOwnProperty.call(value, 'is_like');
                };

                const isDetailPostCandidate = function(value) {
                    return !!value &&
                        typeof value === 'object' &&
                        !!value.topic_id &&
                        hasLikeField(value);
                };

                const scanDetailPostCandidate = function(value, visited, depth) {
                    if (!value || typeof value !== 'object' || depth > 4) return null;
                    if (visited.indexOf(value) >= 0) return null;
                    visited.push(value);
                    if (isDetailPostCandidate(value)) return value;

                    if (Array.isArray(value)) {
                        for (let index = 0; index < value.length; index++) {
                            const match = scanDetailPostCandidate(value[index], visited, depth + 1);
                            if (match) return match;
                        }
                        return null;
                    }

                    const preferredKeys = ['obj', 'post', 'topic', 'detail', 'info', 'data', 'article'];
                    for (let index = 0; index < preferredKeys.length; index++) {
                        const match = scanDetailPostCandidate(value[preferredKeys[index]], visited, depth + 1);
                        if (match) return match;
                    }
                    return null;
                };

                const findDetailPostModel = function(element) {
                    let node = element;
                    const visited = [];
                    while (node) {
                        let vm = node.__vue__;
                        let depth = 0;
                        while (vm && depth < 10) {
                            if (visited.indexOf(vm) >= 0) break;
                            visited.push(vm);
                            const directMatch = scanDetailPostCandidate(vm, [], 0);
                            if (directMatch) return directMatch;
                            const dataMatch = scanDetailPostCandidate(vm.${'$'}data, [], 0);
                            if (dataMatch) return dataMatch;
                            vm = vm.${'$'}parent;
                            depth++;
                        }
                        node = node.parentElement;
                    }
                    return null;
                };

                const trackHomepageLike = function(card, initialPost) {
                    if (!card || card.__androidLikeHistoryPending) return;
                    const post = initialPost || findPostModel(card);
                    const wasLiked = post && post.topic_id ? isPostLiked(post) : null;
                    card.__androidLikeHistoryPending = true;

                    const checkResult = function(attempt) {
                        const currentPost = findPostModel(card) || post;
                        if (!currentPost || !currentPost.topic_id) {
                            if (attempt < 20) {
                                window.setTimeout(function() {
                                    checkResult(attempt + 1);
                                }, 200);
                            } else {
                                card.__androidLikeHistoryPending = false;
                            }
                            return;
                        }
                        const isLiked = isPostLiked(currentPost);
                        const shouldNotify = wasLiked === null ? isLiked : isLiked !== wasLiked;
                        if (shouldNotify) {
                            card.__androidLikeHistoryPending = false;
                            const bridge = getAndroidBridge();
                            if (bridge) {
                                bridge.onHomepageLikeChanged(
                                    String(currentPost.topic_id),
                                    String(currentPost.title || ''),
                                    String(currentPost.user_nick_name || ''),
                                    isLiked
                                );
                            }
                            return;
                        }
                        if (attempt < 20) {
                            window.setTimeout(function() {
                                checkResult(attempt + 1);
                            }, 200);
                        } else {
                            card.__androidLikeHistoryPending = false;
                        }
                    };
                    window.setTimeout(function() { checkResult(0); }, 200);
                };

                const trackLikeEffect = function(button, baseSizeRatio, post) {
                    const config = window.__androidLikeEffectConfig;
                    if (!config || !config.enabled) return;
                    if (config.showOnUnlike) {
                        spawnEffect(button, baseSizeRatio);
                        return;
                    }
                    if (!post || typeof post.is_like === 'undefined') return;
                    const wasLiked = isPostLiked(post);

                    const checkResult = function(attempt) {
                        const isLiked = isPostLiked(post);
                        if (isLiked !== wasLiked) {
                            if (isLiked) spawnEffect(button, baseSizeRatio);
                            return;
                        }
                        if (attempt < 20) {
                            window.setTimeout(function() {
                                checkResult(attempt + 1);
                            }, 200);
                        }
                    };
                    window.setTimeout(function() { checkResult(0); }, 200);
                };

                const spawnEffect = function(button, baseSizeRatio) {
                    const config = window.__androidLikeEffectConfig;
                    const imageUrl = config && config.assetId === 'random' && Array.isArray(config.imageUrls)
                        ? config.imageUrls[Math.floor(Math.random() * config.imageUrls.length)]
                        : config && config.imageUrl;
                    if (!config || !config.enabled || !imageUrl || !document.body) return;

                    const existing = Array.from(document.querySelectorAll('.android-like-effect'));
                    while (existing.length >= 8) removeEffect(existing.shift());

                    const rect = button.getBoundingClientRect();
                    const multiplier = Math.max(1, Math.min(5, config.sizeMultiplier || 1.5));
                    const duration = Math.max(1000, Math.min(10000, config.durationMs || 2000));
                    const baseEffectScale = 2.5;
                    const size = Math.max(1, window.innerWidth * baseSizeRatio * baseEffectScale * multiplier);
                    const startX = rect.left + rect.width / 2 - size / 2;
                    const startY = rect.top - size * 0.9;
                    const endY = window.innerHeight + size * 1.25;
                    const leftTravel = Math.min(window.innerWidth * 0.28, size * 4.2);
                    const jumpHeight = size * 2.4;
                    const frames = [];

                    for (let step = 0; step <= 10; step++) {
                        const t = step / 10;
                        const x = startX - leftTravel * t;
                        const y = startY
                            - jumpHeight * 4 * t * (1 - t)
                            + (endY - startY) * t * t;
                        frames.push({
                            transform: `translate3d(${'$'}{x}px, ${'$'}{y}px, 0) rotate(${'$'}{-35 * t}deg)`,
                            opacity: t < 0.86 ? 1 : (1 - t) / 0.14,
                            offset: t
                        });
                    }

                    const image = document.createElement('img');
                    image.className = 'android-like-effect';
                    image.src = imageUrl;
                    image.alt = '';
                    image.setAttribute('aria-hidden', 'true');
                    Object.assign(image.style, {
                        position: 'fixed',
                        left: '0',
                        top: '0',
                        width: `${'$'}{size}px`,
                        height: `${'$'}{size}px`,
                        objectFit: 'contain',
                        pointerEvents: 'none',
                        userSelect: 'none',
                        zIndex: '2147483646',
                        willChange: 'transform, opacity'
                    });
                    document.body.appendChild(image);

                    const animation = image.animate(frames, {
                        duration: duration,
                        easing: 'linear',
                        fill: 'forwards'
                    });
                    animation.onfinish = function() { removeEffect(image); };
                    animation.oncancel = function() { removeEffect(image); };
                    window.setTimeout(function() { removeEffect(image); }, duration + 100);
                };

                document.addEventListener('click', function(event) {
                    const target = event.target;
                    if (!target || !target.closest) return;

                    let button = null;
                    let historyCard = null;
                    let postModel = null;
                    let sizeRatio = 0;
                    const detailPostBox = target.closest('.post_box');
                    const detailButton = detailPostBox && target.closest('.post_box .card_b_item');
                    const detailItems = detailPostBox
                        ? Array.from(detailPostBox.querySelectorAll('.card_b_item'))
                        : [];
                    if (
                        /\/m\/threadInfo\/?$/.test(window.location.pathname) &&
                        detailButton &&
                        detailPostBox &&
                        detailPostBox.contains(detailButton) &&
                        detailButton === detailItems[0]
                    ) {
                        button = detailButton;
                        postModel = findDetailPostModel(detailPostBox) || findDetailPostModel(detailButton);
                        sizeRatio = 0.0533333333;
                    } else {
                        const cardButton = target.closest('.card_b_item');
                        const cardBar = cardButton && cardButton.parentElement;
                        const card = cardButton && cardButton.closest('.card_item');
                        const cardItems = cardBar
                            ? Array.from(cardBar.children).filter(function(item) {
                                return item.classList && item.classList.contains('card_b_item');
                            })
                            : [];
                        if (
                            card &&
                            cardBar &&
                            cardBar.classList.contains('card_b') &&
                            card.contains(cardBar) &&
                            cardItems.length >= 2 &&
                            cardButton === cardItems[cardItems.length - 1]
                        ) {
                            button = cardButton;
                            historyCard = card;
                            postModel = findPostModel(card);
                            sizeRatio = 0.04;
                        }
                    }
                    if (historyCard) trackHomepageLike(historyCard, postModel);
                    if (button) trackLikeEffect(button, sizeRatio, postModel);
                }, true);
                return true;
            })();
            """.trimIndent(),
            null
        )
    }

    private fun injectThreadShareInterceptor(url: String?, targetWebView: WebView = webView) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        if (!isThreadInfoUri(uri)) return

        val bridgeName = JSONObject.quote(JS_BRIDGE_NAME)
        targetWebView.evaluateJavascript(
            """
            (function() {
                const bridgeName = $bridgeName;
                const getBridge = function() {
                    return window[bridgeName];
                };
                if (window.__androidThreadShareInstalled) return true;
                window.__androidThreadShareInstalled = true;

                const textOf = function(node) {
                    return ((node && node.textContent) || '').replace(/\s+/g, ' ').trim();
                };

                const findDetailPostModel = function(element) {
                    let node = element;
                    const visited = [];
                    while (node) {
                        let vm = node.__vue__;
                        let depth = 0;
                        while (vm && depth < 10) {
                            if (visited.indexOf(vm) >= 0) break;
                            visited.push(vm);
                            const data = vm.${'$'}data || vm;
                            if (data && data.obj && data.obj.topic_id) return data.obj;
                            if (vm.obj && vm.obj.topic_id) return vm.obj;
                            vm = vm.${'$'}parent;
                            depth++;
                        }
                        node = node.parentElement;
                    }
                    return null;
                };

                const readFallback = function(postBox) {
                    const card = postBox && postBox.closest('.content');
                    const titleNode = card && card.querySelector('.card_m1 > p, .card_tit p');
                    const authorNode = card && card.querySelector('.card_t .card_tm > div');
                    const authorCopy = authorNode ? authorNode.cloneNode(true) : null;
                    if (authorCopy) {
                        authorCopy.querySelectorAll('span, img').forEach(function(node) {
                            node.remove();
                        });
                    }
                    return {
                        title: textOf(titleNode),
                        author: textOf(authorCopy)
                    };
                };

                const canonicalShareUrl = function() {
                    try {
                        return window.location.origin + '/threadInfo' + window.location.search;
                    } catch (_) {
                        return window.location.href;
                    }
                };

                document.addEventListener('click', function(event) {
                    if (!/\/m\/threadInfo\/?$/.test(window.location.pathname)) return;
                    const target = event.target;
                    if (!target || !target.closest) return;
                    const postBox = target.closest('.post_box');
                    if (!postBox) return;
                    const targetImage = target.closest('img');
                    if (!targetImage || !postBox.contains(targetImage)) return;

                    const directImages = Array.from(postBox.children).filter(function(node) {
                        return node && node.tagName === 'IMG';
                    });
                    if (!directImages.length || targetImage !== directImages[directImages.length - 1]) {
                        return;
                    }

                    const bridge = getBridge();
                    if (!bridge || !bridge.shareThreadInfo) return;
                    event.preventDefault();
                    event.stopPropagation();
                    event.stopImmediatePropagation();

                    const model = findDetailPostModel(postBox) || {};
                    const fallback = readFallback(postBox);
                    bridge.shareThreadInfo(
                        String(model.title || fallback.title || document.title || ''),
                        String(model.user_nick_name || fallback.author || ''),
                        canonicalShareUrl()
                    );
                }, true);
                return true;
            })();
            """.trimIndent(),
            null
        )
    }

    @SuppressLint("ResourceType")
    private fun getLikeEffectDataUrl(effectId: String): String {
        if (cachedLikeEffectId == effectId && cachedLikeEffectDataUrl != null) {
            return cachedLikeEffectDataUrl!!
        }
        cachedLikeEffectDataUrls[effectId]?.let {
            cachedLikeEffectId = effectId
            cachedLikeEffectDataUrl = it
            return it
        }
        val option = LikeEffectAssets.find(this, effectId)
        val bytes = if (option.type == LikeEffectAssetType.CUSTOM) {
            val file = LikeEffectCustomAssetRepository.imageFile(this, option.fileName)
            if (!file.exists()) {
                resources.openRawResource(LikeEffectAssets.find(this, LikeEffectAssets.DEFAULT_ID).drawableRes)
                    .use { stream -> stream.readBytes() }
            } else {
                file.readBytes()
            }
        } else {
            resources.openRawResource(option.drawableRes).use { stream -> stream.readBytes() }
        }
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return "data:image/png;base64,$encoded".also {
            cachedLikeEffectId = option.id
            cachedLikeEffectDataUrl = it
            cachedLikeEffectDataUrls[option.id] = it
        }
    }

    private fun getLikeEffectDataUrlsJson(): String {
        return LikeEffectAssets.options(this).joinToString(prefix = "[", postfix = "]") { option ->
            JSONObject.quote(getLikeEffectDataUrl(option.id))
        }
    }

    private fun injectDarkModeStyles(url: String?, targetWebView: WebView = webView) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        if (!isInternalMobileUri(uri)) return
        val darkEnabled = AppTheme.isDarkMode(applicationContext)
        val accentHex = AppAccentColor.hex(this)
        val imageDimming = if (darkEnabled) AppPreferences.getPostImageDimming(this) else null
        val request = DarkStyleRequest(uri.encodedPath.orEmpty().trimEnd('/'), accentHex.takeIf { darkEnabled }, imageDimming)
        if (darkStyleRequests[targetWebView] == request) return
        darkStyleRequests[targetWebView] = request
        val accentRgb = AppAccentColor.rgbCss(this)
        val imageFilter = JSONObject.quote(WebDarkThemeStyles.postImageFilter(imageDimming ?: 0))
        targetWebView.evaluateJavascript(
            """
            (function() {
                const path = location.pathname.replace(/\/+${'$'}/, '');
                if (location.origin !== '${WebConstants.SITE_ORIGIN}' ||
                    path !== ${JSONObject.quote(request.path)} || !document.head) return false;
                const styleId = 'android-dark-mode-style';
                const existing = document.getElementById(styleId);
                const rootStyle = document.documentElement.style;
                const imageFilterProperty = '--elmo-post-image-filter';
                if (!$darkEnabled) {
                    if (existing) existing.remove();
                    rootStyle.colorScheme = '';
                    rootStyle.removeProperty(imageFilterProperty);
                    return true;
                }
                if (rootStyle.getPropertyValue(imageFilterProperty) !== $imageFilter) {
                    rootStyle.setProperty(imageFilterProperty, $imageFilter);
                }
                const styleKey = path + ':' + '$accentHex';
                if (existing?.dataset.elmoStyleKey === styleKey) return true;
                const style = existing || document.createElement('style');
                style.id = styleId;
                style.textContent = `
                    :root { color-scheme: dark !important; --elmo-web-accent: $accentHex; }
                    ${WebDarkThemeStyles.PALETTE}
                    html, body, #app, .main, .home_main, .main_box, .content,
                    .index_con, [class$="_main"], [class$="_con"], [class$="_content"] {
                        background-color: #101214 !important;
                        color: #f3f1ed !important;
                    }
                    .head, .head_pc, .card_item, .van-popup, .van-dialog,
                    .van-action-sheet, .van-action-sheet__item, .van-action-sheet__cancel,
                    [class$="_box"], [class$="_item"] {
                        background-color: #1a1d20 !important;
                        border-color: rgba(255,255,255,.13) !important;
                    }
                    .van-toast.van-toast--fail {
                        background-color: #24272b !important;
                        box-shadow: 0 0 0 1px rgba(255,255,255,.16);
                    }
                    .van-toast.van-toast--fail .van-toast__text {
                        color: #f3f1ed !important;
                        -webkit-text-fill-color: currentColor !important;
                    }
                    .van-toast.van-toast--fail .van-toast__icon,
                    .van-toast.van-toast--fail .van-toast__icon::before {
                        color: #ffc477 !important;
                        -webkit-text-fill-color: currentColor !important;
                    }
                    body p, body span, body h1, body h2, body h3, body h4,
                    body label, body li, body td, body th, body .van-cell,
                    body .van-field__control, body .van-search__content {
                        color: #f3f1ed !important;
                    }
                    body input, body textarea, body select, body .van-cell,
                    body .van-field, body .van-search__content {
                        background-color: #22262a !important;
                        border-color: rgba(255,255,255,.16) !important;
                    }
                    body input::placeholder, body textarea::placeholder {
                        color: #999da2 !important;
                    }
                    #div11, #div1,
                    #div11 .w-e-text-container, #div1 .w-e-text-container,
                    #div11 .w-e-text, #div1 .w-e-text {
                        background-color: #22262a !important;
                        border-color: rgba(255,255,255,.16) !important;
                        color: #f3f1ed !important;
                    }
                    #div11, #div1 {
                        box-shadow: 0 2px 8px rgba(0,0,0,.45) !important;
                    }
                    #div11 [contenteditable="true"], #div1 [contenteditable="true"] {
                        caret-color: #f3f1ed !important;
                    }
                    #div11 .w-e-text:empty::before, #div1 .w-e-text:empty::before,
                    #div11 [data-placeholder]::before, #div1 [data-placeholder]::before {
                        color: #999da2 !important;
                    }
                    .van-popup #div2,
                    .van-popup #div2 > div,
                    .van-popup #div2 :is(.w-e-text-container, .w-e-textarea, .w-e-scroll, [contenteditable="true"]) {
                        background-color: #22262a !important;
                        border-color: rgba(255,255,255,.16) !important;
                        color: #f3f1ed !important;
                        caret-color: #f3f1ed !important;
                        box-shadow: none !important;
                    }
                    .van-popup #div2 {
                        border-radius: .05rem;
                    }
                    .van-popup #div2 [contenteditable="true"] a {
                        color: #9ed2ff !important;
                    }
                    .van-popup #div2 :is(.placeholder, .w-e-text-placeholder),
                    .van-popup #div2 [data-placeholder]::before {
                        background-color: transparent !important;
                        color: #b5b9be !important;
                    }
                    #div11 + .btns > .theme_item,
                    #div1 + .btns > .theme_item,
                    #div11 + .btns > .theme_item > .sear_themesbox,
                    #div1 + .btns > .theme_item > .sear_themesbox {
                        box-sizing: border-box !important;
                        min-width: 0 !important;
                    }
                    #div11 + .btns > .theme_item > .sear_themesbox,
                    #div1 + .btns > .theme_item > .sear_themesbox {
                        position: relative !important;
                        max-width: 100% !important;
                    }
                    #div11 + .btns > .theme_item > .sear_themesbox > input,
                    #div1 + .btns > .theme_item > .sear_themesbox > input {
                        width: 100% !important;
                        max-width: 100% !important;
                        box-sizing: border-box !important;
                        background-color: #22262a !important;
                        border-color: rgba(255,255,255,.24) !important;
                        color: #f3f1ed !important;
                    }
                    #div11 + .btns > .theme_item > .sear_themesbox > ul,
                    #div1 + .btns > .theme_item > .sear_themesbox > ul {
                        left: 0 !important;
                        right: auto !important;
                        width: 100% !important;
                        max-width: 100% !important;
                        box-sizing: border-box !important;
                        overflow-x: hidden !important;
                        overflow-y: auto !important;
                        background-color: #22262a !important;
                        border-color: rgba(255,255,255,.24) !important;
                        color: #f3f1ed !important;
                        box-shadow: 0 4px 14px rgba(0,0,0,.55) !important;
                    }
                    #div11 + .btns > .theme_item > .sear_themesbox > ul > li,
                    #div1 + .btns > .theme_item > .sear_themesbox > ul > li {
                        box-sizing: border-box !important;
                        max-width: 100% !important;
                        overflow: hidden !important;
                        color: #f3f1ed !important;
                        background-color: transparent !important;
                        text-overflow: ellipsis !important;
                        white-space: nowrap !important;
                    }
                    #div11 + .btns > .theme_item > .sear_themesbox > ul > li[style*="color"],
                    #div1 + .btns > .theme_item > .sear_themesbox > ul > li[style*="color"] {
                        color: $accentHex !important;
                    }
                    body a { color: $accentHex !important; }
                    .conditions1, .conditions1 p, .conditons_right,
                    .tab_box .van-tab, .tab_box .van-tab__text,
                    .the_box .van-button, .the_box .van-button__text,
                    .the_box .theme_item, .the_box .theme_item span {
                        color: #f3f1ed !important;
                    }
                    .tab_box, .tab_box .van-tabs, .tab_box .van-tabs__wrap,
                    .tab_box .van-tabs__nav, .conditions1, .index_news {
                        background-color: #1a1d20 !important;
                        border-color: rgba(255,255,255,.13) !important;
                    }
                    .tab_box .van-tab, .tab_box .van-tab__text {
                        color: #c6c3be !important;
                    }
                    .tab_box .van-tab--active, .tab_box .van-tab--active .van-tab__text {
                        color: $accentHex !important;
                    }
                    .conditions1 p, .conditions1 .conditons_right {
                        color: #f3f1ed !important;
                    }
                    .the_box .van-button, .the_box .theme_item {
                        background-color: #272b2f !important;
                        border-color: #555b61 !important;
                        color: #f3f1ed !important;
                    }
                    .sign, .task, .sign .gift_box, .task .task_item {
                        background-color: #1a1d20 !important;
                        border-color: rgba(255,255,255,.13) !important;
                        box-shadow: 0 0 18px rgba(0,0,0,.38) !important;
                    }
                    .sign_title, .task_title,
                    .sign_title span, .gift_item p,
                    .task_item_l p, .task_item_l span {
                        color: #f3f1ed !important;
                    }
                    .card_t .van-button {
                        background-color: #1a1d20 !important;
                        border-color: $accentHex !important;
                        color: #f3f1ed !important;
                    }
                    .van-image__loading, .van-image__error,
                    .image-grid-container .skeleton {
                        background-color: #2a2e32 !important;
                        background-image: none !important;
                        color: #8f9499 !important;
                    }
                    .list_wrap, .list_wrap .list, .list_wrap .list > li {
                        background-color: #1a1d20 !important;
                        border-color: rgba(255,255,255,.13) !important;
                    }
                    .list_wrap > p, .list_wrap .list > li > p {
                        color: #f3f1ed !important;
                    }
                    .list_wrap .van-button {
                        background-color: #1a1d20 !important;
                        border-color: $accentHex !important;
                        color: #f3f1ed !important;
                    }
                    .list_wrap .van-button.flowed {
                        background-color: #272b2f !important;
                        border-color: #555b61 !important;
                        color: #c6c3be !important;
                    }
                    .van-button__text, .the_box .theme_item span,
                    .card_m_con, .card_con_text, .card_con_reply_con,
                    .message .me_con, .mine_box > .van-button span {
                        background-color: transparent !important;
                        background-image: none !important;
                    }
                    .van-list, .van-list__finished-text,
                    .van-list__loading, .van-list__error-text {
                        background-color: #101214 !important;
                        color: #a9adb1 !important;
                    }
                    .scroll-area, .scroll-area .comment_head,
                    .scroll-area .card_con, .scroll-area .comment_reply_box,
                    .scroll-area .card_con_reply {
                        background-color: #101214 !important;
                        border-color: rgba(255,255,255,.13) !important;
                    }
                    .scroll-area + .post_box {
                        background-color: #171a1d !important;
                        border-color: rgba(255,255,255,.16) !important;
                    }
                    .scroll-area + .post_box > span {
                        background-color: #262a2e !important;
                        border-color: rgba(255,255,255,.16) !important;
                        color: #a9adb1 !important;
                    }
                    .scroll-area + .post_box,
                    .post_box {
                        box-shadow: 0 -6px 16px rgba(0,0,0,.45) !important;
                    }
                    .scroll-area + .post_box > span,
                    .post_box > span {
                        background-image: none !important;
                        box-shadow: none !important;
                    }
                    .content > .van-field,
                    .box .van-field,
                    .content .van-search,
                    .content .van-search__content {
                        background-color: #22262a !important;
                        border-color: rgba(255,255,255,.16) !important;
                        color: #f3f1ed !important;
                        box-shadow: none !important;
                    }
                    .content .van-search,
                    .search_box, .search_top, .search_con,
                    .hot_box, .hot_words, .hot_word, .hot_list, .search_hot {
                        background-color: #101214 !important;
                        background-image: none !important;
                    }
                    .hot_box span, .hot_words span, .hot_word span,
                    .hot_list span, .search_hot span,
                    .hot_box div, .hot_words div, .hot_word div,
                    .hot_list div, .search_hot div {
                        background-color: #272b2f !important;
                        border-color: rgba(255,255,255,.16) !important;
                        color: #f3f1ed !important;
                    }
                    .index_news, .index_news > div,
                    .index_news .van-tabs, .index_news .van-tabs__wrap,
                    .index_news .van-tabs__nav, .index_news .van-list,
                    .index_news .van-cell, .index_news li,
                    .index_news .item, .index_news [class$="_item"] {
                        background-color: #1a1d20 !important;
                        border-color: rgba(255,255,255,.13) !important;
                        color: #f3f1ed !important;
                    }
                    .index_news .van-tab, .index_news .van-tab__text {
                        background-color: transparent !important;
                        color: #c6c3be !important;
                    }
                    .home_main .index_con .index_news .index_news_item > span:first-child {
                        color: #ffab72 !important;
                        -webkit-text-fill-color: currentColor !important;
                        border-color: #ed904f !important;
                        background: transparent !important;
                    }
                    .index_news .van-tab--active,
                    .index_news .van-tab--active .van-tab__text {
                        color: $accentHex !important;
                    }
                    .index_news [class*="time"],
                    .index_news [class*="status"],
                    .index_news [class*="type"] {
                        background-color: rgba(255,255,255,.08) !important;
                        color: #f3f1ed !important;
                    }
                    .box {
                        background-color: #1a1d20 !important;
                        background-image: none !important;
                        border-color: rgba(255,255,255,.13) !important;
                        box-shadow: 0 0 18px rgba(0,0,0,.32) !important;
                    }
                    .box h1, .box h2, .box h3,
                    .box p, .box span, .box label {
                        background-color: transparent !important;
                        color: #f3f1ed !important;
                    }
                    .types .type,
                    .content .type,
                    .content .van-button--default:not(.van-dialog__confirm, .van-dialog__cancel) {
                        background-color: #272b2f !important;
                        background-image: none !important;
                        border-color: rgba(255,255,255,.18) !important;
                        color: #f3f1ed !important;
                    }
                    .types .type.ac,
                    .content .type.ac {
                        background-color: $accentHex !important;
                        border-color: $accentHex !important;
                        color: #ffffff !important;
                    }
                    .box .img_box .image_icon,
                    .image_icon:not(.btns .action .image_icon, .div-editor-actions .image_icon,
                        :is(.comment-compose-popup, .van-popup .reply_con) .btns .image_icon:has(> input.file-btn[type="file"])) {
                        background-color: #22262a !important;
                        background-image: none !important;
                        border-color: rgba(255,255,255,.18) !important;
                    }
                    :is(.comment-compose-popup, .van-popup .reply_con) .btns .image_icon > input.file-btn[type="file"] {
                        background-color: transparent !important;
                        opacity: 0 !important;
                    }
                    .box .img_box .image_icon span,
                    .image_icon span {
                        background-color: transparent !important;
                        color: #a9adb1 !important;
                    }
                    #div11 + .btns, #div1 + .btns,
                    #div11 + .btns > .theme_item,
                    #div1 + .btns > .theme_item {
                        background-color: transparent !important;
                        background-image: none !important;
                    }
                    #div11 + .btns > .theme_item > span,
                    #div1 + .btns > .theme_item > span,
                    #div11 + .btns > .theme_item > .sear_themesbox > .van-icon,
                    #div1 + .btns > .theme_item > .sear_themesbox > .van-icon {
                        background-color: transparent !important;
                        color: #f3f1ed !important;
                    }
                    .post_box > .van-button,
                    .content > .van-button,
                    .box + .van-button {
                        background-color: $accentHex !important;
                        background-image: none !important;
                        border-color: $accentHex !important;
                        color: #ffffff !important;
                        box-shadow: none !important;
                    }
                    .post_box > .van-button *,
                    .content > .van-button *,
                    .box + .van-button *,
                    .card_t .van-button *,
                    .list_wrap .van-button *,
                    .mine_box > .van-button *,
                    .content .top_r *, .content .top_rt *,
                    .card_con_text *, .card_con_reply_con * {
                        background-color: transparent !important;
                        background-image: none !important;
                    }
                    .card_con_text, .card_con_text *,
                    .card_con_reply_con, .card_con_reply_con * {
                        background-color: transparent !important;
                        background-image: none !important;
                        color: #f3f1ed !important;
                    }
                    .content, .data_main, .data_page,
                    .content > .head1, .content > .doll_box,
                    .content > .head1 + .doll_box {
                        background-image: none !important;
                    }
                    .data_main, .data_page, .data_page_item,
                    .base_items, .base_item, .doll_box,
                    .doll, .stage_item, .stage_item1,
                    .the_items, .the_item, .sm_box {
                        background-color: #1a1d20 !important;
                        border-color: rgba(255,255,255,.13) !important;
                        color: #f3f1ed !important;
                    }
                    .data_main h1, .data_main h2, .data_main h3, .data_main h4,
                    .data_main p, .data_main span,
                    .doll_box p, .doll_box span {
                        background-color: transparent !important;
                        color: #f3f1ed !important;
                    }
                    .data_main .data_item_head > div[data-html2canvas-ignore] {
                        display: inline-flex !important;
                        align-items: center !important;
                        justify-content: center !important;
                        min-width: .72rem !important;
                        height: .28rem !important;
                        padding: 0 .12rem !important;
                        border-radius: 999px !important;
                        background-color: #33383d !important;
                        background-image: none !important;
                        border: 1px solid rgba(255,255,255,.18) !important;
                        box-sizing: border-box !important;
                        box-shadow: none !important;
                    }
                    .data_main .data_item_head > div[data-html2canvas-ignore]::before {
                        content: "已隐藏" !important;
                        display: block !important;
                        background-color: transparent !important;
                        color: #c6c3be !important;
                        font-size: .12rem !important;
                        font-weight: 600 !important;
                        line-height: 1 !important;
                        white-space: nowrap !important;
                    }
                    .data_main .data_item_head > div[data-html2canvas-ignore].ac {
                        background-color: $accentHex !important;
                        border-color: $accentHex !important;
                    }
                    .data_main .data_item_head > div[data-html2canvas-ignore].ac::before {
                        content: "公开中" !important;
                        color: #ffffff !important;
                    }
                    .data_main .data_item_head > div[data-html2canvas-ignore] > span {
                        display: none !important;
                    }
                    .content .swiper-button-next,
                    .content .swiper-button-prev,
                    .content [class*="arrow"] {
                        background-color: rgba(255,255,255,.08) !important;
                        color: #f3f1ed !important;
                    }
                    .searc_box {
                        background-color: #101214 !important;
                        background-image: none !important;
                    }
                    .searc_box .van-search {
                        background-color: transparent !important;
                    }
                    .searc_box .van-search__content {
                        background-color: #22262a !important;
                        border: 1px solid rgba(255,255,255,.16) !important;
                    }
                    .searc_box > span {
                        background-color: transparent !important;
                        background-image: none !important;
                    }
                    .fire_box, .fire_items {
                        background-color: #1a1d20 !important;
                        background-image: none !important;
                    }
                    .fire_items .van-button {
                        background-color: #272b2f !important;
                        background-image: none !important;
                        border-color: rgba(255,255,255,.18) !important;
                        border-radius: 999px !important;
                        color: #f3f1ed !important;
                        overflow: hidden !important;
                        box-shadow: none !important;
                    }
                    .fire_items .van-button *,
                    .fire_items .van-button__text {
                        background-color: transparent !important;
                        background-image: none !important;
                        color: #f3f1ed !important;
                    }
                    .btns .theme_item .sear_themesbox {
                        display: flex !important;
                        align-items: center !important;
                        background-color: #22262a !important;
                        background-image: none !important;
                        border: 1px solid rgba(255,255,255,.24) !important;
                        box-sizing: border-box !important;
                        overflow: hidden !important;
                    }
                    .btns .theme_item .sear_themesbox > input {
                        flex: 1 1 auto !important;
                        min-width: 0 !important;
                        border: 0 !important;
                        outline: 0 !important;
                        background-color: transparent !important;
                        background-image: none !important;
                        box-shadow: none !important;
                    }
                    .btns .theme_item .sear_themesbox > .van-icon {
                        flex: 0 0 .36rem !important;
                        display: flex !important;
                        align-items: center !important;
                        justify-content: center !important;
                        background-color: transparent !important;
                        background-image: none !important;
                        color: #c6c3be !important;
                    }
                    .btns .theme_item .sear_themesbox > .van-icon::before {
                        background-color: transparent !important;
                    }
                    .btns .theme_item .sear_themesbox > ul {
                        background-color: #22262a !important;
                        background-image: none !important;
                    }
                    .btns .theme_item .sear_themesbox > ul * {
                        background-color: transparent !important;
                        background-image: none !important;
                    }
                    .content_main, .content_m12,
                    .strage_item, .strage_details_grid,
                    .strage_item .van-tabs,
                    .strage_item .van-tabs__wrap,
                    .strage_item .van-tabs__content,
                    .strage_item .van-tab__pane {
                        background-color: #1a1d20 !important;
                        background-image: none !important;
                        color: #f3f1ed !important;
                    }
                    .strage_item .van-tabs__nav {
                        background-color: transparent !important;
                        background-image: none !important;
                        gap: .1rem !important;
                    }
                    .strage_item .van-tabs__line {
                        display: none !important;
                    }
                    .strage_item .van-tab {
                        background-color: #272b2f !important;
                        background-image: none !important;
                        border: 1px solid rgba(255,255,255,.18) !important;
                        border-radius: 999px !important;
                        color: #f3f1ed !important;
                        flex: 0 0 auto !important;
                    }
                    .strage_item .van-tab--active {
                        background-color: $accentHex !important;
                        border-color: $accentHex !important;
                        color: #ffffff !important;
                    }
                    .strage_item .van-tab *,
                    .strage_item .detail_item p {
                        background-color: transparent !important;
                        background-image: none !important;
                    }
                    .pagination-wrap,
                    .pagination-wrap .van-pagination {
                        background-color: #101214 !important;
                        background-image: none !important;
                    }
                    .pagination-wrap .van-pagination__item {
                        background-color: #272b2f !important;
                        background-image: none !important;
                        border-color: rgba(255,255,255,.16) !important;
                        color: #f3f1ed !important;
                    }
                    .pagination-wrap .van-pagination__item--disabled {
                        background-color: #202428 !important;
                        color: #777c82 !important;
                    }
                    .pagination-wrap .van-pagination__page-desc {
                        background-color: transparent !important;
                        color: #f3f1ed !important;
                    }
                    html body .content .post_box > span:first-child {
                        background-color: #262a2e !important;
                        background-image: none !important;
                        border: 1px solid rgba(255,255,255,.16) !important;
                        color: #a9adb1 !important;
                        box-shadow: none !important;
                    }
                    html body .content .post_box > span:first-child * {
                        background-color: transparent !important;
                        background-image: none !important;
                    }
                    .user_box, .user_item, .user_item1 {
                        background-color: #1a1d20 !important;
                        background-image: none !important;
                        color: #f3f1ed !important;
                    }
                    .user_item input,
                    .user_box input {
                        background-color: transparent !important;
                        background-image: none !important;
                        border: 0 !important;
                        box-shadow: none !important;
                        color: #f3f1ed !important;
                    }
                    .user_item input::selection,
                    .user_box input::selection {
                        background-color: rgba($accentRgb,.35) !important;
                    }
                    .user_box > .van-button,
                    .head_box > .van-button {
                        background-color: $accentHex !important;
                        background-image: none !important;
                        border-color: $accentHex !important;
                        color: #ffffff !important;
                        box-shadow: none !important;
                    }
                    .user_box > .van-button *,
                    .head_box > .van-button *,
                    .user_box > .van-button .van-button__text,
                    .head_box > .van-button .van-button__text {
                        background-color: transparent !important;
                        background-image: none !important;
                        color: #ffffff !important;
                    }
                    .card_item .the_box .van-button,
                    .card_item .the_box .van-button--primary,
                    .card_item .the_box .theme_item {
                        background-color: #272b2f !important;
                        background-image: none !important;
                        border-color: #555b61 !important;
                        color: #f3f1ed !important;
                        box-shadow: none !important;
                    }
                    .card_item .the_box .van-button *,
                    .card_item .the_box .van-button__text,
                    .card_item .the_box .theme_item *,
                    .card_item .the_box span {
                        background-color: transparent !important;
                        background-image: none !important;
                        color: #f3f1ed !important;
                    }
                    .card_item .the_box .theme_item {
                        border-color: rgba(255,255,255,.28) !important;
                    }
                    .tab_box > span {
                        background-color: transparent !important;
                        color: #c6c3be !important;
                    }
                    .tab_box > span.ac {
                        color: $accentHex !important;
                    }
                    ${WebDarkThemeStyles.POST_IMAGE_DIMMING}
                    /* Topic bodies can contain both ordinary HTML and text between embedded widgets. */
                    .scroll-area > .card_item .card_m1 > div:not(.card_tit),
                    .scroll-area > .card_item .card_m1 > div:not(.card_tit)
                        :is(div, p, span, font, b, strong, i, em, u, s, del, ins, small, sub, sup,
                            blockquote, pre, code, h1, h2, h3, h4, h5, h6, ul, ol, li, dl, dt, dd,
                            table, caption, th, td, a):not(.tp, .tp *, .hide, .hide *) {
                        color: #f3f1ed !important;
                        -webkit-text-fill-color: currentColor !important;
                        background-color: transparent !important;
                    }
                    .scroll-area > .card_item .card_m1 > div:not(.card_tit)
                        :is(a, a *):not(.tp, .tp *, .hide, .hide *, img, svg, svg *, video, iframe) {
                        color: #9ed2ff !important;
                        -webkit-text-fill-color: currentColor !important;
                    }
                    ${WebDarkThemeStyles.DAILY_SIGN}
                    ${WebDarkThemeStyles.STICKER_PANEL}
                    html body i.reply-label {
                        color: var(--elmo-web-muted) !important;
                        -webkit-text-fill-color: currentColor !important;
                        background: transparent !important;
                    }
                    html body button.van-button :is(.van-button__content, .van-button__text),
                    html body :is(.van-dialog, .van-popup, .mask) button.van-button :is(.van-button__content, .van-button__text) {
                        background: transparent !important;
                        color: inherit !important;
                        -webkit-text-fill-color: currentColor !important;
                        box-shadow: none !important;
                    }
                    :is(.mask, .van-popup, .van-dialog) button.van-button--default:not(.van-dialog__confirm, .van-dialog__cancel) {
                        background: var(--elmo-web-placeholder) !important;
                        border-color: var(--elmo-web-divider) !important;
                        color: var(--elmo-web-text) !important;
                    }
                    .van-dialog .van-dialog__footer .van-button {
                        background: var(--elmo-web-surface) !important;
                    }
                    .van-dialog .van-dialog__footer .van-dialog__cancel { color: var(--elmo-web-text) !important; }
                `;
                if (/^\/m(?:\/threadInfo)?\/?$/.test(location.pathname)) {
                    style.textContent += `
                        .van-popup.all-replies-popup > .all-replies-header {
                            background-color: #1a1d20 !important;
                            border-color: rgba(255,255,255,.13) !important;
                            color: #f3f1ed !important;
                        }
                        .van-popup.all-replies-popup > .van-popup__close-icon {
                            filter: brightness(0) invert(.94) !important;
                        }
                        .van-popup.comment-compose-popup > .reply_con {
                            background-color: #1a1d20 !important;
                        }
                    `;
                }
                if (/^\/m\/themeInfo\/?$/.test(location.pathname)) {
                    style.textContent += `
                        .content .index_con > .comment_head {
                            background-color: #1a1d20 !important;
                            border-color: rgba(255,255,255,.13) !important;
                        }
                        .content .index_con > .comment_head > div > :is(span, b) {
                            color: #c6c3be !important;
                        }
                        .content .index_con > .comment_head > div > span.ac {
                            color: $accentHex !important;
                        }
                        .content .index_con > .comment_head > div > span.ac::after {
                            background-color: $accentHex !important;
                        }
                    `;
                }
                style.textContent += `${WebDarkThemeStyles.PROFILE_AND_PLAYING}`;
                if (path === '/m/fans') style.textContent += `${WebDarkThemeStyles.FAN_FOLLOW_LABEL}`;
                if (path === '/m' || path === '/m/user') {
                    style.textContent += `${WebDarkThemeStyles.PROFILE_COMMENTS}`;
                }
                if (path === '/m' || path === '/m/threadInfo') {
                    style.textContent += `${WebDarkThemeStyles.ENDLESS_RANK_BADGE}`;
                }
                if (/^\/m\/?$/.test(location.pathname)) {
                    style.textContent += `${WebDarkThemeStyles.MY_GAME_CARD}`;
                    style.textContent += `
                        .home_main:has(> nav.bottom-nav > button[aria-label="关注"][aria-current="page"], > .nav > div:nth-child(2).ac, > .pc_nav > div:nth-of-type(2).ac) > .main_box {
                            background-color: #101214 !important;
                        }
                        .home_main .content .list_1:has(> .tab-list),
                        .home_main .content .list_1 :is(.tab-list, .card_item_1, .card_t, .card_tr, .card_tit) {
                            background-color: #1a1d20 !important;
                            color: #f3f1ed !important;
                        }
                        .content .list_1 > .tab-list > .tab-item {
                            color: #c6c3be !important;
                        }
                        .content .list_1 > .tab-list > .tab-item.active {
                            color: $accentHex !important;
                            border-bottom-color: $accentHex !important;
                        }
                        .content .list_1 > .van-list,
                        .content .list_1 > .van-list > :is(.van-list__finished-text, .van-list__loading) {
                            background-color: transparent !important;
                        }
                        .content .list_1 .card_item_1 .card_t {
                            border-color: rgba(255,255,255,.13) !important;
                        }
                        .content .list_1 .card_t .cover-placeholder,
                        .content .list_1 .card_t .time-badge {
                            background-color: #292d31 !important;
                        }
                        .content .list_1 .card_t .badge-time {
                            color: #c6cbd0 !important;
                        }
                        .content .list_1 .card_t .badge-status {
                            color: #20150d !important;
                        }
                        .home_main .content .list_1 .card_t .card_tr .time-badge .badge-status:is(.badge-ended, .badge-not-started) {
                            background-color: #464c52 !important;
                            color: #f3f1ed !important;
                        }
                    `;
                }
                if (/^\/m\/(userData|otherData)\/?$/.test(location.pathname)) {
                    style.textContent += `
                        .data_page .the_items > .the_item > p {
                            bottom: 0 !important;
                            min-height: .2rem;
                            margin: 0;
                            display: flex;
                            align-items: center;
                            justify-content: center;
                            background-color: #292d31 !important;
                            color: #f3f1ed !important;
                        }
                        .van-popup > .sm_box {
                            background-color: #25292d !important;
                            background-blend-mode: multiply !important;
                        }
                        .van-popup > .sm_box > :is(div, p),
                        .van-popup > .sm_box > div > .van-icon {
                            color: #f3f1ed !important;
                        }
                    `;
                }
                if (path === '/m/points') style.textContent += `${WebDarkThemeStyles.POINTS_CENTER}`;
                if (path === '/m/points_log') style.textContent += `${WebDarkThemeStyles.POINTS_RECORDS}`;
                if (path === '/m/points_rule') style.textContent += `${WebDarkThemeStyles.POINTS_RULES}`;
                if (/^\/m\/exchange\/?$/.test(location.pathname)) {
                    style.textContent += `
                        .content > .t_box {
                            background: transparent !important;
                            box-shadow: none !important;
                        }
                        .content > .t_box > :is(a, div) {
                            background: var(--elmo-web-surface) !important;
                            color: var(--elmo-web-text) !important;
                            box-shadow: inset 0 0 0 1px var(--elmo-web-divider) !important;
                        }
                        .content > .t_box > :is(a, div) > span {
                            background: transparent !important;
                            color: var(--elmo-web-text) !important;
                        }
                        .content > .t_box .right { filter: brightness(0) invert(.8) !important; }
                        .content .items > .item {
                            isolation: isolate;
                        }
                        .content .items > .item::before {
                            content: "";
                            position: absolute;
                            inset: 0;
                            z-index: -1;
                            border-radius: inherit;
                            background-color: rgba(25,28,32,.19);
                            pointer-events: none;
                        }
                        .content .items > .item :is(.p_name, .p_time) {
                            background: transparent !important;
                            color: #182329 !important;
                            -webkit-text-fill-color: currentColor !important;
                        }
                        .content .items > .item > .limit {
                            background: #a7440c !important;
                            color: #fff !important;
                        }
                        .content .items > .item > .price {
                            color: #fff !important;
                        }
                        .content .items > .item > .item-body > img,
                        .content .items > .item > img,
                        .content > .mask > :is(.icon_box, .get_box) > img {
                            filter: brightness(.86) !important;
                        }
                    `;
                }
                if (/^\/m\/collectionList\/?$/.test(location.pathname)) {
                    style.textContent += `${WebDarkThemeStyles.GUIDE_COLLECTION}`;
                }
                if (/^\/m\/introduction\/?$/.test(location.pathname)) {
                    style.textContent += `
                        .strage_details_grid .detail_item > .img_wrap > img {
                            background-color: #292d31 !important;
                            filter: brightness(.84) !important;
                        }
                    `;
                }
                if (path === '/m/threadInfo') {
                    style.textContent += `${WebDarkThemeStyles.POST_VOTE}${WebDarkThemeStyles.THREAD_CONTENT_SURFACE}`;
                }
                if (/^\/m\/(release|edit)\/?$/.test(location.pathname)) {
                    style.textContent += `${WebDarkThemeStyles.EDITOR_TOOLS}`;
                    style.textContent += `
                        .head1 .category-picker :is(.category-picker-trigger, .category-picker-options) {
                            background-color: #22262a !important;
                            border-color: rgba(255,255,255,.22) !important;
                            color: #f3f1ed !important;
                        }
                        .head1 .category-picker .category-picker-options {
                            box-shadow: 0 4px 12px rgba(0,0,0,.55) !important;
                        }
                        .head1 .category-picker .category-picker-options .is-active {
                            background-color: #343a40 !important;
                        }
                        .head1 .category-picker .category-picker-options .is-selected {
                            color: $accentHex !important;
                        }
                        .head1 .category-picker .category-picker-trigger .van-icon {
                            color: #b5b9be !important;
                        }
                        .head1 .category-picker .category-picker-trigger:focus-visible {
                            outline-color: $accentHex !important;
                        }
                        .editor-area .div-rich-editor,
                        .editor-area .div-rich-editor > .div-editor-text,
                        .editor-area .div-rich-editor > .div-editor-toolbar {
                            background-color: #22262a !important;
                            border-color: rgba(255,255,255,.16) !important;
                            color: #f3f1ed !important;
                            caret-color: #f3f1ed !important;
                            box-shadow: none !important;
                        }
                        .editor-area .div-editor-text.is-empty::before,
                        .editor-area .wordNumber {
                            color: #b5b9be !important;
                        }
                        .editor-area .wordNumber {
                            background-color: transparent !important;
                        }
                        .div-rich-editor .div-editor-actions .image_icon {
                            background-color: transparent !important;
                        }
                        .div-rich-editor .div-editor-actions .image_icon > input[type="file"],
                        .btns .action .image_icon > input.file-btn {
                            opacity: 0 !important;
                            background-color: transparent !important;
                        }
                        .content .head1,
                        .head1 :is(.van-dropdown-menu, .van-dropdown-menu__bar, .van-dropdown-menu__item,
                            .official_type_inline),
                        .van-dropdown-item__content,
                        .van-dropdown-item__content .van-dropdown-item__option {
                            background: #1a1d20 !important;
                            border-color: rgba(255,255,255,.16) !important;
                            color: #f3f1ed !important;
                        }
                        .head1 .van-dropdown-menu__bar {
                            box-shadow: none !important;
                        }
                        .van-dropdown-item__option::after {
                            border-color: rgba(255,255,255,.16) !important;
                        }
                        .head1 .van-dropdown-menu__title,
                        .head1 .van-dropdown-menu__title .van-ellipsis,
                        .van-dropdown-item__content .van-cell__title,
                        .van-dropdown-item__content .van-cell__title span {
                            color: #f3f1ed !important;
                        }
                        .head1 .van-dropdown-menu__title::after {
                            border-color: transparent transparent currentColor currentColor !important;
                            opacity: .85 !important;
                        }
                        .head1 .van-dropdown-menu__title--active,
                        .head1 .van-dropdown-menu__title--active .van-ellipsis,
                        .van-dropdown-item .van-dropdown-item__option--active .van-cell__title,
                        .van-dropdown-item .van-dropdown-item__option--active .van-cell__title span,
                        .van-dropdown-item .van-dropdown-item__icon {
                            color: $accentHex !important;
                        }
                        #div11, #div1,
                        :is(#div11, #div1) :is(.w-e-toolbar, .w-e-text-container,
                            .w-e-textarea, .w-e-scroll, .w-e-text, [contenteditable="true"]) {
                            background: #22262a !important;
                            border-color: rgba(255,255,255,.16) !important;
                            color: #f3f1ed !important;
                            caret-color: #f3f1ed !important;
                        }
                        .content :is(#div11, #div1),
                        :is(#div11, #div1) :is(.w-e-text-container, .w-e-textarea, .w-e-scroll) {
                            box-shadow: none !important;
                        }
                        :is(#div11, #div1) [contenteditable="true"] :is(p, div, span, font, li, blockquote):not([style*="color"]) {
                            color: #f3f1ed !important;
                        }
                        :is(#div11, #div1) :is(.placeholder, .w-e-text-placeholder),
                        :is(#div11, #div1) [data-placeholder]::before,
                        :is(#div11, #div1) [contenteditable="true"]::before {
                            color: #b5b9be !important;
                            opacity: 1 !important;
                        }
                        :is(#div11, #div1) :is(.placeholder, .w-e-text-placeholder) {
                            background: transparent !important;
                        }
                    `;
                }
                if (/^\/m\/login\/?$/.test(location.pathname)) {
                    style.textContent += `
                        .login_content .login_box {
                            --elmo-login-form-width: min(86%, 420px);
                            background-color: #162225 !important;
                            border-radius: 12px;
                            box-shadow: 0 12px 32px rgba(0,0,0,.35);
                        }
                        .login_content .login_box .login_nav {
                            color: #f3f1ed !important;
                            border-color: rgba(214,231,231,.24) !important;
                        }
                        .login_content .login_box :is(.in_con, .check_box, .login_info) {
                            background-color: transparent !important;
                            color: #e6eded !important;
                        }
                        .login_content .login_box :is(.in_con, .check_box, .login_btn, .login_info) {
                            box-sizing: border-box;
                            width: var(--elmo-login-form-width);
                            margin-inline: auto;
                        }
                        .login_content .login_box .in_con {
                            display: grid;
                            gap: 10px;
                        }
                        .login_content .login_box .in_con > input,
                        .login_content .login_box .in_con .input_item {
                            box-sizing: border-box;
                            width: 100%;
                            min-height: 44px;
                            margin: 0;
                            background: #223136 !important;
                            border: 1px solid #43565b !important;
                            border-radius: 7px;
                        }
                        .login_content .login_box .in_con input {
                            color: #f3f1ed !important;
                            caret-color: #f3f1ed;
                        }
                        .login_content .login_box .in_con input::placeholder {
                            color: #afbec0 !important;
                            opacity: 1;
                        }
                        .login_content .login_box .in_con .input_item {
                            display: flex;
                            align-items: center;
                        }
                        .login_content .login_box .in_con .input_item input {
                            flex: 1 1 0;
                            min-width: 0;
                            margin: 0;
                            background: transparent !important;
                            border: 0 !important;
                            outline: 0;
                        }
                        .login_content .login_box .in_con .input_item :is(span, img) {
                            flex: none;
                        }
                        .login_content .login_box .in_con :is(input:focus, .input_item:focus-within) {
                            border-color: #88b2ba !important;
                        }
                        .login_content .login_box .check_box p {
                            min-width: 0;
                            color: #dce6e6 !important;
                            line-height: 1.55;
                        }
                        .login_content .login_box .check_box a {
                            color: #ffb27b !important;
                            text-underline-offset: .18em;
                            text-decoration: underline;
                        }
                        .login_content .login_box .login_btn {
                            display: block;
                            border-radius: 6px;
                            background-color: #395158 !important;
                            box-shadow: 0 3px 10px rgba(0,0,0,.24);
                        }
                        .login_content .login_box .login_info {
                            display: flex;
                            justify-content: space-between;
                            flex-wrap: wrap;
                            gap: 4px 12px;
                            margin-top: 9px;
                            line-height: 1.5;
                        }
                        .login_content .login_box .login_info span {
                            color: #d4e1e2 !important;
                        }
                        .login_content .login_box .login_info > span {
                            color: #ffb27b !important;
                        }
                    `;
                }
                style.dataset.elmoStyleKey = styleKey;
                document.head.appendChild(style);
                [80, 300, 900].forEach(function(delay) {
                    setTimeout(function() {
                        if (style.parentNode !== document.head || style.dataset.elmoStyleKey !== styleKey) return;
                        for (let node = style.nextElementSibling; node; node = node.nextElementSibling) {
                            if (node.matches('style, link[rel="stylesheet"]')) {
                                document.head.appendChild(style);
                                break;
                            }
                        }
                    }, delay);
                });
                document.documentElement.style.colorScheme = 'dark';
                return true;
            })();
            """.trimIndent()
        ) { result ->
            if (result != "true" && darkStyleRequests[targetWebView] === request) darkStyleRequests.remove(targetWebView)
        }
    }

    private fun recordBrowsingHistoryFromTrustedUrl(
        topicIdValue: String,
        titleValue: String,
        authorValue: String,
        viewCountValue: String,
        urlValue: String
    ) {
        val currentUri = runCatching { Uri.parse(urlValue) }.getOrNull() ?: return
        if (!isThreadInfoUri(currentUri)) return

        val topicId = topicIdValue.toLongOrNull()?.takeIf { it > 0L } ?: return
        if (currentUri.getQueryParameter("id")?.toLongOrNull() != topicId) return

        val title = HistoryTopicFetcher.sanitizeText(titleValue, 240)
        val author = HistoryTopicFetcher.sanitizeText(authorValue, 80)
        val viewCount = viewCountValue.toLongOrNull()?.coerceAtLeast(0L) ?: return
        if (title.isBlank() || author.isBlank()) return

        historyExecutor.execute {
            runCatching { BrowsingHistoryRepository.record(
                applicationContext,
                topicId,
                title,
                author,
                viewCount,
                urlValue
            ) }
        }
    }

    private inner class NativeUiBridge(
        private val allowTabletRouting: Boolean = false,
        private val detailSource: WebView? = null
    ) {
        private fun isCurrentSource(allowSuspended: Boolean = false): Boolean = !isDestroyed &&
            (detailSource == null || (detailSource === tabletParallelBrowser.detailWebView &&
                (allowSuspended || !tabletParallelBrowser.hasSuspendedSplit)))

        @JavascriptInterface
        fun rootNavChanged() {
            if (!allowTabletRouting || detailSource != null) return
            runOnUiThread { syncTabFromWeb() }
        }

        @JavascriptInterface
        fun openNativeSettings() {
            if (!allowTabletRouting) return
            runOnUiThread {
                if (isRootUrl(webView.url)) this@MainActivity.openNativeSettings()
            }
        }

        @JavascriptInterface
        fun openBrowsingHistory() {
            if (!allowTabletRouting) return
            runOnUiThread {
                if (isRootUrl(webView.url) && selectedTab == TAB_MINE) {
                    this@MainActivity.openBrowsingHistory()
                }
            }
        }

        @JavascriptInterface
        fun animatePageBack(expectedUrl: String) {
            if (!allowTabletRouting || expectedUrl.length > 4096) return
            runOnUiThread {
                if (isFinishing || isDestroyed || webView.url != expectedUrl) return@runOnUiThread
                val navigate = {
                    webView.evaluateJavascript("window.__elmoReplayPageBack?.()", null)
                }
                if (!animatePageExit(expectedUrl, navigate)) navigate()
            }
        }

        @JavascriptInterface
        fun markHomeCreativeShortcut() {
            if (!allowTabletRouting) return
            runOnUiThread {
                if (selectedTab == TAB_HOME && isRootUrl(webView.url)) {
                    creativeShortcutTime = android.os.SystemClock.uptimeMillis()
                }
            }
        }

        @JavascriptInterface
        fun openTabletThreadUrl(rawUrl: String) {
            if (!allowTabletRouting) return
            runOnUiThread {
                if (isFinishing || isDestroyed || !isRootUrl(webView.url) || selectedTab != TAB_HOME ||
                    rawUrl.length > 4096
                ) return@runOnUiThread
                val uri = Uri.parse(rawUrl)
                if (!isThreadInfoUri(uri) ||
                    uri.getQueryParameter("id")?.toLongOrNull()?.let { it > 0L } != true
                ) return@runOnUiThread
                openHomeThreadWithMotion(uri)
            }
        }

        @JavascriptInterface
        fun recordBrowsingHistory(
            topicIdValue: String,
            titleValue: String,
            authorValue: String,
            viewCountValue: String
        ) {
            runOnUiThread {
                if (!isCurrentSource(allowSuspended = true)) return@runOnUiThread
                val currentUrl = (detailSource ?: webView).url ?: return@runOnUiThread
                recordBrowsingHistoryFromTrustedUrl(
                    topicIdValue,
                    titleValue,
                    authorValue,
                    viewCountValue,
                    currentUrl
                )
            }
        }

        @JavascriptInterface
        fun recordBrowsingHistoryFromUrl(
            topicIdValue: String,
            titleValue: String,
            authorValue: String,
            viewCountValue: String,
            urlValue: String
        ) {
            runOnUiThread {
                if (!isCurrentSource(allowSuspended = true)) return@runOnUiThread
                if (detailSource != null && detailSource.url != urlValue) return@runOnUiThread
                recordBrowsingHistoryFromTrustedUrl(
                    topicIdValue,
                    titleValue,
                    authorValue,
                    viewCountValue,
                    urlValue
                )
            }
        }

        @JavascriptInterface
        fun onHomepageLikeChanged(
            topicIdValue: String,
            titleValue: String,
            authorValue: String,
            isLiked: Boolean
        ) {
            runOnUiThread {
                if (!isRootUrl(webView.url) || selectedTab != TAB_HOME) return@runOnUiThread
                val topicId =
                    topicIdValue.toLongOrNull()?.takeIf { it > 0L } ?: return@runOnUiThread
                val title = HistoryTopicFetcher.sanitizeText(titleValue, 240)
                val author = HistoryTopicFetcher.sanitizeText(authorValue, 80)

                historyExecutor.execute {
                    if (!isLiked) {
                        runCatching { BrowsingHistoryRepository.setLiked(applicationContext, topicId, false) }
                        return@execute
                    }

                    val details = HistoryTopicFetcher.fetchTopicDetails(
                        applicationContext,
                        topicId,
                        title,
                        author
                    )
                    runCatching { BrowsingHistoryRepository.record(
                        applicationContext,
                        topicId,
                        details.title,
                        details.author,
                        details.viewCount,
                        "$HOME_URL_PREFIX/threadInfo?id=$topicId&hash_flag=1",
                        isLiked = true
                    ) }
                }
            }
        }

        @JavascriptInterface
        fun shareThreadInfo(titleValue: String, authorValue: String, urlValue: String) {
            runOnUiThread {
                if (!isCurrentSource()) return@runOnUiThread
                val uri = runCatching { Uri.parse(urlValue) }.getOrNull()
                    ?: return@runOnUiThread
                val isThreadUrl = uri.host == TARGET_HOST &&
                    (uri.path == "/threadInfo" ||
                        uri.path == "/threadInfo/" ||
                        uri.path == "/m/threadInfo" ||
                        uri.path == "/m/threadInfo/")
                if (!isThreadUrl) return@runOnUiThread

                val title = HistoryTopicFetcher.sanitizeText(titleValue, 160)
                    .ifBlank { getString(R.string.app_name) }
                val author = HistoryTopicFetcher.sanitizeText(authorValue, 80)
                    .ifBlank { getString(R.string.app_name) }
                val shareText = getString(R.string.share_topic_text, author, title, uri.toString())
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                    putExtra(Intent.EXTRA_TITLE, title)
                }
                val chooser = Intent.createChooser(
                    sendIntent,
                    getString(R.string.share_topic_chooser_title)
                )
                try {
                    startActivity(chooser)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(
                        this@MainActivity,
                        R.string.cannot_open_link,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        @JavascriptInterface
        fun setImagePreviewVisible(visible: Boolean, sourceUrl: String) {
            runOnUiThread {
                if (!allowTabletRouting) {
                    if (!isCurrentSource(allowSuspended = true) || detailSource?.url != sourceUrl) return@runOnUiThread
                    tabletParallelBrowser.setImagePreview(visible)
                    return@runOnUiThread
                }
                imagePreviewVisible = visible
                updateNativeChrome(webView.url)
            }
        }

        @JavascriptInterface
        fun setMessageReplyOverlayVisible(visible: Boolean) {
            if (!allowTabletRouting) return
            runOnUiThread {
                if (!isRootUrl(webView.url) || messageReplyOverlayVisible == visible) return@runOnUiThread
                messageReplyOverlayVisible = visible
                if (selectedTab == TAB_MESSAGES) {
                    if (visible) homePullRefresh.cancelPull()
                    setBottomMenuVisibility(bottomMenuVisibility(webView.url))
                }
            }
        }

        @JavascriptInterface
        fun communityWriteSucceeded(topic: Boolean) {
            runOnUiThread {
                val source = detailSource ?: webView
                if (!isCurrentSource() || !CommunityPlan.active(this@MainActivity) ||
                    !isInternalMobileUri(Uri.parse(source.url ?: return@runOnUiThread))) return@runOnUiThread
                source.evaluateJavascript(CommunityNotificationMonitor.READ_SESSION_TOKEN) { value ->
                    val token = CommunityNotificationMonitor.decodeToken(value) ?: return@evaluateJavascript
                    if (isCurrentSource()) CommunityPlan.posted(this@MainActivity, token, topic)
                }
            }
        }

        @JavascriptInterface
        fun onSignAuthTokenDetected(token: String) {
            if (token.isNotBlank() && token.length <= MAX_SIGN_AUTH_TOKEN_LENGTH) {
                if (allowTabletRouting) runOnUiThread { CommunityPlan.accountChanged(this@MainActivity, token) }
                if (AppPreferences.setSignAuthToken(applicationContext, token)) {
                    enableScheduledSignInAfterFirstLogin()
                }
            }
        }

        @JavascriptInterface
        fun onSignAuthTokenMissing() {
            if (allowTabletRouting) runOnUiThread { CommunityPlan.accountChanged(this@MainActivity, "") }
            AppPreferences.clearSignAuthToken(applicationContext)
        }

    }

    private fun handleStartupSign(result: NativeSignInClient.Result, revision: Long, request: Int) {
        autoSignInInFlight = false
        when (result) {
            is NativeSignInClient.Result.SignedWithScore, NativeSignInClient.Result.SignedWithoutScore -> {
                autoSignInResolvedForLaunch = true
                Toast.makeText(
                    this@MainActivity,
                    R.string.auto_sign_in_success,
                    Toast.LENGTH_SHORT
                ).show()
                // 重新加载一次，使网页自身的“已签到”状态与服务端保持一致。
                if (AppPreferences.isRefreshHomeAfterSignInEnabled(this@MainActivity)) {
                    webView.postDelayed(
                        {
                            if (!isDestroyed && !isFinishing && feedPreloadForeground && revision == signNavigationRevision &&
                                request == rootTabRequestId && canRefreshRetainedHome() &&
                                AppPreferences.isRefreshHomeAfterSignInEnabled(this@MainActivity) &&
                                tabletParallelBrowser.detailWebView == null) {
                                signRefreshNoticePending =
                                    !AppPreferences.isSignRefreshNoticeAcknowledged(
                                        this@MainActivity
                                    )
                                webView.reload()
                            }
                        },
                        AUTO_SIGN_RELOAD_DELAY_MS
                    )
                }
            }
            NativeSignInClient.Result.LoginInvalid -> {
                AppPreferences.clearSignAuthToken(this@MainActivity)
                // 登录成功回到根页后再尝试，不在 Android 侧处理登录态。
                autoSignInResolvedForLaunch = false
                if (!autoSignInLoggedOutNoticeShown) {
                    autoSignInLoggedOutNoticeShown = true
                    Toast.makeText(
                        this@MainActivity,
                        R.string.auto_sign_in_login_required,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            else -> autoSignInResolvedForLaunch = true
        }
    }

    private fun enableScheduledSignInAfterFirstLogin() {
        if (AppPreferences.isScheduledSignInAutoEnabledOnce(this)) return
        AppPreferences.setScheduledSignInEnabled(this, true)
        AppPreferences.markScheduledSignInAutoEnabledOnce(this)
        SignInScheduler.scheduleNext(this)
    }

    private fun attemptAutoSignIn() {
        if (!AppPreferences.isAutoSignInEnabled(this)) {
            autoSignInResolvedForLaunch = true
            return
        }
        if (autoSignInInFlight || autoSignInResolvedForLaunch || !isRootUrl(webView.url)) return
        autoSignInInFlight = true

        val revision = signNavigationRevision
        val request = rootTabRequestId
        webView.evaluateJavascript(CommunityNotificationMonitor.READ_SESSION_TOKEN) { value ->
            val token = CommunityNotificationMonitor.decodeToken(value)
            if (isDestroyed || value == null || value == "null") {
                autoSignInInFlight = false
                return@evaluateJavascript
            }
            if (token == null) {
                handleStartupSign(NativeSignInClient.Result.LoginInvalid, revision, request)
                return@evaluateJavascript
            }
            Thread {
                val result = runCatching { NativeSignInClient.signIn(applicationContext, token) }
                    .getOrDefault(NativeSignInClient.Result.InterfaceUnavailable)
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    webView.evaluateJavascript(CommunityNotificationMonitor.READ_SESSION_TOKEN) { current ->
                        if (!isDestroyed && CommunityNotificationMonitor.decodeToken(current) == token) {
                            handleStartupSign(result, revision, request)
                        } else autoSignInInFlight = false
                    }
                }
            }.start()
        }
    }

    private fun syncSignAuthToken() {
        webView.evaluateJavascript(
            """
            (function() {
                if (location.origin !== '${WebConstants.SITE_ORIGIN}') return;
                const bridge = window.$JS_BRIDGE_NAME;
                if (!bridge) return;
                const token = localStorage.getItem('key') || '';
                if (token) {
                    bridge.onSignAuthTokenDetected(token);
                } else {
                    bridge.onSignAuthTokenMissing();
                }
            })();
            """.trimIndent(),
            null
        )
    }

    private fun showSignRefreshNoticeIfPending() {
        if (!signRefreshNoticePending || signRefreshNoticeShowing ||
            AppPreferences.isSignRefreshNoticeAcknowledged(this)
        ) {
            return
        }
        signRefreshNoticeShowing = true
        val dialog = AlertDialog.Builder(this)
            .setMessage(R.string.sign_refresh_notice_message)
            .setPositiveButton(R.string.permission_confirm) { _, _ ->
                AppPreferences.acknowledgeSignRefreshNotice(this)
                signRefreshNoticePending = false
            }
            .create()
        dialog.setOnDismissListener {
            signRefreshNoticeShowing = false
            if (signRefreshNoticeDialog === dialog) signRefreshNoticeDialog = null
        }
        signRefreshNoticeDialog = dialog
        dialog.show()
    }

    private fun injectHideWebNavCss() {
        if (!isRootUrl(webView.url)) return
        val menu = bottomNavigation
        val clearance = if (menu.isFloating && !menu.isSideRail && menu.isVisibilityRequested) {
            menu.floatingClearanceCssPx
        } else {
            0
        }
        webView.evaluateJavascript(
            WebInjectionScripts.hideWebNavCss(
                clearance,
                opaqueHomeHeader = tabletParallelBrowser.hasVisibleSplit || tabletParallelBrowser.isFullscreenDetail,
                alignTabletFeedTabs = isParallelBrowsingActive(),
                nativeHeaderCssPx = communitySurface.headerCssHeight
            ) + WebInjectionScripts.observeRootNav(),
            null
        )
    }

    private fun removeHideWebNavCss() {
        webView.evaluateJavascript(
            WebInjectionScripts.removeHideWebNavCss(),
            null
        )
    }

    private fun syncFeedImagePreloader() {
        val url = webView.url
        val enabled = url != null && isRootUrl(url) && selectedTab == TAB_HOME && pendingRootTab == null &&
            feedPreloadForeground && !mainPageLoading && !pageHasMainFrameError && !imagePreviewVisible &&
            !communitySurface.waitingFor(url) &&
            tabletParallelBrowser.allowsMasterPreload && bottomNavigation.previewItem == null &&
            AppPreferences.isFeedPreloadEnabled(this)
        applyFeedPreloadScreens(if (enabled) AppPreferences.getFeedPreloadScreens(this) else 0)
    }

    private fun applyFeedPreloadScreens(screens: Int) {
        if (screens == activeFeedPreloadScreens) return
        activeFeedPreloadScreens = screens
        webView.evaluateJavascript(if (screens == 0) FeedPreloadScript.PAUSE else FeedPreloadScript.start(screens), null)
    }

    private fun injectHomeEnhancements() {
        if (selectedTab != TAB_HOME || !isRootUrl(webView.url)) return
        webView.evaluateJavascript(
            WebInjectionScripts.homeSortMenu(AppAccentColor.hex(this)) + ";" + WebInjectionScripts.homeSliderFix(),
            null
        )
    }

    private fun injectTabletThreadSplitInterceptor() {
        if (selectedTab != TAB_HOME ||
            !isRootUrl(webView.url)
        ) return
        webView.evaluateJavascript(
            WebInjectionScripts.tabletThreadSplitInterceptor(JS_BRIDGE_NAME),
            null
        )
    }

    private fun removeTabletThreadSplitInterceptor() {
        if (!isRootUrl(webView.url)) return
        webView.evaluateJavascript(WebInjectionScripts.removeTabletThreadSplitInterceptor(), null)
    }

    private fun syncTabFromWeb() {
        fun ready() = !isDestroyed && !isFinishing && !mainPageLoading && pendingRootTab == null &&
            !returnToNativeSettingsPending && selectedTab != TAB_PUBLISH && isRootUrl(webView.url)
        if (!ready()) return
        val requestId = rootTabRequestId
        webView.evaluateJavascript(WebInjectionScripts.activeRootNavId()) { value ->
            if (!ready() || requestId != rootTabRequestId) return@evaluateJavascript
            val tab = (value.toIntOrNull() ?: return@evaluateJavascript) - 1
            if (tab !in TAB_HOME..TAB_MINE || tab == TAB_PUBLISH || tab == selectedTab) return@evaluateJavascript
            ++rootTabRequestId
            pendingMessageType = null
            selectedTab = tab
            selectNativeTab(tab)
            homePullRefresh.cancelPull()
            updateNativeChrome(webView.url)
            if (tab == TAB_HOME) {
                injectHomeEnhancements()
                injectTabletThreadSplitInterceptor()
            } else {
                removeTabletThreadSplitInterceptor()
                if (tab == TAB_MINE) injectNativeSettingsShortcut()
            }
        }
    }

    private fun clickWebNavItem(tab: Int, attemptsRemaining: Int) {
        if (!isRootUrl(webView.url) || pendingRootTab != tab) return
        val requestId = rootTabRequestId
        val webIndex = tab + 1
        val script = WebInjectionScripts.clickWebNavItem(webIndex)

        webView.evaluateJavascript(script) { result ->
            if (pendingRootTab != tab || requestId != rootTabRequestId) return@evaluateJavascript
            if (result == "true") {
                pendingRootTab = null
                if (tab == TAB_MESSAGES) pendingMessageType?.let { clickMessageCategory(it, CLICK_RETRY_COUNT) }
                if (tab == TAB_HOME) {
                    tabletParallelBrowser.resumeNotificationSplit()
                    injectHomeEnhancements()
                }
                if (tab == TAB_MINE) injectNativeSettingsShortcut()
                syncFeedImagePreloader()
                syncHomeFeedRetention(webView.url)
                webView.postOnAnimation { if (requestId == rootTabRequestId) syncTabFromWeb() }
            } else if (attemptsRemaining > 1 && pendingRootTab == tab) {
                webView.postDelayed(
                    { if (rootTabRequestId == requestId) clickWebNavItem(tab, attemptsRemaining - 1) },
                    CLICK_RETRY_DELAY_MS
                )
            } else {
                pendingRootTab = null
                syncTabFromWeb()
            }
        }
    }

    private fun clickMessageCategory(type: CommunityMessageType, attemptsRemaining: Int) {
        if (!isRootUrl(webView.url) || selectedTab != TAB_MESSAGES || pendingMessageType != type) return
        webView.evaluateJavascript(WebInjectionScripts.clickMessageCategory(type.apiId)) { result ->
            if (selectedTab != TAB_MESSAGES || pendingMessageType != type) return@evaluateJavascript
            if (result == "true" || attemptsRemaining <= 1) pendingMessageType = null
            else webView.postDelayed({ clickMessageCategory(type, attemptsRemaining - 1) }, CLICK_RETRY_DELAY_MS)
        }
    }

    private fun showLoadError(url: String) {
        FeedbackLog.add(this, feedbackPage(url), FeedbackLog.Event.LOAD_FAILED)
        cancelMainFrameLoadWatchdog()
        resetWebViewVisualState()
        communitySurface.cancelLoading()
        pageHasMainFrameError = true
        lastFailedUrl = url.takeIf { it.startsWith("https://") } ?: HOME_URL
        progressBar.visibility = View.GONE
        errorOverlay.visibility = View.VISIBLE
        finishThemeFade()
    }

    private fun scheduleMainFrameLoadWatchdog(url: String) {
        cancelMainFrameLoadWatchdog()
        val generation = ++mainFrameLoadGeneration
        val watchdog = Runnable {
            if (generation != mainFrameLoadGeneration || pageHasMainFrameError) return@Runnable
            verifyMainFrameHasVisibleContent(url, recoverIfBlank = true)
        }
        mainFrameLoadWatchdog = watchdog
        webView.postDelayed(watchdog, MAIN_FRAME_LOAD_TIMEOUT_MS)
    }

    private fun verifyMainFrameHasVisibleContent(
        expectedUrl: String,
        recoverIfBlank: Boolean = false
    ) {
        if (pageHasMainFrameError || webView.url != expectedUrl) return
        val generation = mainFrameLoadGeneration
        webView.evaluateJavascript(
            """
            (function() {
                const body = document.body;
                if (!body) return false;
                const app = document.querySelector('#app');
                const target = app || body;
                const rect = target.getBoundingClientRect();
                const hasLayout = rect.width > 0 && rect.height > 20;
                const hasContent = target.children.length > 0 ||
                    (target.innerText || '').trim().length > 0;
                return hasLayout && hasContent;
            })();
            """.trimIndent()
        ) { result ->
            if (generation != mainFrameLoadGeneration || webView.url != expectedUrl) {
                return@evaluateJavascript
            }
            if (result == "true") {
                cancelMainFrameLoadWatchdog()
                mainFrameAutomaticRetryCount = 0
                automaticRetryTargetUrl = null
                progressBar.visibility = View.GONE
                if (!pageHasMainFrameError) errorOverlay.visibility = View.GONE
                awaitDrawnThemeFrame(expectedUrl, generation)
            } else if (recoverIfBlank) {
                recoverFromBlankMainFrame(expectedUrl)
            }
        }
    }

    private fun awaitDrawnThemeFrame(url: String, generation: Int) {
        if (!awaitingThemeFrame || themeFrameRequested) return
        themeFrameRequested = true
        webView.postVisualStateCallback(generation.toLong(), object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                themeFrameRequested = false
                if (generation == mainFrameLoadGeneration && webView.url == url) finishThemeFade()
            }
        })
    }

    private fun finishThemeFade() {
        if (!awaitingThemeFrame) return
        awaitingThemeFrame = false
        webView.removeCallbacks(themeFadeFallback)
        themeFade.reveal()
    }

    private fun recoverFromBlankMainFrame(url: String) {
        // Android 的 INTERNET 标记不代表链路真的可用；未通过系统验证时直接给出重试入口。
        if (!hasValidatedInternetConnection()) {
            showLoadError(url)
            return
        }
        if (mainFrameAutomaticRetryCount >= MAIN_FRAME_AUTOMATIC_RETRY_LIMIT) {
            showLoadError(url)
            return
        }

        mainFrameAutomaticRetryCount++
        automaticRetryTargetUrl = url
        resetWebViewVisualState()
        webView.stopLoading()
        webView.loadUrl(url)
    }

    private fun cancelMainFrameLoadWatchdog() {
        mainFrameLoadWatchdog?.let { webView.removeCallbacks(it) }
        mainFrameLoadWatchdog = null
    }

    private fun resetWebViewVisualState() {
        homePullRefresh.cancelPull()
        webView.animate().cancel()
        webView.alpha = 1f
        webView.translationX = 0f
        officialFeatureTransitionPending = false
        homeNavigationMotion.cancel()
        pageNavigationMotion.cancel()
    }

    private fun hasValidatedInternetConnection(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun openExternalUrl(uri: Uri) {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme !in setOf("http", "https", "mailto", "tel")) {
            Toast.makeText(this, R.string.cannot_open_link, Toast.LENGTH_SHORT).show()
            return
        }

        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.cannot_open_link, Toast.LENGTH_SHORT).show()
        }
    }

    private fun acceptsImages(): Boolean {
        if (pendingAcceptTypes.isEmpty()) return false
        return pendingAcceptTypes.any { it == "image/*" || it.startsWith("image/") }
    }

    private fun launchFileChooser() {
        val contentIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = when {
                pendingAcceptTypes.size == 1 -> pendingAcceptTypes.first()
                else -> "*/*"
            }
            if (pendingAcceptTypes.size > 1) {
                putExtra(Intent.EXTRA_MIME_TYPES, pendingAcceptTypes)
            }
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, pendingAllowMultiple)
        }

        val initialIntents = mutableListOf<Intent>()
        if (acceptsImages() && hasPermission(Manifest.permission.CAMERA)) {
            createCameraIntent()?.let(initialIntents::add)
        }

        val chooser = Intent.createChooser(contentIntent, getString(R.string.choose_upload_source)).apply {
            putExtra(Intent.EXTRA_INITIAL_INTENTS, initialIntents.toTypedArray())
        }

        try {
            fileChooserLauncher.launch(chooser)
        } catch (_: ActivityNotFoundException) {
            filePathCallback?.onReceiveValue(null)
            clearFileChooserState()
            Toast.makeText(this, R.string.cannot_open_link, Toast.LENGTH_SHORT).show()
        }
    }

    private fun createCameraIntent(): Intent? {
        val uploadDirectory = File(cacheDir, "webview_uploads").apply { mkdirs() }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val photoFile = File.createTempFile("IMG_${timestamp}_", ".jpg", uploadDirectory)
        val outputUri = FileProvider.getUriForFile(
            this,
            "${applicationContext.packageName}.fileprovider",
            photoFile
        )

        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, outputUri)
            clipData = ClipData.newRawUri("camera-output", outputUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        if (intent.resolveActivity(packageManager) == null) {
            photoFile.delete()
            return null
        }
        cameraImageUri = outputUri
        cameraImageFile = photoFile
        return intent
    }

    private fun handleFileChooserResult(resultCode: Int, data: Intent?) {
        val pickedUris = when {
            resultCode != RESULT_OK -> null
            cameraImageUri != null && cameraImageFile?.length()?.let { it > 0L } == true ->
                arrayOf(cameraImageUri!!)
            data?.data != null || data?.clipData != null ->
                runCatching {
                    WebChromeClient.FileChooserParams.parseResult(resultCode, data)
                }.getOrNull()
            else -> null
        }
        val result = pickedUris?.takeIf { uris ->
            uris.isNotEmpty() &&
                (pendingAllowMultiple || uris.size == 1) &&
                runCatching {
                    uris.all { uri ->
                        (uri == cameraImageUri && cameraImageFile?.length()?.let { it > 0L } == true) ||
                            isSafeUploadUri(uri)
                    }
                }.getOrDefault(false)
        }
        if (resultCode == RESULT_OK && result == null) {
            Toast.makeText(this, R.string.upload_file_invalid, Toast.LENGTH_SHORT).show()
        }
        filePathCallback?.onReceiveValue(result)
        clearFileChooserState()
    }

    private fun isSafeUploadUri(uri: Uri): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
        val authority = uri.authority ?: return false
        if (authority.equals("${packageName}.fileprovider", ignoreCase = true)) return false
        if (!DocumentsContract.isDocumentUri(this, uri)) return false
        return packageManager.resolveContentProvider(authority, 0)?.packageName != packageName
    }

    private fun clearFileChooserState() {
        cameraImageFile?.takeIf { it.length() == 0L }?.delete()
        filePathCallback = null
        pendingAcceptTypes = emptyArray()
        pendingAllowMultiple = false
        cameraImageUri = null
        cameraImageFile = null
    }

    private fun hasPermission(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun hasLocationPermission() =
        hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
            hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun isTrustedOrigin(origin: String): Boolean {
        val uri = runCatching { Uri.parse(origin) }.getOrNull() ?: return false
        return uri.scheme == "https" && uri.host.equals(TARGET_HOST, ignoreCase = true)
    }

    private fun finishGeolocationRequest(granted: Boolean) {
        geolocationCallback?.invoke(geolocationOrigin, granted, false)
        geolocationOrigin = null
        geolocationCallback = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        outState.putInt(STATE_SELECTED_TAB, selectedTab)
        if (returnToNativeSettingsPending) {
            outState.putBundle(STATE_OFFICIAL_VISIT, Bundle().apply {
                putString("target", officialFeatureTargetPath)
                putBoolean("reached", officialFeatureReached)
                putBoolean("allowSettings", officialSettingsVisible)
                putInt("rootIndex", officialRootIndex)
            })
        }
        outState.putBoolean(STATE_STARTUP_UPDATE_CHECK_PENDING, startupUpdateCheckPending)
        outState.putBoolean(STATE_THEME_FADE, restartWithThemeFade)
        super.onSaveInstanceState(outState)
    }

    private fun configureBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleBackNavigation()
        })
    }

    private fun handleBackNavigation() {
        if (imagePreviewVisible) {
            webView.evaluateJavascript("document.querySelector('.vel-modal .btn__close')?.click()", null)
            return
        }
        if (pageNavigationMotion.isExiting) return
        if (tabletParallelBrowser.hasSuspendedSplit && selectedTab == TAB_MESSAGES && isRootUrl(webView.url)) {
            if (messageReplyOverlayVisible) {
                val requestId = rootTabRequestId
                webView.evaluateJavascript(WebInjectionScripts.dismissMessageReplyPopup()) { result ->
                    if (result == "\"none\"" && requestId == rootTabRequestId && !isDestroyed &&
                        tabletParallelBrowser.hasSuspendedSplit && isRootUrl(webView.url)
                    ) openRootTab(TAB_HOME)
                }
            } else openRootTab(TAB_HOME)
            return
        }
        val canceledOnHome = homeNavigationMotion.isRunning && isRootUrl(webView.url)
        homeNavigationMotion.cancel()
        if (tabletParallelBrowser.handleBack { uri ->
                uri == null || isRootUrl(uri.toString())
            }) {
            return
        }
        if (canceledOnHome) {
            if (mainPageLoading) {
                webView.stopLoading()
                mainPageLoading = false
                cancelMainFrameLoadWatchdog()
                progressBar.visibility = View.GONE
            }
            syncFeedImagePreloader()
            return
        }
        if (returnToNativeSettingsPending && officialFeatureReached) {
            returnToNativeSettings(resetWebViewToHome = true)
            return
        }
        if (isRootUrl(webView.url) && !returnToNativeSettingsPending) {
            val history = webView.copyBackForwardList()
            val previous = history.currentIndex - 1
            if (previous >= 0 && isSettingsUrl(history.getItemAtIndex(previous)?.url)) {
                finishAfterTransition()
                return
            }
        }
        if (webView.canGoBack()) {
            val navigate = {
                errorOverlay.visibility = View.GONE
                webView.goBack()
            }
            val url = webView.url
            if (url == null || !animatePageExit(url, navigate)) navigate()
        } else {
            finishAfterTransition()
        }
    }

    override fun onDestroy() {
        homeNavigationMotion.cancel()
        pageNavigationMotion.cancel()
        communitySurface.dispose()
        webView.removeCallbacks(themeFadeFallback)
        awaitingThemeFrame = false
        themeFade.clear()
        anniversaryDialog?.setOnDismissListener(null)
        anniversaryDialog?.dismiss()
        anniversaryDialog = null
        postUpdateDialog?.dismiss()
        postUpdateDialog = null
        if (isFinishing && !isChangingConfigurations) {
            DeviceUnlock.endTaskSession(unlockSessionTaskId)
        }
        communityNotifications.close()
        cancelMainFrameLoadWatchdog()
        hideMobileDataWarningRunnable?.let { mobileDataWarningToast.removeCallbacks(it) }
        signRefreshNoticeDialog?.dismiss()
        signRefreshNoticeDialog = null
        filePathCallback?.onReceiveValue(null)
        finishGeolocationRequest(false)
        historyExecutor.shutdownNow()
        invalidateHomeFeedRefresh()
        tabletParallelBrowser.destroy()
        bottomNavigation.finishVisibilityTransition(bottomDivider)
        webView.stopLoading()
        webView.removeJavascriptInterface(JS_BRIDGE_NAME)
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_URL = "open_url"
        const val EXTRA_ALLOW_OFFICIAL_SETTINGS = "allow_official_settings"
        const val EXTRA_RETURN_TO_NATIVE_SETTINGS = "return_to_native_settings"
        internal const val EXTRA_SETTINGS_CATEGORY_SCROLL_Y = "settings_category_scroll_y"

        private const val AUTO_SIGN_RELOAD_DELAY_MS = 500L

        private const val TAB_HOME = 0
        private const val TAB_FOLLOW = 1
        private const val TAB_PUBLISH = 2
        private const val TAB_MESSAGES = 3
        private const val TAB_MINE = 4

        private const val CLICK_RETRY_COUNT = 8
        private const val CLICK_RETRY_DELAY_MS = 250L
        private const val HOME_FEED_REFRESH_ATTEMPTS = 48
        private const val TABLET_HOME_IDLE_MS = 450L
        private const val MAIN_FRAME_LOAD_TIMEOUT_MS = 12_000L
        private const val MAIN_FRAME_RENDER_CHECK_DELAY_MS = 400L
        private const val MAIN_FRAME_AUTOMATIC_RETRY_LIMIT = 1
        private const val WEB_TRANSITION_DISTANCE_RATIO = 0.04f
        private const val WEB_TRANSITION_TABLET_DISTANCE_RATIO = 0.018f
        private const val WEB_TRANSITION_DIM_ALPHA = 0.72f
        private const val SETTINGS_TRANSITION_DURATION_MS = 240L
        private const val MOBILE_DATA_WARNING_VISIBLE_MS = 3500L
        private const val MAX_SIGN_AUTH_TOKEN_LENGTH = 8_192
        private const val STATE_SELECTED_TAB = "selected_tab"
        private const val STATE_OFFICIAL_VISIT = "official_visit"
        private const val STATE_STARTUP_UPDATE_CHECK_PENDING = "startup_update_check_pending"
        private const val STATE_THEME_FADE = "main_theme_fade"
        private const val THEME_FADE_TIMEOUT_MS = 1_200L
    }
}

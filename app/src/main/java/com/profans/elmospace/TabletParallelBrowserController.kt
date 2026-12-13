package com.profans.elmospace

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnPreDraw
import kotlin.math.abs
import kotlin.math.roundToInt

internal class TabletParallelBrowserController(
    private val context: Context,
    private val contentFrame: FrameLayout,
    private val masterWebView: WebView,
    private val masterSurface: CommunityBrowserSurface,
    private val progressBar: View,
    private val errorOverlay: View,
    private val bridgeName: String,
    private val isActive: () -> Boolean,
    private val onSpaceChanged: () -> Unit,
    private val onDetailVisibilityChanged: () -> Unit,
    private val onDetailWorkChanged: () -> Unit,
    private val configureWebViewSettings: (WebView) -> Unit,
    private val onDetailToolbarAction: (WebView, CommunityBrowserSurface.Action) -> Unit,
    private val createDetailWebViewClient: () -> WebViewClient,
    private val createDetailWebChromeClient: () -> WebChromeClient,
    private val createBridge: (WebView) -> Any
) {
    private var columns: FrameLayout? = null
    private var masterPane: FrameLayout? = null
    private var divider: View? = null
    private var detailPane: FrameLayout? = null
    private var detailErrorOverlay: View? = null
    private var detailSurface: CommunityBrowserSurface? = null
    private var threadLoadTiming: ThreadLoadTiming? = null
    private var pendingPresentationTiming: ThreadLoadTiming? = null
    private var fullscreen = false
    private var fullscreenEntrySlide = true
    private var fullscreenExitSlide = true
    private var detailImagePreview = false
    private var entryTopicId: String? = null
    private var loadingUrl: String? = null
    private var failedUrl: String? = null
    private var openingEntry = false
    private var suspendedForNotification = false
    private var detailReady = false
    private var hadSpace = false
    private var splitFraction = 0f
    private var wantsDetailOpen = false
    private var paneAnimator: ValueAnimator? = null
    private val masterClip = Rect()
    private var currentSplitGeometry: TabletPaneGeometry? = null
    var detailWebView: WebView? = null
        private set
    val isFullscreenDetail: Boolean get() = fullscreen && detailWebView != null
    val hasSuspendedSplit: Boolean get() = suspendedForNotification
    val hasVisibleSplit: Boolean get() = detailWebView != null && !fullscreen && !suspendedForNotification
    val allowsMasterPreload: Boolean get() = detailWebView == null ||
        (hasVisibleSplit && wantsDetailOpen && paneAnimator == null && splitFraction == 1f && detailReady)

    private val layoutChangeListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        val hasSpace = hasMeasuredSpace()
        if (hasSpace != hadSpace) {
            hadSpace = hasSpace
            if (!hasSpace && isDetailVisible() && !fullscreen) close(animate = false)
            onSpaceChanged()
        }
        if (hasSpace) updatePaneGeometry()
    }

    fun prepareTabletLayout() {
        // Keep the master WebView attached to the same container once browsing starts.
        ensureColumns()
        contentFrame.addOnLayoutChangeListener(layoutChangeListener)
    }

    fun hasMeasuredSpace(): Boolean =
        contentFrame.width - contentFrame.paddingLeft - contentFrame.paddingRight >=
            MIN_SPLIT_CONTENT_DP.dp()

    private fun ensureColumns(): FrameLayout {
        columns?.let { return it }
        val masterPane = FrameLayout(context)
        listOf(masterSurface, progressBar, errorOverlay).forEach { view ->
            val params = view.layoutParams
            contentFrame.removeView(view)
            masterPane.addView(view, params)
        }
        val split = FrameLayout(context).apply {
            addView(masterPane, FrameLayout.LayoutParams(-1, -1, Gravity.LEFT))
        }
        val separator = View(context).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.nav_divider))
            visibility = View.INVISIBLE
        }
        split.addView(separator, FrameLayout.LayoutParams(1.dp(), -1, Gravity.RIGHT))
        contentFrame.addView(split, 0, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        columns = split
        this.masterPane = masterPane
        divider = separator
        return split
    }

    private fun setupIfNeeded(fullScreen: Boolean, timing: ThreadLoadTiming) {
        if (detailPane != null) return
        fullscreen = fullScreen
        val split = if (fullScreen) null else ensureColumns()
        val detailWeb = WebView(context).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.app_background))
        }
        timing.mark(ThreadLoadTiming.Stage.WEBVIEW_CREATED)
        val detailContent = FrameLayout(context)
        val errorOverlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            isClickable = true
            setBackgroundColor(ContextCompat.getColor(context, R.color.app_background))
        }
        errorOverlay.addView(TextView(context).apply {
            setText(R.string.page_load_failed)
            setTextColor(ContextCompat.getColor(context, R.color.error_text))
            textSize = 22f
        })
        errorOverlay.addView(TextView(context).apply {
            setText(R.string.page_load_failed_detail)
            setTextColor(ContextCompat.getColor(context, R.color.nav_unselected))
            textSize = 14f
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 8.dp() })
        errorOverlay.addView(TextView(context).apply {
            setText(R.string.retry)
            setTextColor(ContextCompat.getColor(context, R.color.white))
            setBackgroundResource(R.drawable.bg_retry_button)
            setPadding(24.dp(), 12.dp(), 24.dp(), 12.dp())
            setOnClickListener { failedUrl?.let(detailWeb::loadUrl) }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 24.dp() })
        val surface = CommunityBrowserSurface(context, detailWeb, detailWeb) {
            onDetailToolbarAction(detailWeb, it)
        }
        surface.onPageReady = { url ->
            if (detailWeb === detailWebView && url == detailWeb.url) setDetailReady(true)
        }
        detailContent.addView(surface, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        detailContent.addView(errorOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        configureWebViewSettings(detailWeb)
        CookieManager.getInstance().setAcceptThirdPartyCookies(detailWeb, true)
        detailWeb.webViewClient = createDetailWebViewClient()
        detailWeb.webChromeClient = createDetailWebChromeClient()
        detailWeb.addJavascriptInterface(createBridge(detailWeb), bridgeName)

        // Clip the fixed-width detail viewport so opening does not reflow the post every frame.
        val pane = object : FrameLayout(context) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean =
                !wantsDetailOpen || super.dispatchTouchEvent(event)
        }.apply {
            clipChildren = true
            isClickable = fullScreen
            addView(detailContent, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START
            ))
        }
        if (split == null) {
            contentFrame.addView(pane, FrameLayout.LayoutParams(-1, -1))
        } else {
            split.addView(pane, FrameLayout.LayoutParams(0, -1, Gravity.RIGHT))
        }
        detailPane = pane
        detailWebView = detailWeb
        detailErrorOverlay = errorOverlay
        detailSurface = surface
        updatePaneGeometry()
        onDetailVisibilityChanged()
    }

    private fun isDetailVisible(): Boolean = detailWebView != null

    fun open(
        url: String, fullScreen: Boolean = false, slideIn: Boolean = true, slideOut: Boolean = true,
        immediateOpen: Boolean = false, tappedAt: Long = SystemClock.uptimeMillis()
    ): Boolean {
        if (!fullScreen && !isActive()) return false
        if (suspendedForNotification) closeAndDestroy()
        if (detailPane != null && fullscreen != fullScreen) closeAndDestroy()
        fullscreenEntrySlide = slideIn
        fullscreenExitSlide = slideOut
        val timing = ThreadLoadTiming(tappedAt, split = !fullScreen, reusedWebView = detailWebView != null)
        timing.mark(ThreadLoadTiming.Stage.SETUP_STARTED)
        setupIfNeeded(fullScreen, timing)
        val detailWeb = detailWebView ?: return false
        setDetailReady(false)
        entryTopicId = Uri.parse(url).getQueryParameter("id")
        openingEntry = true
        loadingUrl = url
        failedUrl = null
        detailErrorOverlay?.visibility = View.GONE
        syncDetailSurface(url)
        threadLoadTiming = timing
        pendingPresentationTiming = timing
        detailSurface?.timeThreadLoad(timing)

        masterWebView.animate().cancel()
        masterWebView.alpha = 1f
        masterWebView.translationX = 0f

        if (!wantsDetailOpen) {
            wantsDetailOpen = true
            if (fullScreen && immediateOpen) {
                cancelPaneAnimation()
                splitFraction = 1f
                updatePaneGeometry()
            } else {
                animatePaneTo(1f)
            }
        }
        schedulePresentationTiming()
        timing.mark(ThreadLoadTiming.Stage.LOAD_REQUESTED)
        detailWeb.loadUrl(url)
        return true
    }

    fun suspendSplitForNotification(): Boolean {
        if (suspendedForNotification) return true
        if (!hasVisibleSplit || !wantsDetailOpen) return false
        cancelPaneAnimation()
        suspendedForNotification = true
        detailPane?.visibility = View.INVISIBLE
        detailWebView?.clearFocus()
        resetMasterGeometry()
        divider?.visibility = View.INVISIBLE
        onDetailVisibilityChanged()
        return true
    }

    fun resumeNotificationSplit(): Boolean {
        if (!suspendedForNotification) return false
        if (!isActive()) {
            close(animate = false)
            return false
        }
        suspendedForNotification = false
        splitFraction = 0f
        detailPane?.visibility = View.VISIBLE
        animatePaneTo(1f)
        detailSurface?.checkAfterDocumentUpdate()
        onDetailVisibilityChanged()
        return true
    }

    fun whenDetailPresented(onPresented: () -> Unit) {
        val pane = detailPane
        if (pane == null) {
            onPresented()
        } else {
            pane.doOnPreDraw {
                if (pane === detailPane && wantsDetailOpen) onPresented()
            }
        }
    }

    fun close(animate: Boolean = true) {
        if (!isDetailVisible()) return
        if (!animate || suspendedForNotification || (!fullscreen && !isActive())) {
            finishClosingPane()
        } else if (wantsDetailOpen) {
            wantsDetailOpen = false
            animatePaneTo(0f)
        }
    }

    fun closeIfReturnedToMaster(url: String?, isMasterUrl: (String?) -> Boolean): Boolean {
        if (!isDetailVisible()) return false
        if (isMasterUrl(url)) {
            close()
            return true
        }
        return false
    }

    fun handleBack(shouldCloseForUri: (android.net.Uri?) -> Boolean): Boolean {
        if (!isDetailVisible() || suspendedForNotification) return false
        if (!wantsDetailOpen) return true
        val detailWeb = detailWebView ?: return false
        if (detailImagePreview) {
            detailWeb.evaluateJavascript("document.querySelector('.vel-modal .btn__close')?.click()", null)
            return true
        }
        val detailUri = runCatching { Uri.parse(detailWeb.url ?: "") }.getOrNull()
        if (openingEntry || shouldCloseForUri(detailUri) ||
            (detailUri != null && WebRouteRules.isThreadInfoUri(detailUri) &&
                detailUri.getQueryParameter("id") == entryTopicId)
        ) {
            close()
        } else if (detailWeb.canGoBack()) {
            detailWeb.goBack()
        } else {
            close()
        }
        return true
    }

    private fun finishClosingPane() {
        closeAndDestroy()
        onDetailVisibilityChanged()
    }

    private fun closeAndDestroy() {
        cancelPaneAnimation()
        resetMasterGeometry()
        val pane = detailPane
        val detailWeb = detailWebView
        detailSurface?.dispose()
        detailPane = null
        detailWebView = null
        detailErrorOverlay = null
        detailSurface = null
        threadLoadTiming = null
        pendingPresentationTiming = null
        fullscreen = false
        detailImagePreview = false
        entryTopicId = null
        loadingUrl = null
        failedUrl = null
        openingEntry = false
        suspendedForNotification = false
        detailReady = false
        currentSplitGeometry = null
        splitFraction = 0f
        wantsDetailOpen = false
        if (pane != null) (pane.parent as? ViewGroup)?.removeView(pane)
        divider?.visibility = View.INVISIBLE
        detailWeb?.let {
            it.stopLoading()
            it.removeJavascriptInterface(bridgeName)
            it.webChromeClient = null
            it.webViewClient = WebViewClient()
            it.destroy()
        }
    }

    private fun animatePaneTo(target: Float) {
        cancelPaneAnimation()
        val remaining = abs(target - splitFraction)
        if (remaining <= .001f || !ValueAnimator.areAnimatorsEnabled() || !contentFrame.isShown) {
            splitFraction = target
            updatePaneGeometry()
            if (target == 0f) finishClosingPane()
            else onDetailWorkChanged()
            return
        }
        updatePaneGeometry()
        paneAnimator = ValueAnimator.ofFloat(splitFraction, target).apply {
            duration = ((if (fullscreen) FULLSCREEN_DURATION_MS else PANE_DURATION_MS) * remaining)
                .roundToInt().coerceAtLeast(75).toLong()
            interpolator = if (fullscreen || target == 1f) enterCurve else exitCurve
            addUpdateListener { animation ->
                splitFraction = animation.animatedValue as Float
                applyPaneMotion()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (paneAnimator !== animation) return
                    paneAnimator = null
                    if (target == 0f && !wantsDetailOpen) finishClosingPane()
                    else {
                        updatePaneGeometry()
                        onDetailWorkChanged()
                    }
                }
            })
        }
        paneAnimator?.start()
        onDetailWorkChanged()
    }

    private fun cancelPaneAnimation() {
        val running = paneAnimator ?: return
        paneAnimator = null
        running.removeAllListeners()
        running.removeAllUpdateListeners()
        running.cancel()
    }

    private fun updatePaneGeometry() {
        val pane = detailPane ?: return
        if (suspendedForNotification) return
        if (!fullscreen) {
            val geometry = TabletPaneGeometry(availableWidth(), 1.dp(), masterWidthPercent)
            currentSplitGeometry = geometry
            masterPane?.let { setWidth(it, if (splitSettled()) geometry.masterWidth else ViewGroup.LayoutParams.MATCH_PARENT) }
            setWidth(pane, geometry.detailWidth)
            divider?.let { view ->
                val params = view.layoutParams as FrameLayout.LayoutParams
                if (params.rightMargin != geometry.detailWidth) {
                    params.rightMargin = geometry.detailWidth
                    view.layoutParams = params
                }
                view.visibility = if (wantsDetailOpen || splitFraction > 0f) View.VISIBLE else View.INVISIBLE
            }
        }
        applyPaneMotion()
    }

    private fun applyPaneMotion() {
        val pane = detailPane ?: return
        if (suspendedForNotification) return
        schedulePresentationTiming()
        if (fullscreen) {
            val slide = if (wantsDetailOpen) fullscreenEntrySlide else fullscreenExitSlide
            detailSurface?.setBodyMotion(
                offset = if (slide) availableWidth() * (1f - splitFraction) else 0f,
                opacity = if (slide) 1f else splitFraction
            )
            detailErrorOverlay?.alpha = splitFraction
            return
        }
        val geometry = currentSplitGeometry ?: return
        val boundary = geometry.boundary(splitFraction)
        val offset = (boundary - geometry.masterWidth).toFloat()
        pane.translationX = offset
        divider?.translationX = offset
        // Clip to the same moving edge as the divider without resizing the WebView each frame.
        if (splitSettled()) {
            masterPane?.clipBounds = null
            setMasterContentShift(0f)
        } else {
            masterClip.set(0, 0, boundary, contentFrame.height)
            masterPane?.clipBounds = masterClip
            setMasterContentShift((boundary - availableWidth()) / 2f)
        }
    }

    private fun schedulePresentationTiming() {
        val pane = detailPane ?: return
        val timing = pendingPresentationTiming ?: return
        if (!wantsDetailOpen || splitFraction <= 0f) return
        pendingPresentationTiming = null
        pane.doOnPreDraw {
            if (pane === detailPane && timing === threadLoadTiming && wantsDetailOpen) {
                timing.mark(ThreadLoadTiming.Stage.PANE_FIRST_PREDRAW)
            }
        }
    }

    private fun availableWidth() = (contentFrame.width - contentFrame.paddingLeft - contentFrame.paddingRight).coerceAtLeast(0)

    private fun splitSettled() = splitFraction == 1f && wantsDetailOpen && paneAnimator == null

    private fun setMasterContentShift(x: Float) {
        masterSurface.translationX = x
        progressBar.translationX = x
        errorOverlay.translationX = x
    }

    private fun resetMasterGeometry() {
        masterPane?.let {
            it.clipBounds = null
            setWidth(it, ViewGroup.LayoutParams.MATCH_PARENT)
            setMasterContentShift(0f)
        }
    }

    private fun setDetailReady(ready: Boolean) {
        if (detailReady == ready) return
        detailReady = ready
        onDetailWorkChanged()
    }

    private fun setWidth(view: View, width: Int) {
        val params = view.layoutParams
        if (params.width == width) return
        params.width = width
        view.layoutParams = params
    }

    fun onLoadStarted(view: WebView, url: String) {
        if (view !== detailWebView || url == "about:blank") return
        setDetailReady(false)
        loadingUrl = url
        failedUrl = null
        detailImagePreview = false
        detailErrorOverlay?.visibility = View.GONE
        syncDetailSurface(url)
    }

    fun onLoadCommitted(view: WebView, url: String) {
        if (view !== detailWebView || view.url != url) return
        val uri = Uri.parse(url)
        if (loadingUrl != url) {
            loadingUrl = url
            setDetailReady(!WebRouteRules.isThreadInfoUri(uri))
        }
        syncDetailSurface(url)
        detailSurface?.applyWebHeader()
        detailSurface?.checkAfterDocumentUpdate()
        if (!openingEntry) return
        if (WebRouteRules.isThreadInfoUri(uri) && uri.getQueryParameter("id") == entryTopicId) {
            openingEntry = false
        }
    }

    fun onPageCommitVisible(view: WebView, url: String) {
        if (view === detailWebView) {
            val uri = Uri.parse(url)
            if (WebRouteRules.isThreadInfoUri(uri) && uri.getQueryParameter("id") == entryTopicId) {
                threadLoadTiming?.mark(ThreadLoadTiming.Stage.DOCUMENT_COMMITTED)
            }
        }
        onLoadCommitted(view, url)
    }

    fun onDocumentFinished(view: WebView, url: String) {
        if (view === detailWebView && view.url == url && !WebRouteRules.isThreadInfoUri(Uri.parse(url))) {
            setDetailReady(true)
        }
    }

    fun showLoadError(view: WebView, url: String?) {
        if (view !== detailWebView || url.isNullOrBlank() ||
            (url != loadingUrl && url != view.url)
        ) return
        failedUrl = url
        threadLoadTiming?.finish(ThreadLoadTiming.Result.NAVIGATION_ERROR)
        detailSurface?.cancelLoading(reset = true)
        detailErrorOverlay?.visibility = View.VISIBLE
        setDetailReady(true)
    }

    fun setImagePreview(visible: Boolean) {
        detailImagePreview = visible
        syncDetailSurface(detailWebView?.url)
    }

    fun refreshFavorite() = detailSurface?.refreshFavorite()

    private fun syncDetailSurface(url: String?) {
        detailSurface?.sync(url, imagePreview = detailImagePreview)
        detailErrorOverlay?.let { view ->
            val params = view.layoutParams as FrameLayout.LayoutParams
            val inset = detailSurface?.headerHeight ?: 0
            if (params.topMargin != inset) {
                params.topMargin = inset
                view.layoutParams = params
            }
        }
    }

    fun destroy() {
        contentFrame.removeOnLayoutChangeListener(layoutChangeListener)
        closeAndDestroy()
    }

    private fun Int.dp() = (this * context.resources.displayMetrics.density + 0.5f).toInt()

    private val masterWidthPercent: Int
        get() = context.resources.getInteger(R.integer.tablet_parallel_master_width_percent)

    private companion object {
        private const val MIN_SPLIT_CONTENT_DP = 680
        private const val PANE_DURATION_MS = 260
        private const val FULLSCREEN_DURATION_MS = 220
        private val enterCurve = PathInterpolator(.2f, .65f, .32f, 1f)
        private val exitCurve = PathInterpolator(.68f, 0f, .8f, .35f)
    }
}

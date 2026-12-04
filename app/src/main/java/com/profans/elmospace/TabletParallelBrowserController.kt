package com.profans.elmospace

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.net.Uri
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
import kotlin.math.abs
import kotlin.math.roundToInt

internal class TabletParallelBrowserController(
    private val context: Context,
    private val contentFrame: FrameLayout,
    private val masterWebView: WebView,
    private val progressBar: View,
    private val errorOverlay: View,
    private val bridgeName: String,
    private val isActive: () -> Boolean,
    private val onSpaceChanged: () -> Unit,
    private val onDetailVisibilityChanged: () -> Unit,
    private val configureWebViewSettings: (WebView) -> Unit,
    private val createDetailWebViewClient: () -> WebViewClient,
    private val createDetailWebChromeClient: () -> WebChromeClient,
    private val createBridge: () -> Any
) {
    private var columns: LinearLayout? = null
    private var divider: View? = null
    private var detailPane: FrameLayout? = null
    private var detailContentView: FrameLayout? = null
    private var detailErrorOverlay: View? = null
    private var entryTopicId: String? = null
    private var loadingUrl: String? = null
    private var failedUrl: String? = null
    private var openingEntry = false
    private var hadSpace = false
    private var splitFraction = 0f
    private var wantsDetailOpen = false
    private var paneAnimator: ValueAnimator? = null
    var detailWebView: WebView? = null
        private set

    private val layoutChangeListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        val hasSpace = hasMeasuredSpace()
        if (hasSpace != hadSpace) {
            hadSpace = hasSpace
            if (!hasSpace && isDetailVisible()) close(animate = false)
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

    private fun ensureColumns(): LinearLayout {
        columns?.let { return it }
        val masterPane = FrameLayout(context)
        listOf(masterWebView, progressBar, errorOverlay).forEach { view ->
            val params = view.layoutParams
            contentFrame.removeView(view)
            masterPane.addView(view, params)
        }
        val split = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            val masterWeight = masterWidthPercent.toFloat()
            addView(masterPane, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, masterWeight))
        }
        val separator = View(context).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.nav_divider))
            visibility = View.GONE
        }
        split.addView(separator, LinearLayout.LayoutParams(1.dp(), ViewGroup.LayoutParams.MATCH_PARENT))
        contentFrame.addView(split, 0, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        columns = split
        divider = separator
        return split
    }

    private fun setupIfNeeded() {
        if (detailPane != null) return
        val split = ensureColumns()
        val detailWeb = WebView(context).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.app_background))
        }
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
        detailContent.addView(detailWeb, FrameLayout.LayoutParams(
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
        detailWeb.addJavascriptInterface(createBridge(), bridgeName)

        // Clip the fixed-width detail viewport so opening does not reflow the post every frame.
        val pane = object : FrameLayout(context) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean =
                !wantsDetailOpen || super.dispatchTouchEvent(event)
        }.apply {
            clipChildren = true
            addView(detailContent, FrameLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START
            ))
        }
        split.addView(pane, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT))
        detailPane = pane
        detailContentView = detailContent
        detailWebView = detailWeb
        detailErrorOverlay = errorOverlay
        updatePaneGeometry()
        onDetailVisibilityChanged()
    }

    private fun isDetailVisible(): Boolean = detailWebView != null

    fun open(url: String): Boolean {
        if (!isActive()) return false
        setupIfNeeded()
        val detailWeb = detailWebView ?: return false
        entryTopicId = Uri.parse(url).getQueryParameter("id")
        openingEntry = true
        loadingUrl = url
        failedUrl = null
        detailErrorOverlay?.visibility = View.GONE

        masterWebView.animate().cancel()
        masterWebView.alpha = 1f
        masterWebView.translationX = 0f

        if (!wantsDetailOpen) {
            wantsDetailOpen = true
            animatePaneTo(1f)
        }
        detailWeb.loadUrl(url)
        return true
    }

    fun close(animate: Boolean = true) {
        if (!isDetailVisible()) return
        if (!animate || !isActive()) {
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
        if (!isDetailVisible()) return false
        if (!wantsDetailOpen) return true
        val detailWeb = detailWebView ?: return false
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
        val pane = detailPane
        val detailWeb = detailWebView
        detailPane = null
        detailContentView = null
        detailWebView = null
        detailErrorOverlay = null
        entryTopicId = null
        loadingUrl = null
        failedUrl = null
        openingEntry = false
        splitFraction = 0f
        wantsDetailOpen = false
        if (pane != null) columns?.removeView(pane)
        divider?.visibility = View.GONE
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
            return
        }
        paneAnimator = ValueAnimator.ofFloat(splitFraction, target).apply {
            duration = (PANE_DURATION_MS * remaining).roundToInt().coerceAtLeast(90).toLong()
            interpolator = PathInterpolator(.24f, .46f, .28f, 1f)
            addUpdateListener { animation ->
                splitFraction = animation.animatedValue as Float
                updatePaneGeometry()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (paneAnimator !== animation) return
                    paneAnimator = null
                    if (target == 0f && !wantsDetailOpen) finishClosingPane()
                }
            })
        }
        paneAnimator?.start()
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
        val detailContent = detailContentView ?: return
        val available = contentFrame.width - contentFrame.paddingLeft - contentFrame.paddingRight
        val separatorWidth = 1.dp()
        val fullWidth = ((available - separatorWidth).coerceAtLeast(0) *
            (100 - masterWidthPercent) / 100f).roundToInt()
        val viewportParams = detailContent.layoutParams as FrameLayout.LayoutParams
        if (viewportParams.width != fullWidth) {
            viewportParams.width = fullWidth
            detailContent.layoutParams = viewportParams
        }
        val visibleWidth = (fullWidth * splitFraction).roundToInt()
        val paneParams = pane.layoutParams as LinearLayout.LayoutParams
        if (paneParams.width != visibleWidth) {
            paneParams.width = visibleWidth
            pane.layoutParams = paneParams
        }
        divider?.let { separator ->
            val visibility = if (visibleWidth == 0) View.GONE else View.VISIBLE
            if (separator.visibility != visibility) separator.visibility = visibility
        }
    }

    fun onLoadStarted(view: WebView, url: String) {
        if (view !== detailWebView || url == "about:blank") return
        loadingUrl = url
        failedUrl = null
        detailErrorOverlay?.visibility = View.GONE
    }

    fun onLoadCommitted(view: WebView, url: String) {
        if (view !== detailWebView || !openingEntry) return
        val uri = Uri.parse(url)
        if (WebRouteRules.isThreadInfoUri(uri) && uri.getQueryParameter("id") == entryTopicId) {
            openingEntry = false
        }
    }

    fun showLoadError(view: WebView, url: String?) {
        if (view !== detailWebView || url.isNullOrBlank() ||
            (url != loadingUrl && url != view.url)
        ) return
        failedUrl = url
        detailErrorOverlay?.visibility = View.VISIBLE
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
        private const val PANE_DURATION_MS = 320
    }
}

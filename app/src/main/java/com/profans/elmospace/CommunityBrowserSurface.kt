package com.profans.elmospace

import android.content.Context
import android.content.res.ColorStateList
import android.net.Uri
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlin.math.roundToInt

internal class CommunityBrowserSurface(
    context: Context,
    private val browser: WebView,
    private val content: View,
    private val onAction: (Action) -> Unit
) : FrameLayout(context) {
    enum class Action { SEARCH, BACK, HOME, FAVORITE, SHARE }
    private enum class Header { NONE, HOME, THREAD }
    private data class Target(val path: String, val id: String?, val kind: CommunitySkeleton)

    private val barHeight = dp(48)
    private val skeleton = CommunitySkeletonView(context).apply { visibility = GONE }
    private val body = FrameLayout(context)
    private val bar = FrameLayout(context).apply {
        setBackgroundColor(0xFF101214.toInt())
        visibility = GONE
    }
    private val title = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = 18f
        setTextColor(ICON_COLOR)
        androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
    }
    private val back = button(Action.BACK, R.drawable.ic_arrow_back, R.string.community_toolbar_back)
    private val home = button(Action.HOME, R.drawable.ic_nav_home, R.string.nav_home)
    private val search = button(Action.SEARCH, R.drawable.ic_search, R.string.community_toolbar_search)
    private val favorite = button(Action.FAVORITE, R.drawable.ic_thread_favorite, R.string.community_toolbar_favorite)
    private val share = button(Action.SHARE, R.drawable.ic_thread_share, R.string.community_toolbar_share)
    private val pullSurface = content as? HomePullRefreshLayout
    private val check = Runnable { inspect() }
    private var header = Header.NONE
    private var target: Target? = null
    private var generation = 0
    private var loading = false
    private var pendingFrame = false
    private var pendingProbe = false
    private var startedAt = 0L
    private var signature: String? = null
    private var probeScript: String? = null
    private var threadWatchInstalled = false
    private var disposed = false
    private var threadTiming: ThreadLoadTiming? = null
    private val threadMessaging = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
    var onPageReady: ((String) -> Unit)? = null
    val headerHeight: Int get() = if (header == Header.NONE) 0 else barHeight
    val headerCssHeight: Float get() = barHeight / resources.displayMetrics.density

    init {
        body.addView(content, LayoutParams(-1, -1, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        body.addView(skeleton, LayoutParams(-1, -1))
        addView(body, LayoutParams(-1, -1))
        bar.addView(title, LayoutParams(-1, -1))
        bar.addView(actionRow(back, home), LayoutParams(-2, barHeight, Gravity.START))
        bar.addView(actionRow(search, favorite, share), LayoutParams(-2, barHeight, Gravity.END))
        addView(bar, LayoutParams(-1, barHeight, Gravity.TOP))
        if (threadMessaging) WebViewCompat.addWebMessageListener(
            browser, THREAD_READY_LISTENER, setOf(WebConstants.SITE_ORIGIN)
        ) { _, message, _, mainFrame, _ ->
            val current = target
            if (mainFrame && loading && current?.kind == CommunitySkeleton.THREAD &&
                message.data == generation.toString() && current == classify(browser.url, false)) {
                acceptReady(current, generation)
            }
        }
    }

    fun sync(url: String?, homeSelected: Boolean = false, imagePreview: Boolean = false) {
        val next = classify(url, homeSelected)
        val mode = if (imagePreview) Header.NONE else when (next?.kind) {
            CommunitySkeleton.HOME -> Header.HOME
            CommunitySkeleton.THREAD -> Header.THREAD
            else -> Header.NONE
        }
        setHeader(mode)
        if (next == target) return
        cancelLoading()
        target = next
        if (next != null) {
            probeScript = WebInjectionScripts.communityLoadSignature(next.kind, next.path, next.id)
            loading = true
            startedAt = SystemClock.uptimeMillis()
            skeleton.show(next.kind)
            favorite.imageTintList = ColorStateList.valueOf(ICON_COLOR)
            updateActions()
            post(check)
        }
    }

    fun waitingFor(url: String) = loading && target == classify(url, target?.kind == CommunitySkeleton.HOME)

    fun timeThreadLoad(timing: ThreadLoadTiming) {
        threadTiming?.finish(ThreadLoadTiming.Result.CANCELED)
        threadTiming = timing
    }

    fun checkAfterDocumentUpdate() {
        if (!loading || pendingProbe || pendingFrame) return
        removeCallbacks(check)
        post(check)
    }

    fun setBodyMotion(offset: Float, opacity: Float) {
        body.translationX = offset
        body.alpha = opacity
    }

    fun applyWebHeader() {
        val uri = browser.url?.let(Uri::parse) ?: return
        if (!WebRouteRules.isInternalMobileUri(uri)) return
        val mode = when {
            header == Header.HOME && WebRouteRules.isRootUrl(uri.toString()) -> "home"
            header == Header.THREAD && WebRouteRules.isThreadInfoUri(uri) -> "thread"
            else -> ""
        }
        browser.evaluateJavascript(WebInjectionScripts.fixedCommunityHeader(mode), null)
    }

    fun refreshFavorite() {
        if (disposed) return
        val url = browser.url ?: return
        if (header != Header.THREAD || !WebRouteRules.isThreadInfoUri(Uri.parse(url))) return
        browser.evaluateJavascript(WebInjectionScripts.threadFavoriteState()) { value ->
            if (!disposed && browser.url == url && header == Header.THREAD) {
                val active = value == "true"
                favorite.imageTintList = ColorStateList.valueOf(if (active) AppAccentColor.color(context) else ICON_COLOR)
                favorite.contentDescription = context.getString(
                    if (active) R.string.community_toolbar_unfavorite else R.string.community_toolbar_favorite
                )
            }
        }
    }

    private fun inspect() {
        val current = target ?: return
        if (!loading) return
        val ticket = generation
        val url = browser.url
        val matches = current == classify(url, current.kind == CommunitySkeleton.HOME)
        val now = SystemClock.uptimeMillis()
        if (now - startedAt >= 5_500L) {
            val outcome = when {
                !matches -> ThreadLoadTiming.Result.NAVIGATION_TIMEOUT
                pendingFrame -> ThreadLoadTiming.Result.DRAW_TIMEOUT
                else -> ThreadLoadTiming.Result.BODY_TIMEOUT
            }
            finish(ticket, url?.takeIf { matches }, outcome)
            return
        }
        val interval = when {
            !matches -> 220L
            threadWatchInstalled -> 450L
            else -> 140L
        }
        postDelayed(check, minOf(interval, (5_500L - (now - startedAt)).coerceAtLeast(1)))
        if (!matches || pendingFrame || pendingProbe || width == 0 || !isShown) return
        val probe = probeScript ?: return
        val script = if (threadMessaging && current.kind == CommunitySkeleton.THREAD && !threadWatchInstalled) {
            WebInjectionScripts.watchThreadReadiness(probe, ticket, THREAD_READY_LISTENER)
        } else probe
        pendingProbe = true
        browser.evaluateJavascript(script) { result ->
            if (!loading || ticket != generation) return@evaluateJavascript
            pendingProbe = false
            if (current.kind == CommunitySkeleton.THREAD) {
                if (result == "\"thread-watching\"") threadWatchInstalled = true
                if (result != "\"thread-ready\"") return@evaluateJavascript
            } else if (result.isNullOrEmpty() || result == "null" || result != signature) {
                signature = result
                return@evaluateJavascript
            }
            acceptReady(current, ticket)
        }
    }

    private fun acceptReady(current: Target, ticket: Int) {
        if (!loading || pendingFrame || ticket != generation) return
        threadTiming?.mark(ThreadLoadTiming.Stage.BODY_READY)
        applyWebHeader()
        pendingFrame = true
        browser.postVisualStateCallback(ticket.toLong(), object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (ticket != generation || !loading) return
                pendingFrame = false
                val visibleUrl = browser.url
                if (current == classify(visibleUrl, current.kind == CommunitySkeleton.HOME)) {
                    threadTiming?.mark(ThreadLoadTiming.Stage.VISUAL_READY)
                    finish(ticket, visibleUrl, ThreadLoadTiming.Result.READY)
                }
            }
        })
    }

    private fun finish(ticket: Int, url: String?, outcome: ThreadLoadTiming.Result) {
        if (ticket != generation || !loading) return
        loading = false
        removeCallbacks(check)
        updateActions()
        if (url != null) onPageReady?.invoke(url)
        val timing = threadTiming
        timing?.mark(ThreadLoadTiming.Stage.SKELETON_HIDE_STARTED)
        skeleton.hide(fade = true) {
            timing?.mark(ThreadLoadTiming.Stage.SKELETON_HIDDEN)
            timing?.finish(outcome)
            if (threadTiming === timing) threadTiming = null
        }
        refreshFavorite()
    }

    fun cancelLoading(reset: Boolean = false) {
        generation++
        removeCallbacks(check)
        loading = false
        pendingFrame = false
        pendingProbe = false
        threadWatchInstalled = false
        signature = null
        probeScript = null
        if (reset) target = null
        updateActions()
        skeleton.hide(fade = false)
        threadTiming?.mark(ThreadLoadTiming.Stage.SKELETON_HIDDEN)
        threadTiming?.finish(ThreadLoadTiming.Result.CANCELED)
        threadTiming = null
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        onPageReady = null
        cancelLoading(reset = true)
        // Renderer-exit cleanup must still reach WebView.destroy() if the bridge is already unavailable.
        if (threadMessaging) runCatching { WebViewCompat.removeWebMessageListener(browser, THREAD_READY_LISTENER) }
    }

    private fun setHeader(mode: Header) {
        if (header == mode) return
        header = mode
        val thread = mode == Header.THREAD
        bar.visibility = if (mode == Header.NONE) GONE else VISIBLE
        title.setText(if (thread) R.string.community_toolbar_thread else R.string.nav_home)
        val sideWidth = if (thread) dp(88) else barHeight
        title.setPadding(sideWidth, 0, sideWidth, 0)
        listOf(back, home, favorite, share).forEach { it.visibility = if (thread) VISIBLE else GONE }
        search.visibility = if (mode == Header.HOME) VISIBLE else GONE
        skeleton.layoutParams = (skeleton.layoutParams as LayoutParams).apply { topMargin = headerHeight }
        pullSurface?.fixedHeaderHeight = headerHeight
        applyWebHeader()
    }

    private fun updateActions() {
        share.isEnabled = !loading
        favorite.isEnabled = !loading
        favorite.alpha = if (loading) .5f else 1f
        share.alpha = favorite.alpha
    }

    private fun actionRow(vararg buttons: ImageButton) = LinearLayout(context).apply {
        buttons.forEach { addView(it, LinearLayout.LayoutParams(dp(44), barHeight)) }
    }

    private fun button(action: Action, icon: Int, label: Int): ImageButton {
        val ripple = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
        return ImageButton(context).apply {
            setImageResource(icon)
            setPadding(dp(10), dp(12), dp(10), dp(12))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setBackgroundResource(ripple.resourceId)
            imageTintList = ColorStateList.valueOf(ICON_COLOR)
            contentDescription = context.getString(label)
            setOnClickListener { onAction(action) }
        }
    }

    private fun classify(url: String?, homeSelected: Boolean): Target? {
        val uri = url?.let(Uri::parse) ?: return null
        if (!WebRouteRules.isInternalMobileUri(uri)) return null
        val path = uri.path.orEmpty().trimEnd('/')
        return when {
            path == "/m" && homeSelected -> Target(path, null, CommunitySkeleton.HOME)
            WebRouteRules.isThreadInfoUri(uri) -> Target(path, uri.getQueryParameter("id"), CommunitySkeleton.THREAD)
            path == "/m/introduction" -> Target(path, null, CommunitySkeleton.GUIDES)
            path == "/m/exchange" -> Target(path, null, CommunitySkeleton.EXCHANGE)
            else -> null
        }
    }

    override fun onDetachedFromWindow() {
        cancelLoading(reset = true)
        super.onDetachedFromWindow()
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()

    private companion object {
        val ICON_COLOR = 0xFFF3F1ED.toInt()
        const val THREAD_READY_LISTENER = "ElmoThreadReady"
    }
}

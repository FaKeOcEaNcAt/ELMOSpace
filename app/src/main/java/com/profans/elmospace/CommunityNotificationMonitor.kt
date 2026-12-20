package com.profans.elmospace

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.WebView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.security.MessageDigest
import java.util.concurrent.Executors
import org.json.JSONObject

enum class CommunityMessageType(val apiId: Int, val labelRes: Int, val summaryRes: Int) {
    REPLY(1, R.string.community_notifications_reply, R.plurals.community_notification_reply),
    LIKE(2, R.string.community_notifications_like, R.plurals.community_notification_like),
    FOLLOW(3, R.string.community_notifications_follow, R.plurals.community_notification_follow),
    NOTICE(4, R.string.community_notifications_notice, R.plurals.community_notification_notice);

    val flag: Int get() = 1 shl (apiId - 1)
    val channelId: String get() = "community_messages_$apiId"
    val notificationId: Int get() = 4500 + apiId
}

class CommunityNotificationMonitor(
    context: Context,
    private val webView: WebView? = null,
    private val showBanner: (CommunityMessageType, Int) -> Unit = { _, _ -> }
) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val manager = NotificationManagerCompat.from(context.applicationContext)
    private val tracker = context.applicationContext.getSharedPreferences(TRACKER_PREFS, Context.MODE_PRIVATE)
    private val poll = Runnable { refresh() }
    private var active = false
    private var reading = false
    private var generation = 0
    private var nextRequestAt = 0L
    private var intervalMs = 0L

    fun start() {
        active = true
        refresh()
    }

    fun stop() {
        active = false
        reading = false
        generation++
        main.removeCallbacks(poll)
    }

    fun close() {
        stop()
        executor.shutdownNow()
    }

    fun refresh() {
        val view = webView ?: return
        if (!active || reading || !foregroundEnabled()) return
        main.removeCallbacks(poll)
        if (CommunityMessageType.entries.none(::isForegroundTypeEnabled)) return
        val configuredInterval = AppPreferences.getCommunityForegroundMinutes(context) * 60_000L
        if (intervalMs != configuredInterval) {
            intervalMs = configuredInterval
            nextRequestAt = 0L
        }
        val wait = nextRequestAt - SystemClock.elapsedRealtime()
        if (wait > 0) {
            main.postDelayed(poll, wait)
            return
        }
        if (!isCommunityPage()) {
            main.postDelayed(poll, intervalMs)
            return
        }

        reading = true
        val request = generation
        view.evaluateJavascript(READ_SESSION_TOKEN) { value ->
            if (!isCurrent(request)) return@evaluateJavascript
            val token = decodeToken(value)
            if (token == null || !isCommunityPage()) {
                if (token == null && isCommunityPage()) cancelAll(context)
                finish()
                return@evaluateJavascript
            }
            val accountKey = prepareSession(token)
            val types = CommunityMessageType.entries.filter(::isForegroundTypeEnabled)
            if (types.isEmpty()) {
                finish()
                return@evaluateJavascript
            }
            nextRequestAt = SystemClock.elapsedRealtime() + intervalMs
            executor.execute {
                val messages = fetchBatches(types, token)
                main.post { deliverIfCurrent(request, token, accountKey, messages) }
            }
        }
    }

    private fun deliverIfCurrent(
        request: Int,
        token: String,
        accountKey: String,
        batches: List<Pair<CommunityMessageType, List<CommunityMessage>>>
    ) {
        val view = webView ?: return
        if (!isCurrent(request)) return
        if (!isCommunityPage() || batches.isEmpty()) {
            finish()
            return
        }
        view.evaluateJavascript(READ_SESSION_TOKEN) { value ->
            if (!isCurrent(request)) return@evaluateJavascript
            if (isCommunityPage() && decodeToken(value) == token &&
                tracker.getString(KEY_SESSION, null) == accountKey &&
                foregroundEnabled()
            ) {
                CommunityPlan.observe(context, token, batches)
                publish(batches, foreground = true)
            }
            finish()
        }
    }

    fun refreshInBackground(allowed: () -> Boolean, complete: (Boolean) -> Unit) {
        active = true
        val request = generation
        executor.execute {
            val token = AppPreferences.getSignAuthToken(context)
            val batches = if (token.isBlank()) emptyList() else {
                fetchBatches(CommunityMessageType.entries.filter(::isSystemTypeEnabled), token)
            }
            val sessionStillValid = token.isNotBlank() && token == AppPreferences.getSignAuthToken(context)
            main.post {
                if (isCurrent(request)) {
                    val canContinue = sessionStillValid && allowed()
                    if (canContinue && manager.areNotificationsEnabled()) {
                        prepareSession(token)
                        CommunityPlan.observe(context, token, batches)
                        publish(batches)
                    }
                    complete(canContinue)
                }
            }
        }
    }

    private fun fetchBatches(types: List<CommunityMessageType>, token: String): List<Pair<CommunityMessageType, List<CommunityMessage>>> {
        val adaptive = CommunityPlan.active(context)
        val requested = if (adaptive) types + CommunityMessageType.entries.filter { it != CommunityMessageType.NOTICE } else types
        return requested.distinct().mapNotNull { type ->
            runCatching {
                val rows = fetchMessages(type, token, 1).toMutableList()
                if (adaptive && type != CommunityMessageType.NOTICE && rows.size == PAGE_SIZE) {
                    val seen = CommunityPlan.previousIds(context, token, type)
                    for (page in 2..5) {
                        if (seen.isEmpty() || rows.any { it.id in seen }) break
                        val more = runCatching { fetchMessages(type, token, page) }.getOrNull() ?: break
                        if (more.firstOrNull()?.id == rows.first().id) break
                        rows.addAll(more)
                        if (more.size < PAGE_SIZE) break
                    }
                }
                type to rows
            }.getOrNull()
        }
    }

    private fun prepareSession(token: String): String {
        val key = tokenFingerprint(token)
        if (tracker.getString(KEY_SESSION, null) != key) {
            cancelAll(context)
            tracker.edit().clear().putString(KEY_SESSION, key).apply()
        }
        return key
    }

    private fun publish(batches: List<Pair<CommunityMessageType, List<CommunityMessage>>>, foreground: Boolean = false) {
        for ((type, messages) in batches) {
            val system = isSystemTypeEnabled(type)
            val banner = foreground && AppPreferences.isCommunityBannerTypeEnabled(context, type)
            if (system || banner) updateSeen(type, messages, system, banner)
        }
    }

    private fun finish() {
        reading = false
        val remaining = nextRequestAt - SystemClock.elapsedRealtime()
        main.postDelayed(poll, if (remaining > 0) remaining else intervalMs)
    }

    private fun isCurrent(request: Int) = active && request == generation

    private fun isCommunityPage() = webView?.url?.let { WebRouteRules.isInternalMobileUri(Uri.parse(it)) } == true

    private fun foregroundEnabled() = AppPreferences.areCommunityNotificationsEnabled(context) &&
        AppPreferences.isCommunityForegroundEnabled(context)

    private fun isForegroundTypeEnabled(type: CommunityMessageType) =
        isSystemTypeEnabled(type) || AppPreferences.isCommunityBannerTypeEnabled(context, type)

    private fun isSystemTypeEnabled(type: CommunityMessageType): Boolean =
        manager.areNotificationsEnabled() && AppPreferences.isCommunityNotificationTypeEnabled(context, type) &&
            context.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(type.channelId)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun updateSeen(type: CommunityMessageType, messages: List<CommunityMessage>, system: Boolean, banner: Boolean) {
        val key = type.channelId
        val delta = updateCommunityMessageHistory(tracker.getString(key, null), messages)
        if (delta.newUnread > 0) {
            if (system) postNotification(type, delta.newUnread)
            if (banner) showBanner(type, delta.newUnread)
        }
        if (messages.none { !it.read }) manager.cancel(type.notificationId)
        tracker.edit().putString(key, delta.baseline).apply()
    }

    @SuppressLint("MissingPermission")
    private fun postNotification(type: CommunityMessageType, count: Int) {
        createChannels(context)
        val pendingIntent = PendingIntent.getActivity(
            context,
            type.notificationId,
            Intent(context, SplashActivity::class.java)
                .setAction(ACTION_OPEN_MESSAGES)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, type.channelId)
            .setSmallIcon(R.drawable.ic_nav_messages)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.resources.getQuantityString(type.summaryRes, count, count))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { manager.notify(type.notificationId, notification) }
    }

    private fun fetchMessages(type: CommunityMessageType, token: String, page: Int): List<CommunityMessage> {
        val url = "${WebConstants.COMMUNITY_MESSAGES_URL}?type=${type.apiId}&page_num=$page&page_size=$PAGE_SIZE"
        val connection = AppNetworkProxy.openHttpConnection(context, url).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", token)
        }
        try {
            check(connection.responseCode == 200)
            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val result = StringBuilder()
                val buffer = CharArray(4096)
                while (true) {
                    val size = reader.read(buffer)
                    if (size < 0) break
                    check(result.length + size <= MAX_RESPONSE_CHARS)
                    result.append(buffer, 0, size)
                }
                result.toString()
            }
            val envelope = JSONObject(text)
            check(envelope.optString("Code") == "0")
            val data = envelope.getJSONObject("data")
            if (data.has("list") && data.isNull("list")) return emptyList()
            val items = data.getJSONArray("list")
            return List(items.length()) { index ->
                val item = items.getJSONObject(index)
                val id = item.getString("id")
                check(id.length in 1..32 && id.all { it in '0'..'9' })
                val read = when (item.get("is_read").toString()) {
                    "true", "1" -> true
                    "false", "0" -> false
                    else -> error("Unknown read state")
                }
                CommunityMessage(id, read)
            }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val ACTION_OPEN_MESSAGES = "com.profans.elmospace.action.OPEN_COMMUNITY_MESSAGES"
        internal const val TRACKER_PREFS = "community_notification_history"
        internal const val KEY_SESSION = "session_fingerprint"
        private const val TIMEOUT_MS = 5_000
        private const val PAGE_SIZE = 20
        private const val MAX_RESPONSE_CHARS = 256_000
        internal val READ_SESSION_TOKEN = """
            (function() {
                if (location.origin !== '${WebConstants.SITE_ORIGIN}') return null;
                return { token: localStorage.getItem('key') || '' };
            })();
        """.trimIndent()

        fun createChannels(context: Context) {
            val notificationManager = context.getSystemService(NotificationManager::class.java)
            for (type in CommunityMessageType.entries) {
                notificationManager.createNotificationChannel(
                    NotificationChannel(
                        type.channelId,
                        context.getString(type.labelRes),
                        NotificationManager.IMPORTANCE_LOW
                    ).apply { lockscreenVisibility = Notification.VISIBILITY_PRIVATE }
                )
            }
        }

        fun resetBaseline(context: Context, type: CommunityMessageType? = null) {
            val tracker = context.getSharedPreferences(TRACKER_PREFS, Context.MODE_PRIVATE)
            val manager = NotificationManagerCompat.from(context)
            if (type == null) {
                tracker.edit().clear().apply()
                cancelAll(context)
            } else {
                tracker.edit().remove(type.channelId).apply()
                manager.cancel(type.notificationId)
            }
        }

        private fun cancelAll(context: Context) {
            val manager = NotificationManagerCompat.from(context)
            CommunityMessageType.entries.forEach { manager.cancel(it.notificationId) }
        }

        internal fun decodeToken(value: String?): String? =
            runCatching { JSONObject(value.orEmpty()).optString("token") }.getOrNull()
                ?.takeIf { it.isNotBlank() && it.length <= 8192 && it.none(Char::isISOControl) }

        internal fun tokenFingerprint(token: String): String =
            android.util.Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)),
                android.util.Base64.NO_WRAP
            )
    }
}

internal data class CommunityMessage(val id: String, val read: Boolean)

internal data class CommunityMessageDelta(val newUnread: Int, val baseline: String)

internal fun updateCommunityMessageHistory(
    saved: String?,
    messages: List<CommunityMessage>
): CommunityMessageDelta {
    val previous = saved?.takeIf(String::isNotEmpty)?.split(',').orEmpty()
    val seen = previous.toHashSet()
    val unique = messages.distinctBy(CommunityMessage::id)
    val newUnread = if (saved == null) 0 else unique.count { !it.read && it.id !in seen }
    val latest = (unique.map(CommunityMessage::id) + previous).distinct().take(240)
    return CommunityMessageDelta(newUnread, latest.joinToString(","))
}

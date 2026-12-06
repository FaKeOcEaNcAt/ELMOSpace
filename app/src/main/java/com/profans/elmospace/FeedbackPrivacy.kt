package com.profans.elmospace

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.os.SystemClock
import java.util.ArrayDeque

internal object FeedbackLog {
    enum class Page(val label: String) {
        COMMUNITY("社区网页"), HOME("主页"), THREAD("贴文详情"), EDITOR("发布或编辑贴文"), SETTINGS("设置")
    }

    enum class Event(val label: String) {
        OPENED("进入界面"), LOAD_FAILED("页面加载失败"), RENDERER_EXITED("网页渲染中断")
    }

    private data class Entry(val time: Long, val page: Page, val event: Event)
    private val entries = ArrayDeque<Entry>()
    private var diagnostic: Pair<Long, Event>? = null

    @Synchronized fun add(context: Context, page: Page, event: Event) {
        if (!AppPreferences.isFeedbackLogEnabled(context)) return
        val now = SystemClock.elapsedRealtime()
        prune(now)
        if (entries.size >= 100) entries.removeFirst()
        entries.addLast(Entry(now, page, event))
        if (event == Event.LOAD_FAILED || event == Event.RENDERER_EXITED) diagnostic = now to event
    }

    @Synchronized fun clear() {
        entries.clear()
        diagnostic = null
    }

    @Synchronized fun snapshot(): Pair<String?, String?> {
        val now = SystemClock.elapsedRealtime()
        prune(now)
        val log = entries.mapIndexed { index, it -> "${index + 1}. ${it.page.label} · ${it.event.label}" }.joinToString("\n")
        val report = diagnostic?.second?.let { "WebView 脱敏诊断：${it.label}（不含 URL、请求内容或账号数据）" }
        return log.ifBlank { null } to report
    }

    private fun prune(now: Long) {
        while (entries.isNotEmpty() && now - entries.peekFirst()!!.time >= 300_000) entries.removeFirst()
        if (diagnostic?.let { now - it.first >= 300_000 } == true) diagnostic = null
    }
}

internal fun openFeedbackLink(activity: Activity, link: String, gitHub: Boolean = false): Boolean {
    val uri = Uri.parse(link)
    if (gitHub && runCatching {
        activity.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.github.android"))
    }.isSuccess) return true
    return runCatching {
        val browser = Intent(Intent.ACTION_VIEW, uri).apply {
            selector = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
        }
        activity.startActivity(browser)
    }.isSuccess
}

internal fun copyPrivateFeedback(context: Context, label: String, text: String): Boolean = runCatching {
    val clip = ClipData.newPlainText(label, text)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    checkNotNull(context.getSystemService(ClipboardManager::class.java)).setPrimaryClip(clip)
}.isSuccess

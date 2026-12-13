package com.profans.elmospace

import android.os.SystemClock
import android.util.Log

internal class ThreadLoadTiming(
    private val tappedAt: Long,
    private val split: Boolean,
    private val reusedWebView: Boolean
) {
    enum class Stage(val label: String) {
        SETUP_STARTED("setup_start"),
        WEBVIEW_CREATED("webview_created"),
        LOAD_REQUESTED("load_request"),
        PANE_FIRST_PREDRAW("pane_first_predraw"),
        DOCUMENT_COMMITTED("document_commit"),
        BODY_READY("body_ready"),
        VISUAL_READY("visual_ready"),
        SKELETON_HIDE_STARTED("skeleton_hide_start"),
        SKELETON_HIDDEN("skeleton_hidden")
    }

    enum class Result { READY, NAVIGATION_TIMEOUT, BODY_TIMEOUT, DRAW_TIMEOUT, NAVIGATION_ERROR, CANCELED }

    private val marks = LongArray(Stage.entries.size) { -1L }
    private var ended = false

    fun mark(stage: Stage) {
        if (!ended && marks[stage.ordinal] == -1L) {
            marks[stage.ordinal] = (SystemClock.uptimeMillis() - tappedAt).coerceAtLeast(0L)
        }
    }

    fun finish(result: Result) {
        if (ended) return
        ended = true
        val line = buildString {
            append(if (split) "split" else "fullscreen")
            append(" reused=").append(reusedWebView)
            append(" outcome=").append(result.name)
            append(" elapsed_ms_from_tap:")
            Stage.entries.forEach { stage ->
                append(' ').append(stage.label).append('=')
                val t = marks[stage.ordinal]
                if (t >= 0L) append(t) else append('-')
            }
        }
        // No URLs, identifiers, or page contents are recorded.
        Log.d("ElmoThreadLoad", line)
    }
}

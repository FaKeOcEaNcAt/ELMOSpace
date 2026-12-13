package com.profans.elmospace

internal class HomeFeedRetention {
    private var visible = false
    private var leftAtMs: Long? = null
    var refreshPending = false
        private set

    fun update(isVisible: Boolean, nowMs: Long, retentionMinutes: Int): Boolean {
        if (isVisible == visible) return false
        visible = isVisible
        if (isVisible) {
            val limitMs = retentionMinutes * 60_000L
            if (leftAtMs?.let { nowMs - it >= limitMs } == true) refreshPending = true
            leftAtMs = null
        } else {
            leftAtMs = nowMs
        }
        return true
    }

    fun refreshStarted() {
        refreshPending = false
    }

    fun resetForNewDocument() {
        visible = false
        leftAtMs = null
        refreshPending = false
    }
}

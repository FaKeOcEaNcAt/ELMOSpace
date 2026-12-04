package com.profans.elmospace

import android.content.Context
import android.content.SharedPreferences

internal object PostUpdateNotice {
    private const val KEY_ACKNOWLEDGED_VERSION = "acknowledged_version"
    private const val UNKNOWN_VERSION = 0L

    @Suppress("DEPRECATION")
    fun pendingVersion(context: Context): Long? {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val current = info.longVersionCode
        val prefs = preferences(context)
        val acknowledged = prefs.getLong(KEY_ACKNOWLEDGED_VERSION, UNKNOWN_VERSION)
        val isReplacement = info.firstInstallTime > 0 &&
            info.lastUpdateTime != info.firstInstallTime
        if (shouldShow(current, acknowledged, isReplacement)) return current
        if (acknowledged == UNKNOWN_VERSION && current > UNKNOWN_VERSION) {
            acknowledge(context, current)
        }
        return null
    }

    fun shouldShow(current: Long, acknowledged: Long, isReplacement: Boolean): Boolean =
        current > acknowledged && (acknowledged != UNKNOWN_VERSION || isReplacement)

    fun acknowledge(context: Context, version: Long) {
        val prefs = preferences(context)
        if (version > prefs.getLong(KEY_ACKNOWLEDGED_VERSION, UNKNOWN_VERSION)) {
            prefs.edit().putLong(KEY_ACKNOWLEDGED_VERSION, version).apply()
        }
    }

    private fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences("post_update_notice", Context.MODE_PRIVATE)
}

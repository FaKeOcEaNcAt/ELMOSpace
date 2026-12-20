package com.profans.elmospace

import android.content.Context
import android.content.SharedPreferences

// Only the main thread changes the plan. Times are persisted across process restarts.
internal object CommunityPlan {
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private val minutes = intArrayOf(3, 10, 60, 180)
    private val windows = longArrayOf(HOUR, 3 * HOUR, 6 * HOUR)
    private fun prefs(c: Context) = c.getSharedPreferences("community_plan", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("auto", false)
    fun active(c: Context) = enabled(c) && AppPreferences.areCommunityNotificationsEnabled(c) &&
        AppPreferences.isCommunityBackgroundEnabled(c)
    fun enable(c: Context, on: Boolean) {
        val edit = prefs(c).edit().clear().putBoolean("auto", on)
        if (on) {
            val history = c.getSharedPreferences(CommunityNotificationMonitor.TRACKER_PREFS, Context.MODE_PRIVATE)
            edit.putString("session", history.getString(CommunityNotificationMonitor.KEY_SESSION, null))
            edit.putLong("last", System.currentTimeMillis())
            for (type in CommunityMessageType.entries) {
                if (type != CommunityMessageType.NOTICE) edit.putString(type.name, history.getString(type.channelId, null))
            }
        }
        edit.apply()
    }

    fun accountChanged(c: Context, token: String) {
        if (enabled(c)) session(c, token)
    }

    private fun session(c: Context, token: String): SharedPreferences {
        val p = prefs(c)
        val key = CommunityNotificationMonitor.tokenFingerprint(token)
        if (p.getString("session", null) != key) {
            p.edit().clear().putBoolean("auto", true).putString("session", key).apply()
        }
        return p
    }

    fun previousIds(c: Context, token: String, type: CommunityMessageType): Set<String> {
        val p = prefs(c)
        if (p.getString("session", null) != CommunityNotificationMonitor.tokenFingerprint(token)) return emptySet()
        return p.getString(type.name, null)?.split(',')?.filter { it.isNotEmpty() }?.toSet().orEmpty()
    }

    fun interval(c: Context): Int {
        if (!enabled(c)) return AppPreferences.getCommunityRefreshMinutes(c)
        val p = prefs(c)
        val now = System.currentTimeMillis()
        val state = State(p, now)
        if (state.expire()) state.save(p)
        return if (state.until > now) 3 else minutes[state.base]
    }

    private fun level(count: Long, duration: Long): Int {
        val rate = count * MIN.toDouble() / duration.coerceAtLeast(1)
        return when {
            rate >= 1 -> 0
            rate >= .2 -> 1
            rate >= .1 -> 2
            else -> 3
        }
    }

    fun posted(c: Context, token: String, topic: Boolean) {
        if (!active(c)) return
        val now = System.currentTimeMillis()
        val p = session(c, token)
        val state = State(p, now)
        state.expire()
        if (topic) {
            state.reset(0)
            state.until = 0
            state.last = now
        } else state.boost()
        state.save(p)
        CommunityRefreshJob.reconfigure(c)
    }

    private class State(p: SharedPreferences, val now: Long) {
        var base = p.getInt("level", 3)
        var start = p.getLong("start", now)
        var count = p.getLong("count", 0)
        var last = p.getLong("last", now)
        var until = p.getLong("until", 0)
        var paused = p.getLong("paused", 0)
        // Keep at most one hour of minute buckets, even if replies repeatedly extend the boost.
        private val samples = p.getString("samples", "").orEmpty().split(',').mapNotNull {
            val minute = it.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
            val n = it.substringAfter(':').toIntOrNull() ?: return@mapNotNull null
            minute to n
        }.toMap().toMutableMap()

        fun expire(): Boolean {
            if (until == 0L || now < until) return false
            val target = level(samples.values.sum().toLong(), HOUR)
            if (target < base) reset(target) else start += until - paused
            until = 0
            samples.clear()
            return true
        }

        fun reset(target: Int) {
            base = target
            start = now
            count = 0
        }

        fun boost() {
            if (until == 0L) {
                paused = now
                samples.clear()
            }
            until = now + HOUR
        }

        fun sample(n: Int, reply: Boolean, reliable: Boolean) {
            expire()
            val elapsed = now - last
            last = now
            if (reply) boost()
            if (until != 0L) {
                val minute = now / MIN
                samples.keys.removeAll { it < (until - HOUR) / MIN }
                if (n > 0) samples[minute] = (samples[minute] ?: 0) + n
                return
            }
            val target = level(n.toLong(), elapsed.coerceAtLeast(MIN))
            if (target < base && elapsed > 0) {
                reset(target)
                return
            }
            if (!reliable || elapsed <= 0) {
                start += elapsed
                return
            }
            count += n
            if (base < 3 && now - start >= windows[base]) {
                reset(if (level(count, now - start) > base) base + 1 else base)
            }
        }

        fun save(p: SharedPreferences) {
            p.edit().putInt("level", base).putLong("start", start).putLong("count", count)
                .putLong("last", last).putLong("until", until).putLong("paused", paused)
                .putString("samples", if (until == 0L) "" else samples.entries
                    .filter { it.key >= (until - HOUR) / MIN }
                    .joinToString(",") { "${it.key}:${it.value}" }).apply()
        }
    }

    fun observe(c: Context, token: String, batches: List<Pair<CommunityMessageType, List<CommunityMessage>>>) {
        if (!active(c)) return
        val p = session(c, token)
        val state = State(p, System.currentTimeMillis())
        var total = 0
        var reply = false
        var complete = true
        val edit = p.edit()
        for (type in CommunityMessageType.entries) {
            if (type == CommunityMessageType.NOTICE) continue
            val rows = batches.firstOrNull { it.first == type }?.second
            if (rows == null) {
                complete = false
                continue
            }
            val saved = p.getString(type.name, null)
            val seen = saved?.split(',')?.toSet().orEmpty()
            val ids = rows.map { it.id }.distinct()
            if (saved == null || (rows.size >= 20 && ids.none { it in seen })) complete = false
            val added = if (saved == null) 0 else ids.count { it !in seen }
            total += added
            if (type == CommunityMessageType.REPLY && added > 0) reply = true
            edit.putString(type.name, updateCommunityMessageHistory(saved, rows).baseline)
        }
        edit.apply()
        state.sample(total, reply, complete)
        state.save(p)
    }
}

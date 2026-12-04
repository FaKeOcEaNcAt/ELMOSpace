package com.profans.elmospace

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.TimeUnit

class CommunityRefreshJob : JobService() {
    private var monitor: CommunityNotificationMonitor? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (!canRun(this)) return false
        val request = CommunityNotificationMonitor(this)
        monitor = request
        request.refreshInBackground({ canRun(this) }) { continuePolling ->
            if (monitor !== request) return@refreshInBackground
            monitor = null
            request.close()
            jobFinished(params, false)
            if (continuePolling) {
                Handler(Looper.getMainLooper()).post { schedule(this) }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        monitor?.close()
        monitor = null
        return canRun(this)
    }

    override fun onDestroy() {
        monitor?.close()
        monitor = null
        super.onDestroy()
    }

    companion object {
        private const val JOB_ID = 4510
        private var communityVisible = false

        fun setCommunityVisible(context: Context, visible: Boolean) {
            communityVisible = visible
            if (visible) manager(context).cancel(JOB_ID) else schedule(context)
        }

        fun reconfigure(context: Context) {
            manager(context).cancel(JOB_ID)
            schedule(context)
        }

        private fun manager(context: Context) = context.getSystemService(JobScheduler::class.java)

        private fun schedule(context: Context) {
            if (!canRun(context)) return
            val delay = TimeUnit.MINUTES.toMillis(AppPreferences.getCommunityRefreshMinutes(context).toLong())
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, CommunityRefreshJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(delay)
                .setPersisted(true)
                .build()
            manager(context).schedule(job)
        }

        private fun canRun(context: Context) =
            !communityVisible &&
                AppPreferences.areCommunityNotificationsEnabled(context) &&
                AppPreferences.isCommunityBackgroundEnabled(context) &&
                CommunityMessageType.entries.any { AppPreferences.isCommunityNotificationTypeEnabled(context, it) } &&
                NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}

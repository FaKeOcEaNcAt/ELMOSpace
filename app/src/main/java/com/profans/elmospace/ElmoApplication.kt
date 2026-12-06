package com.profans.elmospace

import android.app.Application
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager

class ElmoApplication : Application() {
    private lateinit var shakeFeedback: ShakeFeedback

    fun refreshShakeFeedback(activity: Activity) = shakeFeedback.resume(activity)

    override fun onCreate() {
        super.onCreate()
        shakeFeedback = ShakeFeedback(this)
        FeedbackWork.initialize(this)
        FeedbackWork.io.execute { runCatching { FeedbackRecordStore(this).all() } }
        MobileDataUsageTracker.start(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            @Suppress("DEPRECATION")
            override fun onActivityCreated(activity: Activity, state: Bundle?) {
                if (Build.VERSION.SDK_INT in 29..34) {
                    activity.window.navigationBarColor = Color.TRANSPARENT
                    activity.window.isNavigationBarContrastEnforced = true
                }
                if (activity is SplashActivity || !DeviceUnlock.requiresUnlock(activity)) return
                // A restored task can start directly on an internal screen after process death.
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                activity.window.decorView.visibility = View.INVISIBLE
                activity.startActivity(Intent(activity, SplashActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                })
                activity.finish()
            }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPostCreated(activity: Activity, state: Bundle?) {
                if (!activity.isFinishing) GestureBarScrim.attach(activity)
            }
            override fun onActivityResumed(activity: Activity) {
                val flag = WindowManager.LayoutParams.FLAG_SECURE
                if (DeviceUnlock.enabled(activity) || activity is FeedbackActivity) activity.window.addFlags(flag)
                else activity.window.clearFlags(flag)
                refreshShakeFeedback(activity)
            }
            override fun onActivityPaused(activity: Activity) = shakeFeedback.pause(activity)
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = shakeFeedback.pause(activity)
        })
    }
}

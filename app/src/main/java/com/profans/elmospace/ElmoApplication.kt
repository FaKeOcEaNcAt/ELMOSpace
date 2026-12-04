package com.profans.elmospace

import android.app.Application
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager

class ElmoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        MobileDataUsageTracker.start(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, state: Bundle?) {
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
            override fun onActivityResumed(activity: Activity) {
                val flag = WindowManager.LayoutParams.FLAG_SECURE
                if (DeviceUnlock.enabled(activity)) activity.window.addFlags(flag)
                else activity.window.clearFlags(flag)
            }
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}

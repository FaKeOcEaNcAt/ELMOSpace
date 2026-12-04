package com.profans.elmospace

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal

internal object DeviceUnlock {
    private var authorizedTaskId: Int? = null
    private fun preferences(context: Context) =
        context.getSharedPreferences("device_unlock", Context.MODE_PRIVATE)

    fun enabled(context: Context) = preferences(context).getBoolean("enabled", false)

    fun setEnabled(activity: Activity, enabled: Boolean): Boolean =
        preferences(activity).edit().putBoolean("enabled", enabled).commit().also {
            if (it) authorizedTaskId = activity.taskId.takeIf { enabled && it >= 0 }
        }

    fun markAuthorized(activity: Activity) {
        authorizedTaskId = activity.taskId.takeIf { it >= 0 }
    }

    fun endTaskSession(taskId: Int) {
        if (authorizedTaskId == taskId) authorizedTaskId = null
    }

    fun requiresUnlock(activity: Activity) =
        enabled(activity) && activity.taskId != authorizedTaskId

    @Suppress("DEPRECATION")
    fun authenticate(
        activity: Activity,
        signal: CancellationSignal,
        launchCredential: (Intent) -> Unit,
        onResult: (Boolean) -> Unit
    ) {
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        if (keyguard?.isDeviceSecure != true) {
            onResult(false)
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                BiometricPrompt.Builder(activity)
                    .setTitle("验证设备身份")
                    .setAllowedAuthenticators(
                        Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
                    )
                    .build()
                    .authenticate(signal, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            onResult(true)
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            onResult(false)
                        }
                    })
            } else {
                val intent = keyguard.createConfirmDeviceCredentialIntent("验证设备身份", null)
                if (intent == null) onResult(false) else launchCredential(intent)
            }
        } catch (_: RuntimeException) {
            onResult(false)
        }
    }
}

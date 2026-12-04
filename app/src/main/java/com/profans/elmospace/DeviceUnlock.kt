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
    private var authorized = false
    private fun preferences(context: Context) =
        context.getSharedPreferences("device_unlock", Context.MODE_PRIVATE)

    fun enabled(context: Context) = preferences(context).getBoolean("enabled", false)

    fun setEnabled(context: Context, enabled: Boolean): Boolean =
        preferences(context).edit().putBoolean("enabled", enabled).commit().also {
            if (it) authorized = enabled
        }

    fun markAuthorized() { authorized = true }

    fun resetAuthorization() { authorized = false }

    fun requiresUnlock(context: Context) = enabled(context) && !authorized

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

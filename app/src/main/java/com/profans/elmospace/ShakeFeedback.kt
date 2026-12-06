package com.profans.elmospace

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

internal class ShakeFeedback(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val accelerometer = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val detector = FeedbackShakeDetector()
    private val gravity = FloatArray(3)
    private var currentActivity: Activity? = null
    private var activeDialog: Dialog? = null
    private var primed = false

    fun resume(activity: Activity) {
        if (currentActivity === activity && AppPreferences.isShakeFeedbackEnabled(activity)) return
        currentActivity?.let(::pause)
        if (activity is SplashActivity || activity is FeedbackActivity || activity.isFinishing || activity.isDestroyed ||
            DeviceUnlock.requiresUnlock(activity) || !AppPreferences.isShakeFeedbackEnabled(activity)
        ) return
        val sensor = accelerometer ?: return
        if (manager?.registerListener(this, sensor, 40_000) == true) currentActivity = activity
    }

    fun pause(activity: Activity) {
        if (currentActivity !== activity) return
        currentActivity = null
        manager?.unregisterListener(this)
        resetMotion()
        activeDialog?.dismiss()
        activeDialog = null
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        val activity = currentActivity ?: return
        val keyboardVisible = ViewCompat.getRootWindowInsets(activity.window.decorView)
            ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        if (activity.isFinishing || activity.isDestroyed || !activity.hasWindowFocus() ||
            keyboardVisible || activeDialog?.isShowing == true || DeviceUnlock.requiresUnlock(activity) ||
            activity is MainActivity && !activity.isShakeFeedbackPageAvailable()
        ) {
            resetMotion()
            return
        }
        if (!primed) {
            event.values.copyInto(gravity, endIndex = 3)
            primed = true
            return
        }
        var squared = 0f
        for (i in gravity.indices) {
            gravity[i] += (event.values[i] - gravity[i]) * .08f
            val acceleration = event.values[i] - gravity[i]
            squared += acceleration * acceleration
        }
        if (detector.sample(event.timestamp / 1_000_000L, squared >= 12.5f * 12.5f)) {
            val screen = when (activity) {
                is MainActivity -> activity.shakeFeedbackScreenLabel()
                is SettingsActivity -> activity.shakeFeedbackScreenLabel()
                else -> activity.getString(R.string.shake_report_entire_screen)
            }
            showShakeFeedbackSheet(activity, track = ::track, report = { showPicker(activity, screen) }) {
                AppPreferences.setShakeFeedbackEnabled(activity, false)
                pause(activity)
                Toast.makeText(activity, "已关闭摇晃报告，可在「设置 → 反馈问题」重新开启。", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun resetMotion() {
        primed = false
        detector.reset()
    }

    private fun showPicker(activity: Activity, screen: String) {
        if (!FeedbackCrop.canCapture(activity)) {
            showAlert(activity, AlertDialog.Builder(activity)
                .setTitle(R.string.shake_report_title)
                .setMessage("当前界面受截图保护。可不带截图继续，或进入反馈表单后用系统选图。")
                .setNegativeButton(R.string.permission_cancel, null)
                .setPositiveButton(R.string.shake_report_continue) { _, _ -> showReport(activity, screen, null) })
            return
        }
        val picker = FeedbackCrop.show(activity, track = ::track) { image ->
            if (currentActivity === activity && !activity.isFinishing && !activity.isDestroyed) {
                showReport(activity, screen, image)
            }
        }
        picker.window?.setLayout(MATCH_PARENT, MATCH_PARENT)
    }

    private fun showReport(activity: Activity, screen: String, image: FeedbackImage?) {
        val version = activity.getString(R.string.version_display)
        val location = if (image == null) activity.getString(R.string.shake_report_entire_screen) else "见所选区域"
        val seed = "界面：$screen\n位置：$location"
        val report = "艾莫空间问题反馈\n版本：$version\n系统：Android ${android.os.Build.VERSION.RELEASE}\n下载渠道：UNK\n界面：$screen\n问题描述："
        showAlert(activity, AlertDialog.Builder(activity)
            .setTitle(if (image == null) "选择反馈方式" else "选择反馈方式（截图仅用于 App 内反馈）")
            .setItems(arrayOf("GitHub Issues", "PFSW FeedBack", "复制错误信息")) { _, index ->
                if (index == 1) activity.startActivity(FeedbackActivity.formIntent(activity, seed, image))
                else selectExternalDiagnostics(activity, report, openGitHub = index == 0)
            }
            .setNegativeButton(R.string.permission_cancel, null))
    }

    private fun selectExternalDiagnostics(activity: Activity, report: String, openGitHub: Boolean) {
        val (log, diagnostic) = FeedbackLog.snapshot()
        val choices = listOfNotNull(log?.let { "最近 5 分钟日志" to it }, diagnostic?.let { "已有脱敏诊断" to it })
        val selected = BooleanArray(choices.size)
        fun preview() {
            val text = buildString {
                append(report)
                choices.forEachIndexed { index, (title, content) ->
                    if (selected[index]) append("\n\n$title：\n$content")
                }
            }
            showAlert(activity, AlertDialog.Builder(activity).setTitle("确认反馈信息").setMessage(text)
                .setNegativeButton(R.string.permission_cancel, null)
                .setPositiveButton(if (openGitHub) "复制并打开 GitHub" else "复制错误信息") { _, _ ->
                    copyReport(activity, text, openGitHub)
                })
        }
        if (choices.isEmpty()) { preview(); return }
        showAlert(activity, AlertDialog.Builder(activity).setTitle("选附诊断（默认不附带）")
            .setMultiChoiceItems(choices.map { it.first }.toTypedArray(), selected) { _, index, checked ->
                selected[index] = checked
            }
            .setNegativeButton(R.string.permission_cancel, null)
            .setPositiveButton("预览") { _, _ -> preview() })
    }

    private fun copyReport(activity: Activity, report: String, openGitHub: Boolean) {
        val copied = copyPrivateFeedback(activity, activity.getString(R.string.shake_report_title), report)
        if (!copied) {
            Toast.makeText(activity, R.string.shake_report_copy_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val opened = !openGitHub || openFeedbackLink(activity, FEEDBACK_ISSUES, gitHub = true)
        Toast.makeText(activity, if (opened) R.string.shake_report_copied else R.string.shake_report_link_failed,
            Toast.LENGTH_SHORT).show()
    }

    private fun showAlert(activity: Activity, builder: AlertDialog.Builder) {
        val dialog = builder.create()
        track(dialog)
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.show()
        val accent = feedbackTextAccent(activity)
        listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)
            .forEach { dialog.getButton(it)?.setTextColor(accent) }
    }

    private fun track(dialog: Dialog) {
        activeDialog?.dismiss()
        activeDialog = dialog
        dialog.setOnDismissListener { if (activeDialog === dialog) activeDialog = null }
    }

}

internal class FeedbackShakeDetector {
    private var started: Long? = null
    private var lastImpulse: Long? = null
    private var lastTrigger: Long? = null

    fun reset() {
        started = null
        lastImpulse = null
    }

    fun sample(at: Long, strong: Boolean): Boolean {
        if (lastImpulse?.let { at - it > 510L } == true) reset()
        if (!strong || lastTrigger?.let { at - it < 4_000L } == true) return false
        val start = started ?: at.also { started = it }
        lastImpulse = at
        if (at - start <= 1_000L) return false
        lastTrigger = at
        reset()
        return true
    }
}

package com.profans.elmospace

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import org.json.JSONObject

class FeedbackActivity : ComponentActivity() {
    private enum class Page { SETTINGS, FORM, RECORDS, DETAIL }
    private val form by viewModels<FeedbackFormState>()
    private val dialogs by lazy { FeedbackDialogs(this) }
    private val store by lazy { FeedbackRecordStore(applicationContext) }
    private val main = Handler(Looper.getMainLooper())
    private lateinit var header: TextView
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private var page = Page.SETTINGS
    private var active = false
    private var detailId: String? = null
    private var loadGeneration = 0
    private var detail: FeedbackReceipt? = null
    private var records = emptyList<FeedbackReceipt>()
    private var recordError: String? = null
    private var loadingRecords = false
    private var receiptExpiry: Runnable? = null
    private var sendingDialog: AlertDialog? = null
    private var modal: AlertDialog? = null
    private var displayedOutcome: FeedbackOutcome? = null
    private val version get() = getString(R.string.version_display)
    private val platform get() = "Android ${Build.VERSION.RELEASE}"
    private val accent get() = AppAccentColor.color(this)
    private val pickImages = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        form.selectImages(this, it)
    }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppTheme.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowLayout.lockPhonePortrait(this)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        page = savedInstanceState?.getString("feedbackPage")?.let { runCatching { Page.valueOf(it) }.getOrNull() }
            ?: if (intent.getBooleanExtra(EXTRA_FORM, false)) Page.FORM else Page.SETTINGS
        detailId = savedInstanceState?.getString("receiptID")?.takeIf(::validFeedbackId)
        if (page == Page.DETAIL && detailId == null) page = Page.RECORDS
        if (page == Page.FORM && !form.draftInitialized) {
            form.draftInitialized = true
            intent.getStringExtra(EXTRA_SEED)?.take(800)?.let { form.fields["body"] = "$it\n\n" }
            FeedbackCropHandoff.take(intent.getStringExtra(EXTRA_CROP))?.let(form::addCroppedImage)
            intent.removeExtra(EXTRA_CROP)
        }
        buildPage()
        form.changed = { if (active && page == Page.FORM) renderFormUpdate() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        })
        when (page) {
            Page.FORM -> if (form.schema == null && form.schemaError == null) form.loadSchema()
            Page.RECORDS -> loadRecords()
            Page.DETAIL -> loadDetail(allowQuery = true)
            else -> Unit
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        active = true
        if (page == Page.FORM) renderFormUpdate()
        else if (page == Page.DETAIL && detail?.let { it.expires <= feedbackNow() } == true) expireDetail()
    }

    override fun onPause() {
        active = false
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("feedbackPage", page.name)
        outState.putString("receiptID", detailId)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        form.changed = null
        receiptExpiry?.let(main::removeCallbacks)
        modal?.dismiss()
        sendingDialog?.dismiss()
        super.onDestroy()
    }

    private fun buildPage() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.app_background))
        }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LOCALE
            setBackgroundColor(color(R.color.nav_background))
        }
        header = label("", 19f, bold = true).apply { gravity = Gravity.CENTER }
        bar.addView(label(getString(R.string.back_symbol), 32f).apply {
            gravity = Gravity.CENTER
            contentDescription = "返回"
            setOnClickListener { goBack() }
        }, LinearLayout.LayoutParams(dp(48), MATCH_PARENT))
        bar.addView(header, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        bar.addView(View(this), LinearLayout.LayoutParams(dp(48), MATCH_PARENT))
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(56)))
        scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        scroll.addView(content, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val width = minOf(scroll.width, dp(720))
            if (width > 0 && content.layoutParams.width != width) {
                content.layoutParams = content.layoutParams.apply { this.width = width }
            }
        }
        root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }
        setContentView(root)
    }

    private fun goBack() {
        when (page) {
            Page.FORM -> if (!form.sending) finish()
            Page.SETTINGS -> finish()
            Page.RECORDS -> navigate(Page.SETTINGS)
            Page.DETAIL -> navigate(Page.RECORDS)
        }
    }

    private fun navigate(target: Page) {
        page = target
        loadGeneration++
        receiptExpiry?.let(main::removeCallbacks)
        receiptExpiry = null
        loadingRecords = false
        recordError = null
        render()
        scroll.scrollTo(0, 0)
        if (target == Page.RECORDS) loadRecords()
        if (target == Page.DETAIL) loadDetail(allowQuery = true)
    }

    private fun render() {
        val oldScroll = scroll.scrollY
        content.removeAllViews()
        header.text = when (page) {
            Page.SETTINGS -> "反馈问题"
            Page.FORM -> "PFSW FeedBack"
            Page.RECORDS -> "反馈记录"
            Page.DETAIL -> "私密回执"
        }
        when (page) {
            Page.SETTINGS -> renderSettings()
            Page.FORM -> renderForm()
            Page.RECORDS -> renderRecords()
            Page.DETAIL -> renderDetail()
        }
        if (page == Page.FORM && oldScroll > 0) scroll.post { if (page == Page.FORM) scroll.scrollTo(0, oldScroll) }
    }

    private fun renderSettings() {
        card("实时反馈").apply {
            toggle("摇晃报告问题", AppPreferences.isShakeFeedbackEnabled(this@FeedbackActivity)) {
                AppPreferences.setShakeFeedbackEnabled(this@FeedbackActivity, it)
                (application as ElmoApplication).refreshShakeFeedback(this@FeedbackActivity)
            }
            note("在可操作的界面持续用力摇晃约一秒，可打开报告面板，选择是否框选截图。")
            toggle("记录最近 5 分钟日志", AppPreferences.isFeedbackLogEnabled(this@FeedbackActivity)) {
                AppPreferences.setFeedbackLogEnabled(this@FeedbackActivity, it)
            }
            note("仅记录固定页面名称和事件类型，保存在内存。关闭后立即清除；发送前可预览并单独确认。")
        }
        card("反馈渠道").apply {
            button("GitHub Issues") { openLink(FEEDBACK_ISSUES, gitHub = true) }
            button("PFSW FeedBack") { openLink(FEEDBACK_WEB) }
            note("手动入口会打开外部应用，不附带日志或 App 内诊断。")
        }
        card("反馈记录").apply {
            button("查看反馈记录") { navigate(Page.RECORDS) }
            note("仅显示本机通过 App 提交并成功保存的私密回执。网页提交后，请自行保存页面提供的私密链接。")
        }
    }

    private fun renderForm() {
        card("当前运行环境").apply {
            note("版本：$version\n系统：$platform\n下载渠道：UNK")
        }
        val schema = form.schema
        if (schema == null || !schema.open || schema.types.isEmpty() || schema.ticketTtlSeconds == null) {
            card("表单状态").apply {
                note(when {
                    form.loadingSchema -> "正在读取当前表单…"
                    form.schemaError != null -> form.schemaError.orEmpty()
                    schema?.open == false -> "App 渠道已暂停收件。"
                    schema != null && schema.ticketTtlSeconds == null -> "当前服务未启用 v2 票据提交。"
                    else -> "暂无可用的反馈类型。"
                })
                if (!form.loadingSchema) {
                    button("重新读取表单") { form.loadSchema() }
                    if (schema?.webOpen != false) button("使用浏览器打开反馈表单") { openLink(FEEDBACK_WEB) }
                }
            }
            return
        }
        card("反馈类型").apply {
            picker("反馈类型（必填）", "type", schema.types, required = true)
        }
        card("问题信息").apply {
            note("请勿在反馈中填写或附带密码、登录凭据、API Key、聊天正文等无关内容。")
            field("title", "问题标题（必填）", 120)
            field("body", "问题描述（必填）", 6000, multiline = true)
        }
        card("补充描述（选填）").apply {
            field("steps", "复现步骤（选填）", 3000, multiline = true)
            field("expected", "预期结果（选填）", 1500, multiline = true)
            field("actual", "实际结果（选填）", 1500, multiline = true)
            field("contact", "联系方式（选填）", 160, placeholder = "邮箱或手机号")
        }
        if (schema.extras.isNotEmpty()) card("补充信息").apply {
            schema.extras.forEach { extra ->
                val name = extra.label + if (extra.required) "（必填）" else "（选填）"
                if (extra.type == "select") picker(name, "extra:${extra.id}", extra.options, extra.required)
                else field("extra:${extra.id}", name, if (extra.type == "textarea") 1000 else 160, extra.type == "textarea")
            }
        }
        card("截图与诊断（选填）").apply {
            val mimeLabels = schema.imageTypes.intersect(setOf("image/png", "image/jpeg", "image/webp"))
                .joinToString(" / ") { it.substringAfter('/').uppercase() }
            if (schema.imageCount > 0 && mimeLabels.isNotEmpty()) {
                note("最多 ${schema.imageCount} 张；单张不超过 ${schema.imageBytes / 1024} KiB、最长边 ${schema.imageEdge} 像素、每张 ${schema.imagePixels} 像素以内，仅限静态 $mimeLabels。")
                note("已选 ${form.images.size} 张。请先确认截图不包含账号、聊天内容或其他隐私信息。")
                if (form.selectingImages) note("正在校验截图…")
                else if (form.images.size < schema.imageCount) button("选择截图") {
                    pickImages.launch(schema.imageTypes.intersect(setOf("image/png", "image/jpeg", "image/webp")).toTypedArray())
                }
            }
            form.attachmentError?.let { note(it) }
            form.images.forEachIndexed { index, image ->
                button("预览截图 ${index + 1}") { previewScreenshot(image) }
            }
            if (form.images.isNotEmpty() && !form.selectingImages) button("移除全部截图") { form.clearImages() }
            if (schema.diagnosticBytes > 0) {
                val (log, report) = FeedbackLog.snapshot()
                toggle("附带最近 5 分钟日志", form.withLog && log != null, log != null) { form.withLog = it }
                if (log == null) note("没有可附带的近期日志。")
                toggle("附带已有脱敏诊断", form.withDiagnostic && report != null, report != null) { form.withDiagnostic = it }
                if (report == null) note("没有可附带的脱敏诊断。")
                note("勾选的日志和诊断会在数据收集告知中提供预览。")
            } else note("当前渠道不接收诊断附件。")
        }
        card("提交").apply {
            val configured = FeedbackWork.api.submissionConfigured
            if (!configured) {
                note("此安装包未配置反馈渠道密钥，无法在 App 内提交。")
                if (schema.webOpen) button("使用浏览器打开反馈表单") { openLink(FEEDBACK_WEB) }
            }
            button("检查并提交", enabled = configured && !form.sending && !form.selectingImages) { prepareSubmission() }
        }
    }

    private fun previewScreenshot(image: FeedbackImage) {
        val bitmap = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size, BitmapFactory.Options().apply {
            inSampleSize = if (maxOf(image.width, image.height) > 2048) 4 else 2
        }) ?: run { toast("无法预览该截图。"); return }
        val preview = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(bitmap)
            maxHeight = (scroll.height * .65f).toInt().coerceAtLeast(dp(96))
            contentDescription = "待发送的截图"
        }
        modal = dialogs.show(AlertDialog.Builder(this)
            .setTitle("截图预览")
            .setView(preview)
            .setPositiveButton(R.string.permission_confirm, null))
    }

    private fun prepareSubmission() {
        val schema = form.schema ?: return
        if (!schema.open || form.sending || form.selectingImages) return
        if (form.retrySeconds() > 0) {
            toast("请在 ${form.retrySeconds()} 秒后重试。")
            return
        }
        fun value(key: String) = form.fields[key].orEmpty().trim()
        val type = value("type")
        val title = value("title")
        val body = value("body")
        if (type !in schema.types || title.isBlank() || body.isBlank()) {
            toast("请选择类型并填写标题和问题描述。")
            return
        }
        val extras = JSONObject()
        for (field in schema.extras) {
            val input = value("extra:${field.id}")
            if ((field.required && input.isBlank()) ||
                (input.isNotBlank() && field.type == "select" && input !in field.options)
            ) {
                toast("请检查「${field.label}」。")
                return
            }
            if (input.isNotBlank()) extras.put(field.id, input)
        }
        if (form.images.size > schema.imageCount || form.images.any { !schema.allows(it) }) {
            toast("请选择符合当前表单限制的截图。")
            return
        }
        val payload = JSONObject().put("revision", schema.revision).put("type", type).put("title", title)
            .put("body", body).put("version", version.take(64)).put("platform", platform.take(64))
            .put("extras", extras)
        for (key in listOf("contact", "steps", "expected", "actual")) {
            if (value(key).isNotBlank()) payload.put(key, value(key))
        }
        val (log, report) = FeedbackLog.snapshot()
        val diagnostic = listOfNotNull(log?.takeIf { form.withLog }, report?.takeIf { form.withDiagnostic })
            .joinToString("\n\n").ifBlank { null }
        if (diagnostic != null && diagnostic.toByteArray(Charsets.UTF_8).size > schema.diagnosticBytes) {
            toast("当前表单不接受这份诊断，请取消选附后重试。")
            return
        }
        if (diagnostic != null) payload.put("diagnostic_consent", true)
        val upload = form.uploadFor(payload.toString(), title, diagnostic)
        WindowCompat.getInsetsController(window, scroll).hide(WindowInsetsCompat.Type.ime())
        val sending = buildString {
            appendLine("反馈类型、标题、描述、App 版本和 Android 版本。")
            if (payload.has("contact")) appendLine("还会发送你填写的联系方式。")
            if (listOf("steps", "expected", "actual").any(payload::has)) appendLine("还会发送已填写的复现步骤、预期或实际结果。")
            if (extras.length() > 0) appendLine("还会发送已填写的扩展字段。")
            appendLine(if (upload.images.isEmpty()) "本次不发送截图。" else "附带 ${upload.images.size} 张你选择的截图。")
            appendLine(if (diagnostic == null) "本次不发送诊断。" else "附带你主动勾选的诊断内容，预览见下方。")
            append("服务接收请求的来源 IP，用于安全防护和限流。请勿发送密码、令牌、无关聊天内容等个人信息。")
        }
        val details = buildList {
            add(FeedbackNoticeSection("接收方与存放地",
                "本次反馈由 ProFans Software 的 PFSW FeedBack（$FEEDBACK_HOST）接收，用于艾莫空间的问题处理，不会发送到官方社区。服务器位于中国大陆境外，数据通过 HTTPS 加密传输。"))
            add(FeedbackNoticeSection("本次实际发送的数据", sending))
            add(FeedbackNoticeSection("用途、保留与私密回执",
                "反馈用于定位问题、回复和维护。反馈正文和附件在服务端加密存储，提交满 7 天后到期清理，即使尚未处理完毕也会停止访问。\n\n可在「设置 → 反馈问题 → 查看反馈记录」查看本机保存的回执，或用私密链接在浏览器查看、导出完整反馈。请勿公开转发链接。"))
            add(FeedbackNoticeSection("你的选择与权利",
                "回传完全自愿。选择「不同意」不会发送反馈，不会影响 App 的其他功能，也不会清除本次输入。\n\n反馈运营方会依据适用的法律法规处理信息及相关权利请求。你可通过设置中的反馈渠道联系运营方。此告知不限制你依法享有的权利，也不免除依法不得免除的责任。\n\n「同意回传」仅适用于本次列出的内容。"))
            diagnostic?.let { add(FeedbackNoticeSection("本次诊断附件预览", it)) }
        }
        modal = dialogs.consent(details,
            onCancel = { toast("回传取消,原因:用户主动取消") },
            onAgree = { form.submit(this, upload) })
    }

    private fun renderFormUpdate() {
        if (isFinishing || isDestroyed) return
        if (form.sending) {
            if (sendingDialog?.isShowing != true) sendingDialog = dialogs.sending()
            sendingDialog?.setTitle(if (form.phase == FeedbackPhase.TICKET) "正在申请提交票据" else "正在回传反馈")
            return
        }
        sendingDialog?.dismiss()
        sendingDialog = null
        render()
        val outcome = form.outcome ?: return
        if (displayedOutcome === outcome && modal?.isShowing == true) return
        displayedOutcome = outcome
        when (outcome) {
            is FeedbackOutcome.Success -> showSuccess(outcome)
            is FeedbackOutcome.Failure -> showFailure(outcome)
        }
    }

    private fun showSuccess(outcome: FeedbackOutcome.Success) {
        val record = outcome.record
        val copy = { copyReceipt(record) }
        val open = { openReceipt(record) }
        modal = dialogs.show(AlertDialog.Builder(this)
            .setTitle("反馈已收件")
            .setMessage("反馈编号：${record.id}\n到期时间：${formatTime(record.expires)}" +
                if (outcome.saved) "\n已保存到本机反馈记录。" else "\n未能保存到本机，请先复制并妥善保存私密链接。")
            .setCancelable(false)
            .setNeutralButton("复制私密链接", null)
            .setNegativeButton("在浏览器查看回执", null)
            .setPositiveButton("完成") { _, _ -> form.outcome = null; finish() }
        ).also { dialog ->
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { copy() }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { open() }
        }
    }

    private fun showFailure(outcome: FeedbackOutcome.Failure) {
        val verification = outcome.verificationUrl
        val upload = outcome.retry
        if (verification != null && upload != null) {
            val dialog = dialogs.show(AlertDialog.Builder(this)
                .setTitle("需要完成安全验证")
                .setMessage("请在系统浏览器完成验证，再回到这里点「验证完成，继续」。选择「稍后」会保留填写内容和附件。")
                .setNegativeButton("稍后") { _, _ -> form.outcome = null }
                .setPositiveButton("前往验证", null)
                .setNeutralButton("验证完成，继续", null)
                .setOnCancelListener { form.outcome = null })
            modal = dialog
            val continueButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            continueButton.isEnabled = form.openedVerificationUrl == verification
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (openFeedbackLink(this, verification)) {
                    form.openedVerificationUrl = verification
                    continueButton.isEnabled = true
                } else toast("无法打开系统浏览器。")
            }
            continueButton.setOnClickListener {
                if (form.openedVerificationUrl == verification && form.submit(this, upload)) dialog.dismiss()
            }
            return
        }
        val dialog = dialogs.show(AlertDialog.Builder(this)
            .setTitle("反馈未确认")
            .setMessage(outcome.text)
            .setNegativeButton("返回表单") { _, _ -> form.outcome = null }
            .setOnCancelListener { form.outcome = null }
            .apply {
                if (outcome.retry != null) setPositiveButton("重试", null)
                if (outcome.offerWeb) setNeutralButton("网页反馈", null)
            })
        modal = dialog
        if (outcome.offerWeb) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { openLink(FEEDBACK_WEB) }
        if (outcome.retry != null) {
            val retry = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            retry.setOnClickListener {
                if (form.retrySeconds() == 0L && form.submit(this, outcome.retry)) dialog.dismiss()
            }
            fun tick() {
                if (!dialog.isShowing || isDestroyed) return
                val seconds = form.retrySeconds()
                retry.isEnabled = seconds == 0L
                retry.text = if (seconds > 0) "重试（${seconds}s）" else "重试"
                if (seconds > 0) retry.postDelayed({ tick() }, 250)
            }
            tick()
        }
    }

    private fun loadRecords() {
        val generation = ++loadGeneration
        loadingRecords = true
        render()
        FeedbackWork.io.execute {
            val result = runCatching { store.all() }
            main.post {
                if (isDestroyed || isFinishing || page != Page.RECORDS || generation != loadGeneration) return@post
                loadingRecords = false
                records = result.getOrNull().orEmpty()
                recordError = if (result.isFailure) "无法读取本机记录。" else null
                render()
            }
        }
    }

    private fun renderRecords() {
        card("本机私密回执").apply {
            note("网页上提交的反馈不会显示在这里，请自行保存网页提供的私密回执链接。")
            if (loadingRecords) note("正在读取回执…")
            else if (records.isEmpty()) note(recordError ?: "没有尚未到期的反馈记录。")
            records.filter { it.expires > feedbackNow() }.forEach { record ->
                button("${record.title}\n${record.status ?: "状态未查询"} · ${formatTime(record.created)}") {
                    detail = record
                    detailId = record.id
                    navigate(Page.DETAIL)
                }
            }
        }
    }

    private fun loadDetail(allowQuery: Boolean) {
        val id = detailId ?: return
        val generation = ++loadGeneration
        loadingRecords = true
        render()
        FeedbackWork.io.execute {
            val cached = runCatching { store.get(id) }
            main.post {
                if (isDestroyed || isFinishing || page != Page.DETAIL || generation != loadGeneration) return@post
                detail = cached.getOrNull()
                recordError = if (cached.isFailure) "无法读取本机回执。"
                    else if (detail == null) "反馈已到期或不在本机。" else null
                loadingRecords = allowQuery && detail?.canQuery(feedbackNow()) == true
                render()
                scheduleReceiptExpiry()
                if (loadingRecords) queryDetail(generation, checkNotNull(detail))
            }
        }
    }

    private fun queryDetail(generation: Int, record: FeedbackReceipt) {
        FeedbackWork.io.execute {
            val result = runCatching { FeedbackWork.refresh(store, record) }
            main.post {
                if (isDestroyed || isFinishing || page != Page.DETAIL || generation != loadGeneration) return@post
                loadingRecords = false
                result.getOrNull()?.let { detail = it.record; recordError = it.message }
                    ?: run { recordError = "无法更新回执，已保留上次结果。" }
                render()
                scheduleReceiptExpiry()
            }
        }
    }

    private fun renderDetail() {
        val record = detail?.takeIf { it.expires > feedbackNow() }
        if (record == null) {
            card("回执状态").note(recordError ?: if (loadingRecords) "正在读取回执…" else "反馈已到期或不在本机。")
            return
        }
        card("处理进度").apply {
            note(feedbackStatuses.joinToString("  →  "))
            val stage = feedbackStatuses.indexOf(record.status)
            if (stage >= 0) addView(ProgressBar(this@FeedbackActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 3
                progress = stage + 1
                progressTintList = ColorStateList.valueOf(accent)
                contentDescription = record.status
            }, LinearLayout.LayoutParams(MATCH_PARENT, dp(22)))
            note(record.status ?: "尚未取得状态，不显示进度。")
            recordError?.let { note(it) }
            if (loadingRecords) note("正在查询最新回执…")
            else if (!record.completed) button("查询回执") {
                if (record.nextQuery > feedbackNow()) toast("每分钟最多查询一次，请稍后再试。")
                else loadDetail(allowQuery = true)
            }
        }
        card("处理回复").apply {
            val replies = record.replies.filter { it.reply.isNotBlank() }.sortedByDescending { it.time }
            if (replies.isEmpty()) note("暂无处理回复。")
            replies.forEach { note("${formatTime(it.time)} · ${it.status}\n${it.reply}") }
        }
        card("反馈信息").apply {
            note("反馈编号：${record.id}\n修复版本：${record.fixVersion.ifBlank { "未填写" }}\n到期时间：${formatTime(record.expires)}")
        }
        card("私密链接").apply {
            note("私密链接等同凭据，请勿公开。可在回执网页下载完整反馈及附件。")
            button("复制私密链接") { copyReceipt(record) }
            button("在浏览器查看回执") { openReceipt(record) }
        }
    }

    private fun scheduleReceiptExpiry() {
        receiptExpiry?.let(main::removeCallbacks)
        val record = detail ?: return
        val wait = (record.expires - feedbackNow()).coerceIn(0, 86_400) * 1000
        receiptExpiry = Runnable {
            if (page == Page.DETAIL && detail?.id == record.id) {
                if (record.expires <= feedbackNow()) expireDetail() else scheduleReceiptExpiry()
            }
        }.also { main.postDelayed(it, wait) }
    }

    private fun expireDetail() {
        loadGeneration++
        detail = null
        loadingRecords = false
        recordError = "反馈已到期，本机私密回执已停止使用。"
        detailId?.let { id -> FeedbackWork.io.execute { runCatching { store.get(id) } } }
        render()
    }

    private fun copyReceipt(record: FeedbackReceipt) {
        if (record.expires <= feedbackNow()) { toast("反馈已到期。"); return }
        toast(if (copyPrivateFeedback(this, "艾莫空间私密回执", record.privateUrl)) "已复制私密链接。"
            else "无法复制私密链接。")
    }

    private fun openReceipt(record: FeedbackReceipt) {
        if (record.expires <= feedbackNow()) { toast("反馈已到期。"); return }
        openLink(record.privateUrl)
    }

    private fun openLink(url: String, gitHub: Boolean = false) {
        if (!openFeedbackLink(this, url, gitHub)) toast("无法打开外部应用。")
    }

    private fun card(title: String): LinearLayout {
        content.addView(label(title, 13f, bold = true).apply {
            setTextColor(feedbackTextAccent(this@FeedbackActivity, R.color.app_background))
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundResource(R.drawable.bg_settings_card)
            content.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(16) })
        }
    }

    private fun LinearLayout.note(text: String) {
        addView(label(text, 14f).apply { setPadding(0, dp(6), 0, dp(6)) })
    }

    private fun LinearLayout.button(text: String, enabled: Boolean = true, action: () -> Unit) {
        addView(label(text, 16f, bold = true).apply {
            isEnabled = enabled
            isFocusable = true
            setTextColor(if (enabled) feedbackTextAccent(this@FeedbackActivity) else color(R.color.nav_unselected))
            minHeight = dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            val backgroundAttr = android.util.TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, backgroundAttr, true)
            setBackgroundResource(backgroundAttr.resourceId)
            setOnClickListener { if (enabled) action() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    @Suppress("UseSwitchCompatOrMaterialXml")
    private fun LinearLayout.toggle(text: String, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
        addView(Switch(this@FeedbackActivity).apply {
            this.text = text
            setTextColor(color(R.color.error_text))
            setTextSize(15f)
            isChecked = checked
            isEnabled = enabled
            minHeight = dp(48)
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(accent, color(R.color.nav_unselected)))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 140), color(R.color.nav_divider)))
            setOnCheckedChangeListener { _, value -> change(value) }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun LinearLayout.field(
        key: String, title: String, limit: Int, multiline: Boolean = false, placeholder: String = "请输入"
    ) {
        addView(label(title, 14f, bold = true).apply { setPadding(0, dp(8), 0, dp(5)) })
        addView(EditText(this@FeedbackActivity).apply {
            isSaveEnabled = false
            contentDescription = title
            inputType = if (multiline) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                else InputType.TYPE_CLASS_TEXT
            if (multiline) minLines = 2
            minHeight = dp(48)
            if (multiline) gravity = Gravity.TOP or Gravity.START
            filters = arrayOf(InputFilter.LengthFilter(limit))
            setTextColor(color(R.color.error_text))
            hint = placeholder
            setHintTextColor(color(R.color.nav_unselected))
            backgroundTintList = null
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), fieldOutline(accent))
                addState(intArrayOf(), fieldOutline(color(R.color.nav_divider)))
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setText(form.fields[key].orEmpty())
            doAfterTextChanged { form.fields[key] = it.toString() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(6) })
    }

    private fun LinearLayout.picker(title: String, key: String, options: List<String>, required: Boolean) {
        val selected = form.fields[key]
        addView(label(title, 14f, bold = true).apply { setPadding(0, dp(4), 0, dp(6)) })
        val choose = {
            val values = if (required) options else listOf("不填写") + options
            modal = dialogs.show(AlertDialog.Builder(this@FeedbackActivity).setTitle(title)
                .setItems(values.toTypedArray()) { _, index ->
                    form.fields[key] = if (!required && index == 0) "" else values[index]
                    render()
                }.setNegativeButton(R.string.permission_cancel, null))
        }
        addView(LinearLayout(this@FeedbackActivity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            background = fieldOutline(color(R.color.nav_divider))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isFocusable = true
            val value = selected?.takeIf { it in options } ?: "请选择"
            contentDescription = "$title：$value"
            addView(label(value, 16f).apply {
                setTextColor(if (selected in options) color(R.color.error_text) else color(R.color.nav_unselected))
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(label("▾", 18f).apply { setTextColor(feedbackTextAccent(this@FeedbackActivity)) })
            setOnClickListener { choose() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) })
    }

    private fun fieldOutline(stroke: Int) = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(color(R.color.app_background))
        setStroke(dp(1), stroke)
    }

    private fun label(text: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        setTextSize(size)
        setTextColor(color(R.color.error_text))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    private fun formatTime(seconds: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(seconds * 1000))

    companion object {
        private const val EXTRA_FORM = "feedbackForm"
        private const val EXTRA_SEED = "feedbackSeed"
        private const val EXTRA_CROP = "feedbackCropTicket"
        internal fun formIntent(context: Context, seed: String, image: FeedbackImage? = null) =
            Intent(context, FeedbackActivity::class.java).putExtra(EXTRA_FORM, true).putExtra(EXTRA_SEED, seed).apply {
                if (image != null) putExtra(EXTRA_CROP, FeedbackCropHandoff.put(image))
            }
    }
}

package com.profans.elmospace

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

internal sealed interface FeedbackOutcome {
    data class Success(val record: FeedbackReceipt, val saved: Boolean) : FeedbackOutcome
    data class Failure(
        val text: String, val retry: FeedbackUpload? = null,
        val verificationUrl: String? = null, val offerWeb: Boolean = false
    ) : FeedbackOutcome
}

internal class FeedbackFormState : ViewModel() {
    private val main = Handler(Looper.getMainLooper())
    var changed: (() -> Unit)? = null
    val fields = mutableMapOf<String, String>()
    var schema: FeedbackSchema? = null
        private set
    var schemaError: String? = null
        private set
    var loadingSchema = false
        private set
    var selectingImages = false
        private set
    var attachmentError: String? = null
        private set
    var images = emptyList<FeedbackImage>()
        private set
    var withLog = false
    var withDiagnostic = false
    var draftInitialized = false
    var sending = false
        private set
    var outcome: FeedbackOutcome? = null
    var phase = FeedbackPhase.TICKET
        private set
    var openedVerificationUrl: String? = null
    private var draft = FeedbackDraft()
    private var previous: FeedbackUpload? = null
    private var nextAttemptAt = 0L
    private var retryCount = 0

    fun loadSchema() {
        if (loadingSchema || sending) return
        loadingSchema = true
        schemaError = null
        changed?.invoke()
        FeedbackWork.schemaIo.execute {
            val result = runCatching(FeedbackWork.api::schema)
            main.post {
                loadingSchema = false
                schema = result.getOrNull()
                schemaError = result.exceptionOrNull()?.let(::feedbackSchemaError)
                validateExistingImages()
                changed?.invoke()
            }
        }
    }

    fun selectImages(context: Context, uris: List<Uri>) {
        val current = schema ?: return
        if (uris.isEmpty() || selectingImages || sending) return
        if (uris.distinct().size + images.size > current.imageCount) {
            attachmentError = "最多可添加 ${current.imageCount} 张截图。"
            changed?.invoke()
            return
        }
        selectingImages = true
        attachmentError = null
        val app = context.applicationContext
        changed?.invoke()
        FeedbackWork.io.execute {
            val picked = runCatching { uris.distinct().map { readFeedbackImage(app, it, current) } }
            main.post {
                selectingImages = false
                picked.getOrNull()?.let { images = images + it }
                if (picked.isFailure) attachmentError = "截图无法读取、不符合大小、尺寸或格式限制，或不是静态图片。"
                validateExistingImages()
                changed?.invoke()
            }
        }
    }

    fun clearImages() {
        images = emptyList()
        attachmentError = null
        changed?.invoke()
    }

    fun addCroppedImage(image: FeedbackImage) {
        images = images + image
        validateExistingImages()
    }

    private fun validateExistingImages() {
        val current = schema ?: return
        if (images.size > current.imageCount || images.any { !current.allows(it) }) {
            attachmentError = "之前选择的截图不符合新表单限制，请移除后重新选择。"
        }
    }

    fun uploadFor(payload: String, title: String, diagnostic: String?): FeedbackUpload {
        val existing = previous
        return if (existing != null && existing.payload == payload && existing.images == images &&
            existing.diagnostic == diagnostic
        ) existing else FeedbackUpload(payload, title, images.toList(), diagnostic,
            checkNotNull(schema).revision, draft)
    }

    fun retrySeconds(): Long = ((nextAttemptAt - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1000

    fun submit(context: Context, upload: FeedbackUpload): Boolean {
        if (sending || loadingSchema || selectingImages || retrySeconds() > 0 || schema?.open != true ||
            schema?.ticketTtlSeconds == null || schema?.revision != upload.revision
        ) return false
        val webOpen = schema?.webOpen == true
        if (previous?.key != upload.key) retryCount = 0
        previous = upload
        sending = true
        phase = FeedbackPhase.TICKET
        openedVerificationUrl = null
        outcome = null
        changed?.invoke()
        val app = context.applicationContext
        FeedbackWork.io.execute {
            val result = runCatching {
                val record = FeedbackWork.api.submit(upload) { stage ->
                    main.post { if (sending) { phase = stage; changed?.invoke() } }
                }
                FeedbackOutcome.Success(record, runCatching { FeedbackRecordStore(app).save(record) }.isSuccess)
            }
            main.post {
                sending = false
                val error = result.exceptionOrNull()
                val http = error as? FeedbackHttpError
                val status = http?.status
                val serverFailure = status != null && status in 500..599
                val retryable = status == 429 || serverFailure || http?.code == "upload_in_progress" ||
                    status == 401 && http?.phase == FeedbackPhase.UPLOAD ||
                    error is java.io.IOException && status == null && error !is InvalidFeedbackAttachment
                if (retryable) {
                    val delay = http?.retrySeconds
                        ?: (2L shl retryCount.coerceAtMost(5))
                    retryCount++
                    nextAttemptAt = SystemClock.elapsedRealtime() + delay * 1000
                }
                outcome = result.getOrNull() ?: FeedbackOutcome.Failure(
                    failureMessage(error), upload.takeIf { retryable || http?.verificationUrl != null },
                    http?.verificationUrl, webOpen && (status in listOf(401, 410, 503) ||
                        http?.code in listOf("channel_paused", "upload_not_allowed"))
                )
                if (http?.code in listOf("schema_changed", "channel_paused", "upload_not_allowed") ||
                    status == 409 && http?.code != "upload_in_progress"
                ) {
                    schema = null
                    loadSchema()
                } else if (result.isSuccess) {
                    previous = null
                    draft = FeedbackDraft()
                    images = emptyList()
                    fields.clear()
                    withLog = false
                    withDiagnostic = false
                    nextAttemptAt = 0
                }
                changed?.invoke()
            }
        }
        return true
    }

    private fun failureMessage(error: Throwable?): String = when (error) {
        is InvalidFeedbackReceipt -> "未收到有效回执，服务器可能已收件。重试将沿用原提交编号。"
        is InvalidFeedbackAttachment -> "附件不符合要求，请移除或更换后重试。"
        is FeedbackHttpError -> when (error.status) {
            401 -> if (error.phase == FeedbackPhase.UPLOAD) "上传票据已失效，重试会使用原草稿重新领票。"
                else "App 未能通过领票鉴权，原草稿已保留。"
            403 -> when (error.code) {
                "verification_required" -> "完成网页安全验证后可继续提交。"
                "upload_not_allowed", "channel_paused" -> "服务暂不允许上传，原草稿已保留。"
                else -> "服务拒绝了此次请求，原草稿已保留。"
            }
            409 -> when (error.code) {
                "upload_in_progress" -> "上一次提交仍在处理，等待后重试可确认是否已收件。"
                "channel_paused" -> "App 渠道暂停收件，原草稿已保留。"
                else -> "表单已变更，正在刷新配置并保留输入。"
            }
            410 -> "旧版提交通道已停用。"
            413, 415 -> "附件过大或格式不受支持。"
            422 -> "服务器未接受部分字段或附件，请检查输入与截图限制。"
            429 -> "请求过于频繁，请等待后重试。"
            404 -> "反馈渠道暂不可用。"
            in 500..599 -> "反馈服务暂时无法确认收件，重试将沿用原提交编号。"
            else -> "反馈未获确认，请检查表单后重试。"
        }
        else -> "连接失败，未确认收件。重试将沿用原提交编号。"
    }
}

internal fun feedbackSchemaError(error: Throwable): String = when (error) {
    is UnknownHostException -> "无法解析反馈服务域名，请检查网络或 DNS 设置。"
    is SocketTimeoutException -> "连接反馈服务超时，请检查网络或切换网络后重试。"
    is SSLException -> "无法与反馈服务建立安全连接，请检查系统时间、代理或网络。"
    is InvalidFeedbackSchema -> "反馈服务返回的内容不是有效的表单。"
    is FeedbackHttpError -> when (error.status) {
        401, 403 -> "反馈服务拒绝读取表单（HTTP ${error.status}）。表单应可匿名访问，请联系开发者或使用网页反馈。"
        404 -> "没有找到艾莫空间的反馈表单（HTTP 404）。"
        429 -> "读取表单过于频繁，请稍后再试。"
        in 300..399 -> "反馈接口返回了意外跳转，App 已停止请求。"
        in 500..599 -> "反馈服务暂不可用（HTTP ${error.status}），请稍后再试。"
        else -> "反馈服务无法提供表单（HTTP ${error.status}）。"
    }
    else -> "无法连接反馈服务，请检查网络。若使用了代理，可检查 App 的「使用系统代理」设置。"
}

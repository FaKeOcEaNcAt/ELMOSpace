package com.profans.elmospace

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.net.ConnectivityManager
import android.net.Network
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.CookieHandler
import java.net.URI
import java.net.URL
import java.net.Proxy
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import org.json.JSONArray
import org.json.JSONObject

internal data class FeedbackExtra(
    val id: String, val label: String, val type: String, val required: Boolean, val options: List<String>
)

internal data class FeedbackSchema(
    val revision: Int, val open: Boolean, val types: List<String>, val extras: List<FeedbackExtra>,
    val imageCount: Int, val imageBytes: Int, val imageEdge: Int, val imagePixels: Long,
    val imageTypes: Set<String>, val diagnosticBytes: Int,
    val webOpen: Boolean, val ticketTtlSeconds: Int?
) {
    fun allows(image: FeedbackImage) = image.mime in imageTypes && image.bytes.size <= imageBytes &&
        maxOf(image.width, image.height) <= imageEdge && image.width.toLong() * image.height <= imagePixels
}

internal data class FeedbackImage(val mime: String, val bytes: ByteArray, val width: Int, val height: Int)
internal data class FeedbackUpload(
    val payload: String, val title: String, val images: List<FeedbackImage>, val diagnostic: String?,
    val revision: Int, val draft: FeedbackDraft = FeedbackDraft(),
    val boundary: String = "ElmoSpace-${UUID.randomUUID()}"
) {
    val key: String get() = draft.key
    override fun toString(): String = "FeedbackUpload(redacted)"
}

internal data class FeedbackDraft(
    val key: String = UUID.randomUUID().toString(),
    val proof: String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
) {
    override fun toString(): String = "FeedbackDraft(redacted)"
}
internal enum class FeedbackPhase { TICKET, UPLOAD, READ }
internal class FeedbackHttpError(
    val status: Int, val retrySeconds: Long?, val phase: FeedbackPhase = FeedbackPhase.READ,
    val code: String? = null, val verificationUrl: String? = null
) : IOException()
internal class InvalidFeedbackReceipt : IOException()
internal class InvalidFeedbackAttachment : IOException()
internal class InvalidFeedbackSchema : IOException()
internal data class FeedbackResponse(val status: Int, val body: String, val retryAfter: String? = null)
internal data class FeedbackRequest(
    val path: String, val token: String? = null, val phase: FeedbackPhase = FeedbackPhase.READ,
    val draft: FeedbackDraft? = null, val body: PreparedFeedbackBody? = null, val route: FeedbackRoute? = null
) {
    override fun toString(): String = "FeedbackRequest(redacted)"
}

internal data class FeedbackRoute(val network: Network, val useProxy: Boolean)

internal class PfswFeedback(
    private val captureRoute: () -> FeedbackRoute? = { null },
    val submissionConfigured: Boolean = true,
    private val request: (FeedbackRequest) -> FeedbackResponse
) {
    constructor(context: Context) : this({
        val network = context.getSystemService(ConnectivityManager::class.java)?.activeNetwork
            ?: throw IOException("Feedback network unavailable")
        FeedbackRoute(network, AppPreferences.isUseSystemProxyEnabled(context))
    }, BuildConfig.PFSW_KEY_MASKED.isNotEmpty(), { sendFeedbackRequest(context, it) })

    fun schema(): FeedbackSchema {
        val response = request(FeedbackRequest(FEEDBACK_SCHEMA_PATH))
        if (response.status != 200) throw FeedbackHttpError(response.status, retryDelay(response.retryAfter))
        return try {
            parseSchema(JSONObject(response.body))
        } catch (_: org.json.JSONException) {
            throw InvalidFeedbackSchema()
        } catch (_: IllegalArgumentException) {
            throw InvalidFeedbackSchema()
        }
    }

    private fun parseSchema(json: JSONObject): FeedbackSchema {
        require(json.getString("slug") == "elmospace")
        val screenshots = json.getJSONObject("screenshots")
        val diagnostic = json.getJSONObject("diagnostic")
        val extras = json.getJSONArray("extras").objects().filter { it.optBoolean("enabled", true) }.map {
            val type = it.getString("type")
            require(type in setOf("text", "textarea", "select"))
            FeedbackExtra(it.getString("id"), it.getString("label"), type, it.optBoolean("required"),
                it.optJSONArray("options")?.strings().orEmpty())
        }
        return FeedbackSchema(json.getInt("revision"), json.getBoolean("app_open"),
            json.getJSONArray("types").strings().filter { it.isNotBlank() && it.length <= 40 }, extras,
            screenshots.getInt("count").coerceIn(0, 3), screenshots.getInt("bytes_each").coerceIn(0, 5 * MIB),
            screenshots.getInt("max_edge").coerceIn(0, 4096),
            screenshots.getLong("max_pixels").coerceIn(0, 12_000_000), screenshots.getJSONArray("types").strings().toSet(),
            if (diagnostic.getInt("count") > 0 && diagnostic.getString("type") == "text/plain")
                diagnostic.getInt("max_bytes").coerceIn(0, 256 * 1024) else 0,
            json.optBoolean("web_open"),
            json.optInt("ticket_ttl_seconds").takeIf { json.optString("app_auth") == "submission_ticket" && it in 1..600 })
    }

    fun submit(
        upload: FeedbackUpload, now: Long = feedbackNow(), onPhase: (FeedbackPhase) -> Unit = {}
    ): FeedbackReceipt {
        if (!submissionConfigured) throw FeedbackHttpError(401, null, FeedbackPhase.TICKET)
        val body = prepareFeedbackBody(upload)
        val declaration = """{"revision":${upload.revision},"content_length":${body.length},"screenshots":${body.screenshotBytes},"diagnostic_bytes":${body.diagnosticBytes}}"""
        val route = captureRoute()
        onPhase(FeedbackPhase.TICKET)
        val claim = submissionRequest(FeedbackRequest(FEEDBACK_TICKET_PATH, phase = FeedbackPhase.TICKET,
            draft = upload.draft, body = PreparedFeedbackBody.json(declaration), route = route))
        if (claim.optString("status") == "completed") return parseReceipt(claim, upload, now)
        val ticket = claim.optString("ticket")
        if (!Regex("pft_[A-Za-z0-9_-]{32}\\.[A-Za-z0-9_-]{43}").matches(ticket) ||
            claim.optInt("expires_in") !in 1..600 || claim.optLong("expires_at") <= 0 ||
            claim.optLong("max_upload_bytes") != body.length.toLong() || captureRoute() != route
        ) throw IOException("Feedback ticket unusable")
        onPhase(FeedbackPhase.UPLOAD)
        return parseReceipt(submissionRequest(FeedbackRequest(FEEDBACK_UPLOAD_PATH, ticket, FeedbackPhase.UPLOAD,
            upload.draft, body, route)), upload, now)
    }

    private fun submissionRequest(data: FeedbackRequest): JSONObject {
        val response = request(data)
        if (response.status !in setOf(200, 201)) {
            val (code, verificationLink) = runCatching {
                val error = JSONObject(response.body)
                error.optString("error") to error.optString("verification_url")
            }.getOrDefault(null to null)
            val verification = if (data.phase == FeedbackPhase.TICKET && response.status == 403 &&
                code == "verification_required") trustedFeedbackVerificationUrl(verificationLink.orEmpty()) else null
            throw FeedbackHttpError(response.status, retryDelay(response.retryAfter), data.phase, code, verification)
        }
        return runCatching { JSONObject(response.body) }.getOrElse { throw InvalidFeedbackReceipt() }
    }

    private fun parseReceipt(json: JSONObject, upload: FeedbackUpload, now: Long): FeedbackReceipt {
        return runCatching {
            val id = json.getString("id")
            val expires = json.getLong("expires_at")
            val token = parseFeedbackReceiptToken(json.getString("receipt_url"), id)
            require(token != null && expires > now)
            FeedbackReceipt(id, token, upload.title, now, expires)
        }.getOrElse { throw InvalidFeedbackReceipt() }
    }

    fun receipt(record: FeedbackReceipt): FeedbackReceipt {
        require(validFeedbackId(record.id) && validFeedbackToken(record.token))
        val json = get(FeedbackRequest("/receipts/${record.id}", record.token))
        require(json.getString("id") == record.id && json.getString("channel") == "elmospace")
        val expires = json.getLong("expires_at")
        require(expires > 0)
        val status = json.getString("status")
        require(status in feedbackStatuses)
        return record.copy(expires = minOf(expires, record.expires), status = status,
            fixVersion = json.optString("fix_version"), replies = json.getJSONArray("history").objects().map {
                FeedbackReply(it.getLong("time"), it.optString("status"), it.optString("reply"))
            }.sortedByDescending { it.time })
    }

    private fun get(requestData: FeedbackRequest): JSONObject {
        val response = request(requestData)
        if (response.status != 200) throw FeedbackHttpError(response.status, retryDelay(response.retryAfter))
        return JSONObject(response.body)
    }
}

internal const val FEEDBACK_HOST = "fb.profans.cn"
internal const val FEEDBACK_SCHEMA_PATH = "/channels/elmospace/schema"
internal const val FEEDBACK_TICKET_PATH = "/api/v2/channels/elmospace/submission-tickets"
internal const val FEEDBACK_UPLOAD_PATH = "/api/v2/channels/elmospace/feedback"
internal const val FEEDBACK_WEB = "https://fb.profans.cn/elmospace"
internal const val FEEDBACK_ISSUES = "https://github.com/FaKeOcEaNcAt/ELMOSpace/issues"
internal const val MIB = 1024 * 1024
internal fun feedbackNow(): Long = System.currentTimeMillis() / 1000
internal fun validFeedbackId(id: String) = Regex("[A-Za-z0-9_-]{1,100}").matches(id)
internal fun validFeedbackToken(token: String) = Regex("[A-Za-z0-9._~-]{1,512}").matches(token)
internal fun parseFeedbackReceiptToken(raw: String, id: String): String? = runCatching {
    val uri = URI(raw)
    uri.rawFragment?.takeIf {
        validFeedbackId(id) && validFeedbackToken(it) && uri.scheme == "https" &&
            uri.host == FEEDBACK_HOST && uri.rawAuthority == FEEDBACK_HOST &&
            uri.rawPath == "/receipt/$id" && uri.rawQuery == null
    }
}.getOrNull()

internal fun retryDelay(header: String?): Long? = header?.trim()?.toLongOrNull()
    ?.takeIf { it >= 0 }?.coerceAtMost(Long.MAX_VALUE / 2000)

internal fun trustedFeedbackVerificationUrl(raw: String): String? = runCatching {
    val uri = URI(raw)
    raw.takeIf { uri.scheme == "https" && uri.rawAuthority == FEEDBACK_HOST &&
        uri.rawQuery == null && uri.rawFragment == null &&
        Regex("/verify/feedback/[A-Za-z0-9_-]{32}").matches(uri.rawPath.orEmpty()) }
}.getOrNull()

private fun sendFeedbackRequest(context: Context, request: FeedbackRequest): FeedbackResponse {
    // WebView cookies are separate. Fail closed if a process-wide Java cookie jar is introduced.
    if (CookieHandler.getDefault() != null) throw IOException("Feedback requires an isolated cookie policy")
    require(when (request.phase) {
        FeedbackPhase.TICKET -> request.path == FEEDBACK_TICKET_PATH && request.token == null
        FeedbackPhase.UPLOAD -> request.path == FEEDBACK_UPLOAD_PATH && request.token != null
        FeedbackPhase.READ -> request.body == null && request.draft == null &&
            (request.path == FEEDBACK_SCHEMA_PATH && request.token == null ||
                request.path.startsWith("/receipts/") && request.token != null)
    })
    val path = if (request.phase == FeedbackPhase.READ) "/api/v1${request.path}" else request.path
    val url = URL("https://$FEEDBACK_HOST$path")
    val connection = (request.route?.let {
        if (it.useProxy) it.network.openConnection(url) else it.network.openConnection(url, Proxy.NO_PROXY)
    } ?: AppNetworkProxy.openHttpConnection(context, url)) as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        val loadingSchema = request.path == FEEDBACK_SCHEMA_PATH
        connection.connectTimeout = if (loadingSchema) 7_000 else 10_000
        connection.readTimeout = when {
            loadingSchema -> 10_000
            request.phase == FeedbackPhase.UPLOAD -> 75_000
            else -> 30_000
        }
        connection.setRequestProperty("Accept", "application/json")
        val token = if (request.phase == FeedbackPhase.TICKET) {
            val mask = BuildConfig.PFSW_KEY_MASK
            BuildConfig.PFSW_KEY_MASKED.mapIndexed { i, b -> (b.toInt() xor mask[i].toInt()).toByte() }
                .toByteArray().toString(Charsets.US_ASCII)
        } else request.token
        token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
        request.body?.let { body ->
            val draft = requireNotNull(request.draft)
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Idempotency-Key", draft.key)
            connection.setRequestProperty("X-Feedback-Draft-Key", draft.proof)
            connection.setRequestProperty("Content-Type", body.contentType)
            connection.setFixedLengthStreamingMode(body.length)
            connection.outputStream.use(body::writeTo)
        }
        val status = connection.responseCode
        val body = if (status in 200..299) try {
            connection.inputStream.use { readFeedbackBytes(it, 512 * 1024).toString(Charsets.UTF_8) }
        } catch (error: InvalidFeedbackAttachment) {
            if (request.phase != FeedbackPhase.READ) throw InvalidFeedbackReceipt()
            throw IOException("Feedback response too large")
        } else runCatching {
            connection.errorStream?.use { readFeedbackBytes(it, 8192).toString(Charsets.UTF_8) }.orEmpty()
        }.getOrDefault("")
        return FeedbackResponse(status, body, connection.getHeaderField("Retry-After"))
    } finally {
        connection.disconnect()
    }
}

internal class PreparedFeedbackBody(
    val contentType: String, private val parts: List<ByteArray>,
    val screenshotBytes: List<Int> = emptyList(), val diagnosticBytes: Int = 0
) {
    val length = parts.sumOf { it.size }
    fun writeTo(stream: java.io.OutputStream) = parts.forEach { stream.write(it) }
    companion object {
        fun json(text: String) = PreparedFeedbackBody("application/json; charset=utf-8", listOf(text.toByteArray(Charsets.UTF_8)))
    }
}

internal fun prepareFeedbackBody(upload: FeedbackUpload): PreparedFeedbackBody {
    val sizes = upload.images.map { it.bytes.size }
    val diagnostic = upload.diagnostic?.toByteArray(Charsets.UTF_8)?.size ?: 0
    if (upload.revision <= 0 || sizes.size > 3 || sizes.any { it !in 1..5 * MIB } ||
        diagnostic > 256 * 1024 || upload.diagnostic != null && diagnostic == 0
    ) throw InvalidFeedbackAttachment()
    val body = if (sizes.isEmpty() && diagnostic == 0) PreparedFeedbackBody.json(upload.payload)
    else PreparedFeedbackBody("multipart/form-data; boundary=${upload.boundary}",
        multipartParts(upload.boundary, upload.payload.toByteArray(Charsets.UTF_8), upload), sizes, diagnostic)
    val attachments = sizes.sum() + diagnostic
    if (body.length !in (attachments + 1)..minOf(18 * MIB, attachments + 160 * 1024)) throw InvalidFeedbackAttachment()
    return body
}

internal fun multipartParts(boundary: String, payload: ByteArray, upload: FeedbackUpload): List<ByteArray> = buildList {
    fun part(name: String, mime: String, data: ByteArray, filename: String? = null) {
        val file = filename?.let { "; filename=\"$it\"" }.orEmpty()
        add("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"$file\r\nContent-Type: $mime\r\n\r\n".toByteArray())
        add(data)
        add("\r\n".toByteArray())
    }
    part("payload", "text/plain; charset=utf-8", payload)
    upload.images.forEachIndexed { index, image ->
        val extension = when (image.mime) {
            "image/png" -> "png"
            "image/jpeg" -> "jpg"
            "image/webp" -> "webp"
            else -> throw InvalidFeedbackAttachment()
        }
        part("screenshots", image.mime, image.bytes, "screenshot-${index + 1}.$extension")
    }
    upload.diagnostic?.let { part("diagnostic", "text/plain; charset=utf-8", it.toByteArray(), "diagnostic.txt") }
    add("--$boundary--\r\n".toByteArray())
}

internal fun readFeedbackBytes(input: InputStream, limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        if (count > limit - output.size()) throw InvalidFeedbackAttachment()
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

internal fun readFeedbackImage(context: Context, uri: Uri, schema: FeedbackSchema): FeedbackImage {
    val authority = uri.authority ?: throw InvalidFeedbackAttachment()
    if (uri.scheme != "content" || authority.equals("${context.packageName}.fileprovider", true) ||
        !DocumentsContract.isDocumentUri(context, uri) ||
        context.packageManager.resolveContentProvider(authority, 0)?.packageName == context.packageName
    ) throw InvalidFeedbackAttachment()
    val bytes = context.contentResolver.openInputStream(uri)?.use { readFeedbackBytes(it, schema.imageBytes) }
        ?: throw InvalidFeedbackAttachment()
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    val mime = options.outMimeType ?: throw InvalidFeedbackAttachment()
    if (mime !in setOf("image/png", "image/jpeg", "image/webp") ||
        options.outWidth <= 0 || options.outHeight <= 0 || !isStaticFeedbackImage(bytes, mime)
    ) throw InvalidFeedbackAttachment()
    return FeedbackImage(mime, bytes, options.outWidth, options.outHeight).also {
        if (!schema.allows(it)) throw InvalidFeedbackAttachment()
    }
}

private fun isStaticFeedbackImage(bytes: ByteArray, mime: String): Boolean {
    if (mime == "image/jpeg") return true
    val png = mime == "image/png"
    var at = if (png) 8 else 12
    while (at + (if (png) 12 else 8) <= bytes.size) {
        val start = if (png) at else at + 4
        val order = if (png) 0..3 else 3 downTo 0
        var size = 0L
        for (i in order) size = (size shl 8) or (bytes[start + i].toLong() and 255)
        val tag = String(bytes, if (png) at + 4 else at, 4, Charsets.US_ASCII)
        if (tag in setOf("acTL", "ANIM", "ANMF")) return false
        val next = at + size + if (png) 12L else 8L + (size and 1L)
        if (next > bytes.size) return false
        if (png && tag == "IEND") return size == 0L
        at = next.toInt()
    }
    return !png && at == bytes.size
}

internal fun JSONArray.objects() = List(length()) { getJSONObject(it) }
private fun JSONArray.strings() = List(length()) { getString(it) }

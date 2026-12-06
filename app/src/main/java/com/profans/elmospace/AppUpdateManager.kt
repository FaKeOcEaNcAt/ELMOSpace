package com.profans.elmospace

import android.content.Context
import android.os.Build
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

object AppUpdateManager {
    private const val GITHUB_REPOSITORY = "FaKeOcEaNcAt/ELMOSpace"
    internal const val GITHUB_REPO_URL = "https://github.com/$GITHUB_REPOSITORY"
    internal const val GITHUB_RELEASES_URL = "$GITHUB_REPO_URL/releases"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_REPOSITORY/releases/latest"
    private const val SHARE_LOOKUP_TIMEOUT_MS = 8_000
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val DOWNLOAD_READ_TIMEOUT_MS = 300_000
    private const val DOWNLOAD_MAX_ATTEMPTS = 5
    private const val DOWNLOAD_RETRY_DELAY_MS = 3_000L
    private const val UPDATE_CACHE_DIR = "app_updates"

    fun checkLatest(context: Context): CheckResult {
        val json = JSONObject(checkNotNull(httpGet(context, LATEST_RELEASE_API)))
        val apkAsset = findApkAsset(json.optJSONArray("assets")) ?: return CheckResult.NoApk
        val info = readRelease(json, apkAsset) ?: return CheckResult.MissingChecksum
        return if (info.versionCode > currentVersionCode(context)) {
            CheckResult.UpdateAvailable(info)
        } else {
            CheckResult.UpToDate
        }
    }

    internal fun findLatestShareApk(context: Context): ShareApk? {
        val response = httpGet(context, LATEST_RELEASE_API, requestTimeoutMs = SHARE_LOOKUP_TIMEOUT_MS)
            ?: return null
        val json = JSONObject(response)
        val tag = json.optString("tag_name")
        val apk = findApkAsset(json.optJSONArray("assets")) { asset ->
            asset.optString("state", "uploaded") == "uploaded" &&
                isOwnReleaseApkUrl(asset.optString("browser_download_url"), tag, asset.optString("name"))
        } ?: return null
        return ShareApk(parseVersionName(json, json.optString("body")), apk.getString("browser_download_url"))
    }

    internal fun isOwnReleaseApkUrl(url: String, tag: String, apkName: String): Boolean {
        if (tag.isBlank() || !apkName.endsWith(".apk", ignoreCase = true)) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme == "https" && uri.rawAuthority == "github.com" &&
            uri.path == "/$GITHUB_REPOSITORY/releases/download/$tag/$apkName" &&
            uri.rawQuery == null && uri.rawFragment == null
    }

    internal data class ShareApk(val versionName: String, val downloadUrl: String)

    @Suppress("DEPRECATION")
    fun findInstalledRelease(context: Context): ReleaseInfo? {
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        val name = installed.versionName ?: return null
        if (!Regex("""\d+\.\d+\.\d+""").matches(name)) return null
        val build = Regex("""^V${Regex.escape(name)}\s+Build(\d+)$""")
            .matchEntire(context.getString(R.string.version_display))?.groupValues?.get(1) ?: return null
        val tag = "Beta测试版V$name"
        val json = JSONObject(httpGet(context, LATEST_RELEASE_API.removeSuffix("/latest") + "/tags/" + Uri.encode(tag),
            missingAllowed = true) ?: return null)
        if (json.optString("tag_name") != tag ||
            parseVersionCode(json.optString("body")).toLong() != installed.longVersionCode
        ) return null
        val apkName = "ElmoSpace-Beta-V$name-Build$build.apk"
        val assets = json.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).asSequence().mapNotNull(assets::optJSONObject)
            .firstOrNull { it.optString("name") == apkName } ?: return null
        val url = Uri.parse(apk.optString("browser_download_url"))
        if (url.scheme != "https" || url.encodedAuthority != "github.com" ||
            url.path != "/$GITHUB_REPOSITORY/releases/download/$tag/$apkName"
        ) return null
        return readRelease(json, apk)?.copy(reinstall = true)
    }

    private fun readRelease(json: JSONObject, apkAsset: JSONObject): ReleaseInfo? {
        val body = json.optString("body")
        val versionCode = parseVersionCode(body)
        val versionName = parseVersionName(json, body)
        val releaseTitle = json.optString("name").ifBlank { "Beta测试版$versionName" }
        val releaseUrl = json.optString("html_url").ifBlank { json.optString("url") }
        val publishedAt = json.optString("published_at")
        val digest = apkAsset.optString("digest")
        val sha256 = parseSha256FromDigest(digest) ?: parseSha256FromBody(body)
        if (sha256.isNullOrBlank()) return null

        return ReleaseInfo(
            versionCode = versionCode,
            versionName = versionName,
            title = releaseTitle,
            publishedAt = publishedAt,
            releaseUrl = releaseUrl,
            apkName = apkAsset.getString("name"),
            apkSize = apkAsset.optLong("size", 0L),
            apkDownloadUrl = apkAsset.optString("browser_download_url")
                .ifBlank { apkAsset.getString("url") },
            sha256 = sha256.lowercase(Locale.US),
            changelog = parseChangelog(body)
        )
    }

    fun downloadAndVerify(
        context: Context,
        info: ReleaseInfo,
        cancelToken: DownloadCancelToken = DownloadCancelToken(),
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): DownloadResult {
        val updateDir = File(context.cacheDir, UPDATE_CACHE_DIR).apply { mkdirs() }
        val target = File(updateDir, info.apkName)
        val temp = File(updateDir, "${info.apkName}.download")
        if (temp.exists()) temp.delete()
        if (target.exists()) target.delete()

        if (cancelToken.isCanceled()) return DownloadResult.Canceled

        var lastFailure: DownloadResult.Failure? = null
        for (attempt in 1..DOWNLOAD_MAX_ATTEMPTS) {
            if (temp.exists()) temp.delete()
            if (cancelToken.isCanceled()) return DownloadResult.Canceled

            when (val attemptResult = downloadAndVerifyOnce(context, info, temp, target, cancelToken, onProgress)) {
                is DownloadAttemptResult.Done -> return attemptResult.result
                is DownloadAttemptResult.RetryableFailure -> {
                    lastFailure = attemptResult.failure
                    if (attempt >= DOWNLOAD_MAX_ATTEMPTS) return attemptResult.failure
                    if (!sleepBeforeRetry(cancelToken)) return DownloadResult.Canceled
                }
            }
        }
        return lastFailure ?: DownloadResult.Failure("下载更新失败，请稍后重试")
    }

    private fun downloadAndVerifyOnce(
        context: Context,
        info: ReleaseInfo,
        temp: File,
        target: File,
        cancelToken: DownloadCancelToken,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): DownloadAttemptResult {
        var connection: HttpURLConnection? = null
        try {
            connection = AppNetworkProxy.openHttpConnection(context, info.apkDownloadUrl)
            cancelToken.attach(connection)
            connection.apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = DOWNLOAD_READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "ELMOSpace-Android")
                connect()
            }
            if (connection.responseCode !in 200..299) {
                temp.delete()
                return DownloadAttemptResult.RetryableFailure(
                    DownloadResult.Failure("连接下载服务器失败，正在重试")
                )
            }
            val total = connection.contentLengthLong.takeIf { it > 0L } ?: info.apkSize
            var downloaded = 0L
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        if (cancelToken.isCanceled()) {
                            temp.delete()
                            return DownloadAttemptResult.Done(DownloadResult.Canceled)
                        }
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
            }
            val actualSha256 = sha256(temp)
            if (!actualSha256.equals(info.sha256, ignoreCase = true)) {
                temp.delete()
                return DownloadAttemptResult.Done(
                    DownloadResult.Failure("安装包校验失败，请稍后重试")
                )
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            if (info.reinstall && !isInstalledVersionArchive(context, target)) {
                target.delete()
                return DownloadAttemptResult.Done(
                    DownloadResult.Failure("安装包与当前安装版本不一致，已停止重新安装")
                )
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                target
            )
            return DownloadAttemptResult.Done(DownloadResult.Success(target, uri))
        } catch (_: SocketTimeoutException) {
            temp.delete()
            target.delete()
            if (cancelToken.isCanceled()) return DownloadAttemptResult.Done(DownloadResult.Canceled)
            return DownloadAttemptResult.RetryableFailure(
                DownloadResult.Failure("下载超时，请检查网络或切换下载方式")
            )
        } catch (error: Exception) {
            temp.delete()
            target.delete()
            if (cancelToken.isCanceled()) return DownloadAttemptResult.Done(DownloadResult.Canceled)
            return DownloadAttemptResult.RetryableFailure(
                DownloadResult.Failure(error.message ?: "下载更新失败，请稍后重试")
            )
        } finally {
            connection?.disconnect()
            cancelToken.detach(connection)
        }
    }

    private fun sleepBeforeRetry(cancelToken: DownloadCancelToken): Boolean {
        var elapsed = 0L
        while (elapsed < DOWNLOAD_RETRY_DELAY_MS) {
            if (cancelToken.isCanceled()) return false
            Thread.sleep(250L)
            elapsed += 250L
        }
        return !cancelToken.isCanceled()
    }

    fun clearCachedUpdates(context: Context) {
        File(context.cacheDir, UPDATE_CACHE_DIR).deleteRecursively()
    }

    @Suppress("DEPRECATION")
    private fun isInstalledVersionArchive(context: Context, apk: File): Boolean {
        val manager = context.packageManager
        val installed = manager.getPackageInfo(context.packageName, 0)
        val candidate = manager.getPackageArchiveInfo(apk.absolutePath, 0) ?: return false
        return candidate.packageName == installed.packageName && candidate.versionName == installed.versionName &&
            candidate.longVersionCode == installed.longVersionCode
    }

    private fun httpGet(
        context: Context,
        url: String,
        missingAllowed: Boolean = false,
        requestTimeoutMs: Int? = null
    ): String? {
        val connection = AppNetworkProxy.openHttpConnection(context, url).apply {
            connectTimeout = requestTimeoutMs ?: CONNECT_TIMEOUT_MS
            readTimeout = requestTimeoutMs ?: READ_TIMEOUT_MS
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "ELMOSpace-Android")
        }
        try {
            connection.connect()
            if (missingAllowed && connection.responseCode == 404) return null
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("检查更新失败，请检查网络后重试")
            }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun findApkAsset(assets: JSONArray?, matches: (JSONObject) -> Boolean = { true }): JSONObject? {
        if (assets == null) return null
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            val name = asset.optString("name")
            if (name.endsWith(".apk", ignoreCase = true) && matches(asset)) return asset
        }
        return null
    }

    private fun parseVersionCode(body: String): Int {
        Regex("""\|\s*版本号\s*\|\s*`?(\d+)`?\s*\|""")
            .find(body)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?.let { return it }
        Regex("""versionCode\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(body)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?.let { return it }
        return 0
    }

    private fun parseVersionName(json: JSONObject, body: String): String {
        Regex("""\|\s*应用程序版本\s*\|\s*`?([^`|\s]+)`?\s*\|""")
            .find(body)
            ?.groupValues
            ?.getOrNull(1)
            ?.let { return "V$it" }
        Regex("""V\d+\.\d+\.\d+""")
            .find(json.optString("tag_name") + " " + json.optString("name"))
            ?.value
            ?.let { return it }
        return json.optString("tag_name").ifBlank { "未知版本" }
    }

    private fun parseSha256FromDigest(digest: String): String? {
        val value = digest.trim()
        if (!value.startsWith("sha256:", ignoreCase = true)) return null
        return value.substringAfter(':').takeIf { isSha256(it) }
    }

    private fun parseSha256FromBody(body: String): String? {
        Regex("""SHA256\s*\|\s*`?([A-Fa-f0-9]{64})`?""")
            .find(body)
            ?.groupValues
            ?.getOrNull(1)
            ?.let { return it }
        Regex("""sha256\s*[:=]\s*([A-Fa-f0-9]{64})""", RegexOption.IGNORE_CASE)
            .find(body)
            ?.groupValues
            ?.getOrNull(1)
            ?.let { return it }
        return null
    }

    private fun parseChangelog(body: String): String {
        val start = body.indexOf("## 三、更新日志")
        if (start < 0) return "暂无更新日志。"
        val afterTitle = body.indexOf('\n', start).takeIf { it >= 0 } ?: return "暂无更新日志。"
        val endMarkers = listOf("\n---", "\n## 四、开发者留信")
        val end = endMarkers
            .map { marker -> body.indexOf(marker, afterTitle).takeIf { it >= 0 } ?: body.length }
            .minOrNull() ?: body.length
        return body.substring(afterTitle, end).trim().ifBlank { "暂无更新日志。" }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun isSha256(value: String) = value.matches(Regex("[A-Fa-f0-9]{64}"))

    private fun currentVersionCode(context: Context): Long {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }
    }

    data class ReleaseInfo(
        val versionCode: Int,
        val versionName: String,
        val title: String,
        val publishedAt: String,
        val releaseUrl: String,
        val apkName: String,
        val apkSize: Long,
        val apkDownloadUrl: String,
        val sha256: String,
        val changelog: String,
        val reinstall: Boolean = false
    )

    sealed class CheckResult {
        data object UpToDate : CheckResult()
        data object NoApk : CheckResult()
        data object MissingChecksum : CheckResult()
        data class UpdateAvailable(val info: ReleaseInfo) : CheckResult()
    }

    sealed class DownloadResult {
        data class Success(val file: File, val uri: Uri) : DownloadResult()
        data class Failure(val message: String) : DownloadResult()
        data object Canceled : DownloadResult()
    }

    class DownloadCancelToken {
        private val canceled = AtomicBoolean(false)
        @Volatile
        private var connection: HttpURLConnection? = null

        fun cancel() {
            canceled.set(true)
            connection?.disconnect()
        }

        fun isCanceled(): Boolean = canceled.get()

        internal fun attach(connection: HttpURLConnection?) {
            this.connection = connection
            if (isCanceled()) connection?.disconnect()
        }

        internal fun detach(connection: HttpURLConnection?) {
            if (this.connection === connection) {
                this.connection = null
            }
        }
    }

    private sealed class DownloadAttemptResult {
        data class Done(val result: DownloadResult) : DownloadAttemptResult()
        data class RetryableFailure(val failure: DownloadResult.Failure) : DownloadAttemptResult()
    }
}

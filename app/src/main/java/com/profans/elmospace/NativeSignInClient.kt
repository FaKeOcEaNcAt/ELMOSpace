package com.profans.elmospace

import android.content.Context
import com.profans.elmospace.WebConstants.MEMBER_INFO_URL
import com.profans.elmospace.WebConstants.SIGN_IN_URL
import com.profans.elmospace.WebConstants.SIGN_STATUS_URL
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import org.json.JSONObject

object NativeSignInClient {
    sealed class Result {
        data object AlreadySigned : Result()
        data class AlreadySignedWithScore(val score: String) : Result()
        data object NothingToClaim : Result()
        data object LoginInvalid : Result()
        data object InterfaceUnavailable : Result()
        data class SignedWithScore(val score: String) : Result()
        data object SignedWithoutScore : Result()
    }

    private data class ApiResponse(val httpCode: Int, val body: JSONObject)

    private data class RewardTrack(val signed: Boolean, val claimable: Boolean)
    private data class SignRecord(val normal: RewardTrack, val limited: RewardTrack?, val score: String?) {
        fun confirms(before: SignRecord): Boolean =
            (!before.normal.claimable || normal.signed) &&
                (before.limited?.claimable != true || limited?.signed == true)
    }

    // Both callers run on worker threads. Re-read status after acquiring the lock.
    @Synchronized
    fun signIn(context: Context, session: String? = null): Result {
        val token = session ?: AppPreferences.getSignAuthToken(context)
        if (token.isBlank()) return Result.LoginInvalid

        val status = runCatching {
            request(context, SIGN_STATUS_URL, METHOD_POST, token, EMPTY_JSON_BODY)
        }.getOrElse { return Result.InterfaceUnavailable }
        if (status.isLoginInvalid()) return Result.LoginInvalid
        if (!status.isSuccess()) return Result.InterfaceUnavailable

        val before = status.signRecord() ?: return Result.InterfaceUnavailable
        if (!before.normal.claimable && before.limited?.claimable != true) {
            if (!before.normal.signed && before.limited?.signed != true) return Result.NothingToClaim
            return alreadySigned(context, token, before)
        }

        val sign = runCatching {
            request(context, SIGN_IN_URL, METHOD_POST, token, EMPTY_JSON_BODY)
        }.getOrNull()
        if (sign?.isLoginInvalid() == true) return Result.LoginInvalid

        // A timeout can happen after the server commits the claim. Recheck before reporting a result.
        val statusAfter = runCatching {
            request(context, SIGN_STATUS_URL, METHOD_POST, token, EMPTY_JSON_BODY)
        }.getOrElse { return Result.InterfaceUnavailable }
        if (statusAfter.isLoginInvalid()) return Result.LoginInvalid
        if (!statusAfter.isSuccess()) return Result.InterfaceUnavailable
        val after = statusAfter.signRecord() ?: return Result.InterfaceUnavailable
        if (!after.confirms(before)) return Result.InterfaceUnavailable
        if (sign?.isSuccess() != true) return alreadySigned(context, token, after)

        val score = after.score ?: fetchScore(context, token)
        return if (score.isNullOrBlank()) {
            Result.SignedWithoutScore
        } else {
            Result.SignedWithScore(score)
        }
    }

    private fun alreadySigned(context: Context, token: String, record: SignRecord): Result =
        (record.score ?: fetchScore(context, token))?.let { Result.AlreadySignedWithScore(it) }
            ?: Result.AlreadySigned

    private fun ApiResponse.signRecord(): SignRecord? {
        val data = body.optJSONObject("data") ?: return null
        val normal = (data.optJSONObject("normal") ?: data).rewardTrack() ?: return null
        val limited = if (data.isNull("limited")) null else {
            val entry = data.optJSONObject("limited") ?: return null
            if (!entry.has("detail")) {
                entry.rewardTrack() ?: return null
            } else if (entry.isNull("detail")) {
                null
            } else {
                entry.optJSONObject("detail")?.rewardTrack() ?: return null
            }
        }
        return SignRecord(normal, limited, data.opt("score")?.toString()?.toLongOrNull()?.toString())
    }

    private fun JSONObject.rewardTrack(): RewardTrack? {
        val signed = opt("today_signed") as? Boolean ?: return null
        val days = optJSONArray("days") ?: return null
        val count = opt("signed_count")?.toString()?.toIntOrNull() ?: return null
        val total = opt("total_days")?.toString()?.toIntOrNull() ?: return null
        if (count < 0 || total < 0) return null
        return RewardTrack(signed, !signed && minOf(count, total) < days.length())
    }

    private fun fetchScore(context: Context, token: String): String? {
        val response = runCatching {
            request(context, MEMBER_INFO_URL, METHOD_POST, token, EMPTY_JSON_BODY)
        }.getOrNull() ?: return null
        if (!response.isSuccess()) return null

        val user = response.body.optJSONObject("data")?.optJSONObject("user")
            ?: return null
        return user.opt("score")?.toString()?.toLongOrNull()?.toString()
    }

    private fun request(
        context: Context,
        url: String,
        method: String,
        token: String,
        body: String? = null
    ): ApiResponse {
        val connection = AppNetworkProxy.openHttpConnection(context, url).apply {
            requestMethod = method
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", token)
            doInput = true
            if (body != null) doOutput = true
        }

        try {
            if (body != null) {
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body)
                }
            }

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val bodyJson = if (responseText.trimStart().startsWith("{")) {
                JSONObject(responseText)
            } else {
                JSONObject()
            }
            return ApiResponse(responseCode, bodyJson)
        } finally {
            connection.disconnect()
        }
    }

    private fun ApiResponse.isSuccess() = httpCode in 200..299 && body.optString("Code") == "0"

    private fun ApiResponse.isLoginInvalid(): Boolean {
        if (httpCode == HTTP_UNAUTHORIZED || httpCode == HTTP_FORBIDDEN) return true
        if (body.optString("Code") in LOGIN_INVALID_CODES) return true
        return body.optString("Message").contains("登录")
    }

    private val LOGIN_INVALID_CODES = setOf("10004", "30018", "401", "403")
    private const val METHOD_POST = "POST"
    private const val EMPTY_JSON_BODY = "{}"
    private const val HTTP_UNAUTHORIZED = 401
    private const val HTTP_FORBIDDEN = 403
    private const val TIMEOUT_MS = 15_000
}

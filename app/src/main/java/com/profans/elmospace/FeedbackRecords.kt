package com.profans.elmospace

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

internal val feedbackStatuses = listOf("待处理", "处理中", "已处理")
internal data class FeedbackReply(val time: Long, val status: String, val reply: String)
internal data class FeedbackReceipt(
    val id: String, val token: String, val title: String, val created: Long, val expires: Long,
    val status: String? = null, val fixVersion: String = "", val replies: List<FeedbackReply> = emptyList(),
    val nextQuery: Long = 0
) {
    val completed: Boolean get() = status == feedbackStatuses.last()
    fun canQuery(now: Long) = expires > now && !completed && nextQuery <= now
    val privateUrl: String get() = "https://$FEEDBACK_HOST/receipt/$id#$token"
    override fun toString(): String = "FeedbackReceipt(redacted)"
}

internal class FeedbackRecordStore(context: Context) {
    private val directory = File(context.noBackupFilesDir, "pfsw_receipts")

    fun all(now: Long = feedbackNow()): List<FeedbackReceipt> =
        directory.listFiles().orEmpty().map { it.name.substringBeforeLast(".new").substringBeforeLast(".bak") }
            .filter { it.endsWith(".enc") }.distinct().mapNotNull { file ->
                val id = file.removeSuffix(".enc")
                if (validFeedbackId(id)) get(id, now) else null
            }.sortedByDescending { it.created }

    fun get(id: String, now: Long = feedbackNow()): FeedbackReceipt? {
        val file = file(id)
        val bytes = try {
            file.openRead().use { readFeedbackBytes(it, MIB) }
        } catch (_: FileNotFoundException) { return null }
        require(bytes.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(binding(id))
        val json = JSONObject(cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8))
        val expires = json.getLong("expires")
        if (expires <= now) {
            file.delete()
            return null
        }
        val token = json.getString("token")
        require(validFeedbackToken(token))
        return FeedbackReceipt(id, token, json.getString("title"), json.getLong("created"), expires,
            json.optString("status").takeIf { it in feedbackStatuses }, json.optString("fixVersion"),
            json.getJSONArray("replies").objects().map {
                FeedbackReply(it.getLong("time"), it.getString("status"), it.getString("reply"))
            }, json.optLong("nextQuery"))
    }

    fun save(record: FeedbackReceipt) {
        require(validFeedbackToken(record.token))
        val replies = JSONArray().apply {
            record.replies.forEach { put(JSONObject().put("time", it.time).put("status", it.status).put("reply", it.reply)) }
        }
        val payload = JSONObject().put("token", record.token).put("title", record.title)
            .put("created", record.created).put("expires", record.expires).put("status", record.status)
            .put("fixVersion", record.fixVersion).put("replies", replies).put("nextQuery", record.nextQuery)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        cipher.updateAAD(binding(record.id))
        val encrypted = cipher.iv + cipher.doFinal(payload.toString().toByteArray(Charsets.UTF_8))
        check(directory.isDirectory || directory.mkdirs())
        val file = file(record.id)
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    fun remove(id: String) = file(id).delete()

    private fun file(id: String): AtomicFile {
        require(validFeedbackId(id))
        return AtomicFile(File(directory, "$id.enc"))
    }

    private fun binding(id: String) = "elmospace:pfsw:receipt:$id".toByteArray(Charsets.UTF_8)

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }

    private companion object { const val KEY_ALIAS = "elmospace.pfsw.receipts.aes.v1" }
}

internal data class FeedbackReceiptResult(val record: FeedbackReceipt?, val message: String? = null)

internal object FeedbackWork {
    val io = Executors.newSingleThreadExecutor()
    val schemaIo = Executors.newSingleThreadExecutor()
    lateinit var api: PfswFeedback
        private set

    fun initialize(context: Context) {
        api = PfswFeedback(context.applicationContext)
    }

    fun refresh(
        store: FeedbackRecordStore, record: FeedbackReceipt, client: PfswFeedback = api
    ): FeedbackReceiptResult {
        val now = feedbackNow()
        val current = store.get(record.id, now) ?: return FeedbackReceiptResult(null, "反馈已到期或不在本机。")
        if (current.completed) return FeedbackReceiptResult(current)
        if (!current.canQuery(now)) return FeedbackReceiptResult(current, "已显示最近结果，每分钟最多查询一次。")
        val pending = current.copy(nextQuery = now + 60)
        store.save(pending)
        return try {
            val latest = client.receipt(pending)
            if (latest.expires <= feedbackNow()) {
                store.remove(record.id)
                FeedbackReceiptResult(null, "反馈已到期。")
            } else {
                try {
                    store.save(latest)
                    FeedbackReceiptResult(latest)
                } catch (_: Exception) {
                    FeedbackReceiptResult(latest, "已取得回复，但无法保存到本机。")
                }
            }
        } catch (error: FeedbackHttpError) {
            val cooling = if (error.status == 429) pending.copy(nextQuery =
                maxOf(pending.nextQuery, now + (error.retrySeconds ?: 60))) else pending
            if (cooling != pending) runCatching { store.save(cooling) }
            FeedbackReceiptResult(cooling, if (error.status == 404) "回执链接无效或记录已到期。"
                else "暂时无法更新回执，已保留上次结果。")
        } catch (_: Exception) {
            FeedbackReceiptResult(pending, "无法读取最新回执，已保留上次结果。")
        }
    }
}

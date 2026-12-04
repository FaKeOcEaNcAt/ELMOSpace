package com.profans.elmospace

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray

internal object HistoryProtection {
    private const val ALIAS = "elmospace.history.aes.v1"
    private const val IV_LENGTH = 12

    fun seal(entry: BrowsingHistoryEntry): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        cipher.updateAAD(topicBinding(entry.topicId))
        return cipher.iv + cipher.doFinal(
            JSONArray(listOf(entry.title, entry.author, entry.url)).toString().toByteArray(Charsets.UTF_8)
        )
    }

    fun open(topicId: Long, payload: ByteArray): JSONArray {
        require(payload.size >= IV_LENGTH + 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, payload, 0, IV_LENGTH))
        cipher.updateAAD(topicBinding(topicId))
        return JSONArray(cipher.doFinal(payload, IV_LENGTH, payload.size - IV_LENGTH).toString(Charsets.UTF_8))
    }

    private fun topicBinding(topicId: Long): ByteArray = ByteBuffer.allocate(8).putLong(topicId).array()

    private var cachedKey: SecretKey? = null

    @Synchronized
    private fun key(create: Boolean): SecretKey {
        cachedKey?.let { return it }
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(ALIAS, null) as? SecretKey
        return (existing ?: run {
            check(create) { "History key unavailable" }
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build())
            }.generateKey()
        }).also { cachedKey = it }
    }
}

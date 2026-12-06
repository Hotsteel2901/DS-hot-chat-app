// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class OpenAiTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val accountId: String,
    val email: String = "",
) {
    override fun toString(): String = "OpenAiTokens(<redacted>)"
}

interface OpenAiTokenStore {
    fun load(): OpenAiTokens?
    fun save(tokens: OpenAiTokens)
    fun clear()
}

/** OAuth 令牌由 Android Keystore 加密，且不参与系统备份或会话导出。由认证管理器串行调用。 */
class EncryptedOpenAiTokenStore(context: Context) : OpenAiTokenStore {
    private val file = AtomicFile(File(context.noBackupFilesDir, "openai_oauth.enc"))
    private val json = Json { ignoreUnknownKeys = true }
    private val alias = "deepseek_hot_openai_oauth"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    override fun load(): OpenAiTokens? {
        if (!file.baseFile.exists()) return null
        val bytes = file.openRead().use { it.readBytes() }
        require(bytes.size > 12) { "OAuth 凭据文件损坏，请重新登录" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        val plain = cipher.doFinal(bytes, 12, bytes.size - 12)
        return json.decodeFromString<OpenAiTokens>(plain.toString(Charsets.UTF_8))
    }

    override fun save(tokens: OpenAiTokens) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(json.encodeToString(OpenAiTokens.serializer(), tokens).toByteArray(Charsets.UTF_8))
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    override fun clear() = file.delete()
}

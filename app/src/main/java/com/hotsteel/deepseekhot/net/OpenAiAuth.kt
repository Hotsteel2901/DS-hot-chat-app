// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.net

import com.hotsteel.deepseekhot.data.OpenAiTokens
import com.hotsteel.deepseekhot.data.OpenAiTokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OpenAiDeviceCode(
    val userCode: String,
    val verificationUrl: String,
    internal val deviceAuthId: String,
    internal val intervalMs: Long,
) {
    override fun toString(): String = "OpenAiDeviceCode(<redacted>)"
}

/** OpenAI Codex 设备码流程；端点及 public client id 与 openai/codex 的实现一致。 */
class OpenAiOAuthClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .build(),
    private val issuer: String = "https://auth.openai.com",
) {
    suspend fun begin(): OpenAiDeviceCode {
        val o = post("/api/accounts/deviceauth/usercode", JSONObject().put("client_id", CLIENT_ID).body())
        return OpenAiDeviceCode(
            userCode = o.string("user_code").ifBlank { o.string("usercode") }.ifBlank {
                throw ApiException("OpenAI 未返回设备验证码")
            },
            verificationUrl = "$issuer/codex/device",
            deviceAuthId = o.required("device_auth_id"),
            intervalMs = (o.string("interval").toLongOrNull() ?: 5L).coerceIn(1, 60) * 1_000,
        )
    }

    suspend fun complete(code: OpenAiDeviceCode): OpenAiTokens {
        return withTimeoutOrNull(15 * 60 * 1_000L) {
            var authorization: JSONObject? = null
            while (authorization == null) {
                delay(code.intervalMs)
                val (status, text) = request(
                    "/api/accounts/deviceauth/token",
                    JSONObject().put("device_auth_id", code.deviceAuthId).put("user_code", code.userCode).body(),
                )
                when (status) {
                    in 200..299 -> authorization = JSONObject(text)
                    403, 404 -> Unit // OpenAI 的 authorization_pending 状态
                    else -> throw authError(status, text)
                }
            }
            val result = post(
                "/oauth/token",
                FormBody.Builder()
                    .add("grant_type", "authorization_code")
                    .add("client_id", CLIENT_ID)
                    .add("code", authorization.required("authorization_code"))
                    .add("code_verifier", authorization.required("code_verifier"))
                    .add("redirect_uri", "$issuer/deviceauth/callback")
                    .build(),
            )
            parseTokens(result)
        } ?: throw ApiException("登录验证码已过期，请重新登录")
    }

    suspend fun refresh(old: OpenAiTokens): OpenAiTokens {
        val o = post(
            "/oauth/token",
            FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("client_id", CLIENT_ID)
                .add("refresh_token", old.refreshToken)
                .build(),
        )
        return parseTokens(o, old)
    }

    private suspend fun post(path: String, body: RequestBody): JSONObject {
        val (status, text) = request(path, body)
        if (status !in 200..299) throw authError(status, text)
        return JSONObject(text)
    }

    private suspend fun request(path: String, body: RequestBody): Pair<Int, String> =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(Request.Builder().url("$issuer$path").post(body).build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use { it.code to it.body?.string().orEmpty() } }
                    continuation.resumeWith(result)
                }
            })
        }

    private fun authError(status: Int, text: String): ApiException {
        val code = runCatching { JSONObject(text).string("error") }.getOrDefault("")
        val message = when {
            code == "invalid_grant" || status == 401 -> "OpenAI 登录已失效，请退出后重新登录"
            status == 429 -> "OpenAI 登录请求过于频繁，请稍后重试"
            else -> "OpenAI 授权失败（HTTP $status），请检查账号的 Codex 权限及设备码登录设置"
        }
        // 不把可能含令牌的授权响应体放入日志或 UI。
        return ApiException(message, status)
    }

    companion object {
        const val CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann"

        internal fun parseTokens(o: JSONObject, previous: OpenAiTokens? = null, now: Long = System.currentTimeMillis()): OpenAiTokens {
            val access = o.required("access_token")
            val accessClaims = claims(access)
            val idClaims = claims(o.string("id_token"))
            val account = idClaims.optJSONObject("https://api.openai.com/auth")?.string("chatgpt_account_id")
                ?.takeIf { it.isNotBlank() }
                ?: accessClaims.optJSONObject("https://api.openai.com/auth")?.string("chatgpt_account_id")?.takeIf { it.isNotBlank() }
                ?: previous?.accountId
                ?: throw ApiException("OpenAI 未返回 ChatGPT 账号信息，请重新登录")
            val refresh = o.string("refresh_token").ifBlank { previous?.refreshToken.orEmpty() }
            if (refresh.isBlank()) throw ApiException("OpenAI 未返回刷新令牌，请重新登录")
            val expiresIn = o.optLong("expires_in", 0)
            val expiresAt = if (expiresIn > 0) now + expiresIn * 1_000 else accessClaims.optLong("exp", 0) * 1_000
            if (expiresAt <= now) throw ApiException("OpenAI 返回的令牌已过期，请重新登录")
            return OpenAiTokens(access, refresh, expiresAt, account, idClaims.string("email").ifBlank { previous?.email.orEmpty() })
        }

        // JWT 仅用于读取来自 TLS 令牌端点的过期时间及账号元数据，不作为本地授权判定。
        private fun claims(token: String): JSONObject = runCatching {
            JSONObject(String(Base64.getUrlDecoder().decode(token.split('.')[1]), Charsets.UTF_8))
        }.getOrElse { JSONObject() }

        private fun JSONObject.string(key: String): String = if (isNull(key)) "" else optString(key)
        private fun JSONObject.required(key: String): String =
            string(key).takeIf { it.isNotBlank() } ?: throw ApiException("OpenAI 授权响应缺少 $key")
        private fun JSONObject.body(): RequestBody = toString().toRequestBody("application/json".toMediaType())
    }
}

/** 串行刷新与退出，避免并发请求重复消费 refresh_token 或退出后恢复凭据。 */
class OpenAiAuth(
    private val store: OpenAiTokenStore,
    val oauth: OpenAiOAuthClient = OpenAiOAuthClient(),
) {
    private val mutex = Mutex()
    private var tokens: OpenAiTokens? = null
    private var loaded = false
    private val _account = MutableStateFlow<String?>(null)
    val account = _account.asStateFlow()

    suspend fun restore() = mutex.withLock { load() }

    private suspend fun load() {
        if (loaded) return
        tokens = withContext(Dispatchers.IO) { store.load() }
        loaded = true
        _account.value = tokens?.let { it.email.ifBlank { "ChatGPT 账号" } }
    }

    suspend fun signIn(value: OpenAiTokens) = mutex.withLock {
        withContext(Dispatchers.IO) { store.save(value) }
        tokens = value
        loaded = true
        _account.value = value.email.ifBlank { "ChatGPT 账号" }
    }

    suspend fun credentials(rejectedAccessToken: String? = null): OpenAiTokens = mutex.withLock {
        load()
        val old = tokens ?: throw ApiException("请先在设置中登录 OpenAI")
        val forceRefresh = rejectedAccessToken != null && rejectedAccessToken == old.accessToken
        if (!forceRefresh && old.expiresAt > System.currentTimeMillis() + 60_000) return@withLock old
        val next = oauth.refresh(old)
        withContext(Dispatchers.IO) { store.save(next) }
        tokens = next
        _account.value = next.email.ifBlank { "ChatGPT 账号" }
        next
    }

    suspend fun signOut() = mutex.withLock {
        withContext(Dispatchers.IO) { store.clear() }
        tokens = null
        loaded = true
        _account.value = null
    }
}

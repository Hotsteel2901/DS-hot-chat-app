// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.net

import com.hotsteel.deepseekhot.data.AppSettings
import com.hotsteel.deepseekhot.data.AuthMode
import com.hotsteel.deepseekhot.data.OpenAiTokens
import com.hotsteel.deepseekhot.data.Attachment
import com.hotsteel.deepseekhot.data.GeneratedImageStore
import com.hotsteel.deepseekhot.data.Balance
import com.hotsteel.deepseekhot.data.BalanceInfo
import com.hotsteel.deepseekhot.data.ModelInfo
import com.hotsteel.deepseekhot.data.Protocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Callback
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

class ApiException(message: String, val status: Int = 0) : Exception(message)

data class Sse(val event: String?, val data: String)

class ApiClient(private val openAiAuth: OpenAiAuth? = null) {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor { chain ->
            // OpenCode 明确要求客户端自报身份，而不是 okhttp/4.12.0 这类通用库名
            val req = chain.request()
            chain.proceed(
                if (req.header("User-Agent") == null) {
                    req.newBuilder().header("User-Agent", OpencodeSession.USER_AGENT).build()
                } else req
            )
        }
        .build()

    @Volatile
    private var activeCall: Call? = null

    @Volatile
    private var activeTtsSocket: WebSocket? = null

    @Volatile
    private var activeTtsCall: Call? = null

    fun stop() {
        runCatching { activeCall?.cancel() }
        activeCall = null
    }

    fun stopTts() {
        runCatching { activeTtsSocket?.close(1000, "stopped") }
        runCatching { activeTtsSocket?.cancel() }
        activeTtsSocket = null
        runCatching { activeTtsCall?.cancel() }
        activeTtsCall = null
    }

    fun headers(
        settings: AppSettings,
        beta: Boolean = false,
        conversationId: String? = null,
        oauthTokens: OpenAiTokens? = null,
    ): Map<String, String> = buildMap {
        if (settings.authMode == AuthMode.OPENAI_OAUTH) {
            val tokens = requireNotNull(oauthTokens) { "OpenAI OAuth 凭据尚未加载" }
            put("Authorization", "Bearer ${tokens.accessToken}")
            put("ChatGPT-Account-Id", tokens.accountId)
            put("originator", "codex_cli_rs")
            put("Accept", "application/json")
            return@buildMap
        }
        when (settings.protocol) {
            Protocol.ANTHROPIC -> {
                put("x-api-key", settings.apiKey)
                if (beta) put("anthropic-beta", "files-api-2025-04-14")
            }

            else -> put("Authorization", "Bearer ${settings.apiKey}")
        }
        put("Accept", "application/json")
        putAll(OpencodeSession.headers(settings, conversationId))
    }

    suspend fun authorizedHeaders(settings: AppSettings, conversationId: String? = null): Map<String, String> =
        headers(
            settings,
            beta = settings.protocol == Protocol.ANTHROPIC,
            conversationId = conversationId,
            oauthTokens = if (settings.authMode == AuthMode.OPENAI_OAUTH) {
                requireNotNull(openAiAuth).credentials()
            } else null,
        )

    /** 只在服务器拒绝鉴权且尚未交付任何 SSE 时重试一次，避免重复生成。 */
    fun chatStream(settings: AppSettings, conversationId: String, payload: String): Flow<Sse> = flow {
        val url = Endpoints.chat(settings)
        val authHeaders = authorizedHeaders(settings, conversationId)
        var received = false
        try {
            stream(url, authHeaders, payload).collect {
                received = true
                emit(it)
            }
        } catch (e: ApiException) {
            if (settings.authMode != AuthMode.OPENAI_OAUTH || e.status != 401 || received) throw e
            val rejected = authHeaders.getValue("Authorization").removePrefix("Bearer ")
            val fresh = requireNotNull(openAiAuth).credentials(rejected)
            emitAll(stream(url, headers(settings, conversationId = conversationId, oauthTokens = fresh), payload))
        }
    }

    private fun errorMessage(body: String, status: Int): String {
        val fallback = "HTTP $status"
        if (body.isBlank()) return fallback
        return runCatching {
            val obj = JSONObject(body)
            obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
                ?: body.take(400)
        }.getOrElse { body.take(400).ifBlank { fallback } }
    }

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw ApiException(errorMessage(text, resp.code), resp.code)
            return text
        }
    }

    suspend fun listModels(settings: AppSettings): List<ModelInfo> = withContext(Dispatchers.IO) {
        val authHeaders = authorizedHeaders(settings)
        val req = Request.Builder()
            .url(Endpoints.models(settings))
            .get()
            .apply { authHeaders.forEach { (k, v) -> addHeader(k, v) } }
            .build()
        val text = try {
            execute(req)
        } catch (e: ApiException) {
            if (settings.authMode != AuthMode.OPENAI_OAUTH || e.status != 401) throw e
            val rejected = authHeaders.getValue("Authorization").removePrefix("Bearer ")
            val fresh = requireNotNull(openAiAuth).credentials(rejected)
            execute(req.newBuilder().apply {
                headers(settings, oauthTokens = fresh).forEach { (k, v) -> header(k, v) }
            }.build())
        }
        val gateway = Gateways.of(settings)
        if (gateway.isOpenAi) return@withContext OpenAiRequests.models(JSONObject(text), gateway.isCodex)
        val arr = JSONObject(text).optJSONArray("data") ?: JSONArray()
        val result = mutableListOf<ModelInfo>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isBlank()) continue
            val effort = o.optJSONObject("effort")
            val levels = mutableListOf<String>()
            val levelsArr = effort?.optJSONArray("supported_levels")
            if (levelsArr != null) {
                for (j in 0 until levelsArr.length()) {
                    val lv = levelsArr.optString(j)
                    if (lv.isNotBlank()) levels.add(lv)
                }
            }
            val modalities = mutableListOf<String>()
            val modArr = o.optJSONArray("input_modalities")
            if (modArr != null) {
                for (j in 0 until modArr.length()) modalities.add(modArr.optString(j))
            }
            result.add(
                ModelInfo(
                    id = id,
                    name = o.optString("name").ifBlank { id },
                    contextWindow = o.optInt("context_window").takeIf { it > 0 },
                    maxOutput = o.optInt("max_output_tokens").takeIf { it > 0 },
                    efforts = levels,
                    defaultEffort = effort?.optString("default_level")?.takeIf { it.isNotBlank() },
                    imageInput = modalities.contains("image"),
                )
            )
        }
        result
    }

    suspend fun generateImages(settings: AppSettings, prompt: String, images: List<Attachment>): JSONObject =
        withContext(Dispatchers.IO) {
            val gateway = Gateways.of(settings)
            require(gateway.isOpenAi) { "当前服务不支持 GPT 生图" }
            val model = ModelCapabilities.effectiveImageModel(settings)
            require(ModelCapabilities.isImageModel(model)) { "请选择有效的 GPT Image 模型" }
            val editing = images.isNotEmpty()
            val url = "${gateway.base}/images/${if (editing) "edits" else "generations"}"
            val body = if (editing && !gateway.isCodex) {
                val partName = if (images.size == 1) "image" else "image[]"
                MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("model", model)
                    .addFormDataPart("prompt", prompt)
                    .addFormDataPart("n", "1")
                    .apply {
                        if (settings.imageSize != "auto") addFormDataPart("size", settings.imageSize)
                        if (settings.imageQuality != "auto") addFormDataPart("quality", settings.imageQuality)
                        images.forEach { image ->
                            val file = File(requireNotNull(image.localPath) { "输入图片已丢失，请重新选择" })
                            require(file.isFile && file.length() in 1..20L * 1024 * 1024) { "单张输入图片须小于 20 MB" }
                            addFormDataPart(partName, file.name, file.asRequestBody(image.mime.toMediaType()))
                        }
                    }.build()
            } else {
                JSONObject().put("model", model).put("prompt", prompt).put("n", 1)
                    .apply {
                        if (settings.imageSize != "auto") put("size", settings.imageSize)
                        if (settings.imageQuality != "auto") put("quality", settings.imageQuality)
                        if (editing) put("images", JSONArray().apply {
                            images.forEach { image ->
                                val data = GeneratedImageStore.dataUrl(File(requireNotNull(image.localPath)), image.mime)
                                put(JSONObject().put("image_url", data))
                            }
                        })
                    }.toString().toRequestBody(jsonMedia)
            }
            val authHeaders = authorizedHeaders(settings)
            val request = Request.Builder().url(url).post(body).apply {
                authHeaders.forEach { (key, value) -> header(key, value) }
            }.build()
            val text = try {
                executeImage(request)
            } catch (e: ApiException) {
                if (settings.authMode != AuthMode.OPENAI_OAUTH || e.status != 401) throw e
                val rejected = authHeaders.getValue("Authorization").removePrefix("Bearer ")
                val fresh = requireNotNull(openAiAuth).credentials(rejected)
                executeImage(request.newBuilder().apply {
                    headers(settings, oauthTokens = fresh).forEach { (key, value) -> header(key, value) }
                }.build())
            }
            JSONObject(text)
        }

    private suspend fun executeImage(request: Request): String {
        val call = client.newBuilder().readTimeout(5, TimeUnit.MINUTES).callTimeout(5, TimeUnit.MINUTES)
            .build().newCall(request)
        activeCall = call
        try {
            return suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
                    override fun onResponse(call: Call, response: Response) {
                        continuation.resumeWith(runCatching {
                            response.use {
                                val text = it.body?.string().orEmpty()
                                if (!it.isSuccessful) throw ApiException(errorMessage(text, it.code), it.code)
                                text
                            }
                        })
                    }
                })
            }
        } finally {
            if (activeCall === call) activeCall = null
        }
    }

    suspend fun balance(settings: AppSettings): Balance = withContext(Dispatchers.IO) {
        val url = Endpoints.balance(settings)
            ?: throw ApiException("当前服务不提供余额接口，请前往服务商控制台查看用量")
        val req = Request.Builder()
            .url(url)
            .get()
            .apply { headers(settings).forEach { (k, v) -> addHeader(k, v) } }
            .build()
        val o = JSONObject(execute(req))
        val infos = mutableListOf<BalanceInfo>()
        val arr = o.optJSONArray("balance_infos") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val b = arr.optJSONObject(i) ?: continue
            infos += BalanceInfo(
                currency = b.optString("currency", "CNY"),
                total = b.optString("total_balance", "0"),
                granted = b.optString("granted_balance", "0"),
                toppedUp = b.optString("topped_up_balance", "0"),
            )
        }
        Balance(available = o.optBoolean("is_available", false), infos = infos)
    }

    suspend fun uploadFile(
        settings: AppSettings,
        file: File,
        mime: String,
        purpose: String?,
    ): String = withContext(Dispatchers.IO) {
        val url = Endpoints.files(settings)
            ?: throw ApiException("当前网关不支持文件上传（Files API 由 DeepSeek 官方提供）")
        val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
        if (!purpose.isNullOrBlank()) builder.addFormDataPart("purpose", purpose)
        builder.addFormDataPart(
            "file",
            file.name,
            file.asRequestBody((mime.ifBlank { "application/octet-stream" }).toMediaType())
        )
        val req = Request.Builder()
            .url(url)
            .post(builder.build())
            .apply {
                headers(settings, beta = true).forEach { (k, v) -> addHeader(k, v) }
                header("Accept", "application/json")
            }
            .build()
        val text = execute(req)
        JSONObject(text).optString("id").ifBlank {
            throw ApiException("上传成功但未返回 file_id")
        }
    }

    /**
     * 严格遵循 DeepSeek 官方语音合成 WebSocket 协议：
     * - 连接 `wss://<host>/v1/tools/tts?voice_id=...&format=pcm&filter_markdown=true`
     * - 请求头携带 `Authorization: Bearer <API Key>`
     * - 逐段发送 `{"event":"text","text":"..."}`，末段后发送 `{"event":"finish_text"}`
     * - 实时将二进制 24kHz 16-bit mono PCM 帧回调给 AudioTrack 边下边播
     * - 等待 `{"event":"finish","code":"..."}` 正常收尾
     */
    suspend fun ttsStreamWebSocket(
        settings: AppSettings,
        chunks: List<String>,
        voice: String,
        onPcmChunk: (ByteArray) -> Boolean,
    ): Unit = withContext(Dispatchers.IO) {
        val httpUrl = Endpoints.voice(settings, "tts")
            ?: throw ApiException("当前网关不提供语音合成，请切换到 DeepSeek 官方接口")
        if (chunks.isEmpty()) throw ApiException("没有可朗读的文本内容")
        val wsBase = when {
            httpUrl.startsWith("https://") -> "wss://" + httpUrl.removePrefix("https://")
            httpUrl.startsWith("http://") -> "ws://" + httpUrl.removePrefix("http://")
            else -> httpUrl
        }
        val wsUrl = "$wsBase?voice_id=$voice&format=pcm&filter_markdown=true"
        val req = Request.Builder()
            .url(wsUrl)
            .header("Authorization", "Bearer ${settings.apiKey}")
            .build()

        val done = CompletableDeferred<Unit>()
        val ws = client.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    try {
                        for (chunk in chunks) {
                            if (done.isCompleted) return
                            val msg = JSONObject()
                                .put("event", "text")
                                .put("text", chunk)
                                .toString()
                            webSocket.send(msg)
                        }
                        webSocket.send(JSONObject().put("event", "finish_text").toString())
                    } catch (t: Throwable) {
                        if (!done.isCompleted) done.completeExceptionally(t)
                    }
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    if (done.isCompleted) return
                    val keepGoing = onPcmChunk(bytes.toByteArray())
                    if (!keepGoing) {
                        webSocket.close(1000, "cancelled")
                        if (!done.isCompleted) done.complete(Unit)
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
                    if (obj.optString("event") == "finish") {
                        val code = obj.optString("code", "success")
                        val message = obj.optString("message")
                        webSocket.close(1000, "done")
                        if (code == "success" || code.isBlank()) {
                            if (!done.isCompleted) done.complete(Unit)
                        } else {
                            val friendly = when (code) {
                                "invalid_input" -> "语音合成输入无效（请检查文本内容）"
                                "content_filter" -> "该段文本触发语音内容安全拦截"
                                "input_timeout" -> "语音合成连接超时，请重试"
                                else -> message.ifBlank { "语音合成服务异常（$code）" }
                            }
                            if (!done.isCompleted) done.completeExceptionally(ApiException(friendly))
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val code = response?.code ?: 0
                    val msg = response?.body?.string().orEmpty()
                    val ex = if (code > 0) ApiException(errorMessage(msg, code), code)
                    else ApiException(t.message ?: "语音 WebSocket 连接失败")
                    if (!done.isCompleted) done.completeExceptionally(ex)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (!done.isCompleted) done.complete(Unit)
                }
            }
        )
        activeTtsSocket = ws
        try {
            done.await()
        } finally {
            if (activeTtsSocket === ws) activeTtsSocket = null
            runCatching { ws.close(1000, "cleanup") }
        }
    }

    /**
     * HTTP 24kHz PCM 流式朗读回退通道（当网络代理不支持 WebSocket 时自动使用）：
     * 逐段请求 `POST /v1/tools/tts` (`format: "pcm"`)，边收边推入 AudioTrack，
     * 避免流式 WAV 头长度不规范导致 Android MediaPlayer 报错。
     */
    suspend fun ttsStreamHttpPcm(
        settings: AppSettings,
        chunks: List<String>,
        voice: String,
        onPcmChunk: (ByteArray) -> Boolean,
    ): Unit = withContext(Dispatchers.IO) {
        val url = Endpoints.voice(settings, "tts")
            ?: throw ApiException("当前网关不提供语音合成，请切换到 DeepSeek 官方接口")
        for (chunk in chunks) {
            val body = JSONObject()
                .put("text", chunk)
                .put("voice_id", voice)
                .put("format", "pcm")
                .put("filter_markdown", true)
                .toString()
            val req = Request.Builder()
                .url(url)
                .post(body.toRequestBody(jsonMedia))
                .header("Authorization", "Bearer ${settings.apiKey}")
                .header("Content-Type", "application/json")
                .build()
            val call = client.newCall(req)
            activeTtsCall = call
            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val err = resp.body?.string().orEmpty()
                        throw ApiException(errorMessage(err, resp.code), resp.code)
                    }
                    val stream = resp.body?.byteStream() ?: throw ApiException("语音合成返回为空")
                    val buf = ByteArray(4096)
                    while (true) {
                        val n = stream.read(buf)
                        if (n <= 0) break
                        val slice = if (n == buf.size) buf.copyOf() else buf.copyOf(n)
                        if (!onPcmChunk(slice)) return@withContext
                    }
                }
            } finally {
                if (activeTtsCall === call) activeTtsCall = null
            }
        }
    }

    suspend fun asr(settings: AppSettings, wav: File): String = withContext(Dispatchers.IO) {
        val url = Endpoints.voice(settings, "asr")
            ?: throw ApiException("当前网关不提供语音识别，请切换到 DeepSeek 官方接口")
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", wav.name, wav.asRequestBody("audio/wav".toMediaType()))
            .build()
        val req = Request.Builder()
            .url(url)
            .post(body)
            .header("Authorization", "Bearer ${settings.apiKey}")
            .build()
        JSONObject(execute(req)).optString("text")
    }

    /**
     * 流式请求。返回逐条 SSE 事件；[build] 在收到响应后由协议适配层逐事件解析。
     * 网络中断、非 2xx、协议异常都以 ApiException 抛出。
     */
    fun stream(url: String, headers: Map<String, String>, payload: String): Flow<Sse> = flow {
        val req = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(jsonMedia))
            .apply {
                headers.forEach { (k, v) -> addHeader(k, v) }
                header("Accept", "text/event-stream")
                header("Cache-Control", "no-cache")
            }
            .build()

        val call = client.newCall(req)
        activeCall = call
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val text = resp.body?.string().orEmpty()
                    throw ApiException(errorMessage(text, resp.code), resp.code)
                }
                val source = resp.body?.source() ?: throw ApiException("响应为空")
                var event: String? = null
                val data = StringBuilder()
                while (true) {
                    val line = source.readUtf8Line() ?: break
                    when {
                        line.isEmpty() -> {
                            if (data.isNotEmpty()) {
                                emit(Sse(event, data.toString()))
                                data.clear()
                                event = null
                            }
                        }

                        line.startsWith("event:") -> event = line.substring(6).trim()
                        line.startsWith("data:") -> {
                            val v = line.substring(5).trimStart()
                            if (data.isNotEmpty()) data.append('\n')
                            data.append(v)
                        }

                        line.startsWith(":") -> Unit // 注释 / 保活
                    }
                }
                if (data.isNotEmpty()) emit(Sse(event, data.toString()))
            }
        } finally {
            if (activeCall === call) activeCall = null
        }
    }.flowOn(Dispatchers.IO)
}

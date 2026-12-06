// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.net

import com.hotsteel.deepseekhot.data.AppSettings
import com.hotsteel.deepseekhot.data.Attachment
import com.hotsteel.deepseekhot.data.AuthMode
import com.hotsteel.deepseekhot.data.Block
import com.hotsteel.deepseekhot.data.ChatMsg
import com.hotsteel.deepseekhot.data.Conversation
import com.hotsteel.deepseekhot.data.GeneratedImageStore
import com.hotsteel.deepseekhot.data.ModelInfo
import com.hotsteel.deepseekhot.data.OpenAiTokenStore
import com.hotsteel.deepseekhot.data.OpenAiTokens
import com.hotsteel.deepseekhot.data.Protocol
import com.hotsteel.deepseekhot.data.Reply
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OpenAiAndCapabilitiesTest {

    @Test
    fun openAiAndCodexGatewaysResolveProtocolsAndEndpoints() {
        val apiSettings = AppSettings(baseUrl = "https://api.openai.com/v1/responses", protocol = Protocol.RESPONSES)
        val apiGateway = Gateways.of(apiSettings)
        assertTrue(apiGateway.isOpenAi)
        assertFalse(apiGateway.isCodex)
        assertEquals("https://api.openai.com/v1", apiGateway.base)
        assertEquals(listOf(Protocol.RESPONSES, Protocol.CHAT), apiGateway.protocols)
        assertEquals("https://api.openai.com/v1/responses", Endpoints.chat(apiSettings))
        assertEquals("https://api.openai.com/v1/models", Endpoints.models(apiSettings))
        assertEquals(null, Endpoints.files(apiSettings))
        assertEquals(null, Endpoints.balance(apiSettings))
        assertEquals(null, Endpoints.voice(apiSettings, "tts"))

        val codexSettings = AppSettings(authMode = AuthMode.OPENAI_OAUTH, protocol = Protocol.RESPONSES)
        val codexGateway = Gateways.of(codexSettings)
        assertTrue(codexGateway.isOpenAi)
        assertTrue(codexGateway.isCodex)
        assertEquals(listOf(Protocol.RESPONSES), codexGateway.protocols)
        assertEquals("https://chatgpt.com/backend-api/codex/responses", Endpoints.chat(codexSettings))
        assertTrue(Endpoints.models(codexSettings).startsWith("https://chatgpt.com/backend-api/codex/models?"))
    }

    @Test
    fun capabilitiesAdaptAcrossProvidersModelsAndImageMode() {
        val dsFlash = ModelInfo("deepseek-flash", "DeepSeek V4.1 Flash", efforts = listOf("low", "high"), imageInput = true)
        val dsCaps = ModelCapabilities.of(AppSettings(model = "deepseek-flash"), dsFlash)
        assertTrue(dsCaps.reasoning)
        assertTrue(dsCaps.webSearch)
        assertTrue(dsCaps.readUrl)
        assertTrue(dsCaps.fileInput)
        assertTrue(dsCaps.imageInput)
        assertTrue(dsCaps.voice)
        assertTrue(dsCaps.deepSeekExtras)
        assertFalse(dsCaps.imageGeneration)
        assertFalse(dsCaps.isGeneratingImage)

        val gptBase = AppSettings(
            baseUrl = "https://api.openai.com/v1",
            model = "gpt-5.2",
            protocol = Protocol.RESPONSES,
        )
        val gptChatCaps = ModelCapabilities.of(gptBase)
        assertTrue(gptChatCaps.reasoning)
        assertTrue(gptChatCaps.webSearch)
        assertTrue(gptChatCaps.imageInput)
        assertTrue(gptChatCaps.imageGeneration)
        assertFalse(gptChatCaps.isGeneratingImage)
        assertFalse(gptChatCaps.fileInput)
        assertFalse(gptChatCaps.readUrl)
        assertFalse(gptChatCaps.voice)
        assertFalse(gptChatCaps.deepSeekExtras)

        // Chat Completions 下不开启 Responses 专属 web_search 工具
        assertFalse(ModelCapabilities.of(gptBase.copy(protocol = Protocol.CHAT)).webSearch)

        // 开启生图模式后自动收敛非生图项并开放参考图输入
        val genModeCaps = ModelCapabilities.of(gptBase.copy(generateImages = true))
        assertTrue(genModeCaps.isGeneratingImage)
        assertTrue(genModeCaps.imageInput)
        assertFalse(genModeCaps.reasoning)
        assertFalse(genModeCaps.webSearch)
        assertFalse(genModeCaps.fileInput)

        // 专用 gpt-image-* 模型默认处于生图态
        val dedicatedImg = ModelCapabilities.of(gptBase.copy(model = "gpt-image-2.5-sunburst", generateImages = false))
        assertTrue(dedicatedImg.isGeneratingImage)
        assertEquals("gpt-image-2.5-sunburst", ModelCapabilities.effectiveImageModel(gptBase))
        assertEquals(
            "gpt-image-2",
            ModelCapabilities.effectiveImageModel(AppSettings(authMode = AuthMode.OPENAI_OAUTH, model = "gpt-5.2")),
        )
    }

    @Test
    fun generatedImageStorePersistsPngWebpGifAndEncodesDataUrl() {
        val dir = Files.createTempDirectory("ds-img-test").toFile()
        try {
            val store = GeneratedImageStore(dir)
            val pngHeader = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10, 1, 2, 3, 4)
            val savedPng = store.save(Base64.getEncoder().encodeToString(pngHeader), "霓虹雨夜")
            assertEquals("image/png", savedPng.mime)
            assertEquals("霓虹雨夜", savedPng.prompt)
            val pngFile = java.io.File(savedPng.localPath)
            assertTrue(pngFile.isFile)
            assertTrue(GeneratedImageStore.dataUrl(pngFile, savedPng.mime).startsWith("data:image/png;base64,"))

            val gifBytes = "GIF89a123456".toByteArray(Charsets.US_ASCII)
            val savedGif = store.save(Base64.getEncoder().encodeToString(gifBytes), "动图")
            assertEquals("image/gif", savedGif.mime)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun openAiRequestsEmbedVisionAndParseCodexModels() {
        val dir = Files.createTempDirectory("ds-req-test").toFile()
        try {
            val imgFile = java.io.File(dir, "sample.png")
            imgFile.writeBytes(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10, 9, 9))
            val conv = Conversation(
                messages = listOf(
                    ChatMsg(
                        role = "user",
                        text = "看图分析",
                        attachments = listOf(
                            Attachment(
                                name = "sample.png",
                                mime = "image/png",
                                size = imgFile.length(),
                                localPath = imgFile.absolutePath,
                                isImage = true,
                                status = "ready",
                            )
                        ),
                    ),
                    ChatMsg(
                        role = "assistant",
                        replies = listOf(
                            Reply(
                                status = "done",
                                blocks = listOf(Block.Image(localPath = imgFile.absolutePath, mime = "image/png", prompt = "草图")),
                            )
                        ),
                    ),
                ),
            )
            val settings = AppSettings(
                baseUrl = "https://api.openai.com/v1",
                protocol = Protocol.RESPONSES,
                model = "gpt-5.2",
                effort = "medium",
                webSearch = true,
            )
            val body = OpenAiRequests.body(conv, settings, "sys", null)
            assertEquals("gpt-5.2", body.getString("model"))
            assertEquals("medium", body.getJSONObject("reasoning").getString("effort"))
            assertEquals("web_search", body.getJSONArray("tools").getJSONObject(0).getString("type"))
            val input = body.getJSONArray("input")
            assertEquals(2, input.length())
            assertEquals("input_image", input.getJSONObject(0).getJSONArray("content").getJSONObject(1).getString("type"))

            val codexJson = JSONObject(
                """
                {
                  "models": [
                    {
                      "slug": "gpt-5.2-codex",
                      "display_name": "GPT-5.2 Codex",
                      "visibility": "list",
                      "context_window": 400000,
                      "supported_reasoning_levels": [{"effort": "low"}, {"effort": "medium"}, {"effort": "high"}],
                      "default_reasoning_level": "high",
                      "input_modalities": ["text", "image"],
                      "supports_image_generation": true,
                      "web_search_tool_type": "web_search"
                    }
                  ]
                }
                """.trimIndent()
            )
            val parsed = OpenAiRequests.models(codexJson, codex = true)
            assertEquals(1, parsed.size)
            assertEquals("gpt-5.2-codex", parsed[0].id)
            assertTrue(parsed[0].imageInput)
            assertEquals(true, parsed[0].imageGeneration)
            assertEquals(true, parsed[0].webSearch)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun openAiTokenParsingAndStreamingImageItemWork() = runBlocking {
        fun jwt(payload: String): String {
            val h = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"alg":"none"}""".toByteArray())
            val p = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())
            return "$h.$p.sig"
        }

        val tokenJson = JSONObject()
            .put("access_token", jwt("""{"https://api.openai.com/auth":{"chatgpt_account_id":"acc_123"},"exp":4102444800}"""))
            .put("id_token", jwt("""{"email":"dev@example.com","https://api.openai.com/auth":{"chatgpt_account_id":"acc_123"}}"""))
            .put("refresh_token", "rt_abc")
            .put("expires_in", 3600)
        val tokens = OpenAiOAuthClient.parseTokens(tokenJson, now = 1_000_000L)
        assertEquals("acc_123", tokens.accountId)
        assertEquals("dev@example.com", tokens.email)
        assertEquals("rt_abc", tokens.refreshToken)

        var stored: OpenAiTokens? = tokens
        val memStore = object : OpenAiTokenStore {
            override fun load(): OpenAiTokens? = stored
            override fun save(tokens: OpenAiTokens) { stored = tokens }
            override fun clear() { stored = null }
        }
        val auth = OpenAiAuth(memStore)
        auth.restore()
        assertEquals("dev@example.com", auth.account.value)
        auth.signOut()
        assertEquals(null, auth.account.value)

        // 验证 Responses 流中的 image_generation_call 自动落盘并产出 ImageReady
        val dir = Files.createTempDirectory("ds-sse-img").toFile()
        try {
            val store = GeneratedImageStore(dir)
            val engine = ChatEngine(ApiClient(), store)
            val pngB64 = Base64.getEncoder().encodeToString(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10, 7))
            val sse = flowOf(
                Sse(null, """{"type":"response.output_item.added","item":{"id":"ig_1","type":"image_generation_call"}}"""),
                Sse(null, """{"type":"response.output_item.done","item":{"id":"ig_1","type":"image_generation_call","result":"$pngB64","revised_prompt":"一只宇航员水獭"}}"""),
                Sse(null, """{"type":"response.completed","response":{"usage":{"input_tokens":12,"output_tokens":34,"total_tokens":46}}}"""),
            )
            val collected = mutableListOf<StreamEvent>()
            kotlinx.coroutines.flow.flow {
                with(engine) { collectResponses(sse) }
            }.collect { collected.add(it) }
            val imageEvents = collected.filterIsInstance<StreamEvent.ImageReady>()
            assertEquals(1, imageEvents.size)
            assertEquals("一只宇航员水獭", imageEvents[0].image.prompt)
            assertTrue(java.io.File(imageEvents[0].image.localPath).isFile)
        } finally {
            dir.deleteRecursively()
        }
    }
}

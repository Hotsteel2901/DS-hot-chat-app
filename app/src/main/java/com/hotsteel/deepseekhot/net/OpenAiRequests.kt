// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.net

import com.hotsteel.deepseekhot.data.AppSettings
import com.hotsteel.deepseekhot.data.Conversation
import com.hotsteel.deepseekhot.data.ModelInfo
import com.hotsteel.deepseekhot.data.Protocol
import com.hotsteel.deepseekhot.data.GeneratedImageStore
import com.hotsteel.deepseekhot.data.Block
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** OpenAI 请求只包含其支持的参数；不复用 DeepSeek 的 thinking、title 或服务端工具。 */
internal object OpenAiRequests {
    fun supportsReasoning(model: String): Boolean =
        model.startsWith("gpt-5") || model.startsWith("gpt-6") ||
            Regex("^o[134](?:-|$)").containsMatchIn(model)

    fun body(
        conv: Conversation,
        settings: AppSettings,
        system: String,
        continueText: String?,
        capabilities: ModelCapabilities = ModelCapabilities.of(settings),
    ): JSONObject {
        val gateway = Gateways.of(settings)
        require(settings.protocol in gateway.protocols)
        val responses = settings.protocol == Protocol.RESPONSES
        val messages = JSONArray()
        if (!responses) messages.put(JSONObject().put("role", "system").put("content", system))
        conv.messages.forEach { message ->
            if (message.role == "assistant" && message.reply?.status !in listOf("done", "stopped")) return@forEach
            val text = message.plainText
            val content = JSONArray()
            if (text.isNotBlank()) content.put(JSONObject().put("type", if (responses) {
                if (message.role == "assistant") "output_text" else "input_text"
            } else "text").put("text", text))
            if (message.role == "user" && capabilities.imageInput) {
                message.attachments.filter { it.isImage && it.status == "ready" }.forEach { image ->
                    val file = image.localPath?.let(::File) ?: return@forEach
                    if (file.isFile) content.put(imageInput(GeneratedImageStore.dataUrl(file, image.mime), responses))
                }
            }
            if (content.length() > 0) messages.put(JSONObject().put("role", message.role).put("content", content))
            if (message.role == "assistant" && capabilities.imageInput) {
                val generated = message.reply?.blocks?.filterIsInstance<Block.Image>().orEmpty()
                val imageContent = JSONArray()
                generated.forEach { image ->
                    val file = File(image.localPath)
                    if (file.isFile) imageContent.put(imageInput(GeneratedImageStore.dataUrl(file, image.mime), responses))
                }
                if (imageContent.length() > 0) {
                    messages.put(JSONObject().put("role", "user").put("content", imageContent))
                }
            }
        }
        if (!continueText.isNullOrBlank()) {
            messages.put(JSONObject().put("role", "assistant").put("content", continueText))
            messages.put(JSONObject().put("role", "user").put("content", "请接着上一条回答继续，不要重复已有内容。"))
        }
        return JSONObject().apply {
            put("model", settings.model)
            put("stream", true)
            if (responses) {
                put("instructions", system)
                put("input", messages)
                put("store", false)
                if (settings.cacheOptimization) put("prompt_cache_key", conv.id)
                val tools = JSONArray()
                if (capabilities.webSearch && settings.webSearch) tools.put(JSONObject().put("type", "web_search"))
                put("tools", tools)
                if (capabilities.reasoning) {
                    put("reasoning", JSONObject().put("effort", settings.effort).put("summary", "auto"))
                }
            } else {
                put("messages", messages)
                put("stream_options", JSONObject().put("include_usage", true))
                if (capabilities.reasoning) put("reasoning_effort", settings.effort)
            }
        }
    }

    private fun imageInput(data: String, responses: Boolean): JSONObject =
        if (responses) JSONObject().put("type", "input_image").put("image_url", data)
        else JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", data))

    fun models(root: JSONObject, codex: Boolean): List<ModelInfo> {
        val arr = root.optJSONArray(if (codex) "models" else "data") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { index ->
            val o = arr.optJSONObject(index) ?: return@mapNotNull null
            val id = o.optString(if (codex) "slug" else "id")
            if (id.isBlank()) return@mapNotNull null
            if (codex && o.optString("visibility", "list") != "list") return@mapNotNull null
            if (!codex && (!id.startsWith("gpt-") && !Regex("^o[134](?:-|$)").containsMatchIn(id) ||
                    listOf("audio", "realtime", "transcribe", "tts", "instruct").any { it in id })) {
                return@mapNotNull null
            }
            val levels = o.optJSONArray("supported_reasoning_levels")
            val efforts = if (levels != null) {
                (0 until levels.length()).mapNotNull {
                    levels.optJSONObject(it)?.optString("effort")?.takeIf(String::isNotBlank)
                }
            } else if (supportsReasoning(id)) listOf("low", "medium", "high") else emptyList()
            ModelInfo(
                id = id,
                name = o.optString("display_name").ifBlank { id },
                contextWindow = o.optInt("context_window").takeIf { it > 0 },
                efforts = efforts,
                defaultEffort = o.optString("default_reasoning_level").takeIf { it in efforts }
                    ?: efforts.firstOrNull { it == "high" },
                imageInput = o.optJSONArray("input_modalities")?.let { modalities ->
                    (0 until modalities.length()).any { modalities.optString(it) == "image" }
                } ?: listOf("gpt-4o", "gpt-4.1", "gpt-5", "gpt-6", "gpt-image-").any(id::startsWith),
                imageGeneration = if (o.has("supports_image_generation")) o.optBoolean("supports_image_generation") else null,
                webSearch = if (o.has("web_search_tool_type")) o.optString("web_search_tool_type") !in listOf("", "none", "null") else null,
            )
        }.distinctBy { it.id }
    }
}

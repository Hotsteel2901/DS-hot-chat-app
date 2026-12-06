// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.net

import com.hotsteel.deepseekhot.data.AppSettings
import com.hotsteel.deepseekhot.data.ModelInfo
import com.hotsteel.deepseekhot.data.Protocol

/** UI 和请求构造共用能力判定；模型元数据优先，未知模型保守降级。 */
data class ModelCapabilities(
    val reasoning: Boolean,
    val webSearch: Boolean,
    val readUrl: Boolean,
    val imageInput: Boolean,
    val fileInput: Boolean,
    val imageGeneration: Boolean,
    val isGeneratingImage: Boolean,
    val voice: Boolean,
    val deepSeekExtras: Boolean,
) {
    companion object {
        fun isImageModel(id: String): Boolean = id.lowercase().startsWith("gpt-image-")

        fun defaultImageModel(gateway: ApiGateway): String =
            if (gateway.isCodex) "gpt-image-2" else "gpt-image-2.5-sunburst"

        fun effectiveImageModel(settings: AppSettings): String {
            if (isImageModel(settings.model)) return settings.model
            val custom = settings.imageModel.trim()
            return if (custom.isNotEmpty() && isImageModel(custom)) custom
            else defaultImageModel(Gateways.of(settings))
        }

        fun of(settings: AppSettings, model: ModelInfo? = null): ModelCapabilities {
            val gateway = Gateways.of(settings)
            val id = settings.model.lowercase()
            val imageModel = isImageModel(id)
            val mainlineGpt = listOf("gpt-4o", "gpt-4.1", "gpt-5", "gpt-6").any(id::startsWith)
            val imageGeneration = gateway.isOpenAi && (
                imageModel || (model?.imageGeneration ?: (!gateway.isCodex || mainlineGpt))
                )
            val generating = imageGeneration && (imageModel || settings.generateImages)
            val vision = model?.imageInput ?: (mainlineGpt || imageModel)
            return ModelCapabilities(
                reasoning = !generating && (model?.supportsEffort ?: if (gateway.isOpenAi) OpenAiRequests.supportsReasoning(id) else true),
                webSearch = !generating && when {
                    gateway.isOpenAi -> !imageModel && settings.protocol == Protocol.RESPONSES &&
                        (model?.webSearch ?: mainlineGpt)
                    else -> gateway.isDeepSeek
                },
                readUrl = !generating && gateway.isDeepSeek,
                imageInput = if (gateway.isOpenAi) generating || vision else gateway.supportsFiles && vision,
                fileInput = !generating && gateway.supportsFiles,
                imageGeneration = imageGeneration,
                isGeneratingImage = generating,
                voice = !generating && gateway.supportsVoice,
                deepSeekExtras = gateway.isDeepSeek,
            )
        }
    }
}

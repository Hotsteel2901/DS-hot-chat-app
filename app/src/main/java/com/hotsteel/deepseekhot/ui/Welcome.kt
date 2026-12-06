// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hotsteel.deepseekhot.data.AuthMode
import com.hotsteel.deepseekhot.ui.liquid.LocalAmbientBackdrop
import com.hotsteel.deepseekhot.ui.liquid.liquidGlass
import com.hotsteel.deepseekhot.ui.theme.LocalPalette
import com.hotsteel.deepseekhot.util.Fmt
import kotlinx.coroutines.delay

private data class Suggestion(
    val icon: ImageVector,
    val title: String,
    val prompt: String,
    val enableImageGen: Boolean = false,
)

private val deepSeekSuggestions = listOf(
    Suggestion(Icons.Rounded.Public, "DeepSeek V4.1 有什么新变化？", "DeepSeek V4.1 有什么新变化？帮我总结最近的更新"),
    Suggestion(Icons.Rounded.Lightbulb, "用三个类比解释量子纠缠", "用三个类比向高中生解释量子纠缠"),
    Suggestion(Icons.Rounded.Description, "总结一份文档的要点", "帮我总结一份文档的要点：先说明结构，再列出三个关键结论"),
    Suggestion(Icons.Rounded.Terminal, "写一个带超时重试的协程请求", "用 Kotlin 写一个带超时重试的协程请求示例"),
)

private val openAiSuggestions = listOf(
    Suggestion(
        Icons.Rounded.Palette,
        "绘制赛博朋克玻璃微缩景观",
        "生成一张超高清微缩景观摄影：透明液态玻璃球内的未来霓虹城市，雨夜反射，电影级体积光",
        enableImageGen = true,
    ),
    Suggestion(Icons.Rounded.Terminal, "设计高并发协程流式状态机", "用 Kotlin 2.4 设计一个可取消、支持背压与重试的 SSE 流式解析状态机"),
    Suggestion(Icons.Rounded.Lightbulb, "推导麦克斯韦方程组并用图表可视化", "推导麦克斯韦方程组的微分与积分形式，并给出 Mermaid 结构关系图"),
    Suggestion(Icons.Rounded.Public, "检索并对比最新前端渲染架构演进", "帮我搜索并梳理近期主流前端与跨端渲染架构的核心演进对比"),
)

/** 空会话页：品牌标识 + 问候 + 示例问题，随提供商与模型能力动态切换。 */
@Composable
fun Welcome(
    hasKey: Boolean,
    onPick: (String, Boolean) -> Unit,
    onSettings: () -> Unit,
    isOpenAi: Boolean = false,
    isCodex: Boolean = false,
    authMode: AuthMode = AuthMode.API_KEY,
    imageGenEnabled: Boolean = false,
    supportsImageGen: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(30)
        shown = true
    }
    val items = remember(isOpenAi, supportsImageGen) {
        if (isOpenAi) {
            if (supportsImageGen) openAiSuggestions else openAiSuggestions.drop(1)
        } else deepSeekSuggestions
    }
    val assistantTitle = when {
        imageGenEnabled -> "${Fmt.greeting()}，开启 GPT 图像创作"
        isCodex -> "${Fmt.greeting()}，已连接 ChatGPT"
        isOpenAi -> "${Fmt.greeting()}，我是 OpenAI 助手"
        else -> "${Fmt.greeting()}，我是 DeepSeek"
    }
    val assistantDesc = when {
        imageGenEnabled -> "直接输入画面描述生成高精细度图像，或点击左下角添加图片进行局部与风格精修。"
        isOpenAi && supportsImageGen -> "支持 GPT 深度推理、联网搜索、多模态视觉理解与一键切换 GPT Image 生图精修。"
        isOpenAi -> "支持多轮推理、代码构建与多模态理解，功能入口随当前模型自动匹配。"
        else -> "我可以帮你联网搜索、深度推理、写作、读网页与解析文档，请把任务交给我吧～"
    }

    BoxWithConstraints(modifier) {
        val minHeight = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(
                visible = shown,
                enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 4 },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BrandMark(56.dp)
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = assistantTitle,
                        color = p.text,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = assistantDesc,
                        color = p.dim,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if (!hasKey) {
                Spacer(Modifier.height(22.dp))
                AnimatedVisibility(visible = shown, enter = fadeIn(tween(400, delayMillis = 120))) {
                    KeyBanner(authMode = authMode, onSettings = onSettings)
                }
            }

            Spacer(Modifier.height(28.dp))

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.forEachIndexed { index, item ->
                    AnimatedVisibility(
                        visible = shown,
                        enter = fadeIn(tween(360, delayMillis = 140 + index * 60)) +
                            slideInVertically(tween(380, delayMillis = 140 + index * 60)) { it / 2 },
                    ) {
                        SuggestionRow(item) { onPick(item.prompt, item.enableImageGen) }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun KeyBanner(authMode: AuthMode, onSettings: () -> Unit) {
    val p = LocalPalette.current
    val title = if (authMode == AuthMode.OPENAI_OAUTH) "尚未登录 OpenAI" else "尚未配置接口凭据"
    val subtitle = if (authMode == AuthMode.OPENAI_OAUTH) {
        "前往设置完成 ChatGPT 设备码授权后即可开始对话与生图"
    } else {
        "前往设置填入 DeepSeek / OpenAI API Key，或切换 OpenAI OAuth 登录"
    }
    Tappable(
        Modifier
            .fillMaxWidth()
            .liquidGlass(
                backdrop = LocalAmbientBackdrop.current,
                cornerRadius = 18.dp,
                tint = p.primary,
            ),
        scaleDown = 0.98f,
        onClick = onSettings,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(p.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Key, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(17.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    subtitle,
                    color = p.dim,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, "去设置", tint = p.primary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SuggestionRow(item: Suggestion, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(16.dp)
    Tappable(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .liquidGlass(
                backdrop = LocalAmbientBackdrop.current,
                cornerRadius = 18.dp,
            ),
        scaleDown = 0.98f,
        onClick = onClick,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(item.icon, null, tint = p.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                text = item.title,
                color = p.text,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.NorthEast, null, tint = p.faint, modifier = Modifier.size(15.dp))
        }
    }
}

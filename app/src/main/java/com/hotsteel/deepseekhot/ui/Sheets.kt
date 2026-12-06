// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hotsteel.deepseekhot.AppViewModel
import com.hotsteel.deepseekhot.data.ModelInfo
import com.hotsteel.deepseekhot.data.Protocol
import com.hotsteel.deepseekhot.net.ModelCapabilities
import com.hotsteel.deepseekhot.ui.liquid.LocalAmbientBackdrop
import com.hotsteel.deepseekhot.ui.liquid.liquidGlass
import com.hotsteel.deepseekhot.ui.theme.LocalPalette
import com.hotsteel.deepseekhot.util.Fmt
import com.hotsteel.deepseekhot.util.Pricing
import com.hotsteel.deepseekhot.util.Sys

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = p.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("模型与接口", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${vm.gateway.label} · 动态获取可用模型",
                        color = p.faint,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Tappable(
                    Modifier
                        .size(38.dp)
                        .liquidGlass(
                            backdrop = LocalAmbientBackdrop.current,
                            isCapsule = true,
                            blurRadius = 10.dp,
                            refractionHeight = 8.dp,
                            refractionAmount = 14.dp,
                        ),
                    onClick = { vm.refreshModels() },
                ) {
                    val transition = rememberInfiniteTransition(label = "spin")
                    val spin by transition.animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                        label = "angle",
                    )
                    val angle = if (vm.modelsLoading) spin else 0f
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "刷新模型",
                        tint = p.dim,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(18.dp)
                            .rotate(angle),
                    )
                }
            }

            if (vm.modelsLoading) {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .shimmer()
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionLabel("模型")
            Spacer(Modifier.height(8.dp))

            vm.models.forEach { model ->
                ModelRow(
                    model = model,
                    selected = model.id == vm.settings.model,
                    onClick = { vm.setModel(model.id) },
                )
                Spacer(Modifier.height(8.dp))
            }
            if (vm.modelsError != null) {
                Text(
                    text = "获取模型失败：${vm.modelsError}",
                    color = p.danger,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }

            if (vm.capabilities.reasoning) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("思考强度")
                Spacer(Modifier.weight(1f))
                Text(
                    text = "effort",
                    color = p.faint,
                    fontSize = 11.sp,
                )
            }
            Spacer(Modifier.height(8.dp))

            val model = vm.models.firstOrNull { it.id == vm.settings.model }
            val levels = ((if (vm.gateway.isOpenAi) emptyList() else listOf("none")) +
                (model?.efforts.orEmpty().ifEmpty { listOf("low", "medium", "high") }))
                .distinct()
            Row(
                Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        backdrop = LocalAmbientBackdrop.current,
                        cornerRadius = 14.dp,
                        blurRadius = 10.dp,
                        refractionHeight = 8.dp,
                        refractionAmount = 14.dp,
                    )
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                levels.forEach { level ->
                    EffortSegment(
                        level = level,
                        selected = level == vm.settings.effort,
                        modifier = Modifier.weight(1f),
                        onClick = { vm.setEffort(level) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = effortHint(vm.settings.effort),
                color = p.faint,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
            }

            if (!ModelCapabilities.isImageModel(vm.settings.model)) {
            Spacer(Modifier.height(20.dp))
            SectionLabel("接口格式")
            Spacer(Modifier.height(8.dp))
            vm.gateway.protocols.forEach { protocol ->
                ProtocolRow(
                    protocol = protocol,
                    selected = protocol == vm.settings.protocol,
                    onClick = { vm.setProtocol(protocol) },
                )
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "仅显示当前服务支持的协议；功能入口随提供商与模型能力自动调整。",
                color = p.faint,
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
            )
            }
        }
    }
}

@Composable
private fun SheetHandle() {
    Box(
        Modifier
            .padding(vertical = 10.dp)
            .size(width = 36.dp, height = 4.dp)
            .clip(CircleShape)
            .background(LocalPalette.current.border)
    )
}

private fun effortHint(level: String): String = when (level) {
    "none" -> "关闭思考，直接作答，响应最快、消耗最低。"
    "minimal" -> "极少量思考，兼顾指令遵循与极低首字延迟。"
    "low" -> "轻度思考，适合日常问答、翻译与改写。"
    "medium" -> "均衡推理强度，适合日常编程、归纳与多步分析。"
    "high" -> "深度思考，兼顾回答质量与推理耗时。"
    "max", "xhigh" -> "最高推理强度，模型会投入更多推理步骤，适合复杂架构与数学。"
    else -> ""
}

@Composable
private fun EffortSegment(level: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val label = when (level) {
        "none" -> "关闭"
        "minimal" -> "极速"
        "low" -> "低"
        "medium" -> "中"
        "high" -> "高"
        "max", "xhigh" -> "极限"
        else -> level
    }
    Tappable(
        modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) p.surface else Color.Transparent)
            .then(if (selected) Modifier.border(1.dp, p.primary.copy(alpha = 0.35f), RoundedCornerShape(9.dp)) else Modifier)
            .padding(vertical = 9.dp),
        onClick = onClick,
    ) {
        Text(
            text = label,
            color = if (selected) p.primary else p.dim,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

@Composable
private fun ModelRow(model: ModelInfo, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) p.primarySoft else p.surfaceAlt)
            .border(
                1.dp,
                if (selected) p.primary.copy(alpha = 0.45f) else p.border,
                shape,
            )
            .clickable(onClick = onClick)
            .padding(13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) p.primary else p.surfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = when {
                    ModelCapabilities.isImageModel(model.id) -> "IMG"
                    model.id.startsWith("gpt-", ignoreCase = true) -> "GPT"
                    Regex("^o[134](?:-|$)").containsMatchIn(model.id) -> "O"
                    model.id.contains("pro", ignoreCase = true) -> "PRO"
                    model.id.contains("reasoner", ignoreCase = true) -> "R1"
                    model.id.startsWith("deepseek", ignoreCase = true) -> "DS"
                    else -> model.displayName.filter { it.isLetterOrDigit() }.take(3).uppercase().ifBlank { "AI" }
                },
                color = if (selected) Color.White else p.dim,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(model.displayName, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(model.id, color = p.faint, fontSize = 11.sp)
                model.contextWindow?.let {
                    Spacer(Modifier.width(6.dp))
                    Tag("${Fmt.tokens(it)} 上下文", p.primary)
                }
                if (model.supportsEffort) {
                    Spacer(Modifier.width(5.dp))
                    Tag("推理", p.primary)
                }
                if (model.imageInput) {
                    Spacer(Modifier.width(5.dp))
                    Tag("视觉", p.success)
                }
                if (ModelCapabilities.isImageModel(model.id) || model.imageGeneration == true) {
                    Spacer(Modifier.width(5.dp))
                    Tag("生图", p.success)
                }
            }
        }
        AnimatedVisibility(visible = selected) {
            Icon(Icons.Rounded.Check, null, tint = p.primary, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun ProtocolRow(protocol: Protocol, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val desc = when (protocol) {
        Protocol.CHAT -> "OpenAI 兼容 · /chat/completions"
        Protocol.RESPONSES -> "OpenAI 新接口 · /responses"
        Protocol.ANTHROPIC -> "Claude 兼容 · /anthropic/v1/messages"
    }
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) p.primarySoft else p.surfaceAlt)
            .border(
                1.dp,
                if (selected) p.primary.copy(alpha = 0.45f) else p.border,
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(protocol.label, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(desc, color = p.faint, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Box(
            Modifier
                .size(19.dp)
                .clip(CircleShape)
                .border(1.5.dp, if (selected) p.primary else p.faint.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(p.primary)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val stats = vm.stats
    val balance = vm.balance
    val info = balance?.infos?.firstOrNull()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = p.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (vm.gateway.supportsBalance) "用量与余额" else "用量与缓存统计",
                        color = p.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (vm.gateway.supportsBalance) "实时余额 · 本地请求统计" else "${vm.gateway.label} · 本地请求与缓存统计",
                        color = p.faint,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (vm.gateway.supportsBalance) {
                    Tappable(
                        Modifier
                            .clip(CircleShape)
                            .background(p.surfaceAlt)
                            .border(1.dp, p.border, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        onClick = { vm.refreshBalance() },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Refresh, null, tint = p.dim, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (vm.balanceLoading) "查询中" else "刷新", color = p.dim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            val heroShape = RoundedCornerShape(18.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(heroShape)
                    .background(p.primarySoft)
                    .border(1.dp, p.primary.copy(alpha = 0.25f), heroShape)
                    .padding(18.dp),
            ) {
                if (vm.gateway.supportsBalance) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (balance?.available == true) p.success else p.faint)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                when {
                                    balance == null -> "尚未查询余额"
                                    balance.available -> "账户可用"
                                    else -> "账户不可用"
                                },
                                color = p.dim,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.weight(1f))
                            if (balance != null) {
                                Text(
                                    "更新于 ${Fmt.clock(balance.fetchedAt)}",
                                    color = p.faint,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = info?.let { "¥${it.total}" } ?: "—",
                            color = p.text,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.8).sp,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            MiniStat("赠送余额", info?.let { "¥${it.granted}" } ?: "—")
                            MiniStat("充值余额", info?.let { "¥${it.toppedUp}" } ?: "—")
                        }
                    }
                } else {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (vm.hasCredentials) p.success else p.faint)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                "${vm.gateway.label} · ${if (vm.hasCredentials) "已就绪" else "未配置凭据"}",
                                color = p.dim,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = vm.openAiAccount?.takeIf { vm.gateway.isCodex } ?: vm.settings.model,
                            color = p.text,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            MiniStat("当前模型", vm.settings.model)
                            MiniStat(
                                "当前协议",
                                if (ModelCapabilities.isImageModel(vm.settings.model)) "Images API" else vm.settings.protocol.short,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    title = "今日请求",
                    value = stats.dayRequests.toString(),
                    sub = "${Fmt.tokens(stats.dayTokens.toInt())} tokens",
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    title = "今日花费",
                    value = if (!vm.gateway.isDeepSeek && stats.dayCost <= 0.0) "—" else Fmt.money(stats.dayCost),
                    sub = if (vm.gateway.isDeepSeek) "按官方价目估算" else "当前服务仅统计 Token",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            // 上下文硬盘缓存命中率与节省费用专属卡片
            val cacheShape = RoundedCornerShape(14.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(cacheShape)
                    .background(p.surfaceAlt)
                    .border(1.dp, p.success.copy(alpha = 0.32f), cacheShape)
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("上下文硬盘缓存命中率", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Tag(
                        if (vm.settings.cacheOptimization) "极致优化中" else "已关闭优化",
                        if (vm.settings.cacheOptimization) p.success else p.faint,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = Fmt.percent(stats.overallCacheHitRate),
                        color = p.success,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Column(Modifier.padding(bottom = 3.dp)) {
                        Text(
                            "累计命中 ${Fmt.tokensLong(stats.cachedTokens)} tokens · 已省 ${Fmt.money(stats.savedCost)}",
                            color = p.dim,
                            fontSize = 11.5.sp,
                        )
                        Text(
                            "今日命中率 ${Fmt.percent(stats.dayCacheHitRate)} · 今日省 ${Fmt.money(stats.daySavedCost)}",
                            color = p.faint,
                            fontSize = 11.sp,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(p.surfaceHigh)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(stats.overallCacheHitRate.coerceAtLeast(if (stats.cachedTokens > 0) 0.03f else 0f))
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(p.success)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    title = "累计请求",
                    value = stats.requests.toString(),
                    sub = if (stats.inputTokens + stats.outputTokens > 0) {
                        "${Fmt.tokens((stats.inputTokens + stats.outputTokens).toInt())} tokens"
                    } else "—",
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    title = "累计花费",
                    value = if (!vm.gateway.isDeepSeek && stats.cost <= 0.0) "—" else Fmt.money(stats.cost),
                    sub = if (vm.gateway.isDeepSeek) "按官方价目估算" else "以服务商账单为准",
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(18.dp))
            SectionLabel("计费参考")
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.surfaceAlt)
                    .border(1.dp, p.border, RoundedCornerShape(14.dp))
                    .padding(14.dp),
            ) {
                Text(
                    text = Pricing.priceLabel(vm.settings.model),
                    color = p.text,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (vm.gateway.isDeepSeek) {
                    Text(
                        text = "高峰时段：北京时间工作日 9:00–12:00、14:00–18:00，单价为空闲时段的 2 倍。联网搜索与网页抓取工具调用结果按输入 Token 计费。",
                        color = p.faint,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            val portalUrl = when {
                vm.gateway.isCodex -> "https://chatgpt.com/#settings"
                vm.gateway.isOpenAi -> "https://platform.openai.com/usage"
                vm.gateway.isOpencode -> "https://opencode.ai/console"
                else -> "https://platform.deepseek.com/top_up"
            }
            val portalLabel = when {
                vm.gateway.isCodex -> "前往 ChatGPT 查看账号与订阅"
                vm.gateway.isOpenAi -> "前往 OpenAI Platform 查看用量"
                vm.gateway.isOpencode -> "前往 OpenCode Console 管理用量"
                else -> "前往 DeepSeek 开放平台充值"
            }
            Tappable(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.primarySoft)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                onClick = { Sys.openUrl(context, portalUrl) },
            ) {
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        portalLabel,
                        color = p.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = p.primary, modifier = Modifier.size(15.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "余额与用量以服务端返回为准；本地统计仅覆盖本机请求，费用为估算值。",
                color = p.faint,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    val p = LocalPalette.current
    Column {
        Text(label, color = p.dim, fontSize = 11.sp)
        Text(value, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun StatTile(title: String, value: String, sub: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(p.surfaceAlt)
            .border(1.dp, p.border, shape)
            .padding(14.dp),
    ) {
        Text(title, color = p.faint, fontSize = 11.5.sp)
        Spacer(Modifier.height(6.dp))
        Text(value, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, color = p.faint, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
    }
}

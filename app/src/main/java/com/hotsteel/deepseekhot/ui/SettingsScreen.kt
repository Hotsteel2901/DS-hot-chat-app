// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hotsteel.deepseekhot.AppViewModel
import com.hotsteel.deepseekhot.BuildConfig
import com.hotsteel.deepseekhot.data.AuthMode
import com.hotsteel.deepseekhot.net.ModelCapabilities
import com.hotsteel.deepseekhot.util.Sys
import com.hotsteel.deepseekhot.ui.liquid.LiquidGlassButton
import com.hotsteel.deepseekhot.ui.liquid.LiquidGlassToggle
import com.hotsteel.deepseekhot.ui.liquid.LocalAmbientBackdrop
import com.hotsteel.deepseekhot.ui.liquid.liquidGlass
import com.hotsteel.deepseekhot.ui.theme.LocalPalette
import com.hotsteel.deepseekhot.util.Fmt
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onAbout: () -> Unit,
    onModels: () -> Unit,
    onUsage: () -> Unit,
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val s = vm.settings
    var key by remember { mutableStateOf(s.apiKey) }
    var base by remember { mutableStateOf(s.baseUrl) }
    var showKey by remember { mutableStateOf(false) }
    var systemPrompt by remember { mutableStateOf(s.systemPrompt) }

    LaunchedEffect(s.apiKey) {
        if (key != s.apiKey) key = s.apiKey
    }
    LaunchedEffect(s.baseUrl) {
        if (base != s.baseUrl) base = s.baseUrl
    }
    LaunchedEffect(s.systemPrompt) {
        if (systemPrompt != s.systemPrompt) systemPrompt = s.systemPrompt
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            vm.exportJson { text ->
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                    vm.showToast("已导出到所选位置")
                }.onFailure { vm.showToast("导出失败：${it.message}") }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (text != null) vm.importJson(text)
            }.onFailure { vm.showToast("导入失败：${it.message}") }
        }
    }

    AppBackground(Modifier.fillMaxSize(), color = p.bgAlt) {
        Column(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ScreenHeader(title = "设置", onBack = onBack)

            Column(
                Modifier
                    .widthIn(max = 700.dp)
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SettingsCard(
                    title = "账号与接口",
                    icon = Icons.Rounded.Key,
                    badge = if (vm.hasCredentials) "已配置" else "未配置",
                    badgeColor = if (vm.hasCredentials) p.success else p.danger,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AuthMode.entries.forEach { mode ->
                            SelectableTile(mode.label, selected = s.authMode == mode, modifier = Modifier.weight(1f)) {
                                vm.cancelOpenAiLogin()
                                vm.updateSettings { it.copy(authMode = mode) }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (s.authMode == AuthMode.OPENAI_OAUTH) {
                        Text(
                            vm.openAiAccount?.let { "已登录：$it" } ?: "使用 ChatGPT 账号授权 Codex",
                            color = p.text,
                            fontSize = 14.sp,
                        )
                        Text(
                            "在浏览器中完成设备码授权，返回应用后自动连接。使用账号的 Codex 权限与额度。",
                            color = p.faint, fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                        vm.openAiDeviceCode?.let { code ->
                            Text(code.userCode, color = p.primary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            PrimaryButton("复制验证码并打开 OpenAI", Modifier.fillMaxWidth()) {
                                Sys.copy(context, code.userCode, "验证码已复制")
                                Sys.openUrl(context, code.verificationUrl)
                            }
                        }
                        when {
                            vm.openAiLoginBusy -> SecondaryButton("取消登录", Modifier.fillMaxWidth()) { vm.cancelOpenAiLogin() }
                            vm.openAiAccount != null -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PrimaryButton("刷新模型", Modifier.weight(1f)) { vm.refreshModels() }
                                SecondaryButton("退出本机登录", Modifier.weight(1f)) { vm.signOutOpenAi() }
                            }
                            else -> PrimaryButton("登录 OpenAI", Modifier.fillMaxWidth()) { vm.beginOpenAiLogin() }
                        }
                        vm.openAiLoginError?.let {
                            Text(it, color = p.danger, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                        }
                    } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton("DeepSeek", Modifier.weight(1f)) {
                            if (base != "https://api.deepseek.com") {
                                base = "https://api.deepseek.com"
                                key = ""
                            }
                        }
                        SecondaryButton("OpenAI API", Modifier.weight(1f)) {
                            if (base != "https://api.openai.com/v1") {
                                base = "https://api.openai.com/v1"
                                key = ""
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        label = { Text("API Key") },
                        placeholder = { Text("sk-...", color = p.faint) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            Text(
                                if (showKey) "隐藏" else "显示",
                                color = p.primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showKey = !showKey }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        },
                        colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = base,
                        onValueChange = { base = it },
                        label = { Text("Base URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        trailingIcon = if (base.trim() != "https://api.deepseek.com") {
                            {
                                Text(
                                    "默认",
                                    color = p.dim,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { base = "https://api.deepseek.com" }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        } else null,
                        colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton("保存并测试", Modifier.weight(1f)) {
                            val cleanBase = base.trim().ifBlank { "https://api.deepseek.com" }
                            base = cleanBase
                            vm.updateSettings { it.copy(apiKey = key.trim(), baseUrl = cleanBase) }
                            vm.refreshModels()
                            if (vm.gateway.supportsBalance) vm.refreshBalance()
                        }
                        if (vm.gateway.supportsBalance) SecondaryButton("查询余额", Modifier.weight(1f)) { onUsage() }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "API Key 仅保存在本机 DataStore，不会上传到任何第三方服务。",
                        color = p.faint,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                    )
                    }
                }

                if (!vm.gateway.isOpenAi) {
                SettingsCard(
                    title = "网关兼容",
                    icon = Icons.Rounded.Security,
                    badge = vm.gateway.label,
                    badgeColor = p.primary,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("自动识别", "始终发送", "关闭").forEachIndexed { index, label ->
                            SelectableTile(
                                label = label,
                                selected = s.opencodeSession == index,
                                modifier = Modifier.weight(1f),
                            ) { vm.updateSettings { st -> st.copy(opencodeSession = index) } }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "x-opencode-session：OpenCode v2 / Go / Zen 要求请求携带稳定的会话 ID。" +
                            "自动识别仅在 Base URL 命中 opencode.ai 时发送；选「始终发送」可给自建反代补头。",
                        color = p.faint,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                    )
                    if (vm.gateway.isOpencode) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "该网关未提供 Files / 余额 / 语音接口，相关入口已自动隐藏或降级。",
                            color = p.dim,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                        )
                    }
                }
                }

                SettingsCard(title = "模型与协议", icon = Icons.Rounded.Tune) {
                    SettingRow(
                        label = "当前模型",
                        value = vm.models.firstOrNull { it.id == s.model }?.displayName ?: s.model,
                        onClick = onModels,
                    )
                    if (vm.capabilities.reasoning) {
                        SettingsDivider()
                        SettingRow(
                            label = "思考强度",
                            value = when (s.effort) {
                                "none" -> "关闭"
                                "minimal" -> "极速"
                                "low" -> "低"
                                "medium" -> "中"
                                "high" -> "高"
                                "max", "xhigh" -> "极限"
                                else -> s.effort
                            },
                            onClick = onModels,
                        )
                    }
                    SettingsDivider()
                    SettingRow(
                        label = "接口格式",
                        value = if (ModelCapabilities.isImageModel(s.model)) "Images API" else s.protocol.label,
                        onClick = if (ModelCapabilities.isImageModel(s.model)) null else onModels,
                    )
                    Text(
                        "可用协议与能力由当前提供商及模型决定，切换后会自动调整。",
                        color = p.faint,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                SettingsCard(title = "对话能力", icon = Icons.Rounded.Language) {
                    if (vm.capabilities.webSearch) {
                    ToggleRow("联网搜索", "自动搜索网页并附来源引用", s.webSearch) {
                        vm.updateSettings { st -> st.copy(webSearch = it) }
                    }
                    SettingsDivider()
                    }
                    if (vm.capabilities.readUrl) {
                    ToggleRow("阅读链接", "deepseek_read_url · 自动抓取消息中的网页链接", s.readUrl) {
                        vm.updateSettings { st -> st.copy(readUrl = it) }
                    }
                    SettingsDivider()
                    }
                    if (vm.capabilities.deepSeekExtras) {
                    ToggleRow("内容安全", "safety_check: high · 命中风险时自动拦截", s.safetyCheck) {
                        vm.updateSettings { st -> st.copy(safetyCheck = it) }
                    }
                    SettingsDivider()
                    }
                    if (vm.capabilities.deepSeekExtras) {
                    ToggleRow("自动生成标题", "首轮对话结束后自动总结会话标题", s.autoTitle) {
                        vm.updateSettings { st -> st.copy(autoTitle = it) }
                    }
                    SettingsDivider()
                    }
                    ToggleRow("注入时间与地点", "将日期、所在地与语言作为上下文元信息", s.includeMeta) {
                        vm.updateSettings { st -> st.copy(includeMeta = it) }
                    }
                    SettingsDivider()
                    ToggleRow(
                        "上下文缓存极致优化",
                        "按官方文档冻结会话系统前缀（去除分钟级时间抖动）并注入缓存断点，大幅提升命中率",
                        s.cacheOptimization,
                    ) {
                        vm.updateSettings { st -> st.copy(cacheOptimization = it) }
                    }
                }

                if (vm.capabilities.imageGeneration) {
                    SettingsCard(title = "GPT 图像创作", icon = Icons.Rounded.Palette) {
                        val defaultImgModel = ModelCapabilities.defaultImageModel(vm.gateway)
                        if (!ModelCapabilities.isImageModel(s.model)) {
                            ToggleRow("生图模式", "输入描述生成图片，附加图片可进行精修编辑", s.generateImages) {
                                vm.updateSettings { st -> st.copy(generateImages = it) }
                            }
                            Spacer(Modifier.height(8.dp))
                            SectionLabel("图像模型预设")
                            Spacer(Modifier.height(6.dp))
                            val modelPresets = if (vm.gateway.isCodex) {
                                listOf("自动默认", "gpt-image-2", "gpt-image-1.5")
                            } else {
                                listOf("自动默认", "gpt-image-2.5-sunburst", "gpt-image-2.5-flare")
                            }
                            ChipSelect(
                                options = modelPresets,
                                selected = s.imageModel.ifBlank { "自动默认" },
                            ) { chosen ->
                                val targetModel = if (chosen == "自动默认") "" else chosen
                                vm.updateSettings { it.copy(imageModel = targetModel) }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = s.imageModel,
                                onValueChange = { value -> vm.updateSettings { it.copy(imageModel = value.trim()) } },
                                label = { Text("自定义图像模型 ID（留空用 $defaultImgModel）") },
                                placeholder = { Text(defaultImgModel, color = p.faint) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = fieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        SectionLabel("图片尺寸")
                        Spacer(Modifier.height(6.dp))
                        ChipSelect(listOf("auto", "1024x1024", "1536x1024", "1024x1536"), s.imageSize) { value ->
                            vm.updateSettings { it.copy(imageSize = value) }
                        }
                        Spacer(Modifier.height(10.dp))
                        SectionLabel("画质")
                        Spacer(Modifier.height(6.dp))
                        ChipSelect(listOf("auto", "low", "medium", "high"), s.imageQuality) { value ->
                            vm.updateSettings { it.copy(imageQuality = value) }
                        }
                        Text(
                            "生成图支持全屏双指缩放、保存相册、原生分享与一键继续精修。可用图像模型及额度以当前账号为准。",
                            color = p.faint,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }

                SettingsCard(title = "个性化与提示词", icon = Icons.Rounded.Palette) {
                    SectionLabel("回复语言")
                    Spacer(Modifier.height(8.dp))
                    ChipSelect(
                        listOf("中文", "English", "日本語"),
                        s.language,
                        Modifier.fillMaxWidth(),
                    ) { vm.updateSettings { st -> st.copy(language = it) } }

                    Spacer(Modifier.height(12.dp))
                    SectionLabel("所在地区")
                    Spacer(Modifier.height(8.dp))
                    ChipSelect(
                        listOf("中国", "中国香港", "中国台湾", "新加坡"),
                        s.location,
                        Modifier.fillMaxWidth(),
                    ) { vm.updateSettings { st -> st.copy(location = it) } }

                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = systemPrompt,
                        onValueChange = { systemPrompt = it },
                        label = { Text("自定义系统提示词（留空使用默认）") },
                        minLines = 2,
                        maxLines = 5,
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton("保存系统提示词", Modifier.fillMaxWidth()) {
                        vm.updateSettings { st -> st.copy(systemPrompt = systemPrompt.trim()) }
                        vm.showToast("系统提示词已保存")
                    }
                }

                if (vm.capabilities.voice) {
                SettingsCard(title = "语音交互", icon = Icons.Rounded.RecordVoiceOver) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoiceChip("stella", "海星 · 女声", s.ttsVoice, Modifier.weight(1f)) {
                            vm.updateSettings { st -> st.copy(ttsVoice = it) }
                        }
                        VoiceChip("tide", "暗潮 · 男声", s.ttsVoice, Modifier.weight(1f)) {
                            vm.updateSettings { st -> st.copy(ttsVoice = it) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ToggleRow(
                        "WebSocket 实时流式朗读",
                        "直连官方 wss://api.deepseek.com/v1/tools/tts (24kHz PCM)，边合成边播放，失败自动降级 HTTP PCM",
                        s.ttsStreamWs,
                    ) {
                        vm.updateSettings { st -> st.copy(ttsStreamWs = it) }
                    }
                    SettingsDivider()
                    ToggleRow("自动朗读回答", "回答完成后自动合成并播放语音", s.autoRead) {
                        vm.updateSettings { st -> st.copy(autoRead = it) }
                    }
                    Spacer(Modifier.height(10.dp))
                    SectionLabel("默认朗读倍速")
                    Spacer(Modifier.height(8.dp))
                    ChipSelect(
                        listOf("0.75x", "1.0x", "1.25x", "1.5x", "2.0x"),
                        "${s.ttsSpeed}x",
                        Modifier.fillMaxWidth(),
                    ) { chosen ->
                        val v = chosen.removeSuffix("x").toFloatOrNull() ?: 1.0f
                        vm.tts.setPlaybackSpeed(v)
                        vm.updateSettings { st -> st.copy(ttsSpeed = v) }
                    }
                    Text(
                        "语音合成与识别使用 /v1/tools/tts 与 /v1/tools/asr，按字符与时长计费。",
                        color = p.faint,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                }

                SettingsCard(title = "外观与体验", icon = Icons.Rounded.DarkMode) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("跟随系统", "浅色", "深色").forEachIndexed { index, label ->
                            SelectableTile(
                                label = label,
                                selected = s.themeMode == index,
                                modifier = Modifier.weight(1f),
                            ) { vm.updateSettings { st -> st.copy(themeMode = index) } }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SectionLabel("液态玻璃效果（AndroidLiquidGlass）")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("完整折射", "轻量性能", "关闭").forEachIndexed { index, label ->
                            SelectableTile(
                                label = label,
                                selected = s.liquidGlassMode == index,
                                modifier = Modifier.weight(1f),
                            ) { vm.updateSettings { st -> st.copy(liquidGlassMode = index) } }
                        }
                    }
                    Text(
                        "完整折射启用实时光学透镜与高光；轻量性能仅保留低开销模糊与高光，兼顾续航与高刷流畅度。",
                        color = p.faint,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    ToggleRow("动态取色", "跟随系统壁纸调整强调色（Android 12+）", s.dynamicColor) {
                        vm.updateSettings { st -> st.copy(dynamicColor = it) }
                    }
                    SettingsDivider()
                    ToggleRow("触感反馈", "发送或停止生成时提供轻微震动反馈", s.haptics) {
                        vm.updateSettings { st -> st.copy(haptics = it) }
                    }
                }

                SettingsCard(title = "数据与统计", icon = Icons.Rounded.FileDownload) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryButton("导出会话", Modifier.weight(1f)) {
                            exportLauncher.launch("deepseek-hot-${LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)}.json")
                        }
                        SecondaryButton("导入会话", Modifier.weight(1f)) {
                            importLauncher.launch(arrayOf("application/json", "text/plain"))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "本地累计：${vm.stats.requests} 次请求 · ${Fmt.tokens((vm.stats.inputTokens + vm.stats.outputTokens).toInt())} tokens · ${Fmt.money(vm.stats.cost)}",
                        color = p.faint,
                        fontSize = 11.5.sp,
                    )
                }

                SettingsCard(title = "关于", icon = Icons.Rounded.Info) {
                    SettingRow(label = "关于 DeepSeek Hot", value = "v${BuildConfig.VERSION_NAME}", onClick = onAbout)
                    Text(
                        "支持 DeepSeek 全家桶 API、OpenAI / ChatGPT OAuth（含 GPT Image 生图精修）与多网关动态适配的原生 Liquid Glass 客户端。",
                        color = p.faint,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = LocalPalette.current.surfaceAlt,
    unfocusedContainerColor = LocalPalette.current.surfaceAlt,
    focusedBorderColor = LocalPalette.current.primary,
    unfocusedBorderColor = LocalPalette.current.border,
    focusedTextColor = LocalPalette.current.text,
    unfocusedTextColor = LocalPalette.current.text,
    focusedLabelColor = LocalPalette.current.primary,
    unfocusedLabelColor = LocalPalette.current.faint,
    cursorColor = LocalPalette.current.primary,
)

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = LocalPalette.current.border,
        modifier = Modifier.padding(vertical = 2.dp),
    )
}

@Composable
fun SettingsCard(
    title: String,
    icon: ImageVector,
    badge: String? = null,
    badgeColor: Color = LocalPalette.current.primary,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .liquidGlass(backdrop = LocalAmbientBackdrop.current, cornerRadius = 22.dp)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = p.primary, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                color = p.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (badge != null) {
                Tag(badge, badgeColor)
            }
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
fun SettingRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(vertical = 11.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = p.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = p.dim, fontSize = 13.sp, maxLines = 1)
        if (onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ChevronRight, null, tint = p.faint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun ToggleRow(label: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = p.text, fontSize = 14.sp)
            Text(desc, color = p.faint, fontSize = 11.5.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(12.dp))
        LiquidGlassToggle(
            checked = checked,
            onCheckedChange = onChange,
        )
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    LiquidGlassButton(
        onClick = onClick,
        tint = p.primary,
        height = 42.dp,
        modifier = modifier,
    ) {
        Text(
            text,
            color = Color.White,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    LiquidGlassButton(
        onClick = onClick,
        height = 42.dp,
        modifier = modifier,
    ) {
        Text(
            text,
            color = p.text,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun SelectableTile(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(11.dp)
    Tappable(
        modifier
            .height(38.dp)
            .clip(shape)
            .background(if (selected) p.primarySoft else p.surfaceAlt)
            .border(
                1.dp,
                if (selected) p.primary.copy(alpha = 0.45f) else p.border,
                shape,
            ),
        onClick = onClick,
    ) {
        Text(
            label,
            color = if (selected) p.primary else p.dim,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

@Composable
private fun VoiceChip(id: String, label: String, selected: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val p = LocalPalette.current
    val active = selected == id
    val shape = RoundedCornerShape(12.dp)
    Tappable(
        modifier
            .clip(shape)
            .background(if (active) p.primarySoft else p.surfaceAlt)
            .border(1.dp, if (active) p.primary.copy(alpha = 0.45f) else p.border, shape)
            .padding(vertical = 10.dp),
        onClick = { onPick(id) },
    ) {
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                color = if (active) p.primary else p.dim,
                fontSize = 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (active) {
                Spacer(Modifier.width(5.dp))
                Icon(Icons.Rounded.Check, null, tint = p.primary, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun ChipSelect(options: List<String>, selected: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            SelectableTile(
                label = option,
                selected = option == selected,
                modifier = Modifier.weight(1f),
            ) { onPick(option) }
        }
    }
}

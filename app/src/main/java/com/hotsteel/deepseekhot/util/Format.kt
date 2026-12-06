// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import com.hotsteel.deepseekhot.data.Block
import com.hotsteel.deepseekhot.data.Conversation
import com.hotsteel.deepseekhot.data.Usage
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Fmt {

    fun tokens(n: Int): String = when {
        n >= 1_000_000 -> String.format(Locale.US, "%.2fM", n / 1_000_000.0)
        n >= 1_000 -> String.format(Locale.US, "%.1fk", n / 1_000.0)
        else -> n.toString()
    }

    fun tokensLong(n: Long): String = when {
        n >= 1_000_000L -> String.format(Locale.US, "%.2fM", n / 1_000_000.0)
        n >= 1_000L -> String.format(Locale.US, "%.1fk", n / 1_000.0)
        else -> n.toString()
    }

    fun percent(rate: Float): String = "${(rate.coerceIn(0f, 1f) * 100f).toInt()}%"

    fun money(v: Double): String = when {
        v <= 0.0 -> "¥0"
        v < 0.01 -> String.format(Locale.US, "¥%.4f", v)
        v < 1.0 -> String.format(Locale.US, "¥%.3f", v)
        else -> String.format(Locale.US, "¥%.2f", v)
    }

    fun duration(ms: Long): String = when {
        ms < 1000 -> "${ms}ms"
        ms < 60_000 -> String.format(Locale.US, "%.1fs", ms / 1000.0)
        else -> "${ms / 60_000}m ${(ms % 60_000) / 1000}s"
    }

    fun speed(tokens: Int, ms: Long): String {
        if (tokens <= 0 || ms <= 0) return "—"
        val tps = tokens / (ms / 1000.0)
        return String.format(Locale.US, "%.1f tok/s", tps)
    }

    fun clock(ts: Long): String =
        Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm"))

    fun dayLabel(ts: Long): String {
        val zone = ZoneId.systemDefault()
        val date = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return when {
            date == today -> "今天"
            date == today.minusDays(1) -> "昨天"
            date.year == today.year -> "${date.monthValue}月${date.dayOfMonth}日"
            else -> "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
        }
    }

    fun relative(ts: Long): String {
        val diff = System.currentTimeMillis() - ts
        return when {
            diff < 60_000 -> "刚刚"
            diff < 3_600_000 -> "${diff / 60_000} 分钟前"
            diff < 86_400_000 -> "${diff / 3_600_000} 小时前"
            diff < 7 * 86_400_000L -> "${diff / 86_400_000} 天前"
            else -> dayLabel(ts)
        }
    }

    fun bytes(n: Long): String = when {
        n >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", n / 1024.0 / 1024.0)
        n >= 1024 -> String.format(Locale.US, "%d KB", n / 1024)
        else -> "$n B"
    }

    fun greeting(): String {
        val h = Instant.now().atZone(ZoneId.systemDefault()).hour
        return when {
            h < 5 -> "夜深了"
            h < 9 -> "早上好"
            h < 12 -> "上午好"
            h < 14 -> "中午好"
            h < 18 -> "下午好"
            else -> "晚上好"
        }
    }
}

object Pricing {

    private fun isPeak(at: Long = System.currentTimeMillis()): Boolean {
        val z = Instant.ofEpochMilli(at).atZone(ZoneId.of("Asia/Shanghai"))
        val dow = z.dayOfWeek.value
        if (dow >= 6) return false
        val minutes = z.hour * 60 + z.minute
        return minutes in 540 until 720 || minutes in 840 until 1080
    }

    /** 按官方价目表估算，单位：元 / 百万 token。 */
    fun estimate(model: String, usage: Usage, at: Long = System.currentTimeMillis()): Double {
        if (!model.startsWith("deepseek", ignoreCase = true)) return 0.0
        val peak = isPeak(at)
        val pro = model.contains("pro")
        val cachePrice = if (pro) (if (peak) 0.30 else 0.15) else (if (peak) 0.04 else 0.02)
        val inputPrice = if (pro) (if (peak) 9.0 else 4.5) else (if (peak) 2.0 else 1.0)
        val outputPrice = if (pro) (if (peak) 27.0 else 13.5) else (if (peak) 8.0 else 4.0)
        val cached = usage.cached.coerceAtMost(usage.input)
        val uncached = (usage.input - cached).coerceAtLeast(0)
        return (cached * cachePrice + uncached * inputPrice + usage.output * outputPrice) / 1_000_000.0
    }

    /** 计算本次请求因上下文硬盘缓存命中而直接节省的费用（元）。 */
    fun savedByCache(model: String, usage: Usage, at: Long = System.currentTimeMillis()): Double {
        if (!model.startsWith("deepseek", ignoreCase = true)) return 0.0
        val cached = usage.cached.coerceAtMost(usage.input)
        if (cached <= 0) return 0.0
        val peak = isPeak(at)
        val pro = model.contains("pro")
        val cachePrice = if (pro) (if (peak) 0.30 else 0.15) else (if (peak) 0.04 else 0.02)
        val inputPrice = if (pro) (if (peak) 9.0 else 4.5) else (if (peak) 2.0 else 1.0)
        return cached * (inputPrice - cachePrice) / 1_000_000.0
    }

    fun priceLabel(model: String): String = if (!model.startsWith("deepseek", ignoreCase = true)) {
        "当前模型仅统计 token；费用及订阅额度请以服务商账单为准"
    } else if (model.contains("pro")) {
        "Pro · 缓存命中 ¥0.15/0.30 · 未命中 ¥4.5/9 · 输出 ¥13.5/27（每百万）"
    } else {
        "Flash · 缓存命中 ¥0.02/0.04 · 未命中 ¥1/2 · 输出 ¥4/8（每百万）"
    }
}

/** 将会话导出为排版精美的 Markdown 文档（含深度思考折叠引用与来源链接）。 */
object MarkdownExporter {
    fun exportConversation(conv: Conversation, includeThinking: Boolean = true): String = buildString {
        appendLine("# ${conv.title.ifBlank { "DeepSeek 对话记录" }}")
        appendLine()
        appendLine("> 导出自 DeepSeek Hot · ${Fmt.dayLabel(conv.updatedAt)} ${Fmt.clock(conv.updatedAt)}")
        appendLine()
        conv.messages.forEach { msg ->
            if (msg.role == "user") {
                appendLine("## 提问")
                appendLine()
                appendLine(msg.text.trim())
                appendLine()
            } else {
                val reply = msg.reply ?: return@forEach
                val modelId = reply.model.orEmpty()
                val roleTitle = when {
                    modelId.startsWith("gpt-", ignoreCase = true) || Regex("^o[134](?:-|$)").containsMatchIn(modelId) ->
                        "OpenAI（$modelId）"
                    modelId.isNotBlank() && !modelId.startsWith("deepseek", ignoreCase = true) ->
                        "AI（$modelId）"
                    else -> "DeepSeek${modelId.takeIf { it.isNotBlank() }?.let { "（$it）" }.orEmpty()}"
                }
                appendLine("## $roleTitle")
                appendLine()
                if (includeThinking) {
                    val thinking = reply.blocks.filterIsInstance<Block.Thinking>()
                        .joinToString("\n") { it.text.trim() }.trim()
                    if (thinking.isNotEmpty()) {
                        appendLine("<details>")
                        appendLine("<summary>深度思考过程</summary>")
                        appendLine()
                        thinking.lines().forEach { line -> appendLine("> $line") }
                        appendLine()
                        appendLine("</details>")
                        appendLine()
                    }
                }
                val body = reply.blocks.filterIsInstance<Block.Text>()
                    .joinToString("\n\n") { it.text.trim() }.trim()
                if (body.isNotEmpty()) {
                    appendLine(body)
                    appendLine()
                }
                val images = reply.blocks.filterIsInstance<Block.Image>()
                if (images.isNotEmpty()) {
                    images.forEachIndexed { idx, img ->
                        val desc = img.prompt.ifBlank { "生成图像 ${idx + 1}" }
                        appendLine("> [生成图像] $desc（`${File(img.localPath).name}`）")
                    }
                    appendLine()
                }
                val citations = reply.blocks.filterIsInstance<Block.Text>()
                    .flatMap { it.citations }.distinctBy { it.url }
                if (citations.isNotEmpty()) {
                    appendLine("**参考来源：**")
                    citations.forEachIndexed { idx, c ->
                        appendLine("${idx + 1}. [${c.title ?: c.url}](${c.url})")
                    }
                    appendLine()
                }
            }
        }
    }.trimEnd()
}

object Sys {
    fun copy(context: Context, text: String, label: String = "已复制") {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("deepseek-hot", text))
        Toast.makeText(context, label, Toast.LENGTH_SHORT).show()
    }

    fun openUrl(context: Context, url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun share(context: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "分享").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun shareImage(context: Context, file: File, mime: String = "image/png") {
        if (!file.isFile) {
            Toast.makeText(context, "图片文件不存在", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime.ifBlank { "image/png" }
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("generated-image", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(intent, "分享图片").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            Toast.makeText(context, "分享失败：${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun saveImageToGallery(context: Context, file: File, mime: String = "image/png"): Boolean {
        if (!file.isFile) {
            Toast.makeText(context, "图片文件不存在", Toast.LENGTH_SHORT).show()
            return false
        }
        val ext = file.extension.ifBlank { mime.substringAfter('/', "png") }
        val displayName = "DeepSeekHot_${System.currentTimeMillis()}.$ext"
        return runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, mime.ifBlank { "image/png" })
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/DeepSeekHot")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("无法写入系统相册")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { input -> input.copyTo(out) }
                } ?: error("无法打开相册输出流")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                }
            } catch (e: Throwable) {
                resolver.delete(uri, null, null)
                throw e
            }
            Toast.makeText(context, "已保存到相册 Pictures/DeepSeekHot", Toast.LENGTH_SHORT).show()
            true
        }.getOrElse {
            Toast.makeText(context, "保存失败：${it.message}", Toast.LENGTH_SHORT).show()
            false
        }
    }
}

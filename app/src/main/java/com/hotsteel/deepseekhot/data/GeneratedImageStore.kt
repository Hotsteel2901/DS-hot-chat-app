// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.data

import java.io.File
import java.util.Base64
import java.util.UUID

/** 生成图保存在持久目录，消息 JSON 只保存路径，避免启动时加载整库图片。 */
class GeneratedImageStore(private val directory: File) {
    fun save(encoded: String, prompt: String = ""): Block.Image {
        require(encoded.isNotBlank()) { "生成图片为空" }
        require(encoded.length <= 96 * 1024 * 1024) { "生成图片过大" }
        val bytes = Base64.getDecoder().decode(encoded)
        val png = bytes.size > 8 && bytes.take(8) == listOf(137, 80, 78, 71, 13, 10, 26, 10).map(Int::toByte)
        val jpeg = bytes.size > 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte()
        val webp = bytes.size > 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"
        val gif = bytes.size > 6 && (
            String(bytes, 0, 6, Charsets.US_ASCII) == "GIF87a" ||
                String(bytes, 0, 6, Charsets.US_ASCII) == "GIF89a"
            )
        val extension = when {
            png -> "png"
            jpeg -> "jpeg"
            webp -> "webp"
            gif -> "gif"
            else -> error("返回的图片格式不受支持")
        }
        check(directory.isDirectory || directory.mkdirs()) { "无法创建图片目录" }
        val id = UUID.randomUUID().toString()
        val file = File(directory, "$id.$extension")
        try {
            file.outputStream().use { it.write(bytes) }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        return Block.Image(id = id, localPath = file.absolutePath, mime = "image/$extension", prompt = prompt)
    }

    companion object {
        fun dataUrl(file: File, mime: String): String {
            require(mime in setOf("image/png", "image/jpeg", "image/webp", "image/gif")) { "请选择 PNG、JPEG、WebP 或 GIF 图片" }
            require(file.length() in 1..20L * 1024 * 1024) { "单张输入图片须小于 20 MB" }
            return "data:$mime;base64," + Base64.getEncoder().encodeToString(file.readBytes())
        }
    }
}

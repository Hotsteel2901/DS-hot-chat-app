// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot.net

/**
 * 合并相邻文本增量，减少全文复制与 Compose 状态更新。
 * 所有调用须在同一线程；调用方定时 flush，并在结束（包括取消、失败）时再次 flush。
 */
internal class StreamEventBatcher(private val emit: (StreamEvent) -> Unit) {
    private enum class Kind { TEXT, THINKING }

    private val pending = StringBuilder()
    private var kind: Kind? = null
    private var emittedFirstDelta = false

    fun add(event: StreamEvent) {
        val nextKind: Kind
        val text: String
        when (event) {
            is StreamEvent.TextDelta -> {
                nextKind = Kind.TEXT
                text = event.text
            }
            is StreamEvent.ThinkingDelta -> {
                nextKind = Kind.THINKING
                text = event.text
            }
            else -> {
                // 引用、工具、思考结束等事件必须看到此前的完整文本。
                flush()
                emit(event)
                return
            }
        }
        if (text.isEmpty()) return
        if (kind != nextKind) flush()
        kind = nextKind
        pending.append(text)
        // 首字立即显示；限制突发输出的缓冲大小。
        if (!emittedFirstDelta || pending.length >= 8_192) flush()
    }

    fun flush() {
        if (pending.isEmpty()) return
        val event = when (checkNotNull(kind)) {
            Kind.TEXT -> StreamEvent.TextDelta(pending.toString())
            Kind.THINKING -> StreamEvent.ThinkingDelta(pending.toString())
        }
        pending.clear()
        kind = null
        emittedFirstDelta = true
        emit(event)
    }
}

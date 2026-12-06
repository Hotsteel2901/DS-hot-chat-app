// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Hotsteel2901

package com.hotsteel.deepseekhot

import com.hotsteel.deepseekhot.data.Citation
import com.hotsteel.deepseekhot.net.StreamEvent
import com.hotsteel.deepseekhot.net.StreamEventBatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamEventBatcherTest {
    @Test
    fun firstTokenIsImmediateAndBurstsAreMergedWithoutLoss() {
        val events = mutableListOf<StreamEvent>()
        val batcher = StreamEventBatcher { events.add(it) }
        batcher.add(StreamEvent.TextDelta("首"))
        assertEquals(listOf(StreamEvent.TextDelta("首")), events)

        repeat(1_000) { batcher.add(StreamEvent.TextDelta("字")) }
        assertEquals(1, events.size)
        batcher.flush()
        assertEquals(listOf(StreamEvent.TextDelta("首"), StreamEvent.TextDelta("字".repeat(1_000))), events)
    }

    @Test
    fun boundariesKeepThinkingToolsCitationsAndMetadataInOrder() {
        val input = listOf(
            StreamEvent.ThinkingDelta("思"),
            StreamEvent.ThinkingDelta("考"),
            StreamEvent.ThinkingDone,
            StreamEvent.ToolStart("tool", "search", "search", "search"),
            StreamEvent.ToolDone("tool"),
            StreamEvent.TextDelta("答"),
            StreamEvent.TextDelta("案"),
            StreamEvent.CitationAdded(Citation("https://example.com", "来源")),
            StreamEvent.Meta(title = "标题"),
            StreamEvent.Done,
        )
        val events = mutableListOf<StreamEvent>()
        val batcher = StreamEventBatcher { events.add(it) }
        input.forEach(batcher::add)
        assertEquals(input.take(5) + StreamEvent.TextDelta("答案") + input.drop(7), events)
    }

    @Test
    fun changingDeltaTypeFlushesPreviousText() {
        val events = mutableListOf<StreamEvent>()
        val batcher = StreamEventBatcher { events.add(it) }
        val input = listOf(
            StreamEvent.TextDelta("前"),
            StreamEvent.TextDelta("文"),
            StreamEvent.ThinkingDelta("思考"),
            StreamEvent.TextDelta("后文"),
        )
        input.forEach(batcher::add)
        batcher.flush()
        assertEquals(input, events)
    }

    @Test
    fun finalFlushPreservesPendingTextWithoutDoneAndIsIdempotent() {
        val events = mutableListOf<StreamEvent>()
        val batcher = StreamEventBatcher { events.add(it) }
        batcher.add(StreamEvent.TextDelta(""))
        assertTrue(events.isEmpty())
        batcher.add(StreamEvent.TextDelta("首字"))
        batcher.add(StreamEvent.TextDelta("停止或失败前收到的尾部"))
        batcher.flush()
        batcher.flush()
        assertEquals(
            listOf(StreamEvent.TextDelta("首字"), StreamEvent.TextDelta("停止或失败前收到的尾部")),
            events,
        )
    }

    @Test
    fun largeBurstFlushesBeforeNextTimerTick() {
        val events = mutableListOf<StreamEvent>()
        val batcher = StreamEventBatcher { events.add(it) }
        batcher.add(StreamEvent.TextDelta("首"))
        repeat(20_000) { batcher.add(StreamEvent.TextDelta("字")) }
        assertTrue(events.size > 1)
        batcher.flush()
        assertEquals("首" + "字".repeat(20_000), events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
        assertTrue(events.size < 10)
    }
}

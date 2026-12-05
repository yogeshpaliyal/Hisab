package com.yogeshpaliyal.hisab.core

import com.yogeshpaliyal.hisab.sync.Chunks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChunksTest {
    @Test
    fun long_messages_are_split_and_put_back_together() {
        val assembler = Chunks.Assembler()
        for (length in listOf(0, 1, 23_999, 24_000, 24_001, 100_000)) {
            val message = buildString { repeat(length) { append('a' + it % 26) } }
            val pieces = Chunks.split(message)
            assertTrue(pieces.all { it.length <= Chunks.MAX_CHARS + 2 })
            val results = pieces.mapNotNull { assembler.add(it) }
            assertEquals(listOf(message), results, "length $length")
        }
    }
}

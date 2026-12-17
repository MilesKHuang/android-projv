package com.projv.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryDocTest {
    private val seed = "# Memory\n\n## Profile\n- likes tea\n\n## Doing\n\n## Achievement\n"

    @Test
    fun appendAddsToTheSectionAndKeepsTheOtherSections() {
        val out = MemoryDoc.appendItem(seed, "Achievement", "想清楚了：先做小而完整的东西")
        assertTrue(out.contains("## Achievement\n- 想清楚了：先做小而完整的东西\n"))
        assertTrue(out.contains("## Profile\n- likes tea\n"))
        val map = MemoryDoc.parse(out)
        assertEquals(listOf("likes tea"), map["Profile"])
        assertEquals(1, map["Achievement"]!!.size)
    }

    @Test
    fun appendTrimsToTheSectionCapDroppingTheOldest() {
        var text = seed
        for (i in 0 until 11) text = MemoryDoc.appendItem(text, "Achievement", "item $i")
        val items = MemoryDoc.parse(text)["Achievement"]!!
        assertEquals(10, items.size)
        assertFalse(items.contains("item 0"))
        assertTrue(items.contains("item 10"))
    }

    @Test
    fun longItemIsCutTo120CharactersWithEllipsis() {
        val long = "a".repeat(200)
        val out = MemoryDoc.appendItem(seed, "Doing", long)
        val item = MemoryDoc.parse(out)["Doing"]!!.first()
        assertEquals(120, item.length)
        assertTrue(item.endsWith("..."))
    }

    @Test
    fun emptyItemIsIgnored() {
        assertEquals(seed.trimEnd('\n'), MemoryDoc.appendItem(seed, "Doing", "   ").trimEnd('\n'))
    }
}

package com.busycall.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The Kyocera cover card's one line and its scroll frames (values measured by MatChat on the DuraXV). */
class OuterDisplayTest {

    @Test fun `the line names the caller and the number`() {
        assertEquals("Anna Becker · Office · 104", CoverText.line("Anna Becker", "Office · 104", null))
        assertEquals("Silent · Anna · Office", CoverText.line("Anna", "Office", "Silent"))
        assertEquals("Anna", CoverText.line("Anna", "", null))
    }

    @Test fun `short text is one still frame`() {
        assertEquals(listOf("Anna"), CoverText.tickerFrames("Anna", 9, 3, 2))
    }

    @Test fun `long text scrolls, holds both ends and lands exactly on the end`() {
        val frames = CoverText.tickerFrames("Anna Becker · Office", 9, 3, 2)
        assertEquals(List(3) { "Anna Beck" }, frames.take(3))
        assertEquals(List(3) { "Anna Becker · Office".takeLast(9) }, frames.takeLast(3))
        assert(frames.all { it.length == 9 })
    }
}

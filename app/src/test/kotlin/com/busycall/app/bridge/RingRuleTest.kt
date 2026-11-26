package com.busycall.app.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

/** Silent switch and business hours per number (owner, 2026-11-26). 2026-11-26 is a Thursday. */
class RingRuleTest {

    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 11, day, hour, minute)
    private val nineToFive = BusinessHours(on = true)

    @Test fun `the switch silences, whatever the hours`() {
        assertTrue(RingRule.silent(true, BusinessHours(), at(26, 10)))
        assertFalse(RingRule.silent(false, BusinessHours(), at(26, 3)))
    }

    @Test fun `inside and outside nine to five on weekdays`() {
        assertFalse(RingRule.silent(false, nineToFive, at(26, 9)))      // opens at 9:00
        assertFalse(RingRule.silent(false, nineToFive, at(26, 16, 59)))
        assertTrue(RingRule.silent(false, nineToFive, at(26, 17)))      // closes at 17:00
        assertTrue(RingRule.silent(false, nineToFive, at(26, 8, 59)))
        assertTrue(RingRule.silent(false, nineToFive, at(28, 10)))      // Saturday
        assertFalse(RingRule.silent(false, nineToFive.copy(on = false), at(28, 10)))
    }

    @Test fun `overnight hours belong to the day they start`() {
        val nights = BusinessHours(true, setOf(DayOfWeek.FRIDAY), opens = 22 * 60, closes = 6 * 60)
        assertFalse(RingRule.silent(false, nights, at(27, 23)))         // Friday night
        assertFalse(RingRule.silent(false, nights, at(28, 5)))          // Saturday early morning
        assertTrue(RingRule.silent(false, nights, at(28, 23)))          // Saturday night
        assertTrue(RingRule.silent(false, nights, at(27, 12)))
    }

    @Test fun `stored form round-trips, and junk falls back to the default`() {
        val h = BusinessHours(true, setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), 8 * 60 + 30, 18 * 60)
        assertEquals(h, BusinessHours.decode(h.encode()))
        assertEquals(BusinessHours(), BusinessHours.decode(null))
        assertEquals(BusinessHours(), BusinessHours.decode("on;12;nope;60"))
    }
}

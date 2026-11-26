package com.busycall.app.bridge

import java.time.DayOfWeek
import java.time.LocalDateTime

/**
 * A number's business hours (owner, 2026-11-26): the days it's open and from when to when.
 * [opens] and [closes] are minutes after midnight; closing before opening means overnight
 * (22:00–06:00 runs into the next morning). Outside the hours calls ring silently.
 */
data class BusinessHours(
    val on: Boolean = false,
    /** Open days, Monday first. */
    val days: Set<DayOfWeek> = WEEKDAYS,
    val opens: Int = 9 * 60,
    val closes: Int = 17 * 60,
) {
    fun isOpen(at: LocalDateTime): Boolean {
        val minute = at.hour * 60 + at.minute
        return when {
            opens == closes -> at.dayOfWeek in days // all day on open days
            opens < closes -> at.dayOfWeek in days && minute >= opens && minute < closes
            // Overnight: the evening part belongs to today, the early-morning part to yesterday.
            minute >= opens -> at.dayOfWeek in days
            minute < closes -> at.dayOfWeek.minus(1) in days
            else -> false
        }
    }

    /** "on;12345;540;1020": on/off, open days (1 = Monday … 7 = Sunday), opens, closes. */
    fun encode(): String =
        listOf(if (on) "on" else "off", days.sorted().joinToString("") { it.value.toString() }, opens, closes).joinToString(";")

    companion object {
        val WEEKDAYS: Set<DayOfWeek> = setOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
        )

        /** The stored form back; anything unreadable is the default (off, Mon–Fri 9–17). */
        fun decode(text: String?): BusinessHours {
            val parts = text?.split(';') ?: return BusinessHours()
            if (parts.size != 4) return BusinessHours()
            val days = parts[1].mapNotNull { c -> c.digitToIntOrNull()?.takeIf { it in 1..7 }?.let(DayOfWeek::of) }.toSet()
            val opens = parts[2].toIntOrNull()?.takeIf { it in 0 until 24 * 60 } ?: return BusinessHours()
            val closes = parts[3].toIntOrNull()?.takeIf { it in 0 until 24 * 60 } ?: return BusinessHours()
            return BusinessHours(parts[0] == "on", days, opens, closes)
        }
    }
}

/**
 * Whether a call to one of the user's numbers rings out loud or silently (owner, 2026-11-26):
 * silent when the number's Silent switch is on, or its business hours are on and it's outside
 * them. No exceptions, contacts included. Pure, unit-tested; upstream asks through the
 * `ringFilter` hook (UPSTREAM.md). A silent call still shows its Incoming screen and is logged.
 */
object RingRule {
    fun silent(silentSwitch: Boolean, hours: BusinessHours, now: LocalDateTime): Boolean =
        silentSwitch || (hours.on && !hours.isOpen(now))
}

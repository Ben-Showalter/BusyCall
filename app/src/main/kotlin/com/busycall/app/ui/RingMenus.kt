package com.busycall.app.ui

import android.app.Activity
import com.busycall.app.bridge.Bridges
import com.busycall.app.bridge.BusinessHours
import com.tutpro.baresip.R
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * The Silent switch and Business hours of one number (owner, 2026-11-26), as menus that work
 * with the D-pad and touch (guide §2). Outside business hours calls ring silently.
 */
object RingMenus {

    /** "Silence calls" or "Ring again", one press. */
    fun silentItem(activity: Activity, numberId: String, onChange: () -> Unit): MenuItem {
        val silent = Bridges.current.silent(numberId)
        return MenuItem(
            activity.getString(if (silent) R.string.bc_ring_again else R.string.bc_ring_silence),
            activity.getString(if (silent) R.string.bc_ring_again_sub else R.string.bc_ring_silence_sub),
        ) {
            Bridges.current.setSilent(numberId, !silent)
            onChange()
        }
    }

    fun hoursItem(activity: Activity, numberId: String, onChange: () -> Unit): MenuItem =
        MenuItem(activity.getString(R.string.bc_hours_title), summary(activity, Bridges.current.businessHours(numberId))) {
            showHours(activity, numberId, onChange)
        }

    /** On/Off · Days… · Opens · Closes. Re-opens after each change so several can be made. */
    fun showHours(activity: Activity, numberId: String, onChange: () -> Unit) {
        val bridge = Bridges.current
        val h = bridge.businessHours(numberId)
        fun save(new: BusinessHours) {
            bridge.setBusinessHours(numberId, new)
            onChange()
            showHours(activity, numberId, onChange)
        }
        Menus.show(activity, activity.getString(R.string.bc_hours_title), listOf(
            MenuItem(
                activity.getString(if (h.on) R.string.bc_hours_turn_off else R.string.bc_hours_turn_on),
                activity.getString(R.string.bc_hours_rule),
            ) { save(h.copy(on = !h.on)) },
            MenuItem(activity.getString(R.string.bc_hours_days), days(activity, h.days)) { showDays(activity, h) { save(h.copy(days = it)) } },
            MenuItem(activity.getString(R.string.bc_hours_opens, time(h.opens))) {
                showTimes(activity, activity.getString(R.string.bc_hours_opens_title), h.opens) { save(h.copy(opens = it)) }
            },
            MenuItem(activity.getString(R.string.bc_hours_closes, time(h.closes))) {
                showTimes(activity, activity.getString(R.string.bc_hours_closes_title), h.closes) { save(h.copy(closes = it)) }
            },
        ), message = summary(activity, h))
    }

    /** The 7 days, OK ticks or unticks one; Done keeps them. */
    private fun showDays(activity: Activity, h: BusinessHours, picked: Set<DayOfWeek> = h.days, onDone: (Set<DayOfWeek>) -> Unit) {
        val items = DayOfWeek.values().map { day ->
            val on = day in picked
            MenuItem((if (on) "✓ " else "   ") + day.getDisplayName(TextStyle.FULL, Locale.getDefault())) {
                showDays(activity, h, if (on) picked - day else picked + day, onDone)
            }
        } + MenuItem(activity.getString(R.string.bc_hours_done)) { onDone(picked) }
        Menus.show(activity, activity.getString(R.string.bc_hours_days), items)
    }

    /** Every half hour; the current time is listed first so OK keeps it. */
    private fun showTimes(activity: Activity, title: String, current: Int, onPick: (Int) -> Unit) {
        val all = (0 until 48).map { it * 30 }
        val ordered = listOf(current) + all.filter { it != current }
        Menus.show(activity, title, ordered.map { minutes -> MenuItem(time(minutes)) { onPick(minutes) } })
    }

    /** "Off", or "Mon–Fri 9:00–17:00". */
    fun summary(activity: Activity, h: BusinessHours): String =
        if (!h.on) activity.getString(R.string.bc_hours_off)
        else activity.getString(R.string.bc_hours_summary, days(activity, h.days), time(h.opens), time(h.closes))

    /** "Mon–Fri", "Mon, Wed, Sat", "Every day", "No days". */
    fun days(activity: Activity, days: Set<DayOfWeek>): String {
        if (days.isEmpty()) return activity.getString(R.string.bc_hours_no_days)
        if (days.size == 7) return activity.getString(R.string.bc_hours_every_day)
        val sorted = days.sorted()
        fun short(d: DayOfWeek) = d.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        val consecutive = sorted.zipWithNext().all { (a, b) -> b.value == a.value + 1 }
        return if (consecutive && sorted.size >= 3) "${short(sorted.first())}–${short(sorted.last())}"
        else sorted.joinToString(", ") { short(it) }
    }

    /** 24-hour "9:00", "17:30". */
    fun time(minutes: Int): String = "%d:%02d".format(minutes / 60, minutes % 60)
}

package com.busycall.app.home

import com.busycall.app.bridge.CallDirection
import com.busycall.app.bridge.Place
import com.busycall.app.bridge.RecentUi

/**
 * Home's own copy of the call log it last showed (guide §6: cache the last result and draw it
 * right away). Upstream's log only exists once its service has started, which takes seconds
 * after a cold start; this lets Home show the log at once. App-private, like upstream's own
 * history file. One call per line, tab-separated. Pure, unit-tested.
 */
object HomeCache {
    const val FILE = "bc_home_cache"
    private const val VERSION = "v1"

    fun encode(calls: List<RecentUi>): String = buildString {
        append(VERSION).append('\n')
        for (c in calls) {
            append(listOf(
                c.peerName, c.peerUri, c.numberLabel, c.numberId,
                if (c.direction == CallDirection.In) "in" else "out",
                if (c.missed) "1" else "0",
                c.timeMillis?.toString().orEmpty(), c.startMillis?.toString().orEmpty(), c.stopMillis.toString(),
                c.place?.name.orEmpty(), c.place?.regions?.joinToString("/").orEmpty(),
                if (c.inContacts) "1" else "0",
            ).joinToString("\t") { clean(it) }).append('\n')
        }
    }

    /** The cached calls; empty for a missing, old or damaged file. */
    fun decode(text: String?): List<RecentUi> {
        val lines = text?.lines() ?: return emptyList()
        if (lines.firstOrNull() != VERSION) return emptyList()
        return try {
            lines.drop(1).filter { it.isNotEmpty() }.map { line ->
                val f = line.split('\t')
                require(f.size == 12)
                RecentUi(
                    peerName = f[0], peerUri = f[1], numberLabel = f[2], numberId = f[3],
                    direction = if (f[4] == "in") CallDirection.In else CallDirection.Out,
                    missed = f[5] == "1",
                    timeMillis = f[6].toLongOrNull(),
                    startMillis = f[7].toLongOrNull(),
                    stopMillis = f[8].toLong(),
                    place = f[9].takeIf { it.isNotEmpty() }?.let { Place(it, f[10].split('/').filter(String::isNotEmpty)) },
                    inContacts = f[11] == "1",
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
}

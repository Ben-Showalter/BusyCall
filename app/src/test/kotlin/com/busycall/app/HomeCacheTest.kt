package com.busycall.app

import com.busycall.app.bridge.CallDirection
import com.busycall.app.bridge.Place
import com.busycall.app.bridge.RecentUi
import com.busycall.app.home.HomeCache
import com.busycall.app.home.HomeProblem
import com.busycall.app.home.HomeViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home shows its cached log at once while the phone service starts (owner, 2026-11-26). */
class HomeCacheTest {

    private val calls = listOf(
        RecentUi("Anna\tB", "tel:+12165550142", "Office · 104", "sip:104@pbx", CallDirection.In, true, 1_000L, null, 1_000L,
            Place("Nova Scotia / Prince Edward Island", listOf("NS", "PE")), inContacts = true),
        RecentUi("Desk", "sip:100@pbx", "Office", "sip:104@pbx", CallDirection.Out, false, null, 5L, 9L),
    )

    @Test fun `rows round-trip, tabs in names don't break it`() {
        val back = HomeCache.decode(HomeCache.encode(calls))
        assertEquals(calls[1], back[1])
        assertEquals("Anna B", back[0].peerName)
        assertEquals(calls[0].copy(peerName = "Anna B"), back[0])
    }

    @Test fun `missing, old or damaged caches are ignored`() {
        assertTrue(HomeCache.decode(null).isEmpty())
        assertTrue(HomeCache.decode("v0\nx").isEmpty())
        assertTrue(HomeCache.decode("v1\nonly\ttwo").isEmpty())
    }

    @Test fun `while starting Home shows the cached log, then the live one`() {
        val bridge = FakeBridge(running = false, recents = mutableListOf(calls[1]))
        val vm = HomeViewModel(bridge, loader = { it.run() })
        vm.startupLog = calls
        val starting = vm.state()
        assertEquals(HomeProblem.Starting, starting.problem)
        assertEquals(2, starting.calls.size)
        bridge.running = true
        val live = vm.state()
        assertNull(live.problem)
        assertEquals(listOf(calls[1]), live.calls.map { it.recent })
        assertEquals(listOf(calls[1]), vm.liveLog)
    }
}

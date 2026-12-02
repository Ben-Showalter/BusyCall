package com.busycall.app.blocking

import com.busycall.app.bridge.Bridge
import com.busycall.app.bridge.BlockedUi
import com.busycall.app.bridge.Bridges
import com.busycall.app.ui.TimeLabel
import com.busycall.app.ui.TimeText
import java.time.ZoneId

data class BlockedRow(val item: BlockedUi, val time: TimeLabel)

/** Blocked calls (owner, 2026-11-20); plain class (see HomeViewModel). */
class BlockedViewModel(
    private val bridge: Bridge = Bridges.current,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    fun rows(): List<BlockedRow> {
        if (!bridge.isRunning()) return emptyList()
        val n = now()
        val z = zone()
        return bridge.blockedCalls(LIMIT).map { BlockedRow(it, TimeText.label(it.timeMillis, n, z)) }
    }

    /** Unblock: this caller always rings from now on, and the entry goes away. */
    fun unblock(row: BlockedRow) {
        bridge.allowCaller(row.item.peerUri)
        bridge.deleteBlocked(row.item)
    }

    fun delete(row: BlockedRow) = bridge.deleteBlocked(row.item)

    /** One blocked call again, by its caller and time (Blocked details); null once it's gone. */
    fun find(peerUri: String, timeMillis: Long): BlockedRow? = rows().firstOrNull { it.item.peerUri == peerUri && it.item.timeMillis == timeMillis }

    /** Call back, from the number it was to (AGENTS §6). Returns the (fromId, dial) pair. */
    fun callBackTarget(row: BlockedRow): Pair<String, String> = row.item.numberId to row.item.peerUri

    companion object {
        const val LIMIT = 200
    }
}

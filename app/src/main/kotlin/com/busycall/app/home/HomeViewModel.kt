package com.busycall.app.home

import com.busycall.app.bridge.Bridge
import com.busycall.app.bridge.Bridges
import com.busycall.app.bridge.NumberStatus
import com.busycall.app.bridge.RecentUi
import com.busycall.app.ui.TimeText
import java.time.ZoneId

/**
 * Home's logic. A plain class, not an androidx ViewModel: BusyCall screens use plain Activities,
 * and `configChanges` keeps them alive across a flip or rotation (guide §4).
 */
class HomeViewModel(
    private val bridge: Bridge = Bridges.current,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    var permissionsDenied = false

    /** Home's cached log (HomeCache), shown while the phone service starts. */
    var startupLog: List<RecentUi> = emptyList()

    /** The live log last read from upstream (empty until the service runs): what Home caches. */
    val liveLog: List<RecentUi> get() = cachedRecents

    // The call log, re-read from upstream only when its version changes (it's 200 entries).
    private var cachedVersion: Long? = null
    private var cachedRecents: List<RecentUi> = emptyList()

    private fun recents(): List<RecentUi> {
        val version = bridge.recentsVersion()
        if (version != cachedVersion) {
            cachedRecents = bridge.recents(CALL_LIMIT)
            cachedVersion = version
        }
        return cachedRecents
    }

    fun state(): HomeState {
        if (permissionsDenied) return HomeState(problem = HomeProblem.PermissionsDenied)
        val nowMillis = now()
        val zoneId = zone()
        if (!bridge.isRunning()) {
            // Starting: show the cached log at once (guide §6), the live one replaces it.
            return HomeState(problem = HomeProblem.Starting, calls = startupLog.map {
                HomeCallRow(it, TimeText.label(it.timeMillis, nowMillis, zoneId))
            })
        }
        val numbers = bridge.numbers()
        return HomeState(
            trouble = numbers.filter { it.status == NumberStatus.NoConnection }.map {
                HomeNumberRow(it.id, it.label, it.number, it.status, it.voicemailNew, it.isDefault, it.problem)
            },
            noNumbers = numbers.isEmpty(),
            calls = recents().map { HomeCallRow(it, TimeText.label(it.timeMillis, nowMillis, zoneId)) },
        )
    }

    /** Call back, from the number the call was on (AGENTS §6). Returns the (fromId, dial) pair. */
    fun callBackTarget(row: HomeCallRow): Pair<String, String> = row.recent.numberId to row.recent.peerUri

    fun delete(row: HomeCallRow) {
        bridge.deleteRecent(row.recent)
        cachedVersion = null
    }

    /**
     * Contacts at startup (AGENTS §7): ask once, as soon as the phone service is up (so the
     * microphone prompt has been answered first, guide §5: one at a time).
     */
    fun contactsStep(asked: Boolean, hasPermission: Boolean): ContactsStep = when {
        permissionsDenied || !bridge.isRunning() -> ContactsStep.Wait
        hasPermission -> if (bridge.contactsOn()) ContactsStep.Nothing else ContactsStep.SwitchOn
        asked -> ContactsStep.Nothing
        else -> ContactsStep.Ask
    }

    companion object {
        /** Rows are plain views, so the log is capped: the newest 200 calls. */
        const val CALL_LIMIT = 200
    }
}

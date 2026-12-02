package com.busycall.app.call

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import com.busycall.app.bridge.Bridges
import com.busycall.app.data.Prefs

/**
 * Blocks phone (SIM) calls **before Android rings** (owner, 2026-12-02: a blocked SIM call was
 * still not completely silent). While BusyCall is the phone's dialer, Android asks this service
 * about every incoming SIM call first; BusyCall's own blocking decides (`bridge/CallFilter`, the
 * same rules as the upstream `callFilter` hook), and a blocked call is rejected with no ring and
 * no notification, and logged in Blocked calls. Upstream's hook stays as the backstop.
 */
class BlockScreeningService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        Prefs.init(this)
        // Android 9 screens incoming calls only; 10+ also outgoing ones, which are never blocked.
        val incoming = Build.VERSION.SDK_INT < 29 || details.callDirection == Call.Details.DIRECTION_INCOMING
        val block = incoming && try {
            Bridges.current.screenSimCall(details.handle?.toString().orEmpty(), details.callerDisplayName.orEmpty())
        } catch (e: Exception) {
            false // never lose a call to an error here
        }
        val response = CallResponse.Builder()
            .setDisallowCall(block)
            .setRejectCall(block)
            .setSkipNotification(block)
            .setSkipCallLog(false)
            .build()
        respondToCall(details, response)
    }
}

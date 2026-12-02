package com.busycall.app.numbers

import com.busycall.app.bridge.CarrierReply
import com.busycall.app.numbers.forward.CarrierCodes
import com.busycall.app.numbers.forward.CarrierReading
import com.busycall.app.numbers.forward.CodeSet
import com.busycall.app.numbers.forward.ForwardMode
import com.busycall.app.numbers.forward.ForwardState
import com.busycall.app.numbers.forward.ForwardStatus
import com.busycall.app.numbers.forward.ForwardStore
import com.busycall.app.numbers.forward.ForwardViewModel
import com.busycall.app.numbers.forward.Forwarding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Forward SIM calls (owner, 2026-12-02): any carrier, switch only once the state is known. */
class ForwardTest {

    private class MemStore : ForwardStore {
        override var confirmed: ForwardState? = null
        override var target: String? = null
        override var codeSet: CodeSet? = null
        override var custom: CarrierCodes? = null
    }

    private fun vm(store: ForwardStore = MemStore(), cdma: Boolean = false, replies: Map<String, CarrierReply>, dialed: MutableList<String> = mutableListOf(), sent: MutableList<String> = mutableListOf()) =
        ForwardViewModel(store, cdma, { code, cb -> sent.add(code); cb(replies[code] ?: CarrierReply.Refused) }, { dialed.add(it) })

    @Test fun `codes for each kind of network`() {
        assertEquals("*21*2165550142#", CarrierCodes.GSM.codeFor(ForwardMode.Always, "2165550142"))
        assertEquals("*004*2165550142#", CarrierCodes.GSM.codeFor(ForwardMode.WhenUnanswered, "2165550142"))
        assertEquals("##002#", CarrierCodes.GSM.codeFor(ForwardMode.Off, ""))
        assertEquals("*722165550142", CarrierCodes.CDMA.codeFor(ForwardMode.Always, "2165550142"))
        assertEquals("*73", CarrierCodes.CDMA.codeFor(ForwardMode.Off, ""))
        assertFalse(CarrierCodes.CDMA.canReport)
        val custom = CarrierCodes("#1N", null, "#0", null, null)
        assertEquals(custom, CarrierCodes.decode(custom.encode()))
        assertNull(CarrierCodes.decode("no-n-here||x||"))
    }

    @Test fun `carrier answers are read loosely`() {
        assertEquals(CarrierReading.NotForwarded, Forwarding.read("Call forwarding\nVoice: Not forwarded"))
        assertEquals(CarrierReading.NotForwarded, Forwarding.read("Service has been deactivated"))
        assertEquals(CarrierReading.ForwardedTo("+12165550142"), Forwarding.read("Voice: +1 216-555-0142"))
        assertEquals(CarrierReading.Accepted, Forwarding.read("Registration was successful"))
        assertEquals(CarrierReading.Accepted, Forwarding.read("Servicio activado"))
        assertEquals(CarrierReading.Refused, Forwarding.read("Connection problem or invalid MMI code"))
        assertEquals(CarrierReading.Unclear, Forwarding.read("Hmm"))
    }

    @Test fun `gsm get status confirms, then the switch shows`() {
        val v = vm(replies = mapOf(
            "*#21#" to CarrierReply.Answer("Voice: Not forwarded"),
            "*#61#" to CarrierReply.Answer("Voice: Not forwarded"),
        ))
        assertFalse(v.showSwitch)
        v.getStatus {}
        assertEquals(ForwardStatus.Known(ForwardState(ForwardMode.Off)), v.status)
        assertTrue(v.showSwitch)
    }

    @Test fun `an unclear answer keeps the switch hidden`() {
        val v = vm(replies = mapOf("*#21#" to CarrierReply.Answer("Please wait")))
        v.getStatus {}
        assertEquals(ForwardStatus.Unclear, v.status)
        assertFalse(v.showSwitch)
    }

    @Test fun `a cdma carrier can't report, so Off is set and acknowledged through the dialer`() {
        val dialed = mutableListOf<String>()
        val store = MemStore()
        val v = vm(store, cdma = true, replies = emptyMap(), dialed = dialed)
        v.getStatus {}
        assertEquals(ForwardStatus.CantReport, v.status)
        assertFalse(v.showSwitch)
        v.setOffNow {}
        assertEquals(listOf("*73"), dialed) // background refused: the dialer
        v.dialerResult(worked = true) {}
        assertEquals(ForwardState(ForwardMode.Off), store.confirmed)
        assertTrue(v.showSwitch)
    }

    @Test fun `forwarding always is shown only once the carrier accepts it`() {
        val store = MemStore()
        val sent = mutableListOf<String>()
        val v = vm(store, replies = mapOf(
            "*#21#" to CarrierReply.Answer("Not forwarded"), "*#61#" to CarrierReply.Answer("Not forwarded"),
            "*21*2165550142#" to CarrierReply.Answer("Registration was successful"),
        ), sent = sent)
        v.getStatus {}
        assertTrue(v.setTarget("(216) 555-0142"))
        v.setMode(ForwardMode.Always) {}
        assertEquals(ForwardStatus.Known(ForwardState(ForwardMode.Always, "2165550142")), v.status)
        assertEquals(ForwardState(ForwardMode.Always, "2165550142"), store.confirmed)
        assertTrue("*21*2165550142#" in sent)
    }

    @Test fun `a refused change is not shown as done`() {
        val store = MemStore().apply { confirmed = ForwardState(ForwardMode.Off); target = "2165550142" }
        val v = vm(store, replies = mapOf("*21*2165550142#" to CarrierReply.Answer("Service not allowed")))
        v.setMode(ForwardMode.Always) {}
        assertEquals(ForwardStatus.NotAccepted, v.status)
        assertEquals(ForwardState(ForwardMode.Off), store.confirmed)
    }

    @Test fun `no permission and no reply say so`() {
        assertEquals(ForwardStatus.NeedsPermission, vm(replies = mapOf("*#21#" to CarrierReply.NoPermission)).apply { getStatus {} }.status)
        assertEquals(ForwardStatus.NoReply, vm(replies = mapOf("*#21#" to CarrierReply.NoReply)).apply { getStatus {} }.status)
        assertFalse(vm(replies = emptyMap()).setTarget("12"))
    }
}

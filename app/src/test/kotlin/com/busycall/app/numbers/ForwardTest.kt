package com.busycall.app.numbers

import com.busycall.app.bridge.CarrierReply
import com.busycall.app.numbers.forward.Carrier
import com.busycall.app.numbers.forward.CarrierCodes
import com.busycall.app.numbers.forward.CarrierReading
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

/** Forward SIM calls (owner, 2026-12-02): the owner picks the carrier; switch only once known. */
class ForwardTest {

    private class MemStore(c: Carrier? = Carrier.Att) : ForwardStore {
        override var confirmed: ForwardState? = null
        override var target: String? = null
        override var carrier: Carrier? = c
        override var custom: CarrierCodes? = null
    }

    private fun vm(store: ForwardStore = MemStore(), replies: Map<String, CarrierReply>, dialed: MutableList<String> = mutableListOf(), sent: MutableList<String> = mutableListOf()) =
        ForwardViewModel(store, { code, cb -> sent.add(code); cb(replies[code] ?: CarrierReply.Refused) }, { dialed.add(it) })

    @Test fun `codes for each carrier`() {
        val n = "2165550142"
        assertEquals("*21*$n#", CarrierCodes.of(Carrier.Att, null).codeFor(ForwardMode.Always, n))
        assertEquals("**21*$n#", CarrierCodes.of(Carrier.TMobile, null).codeFor(ForwardMode.Always, n))
        assertEquals("*72$n", CarrierCodes.of(Carrier.Verizon, null).codeFor(ForwardMode.Always, n))
        assertEquals("*71$n", CarrierCodes.of(Carrier.Verizon, null).codeFor(ForwardMode.WhenUnanswered, n))
        assertEquals("*73", CarrierCodes.of(Carrier.UsCellular, null).codeFor(ForwardMode.Off, ""))
        assertFalse(CarrierCodes.of(Carrier.Verizon, null).canReport)
        val custom = CarrierCodes("#1N", null, "#0", null, null)
        assertEquals(custom, CarrierCodes.decode(custom.encode()))
        assertNull(CarrierCodes.decode("no-n-here||x||"))
    }

    @Test fun `nothing happens until a carrier is chosen`() {
        val sent = mutableListOf<String>()
        val v = vm(MemStore(c = null), replies = emptyMap(), sent = sent)
        v.getStatus {}
        assertEquals(ForwardStatus.NeedsCarrier, v.status)
        assertTrue(sent.isEmpty())
        v.chooseCarrier(Carrier.Verizon)
        assertEquals(Carrier.Verizon, v.carrier)
    }

    @Test fun `carrier answers are read loosely`() {
        assertEquals(CarrierReading.NotForwarded, Forwarding.read("Call forwarding\nVoice: Not forwarded"))
        assertEquals(CarrierReading.ForwardedTo("+12165550142"), Forwarding.read("Voice: +1 216-555-0142"))
        assertEquals(CarrierReading.Accepted, Forwarding.read("Registration was successful"))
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

    @Test fun `an unclear, refused or unanswered status offers turning it off, switch hidden`() {
        for (reply in listOf(CarrierReply.Answer("Please wait"), CarrierReply.Refused, CarrierReply.NoReply)) {
            val v = vm(replies = mapOf("*#21#" to reply))
            v.getStatus {}
            assertEquals(ForwardStatus.CantReport, v.status)
            assertFalse(v.showSwitch)
        }
    }

    @Test fun `verizon codes are dialed, never sent in the background`() {
        val sent = mutableListOf<String>()
        val dialed = mutableListOf<String>()
        val store = MemStore(Carrier.Verizon)
        val v = vm(store, replies = emptyMap(), dialed = dialed, sent = sent)
        v.getStatus {}
        assertEquals(ForwardStatus.CantReport, v.status)
        v.setOffNow {}
        assertEquals(listOf("*73"), dialed)
        v.dialerResult(worked = true) {}
        assertTrue(v.showSwitch)
        assertTrue(v.setTarget("2165550142"))
        v.setMode(ForwardMode.Always) {}
        assertEquals("*722165550142", dialed.last())
        v.dialerResult(worked = true) {}
        assertEquals(ForwardState(ForwardMode.Always, "2165550142"), store.confirmed)
        assertTrue(sent.isEmpty())
    }

    @Test fun `forwarding always is shown only once the carrier accepts it`() {
        val store = MemStore()
        val v = vm(store, replies = mapOf(
            "*#21#" to CarrierReply.Answer("Not forwarded"), "*#61#" to CarrierReply.Answer("Not forwarded"),
            "*21*2165550142#" to CarrierReply.Answer("Registration was successful"),
        ))
        v.getStatus {}
        assertTrue(v.setTarget("(216) 555-0142"))
        v.setMode(ForwardMode.Always) {}
        assertEquals(ForwardState(ForwardMode.Always, "2165550142"), store.confirmed)
    }

    @Test fun `a refused change is not shown as done`() {
        val store = MemStore().apply { confirmed = ForwardState(ForwardMode.Off); target = "2165550142" }
        val v = vm(store, replies = mapOf("*21*2165550142#" to CarrierReply.Answer("Service not allowed")))
        v.setMode(ForwardMode.Always) {}
        assertEquals(ForwardStatus.NotAccepted, v.status)
        assertEquals(ForwardState(ForwardMode.Off), store.confirmed)
    }

    @Test fun `no permission says so and a bad number is refused`() {
        assertEquals(ForwardStatus.NeedsPermission, vm(replies = mapOf("*#21#" to CarrierReply.NoPermission)).apply { getStatus {} }.status)
        assertFalse(vm(replies = emptyMap()).setTarget("12"))
    }
}

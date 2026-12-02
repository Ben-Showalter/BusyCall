package com.busycall.app.numbers.forward

import com.busycall.app.bridge.CarrierReply

/** Where Forward SIM calls keeps what it knows (BusyCall's Prefs; a map in tests). */
interface ForwardStore {
    var confirmed: ForwardState?
    var target: String?
    var codeSet: CodeSet?
    var custom: CarrierCodes?
}

/** What the screen shows under Get status. */
sealed class ForwardStatus {
    object NotChecked : ForwardStatus()
    object Working : ForwardStatus()
    /** Known for sure: the switch and "To" show. */
    data class Known(val state: ForwardState) : ForwardStatus()
    /** This carrier can't report forwarding: offer "Set it to Off now". */
    object CantReport : ForwardStatus()
    /** The carrier answered, but not clearly: its words are shown, the switch stays hidden. */
    object Unclear : ForwardStatus()
    /** The carrier refused the change (its words shown); Retry. */
    object NotAccepted : ForwardStatus()
    /** No answer in time; Retry. */
    object NoReply : ForwardStatus()
    /** The phone permission is needed first. */
    object NeedsPermission : ForwardStatus()
    /** The code went out through the dialer: ask the owner what the carrier said. */
    data class AskWhatHappened(val pending: ForwardState?) : ForwardStatus()
}

/**
 * Forward SIM calls (owner, 2026-12-02): so a phone-system "press 1" IVR can stop robocalls to
 * the mobile number. The switch shows only once the state is **known** — the carrier reported
 * it, or BusyCall set it and the carrier (or the owner, after the dialer) confirmed it.
 * Works with any carrier: GSM or CDMA codes from the phone type, or custom codes; codes run in
 * the background, or through the dialer when the carrier won't. Pure: the carrier is reached
 * through [runCode] and [dial].
 */
class ForwardViewModel(
    private val store: ForwardStore,
    private val simIsCdma: Boolean,
    /** The SIM's MCC-MNC (Verizon-style carriers use `*72` even on a GSM-type phone). */
    private val simOperator: String?,
    private val runCode: (String, (CarrierReply) -> Unit) -> Unit,
    private val dial: (String) -> Unit,
) {
    var status: ForwardStatus = store.confirmed?.let { ForwardStatus.Known(it) } ?: ForwardStatus.NotChecked
        private set

    /** The carrier's own words from the last answer, shown under the status. */
    var carrierWords: String? = null
        private set

    /** What Automatic picks: CDMA-style codes for a CDMA phone or a `*72` carrier, else GSM. */
    val detected: CodeSet get() = if (simIsCdma || StarCodeCarriers.usesStar72(simOperator)) CodeSet.Cdma else CodeSet.Gsm
    val codeSet: CodeSet get() = store.codeSet ?: detected

    /** `*72`-style codes are real calls to the carrier: dialed directly, never sent in the background. */
    private val dialsDirectly: Boolean get() = codeSet == CodeSet.Cdma
    val codes: CarrierCodes get() = CarrierCodes.of(codeSet, store.custom)
    val target: String? get() = store.target

    /** The Forward / To rows show only when the state is known. */
    val showSwitch: Boolean get() = status is ForwardStatus.Known

    /** Modes this carrier's codes offer. */
    val modes: List<ForwardMode> get() = listOfNotNull(
        ForwardMode.Off, ForwardMode.Always, ForwardMode.WhenUnanswered.takeIf { codes.unanswered != null },
    )

    fun getStatus(onChange: () -> Unit) {
        val c = codes
        if (!c.canReport) {
            status = ForwardStatus.CantReport
            onChange()
            return
        }
        status = ForwardStatus.Working
        onChange()
        runCode(c.statusAlways!!) { reply ->
            when (reply) {
                is CarrierReply.Answer -> {
                    val always = Forwarding.read(reply.text)
                    carrierWords = reply.text
                    val second = c.statusUnanswered
                    if (always == CarrierReading.NotForwarded && second != null) {
                        runCode(second) { r2 ->
                            val unanswered = (r2 as? CarrierReply.Answer)?.let { carrierWords = it.text; Forwarding.read(it.text) }
                            settle(Forwarding.statusFrom(always, unanswered ?: CarrierReading.NotForwarded), onChange)
                        }
                    } else {
                        settle(Forwarding.statusFrom(always, null), onChange)
                    }
                }
                CarrierReply.NoPermission -> { status = ForwardStatus.NeedsPermission; onChange() }
                // No answer or refused: this carrier doesn't report it. Offer the known starting point.
                else -> { status = ForwardStatus.CantReport; onChange() }
            }
        }
    }

    /** Sends [mode] (to the saved target) and shows it only once accepted. */
    fun setMode(mode: ForwardMode, onChange: () -> Unit) {
        val number = store.target
        val code = if (mode == ForwardMode.Off) codes.off else number?.let { codes.codeFor(mode, it) }
        if (code == null) return
        val wanted = ForwardState(mode, if (mode == ForwardMode.Off) "" else number.orEmpty())
        if (dialsDirectly) {
            dial(code)
            status = ForwardStatus.AskWhatHappened(wanted)
            onChange()
            return
        }
        status = ForwardStatus.Working
        onChange()
        runCode(code) { reply ->
            when (reply) {
                is CarrierReply.Answer -> {
                    carrierWords = reply.text
                    if (Forwarding.accepted(Forwarding.read(reply.text), mode)) confirm(wanted) else status = ForwardStatus.NotAccepted
                    onChange()
                }
                else -> fallback(reply, code, wanted, onChange)
            }
        }
    }

    /** "Set it to Off now", for carriers that can't report: the known starting point. */
    fun setOffNow(onChange: () -> Unit) = setMode(ForwardMode.Off, onChange)

    /** The number to forward to; returns false when it isn't a usable number. */
    fun setTarget(typed: String): Boolean {
        store.target = Forwarding.cleanNumber(typed) ?: return false
        return true
    }

    /** After the dialer: the owner says whether the carrier confirmed it. */
    fun dialerResult(worked: Boolean, forwardedNow: Boolean = false, onChange: () -> Unit) {
        val asked = status as? ForwardStatus.AskWhatHappened ?: return
        val pending = asked.pending
        status = when {
            pending != null && worked -> { confirm(pending); ForwardStatus.Known(pending) }
            pending != null -> ForwardStatus.NotAccepted
            // A status check through the dialer: the owner read the answer.
            else -> {
                val state = if (forwardedNow) ForwardState(ForwardMode.Always, store.target.orEmpty()) else ForwardState(ForwardMode.Off)
                confirm(state)
                ForwardStatus.Known(state)
            }
        }
        onChange()
    }

    fun useCodes(set: CodeSet, custom: CarrierCodes? = null) {
        store.codeSet = set
        if (custom != null) store.custom = custom
        // Other codes: what was known may not hold, check again.
        store.confirmed = null
        status = ForwardStatus.NotChecked
        carrierWords = null
    }

    fun permissionGranted(onChange: () -> Unit) {
        status = ForwardStatus.NotChecked
        onChange()
    }

    private fun settle(state: ForwardState?, onChange: () -> Unit) {
        // An answer BusyCall can't read: treat it like a carrier that doesn't report.
        if (state != null) confirm(state) else status = ForwardStatus.CantReport
        onChange()
    }

    private fun confirm(state: ForwardState) {
        store.confirmed = state
        if (state.target.isNotEmpty()) store.target = state.target
        status = ForwardStatus.Known(state)
    }

    private fun fallback(reply: CarrierReply, code: String, pending: ForwardState?, onChange: () -> Unit) {
        status = when (reply) {
            CarrierReply.NoPermission -> ForwardStatus.NeedsPermission
            CarrierReply.NoReply -> ForwardStatus.NoReply
            else -> {
                // The carrier won't take it in the background: the ordinary way, then ask.
                dial(code)
                ForwardStatus.AskWhatHappened(pending)
            }
        }
        onChange()
    }
}

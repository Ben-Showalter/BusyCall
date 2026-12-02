package com.busycall.app.numbers.forward

/**
 * The owner's carrier, chosen by hand (owner, 2026-12-02: never detected). Resellers use their
 * network's codes: Visible, US Mobile Warp, Straight Talk/Total on Verizon → Verizon;
 * Cricket, Consumer Cellular, US Mobile Dark Star → AT&T; Metro, Mint, Google Fi,
 * US Mobile Light Speed → T-Mobile.
 */
enum class Carrier(val key: String) {
    Verizon("verizon"),
    Att("att"),
    TMobile("tmobile"),
    UsCellular("uscellular"),
    /** Typed by the owner. */
    Custom("custom");

    /** `*72`-family codes are real calls to the carrier: dialed, never sent in the background. */
    val dialsCodes: Boolean get() = this == Verizon || this == UsCellular

    companion object {
        fun of(key: String?): Carrier? = values().firstOrNull { it.key == key }
    }
}

/** What the SIM's calls do. */
enum class ForwardMode(val key: String) {
    Off("off"),
    Always("always"),
    /** Busy, no answer, or no signal. */
    WhenUnanswered("unanswered");

    companion object {
        fun of(key: String?): ForwardMode? = values().firstOrNull { it.key == key }
    }
}

/**
 * The codes for one carrier. `N` in a code stands for the number to forward to.
 * [statusAlways]/[statusUnanswered] are null when the carrier can't report forwarding.
 */
data class CarrierCodes(
    val always: String,
    val unanswered: String?,
    val off: String,
    val statusAlways: String?,
    val statusUnanswered: String?,
) {
    val canReport: Boolean get() = statusAlways != null

    fun codeFor(mode: ForwardMode, number: String): String? = when (mode) {
        ForwardMode.Off -> off
        ForwardMode.Always -> always.replace("N", number)
        ForwardMode.WhenUnanswered -> unanswered?.replace("N", number)
    }

    /** Stored form of custom codes: the five fields joined by `|`. */
    fun encode(): String = listOf(always, unanswered.orEmpty(), off, statusAlways.orEmpty(), statusUnanswered.orEmpty()).joinToString("|")

    companion object {
        /** AT&T and most GSM carriers. */
        val ATT = CarrierCodes("*21*N#", "*004*N#", "##002#", "*#21#", "*#61#")
        /** T-Mobile registers and turns on with the double star. */
        val TMOBILE = CarrierCodes("**21*N#", "**004*N#", "##002#", "*#21#", "*#61#")
        /** Verizon and US Cellular: no status code. */
        val STAR72 = CarrierCodes("*72N", "*71N", "*73", null, null)

        fun decode(text: String?): CarrierCodes? {
            val f = text?.split('|') ?: return null
            if (f.size != 5 || f[0].isBlank() || f[2].isBlank() || 'N' !in f[0]) return null
            return CarrierCodes(f[0], f[1].ifBlank { null }, f[2], f[3].ifBlank { null }, f[4].ifBlank { null })
        }

        fun of(carrier: Carrier, custom: CarrierCodes?): CarrierCodes = when (carrier) {
            Carrier.Verizon, Carrier.UsCellular -> STAR72
            Carrier.Att -> ATT
            Carrier.TMobile -> TMOBILE
            Carrier.Custom -> custom ?: ATT
        }
    }
}

/** What a carrier's reply says, read loosely (carriers word it differently, in any language). */
sealed class CarrierReading {
    object NotForwarded : CarrierReading()
    data class ForwardedTo(val number: String?) : CarrierReading()
    /** A change was accepted ("Registration was successful", "Activated"). */
    object Accepted : CarrierReading()
    object Refused : CarrierReading()
    object Unclear : CarrierReading()
}

/** A state BusyCall knows for sure: confirmed by the carrier, or set and acknowledged. */
data class ForwardState(val mode: ForwardMode, val target: String = "") {
    fun encode(): String = "${mode.key};$target"

    companion object {
        fun decode(text: String?): ForwardState? {
            val parts = text?.split(';', limit = 2) ?: return null
            val mode = ForwardMode.of(parts.getOrNull(0)) ?: return null
            return ForwardState(mode, parts.getOrNull(1).orEmpty())
        }
    }
}

/** Forward SIM calls (owner, 2026-12-02): codes and carrier replies. Pure, unit-tested. */
object Forwarding {

    private val offWords = Regex(
        "not (active|forwarded|registered|provisioned)|deactivat|disabled|inactive|erased|cancel|no forward|" +
            "desactivad|no activ|no reenv|no desv",
        RegexOption.IGNORE_CASE,
    )
    private val doneWords = Regex(
        "success|activated|registered|enabled|was set|accepted|complete|activad|registrad|exitos",
        RegexOption.IGNORE_CASE,
    )
    private val refusedWords = Regex(
        "fail|error|not allowed|not supported|unknown|invalid|rejected|denied|fall[oó]|no permitid|no disponible",
        RegexOption.IGNORE_CASE,
    )
    private val phone = Regex("\\+?[0-9][0-9 ()\\-.]{6,}[0-9]")

    /** Reads a carrier reply. Status answers name the number when forwarding is on. */
    fun read(reply: String): CarrierReading {
        val text = reply.trim()
        if (text.isEmpty()) return CarrierReading.Unclear
        val number = phone.find(text)?.value?.filter { it.isDigit() || it == '+' }
        return when {
            refusedWords.containsMatchIn(text) && !doneWords.containsMatchIn(text) -> CarrierReading.Refused
            offWords.containsMatchIn(text) -> CarrierReading.NotForwarded
            number != null -> CarrierReading.ForwardedTo(number)
            doneWords.containsMatchIn(text) -> CarrierReading.Accepted
            else -> CarrierReading.Unclear
        }
    }

    /**
     * The status from the two status answers (always, then unanswered). Null = not confirmed
     * (unclear or refused), so the switch stays hidden.
     */
    fun statusFrom(always: CarrierReading, unanswered: CarrierReading?): ForwardState? = when (always) {
        is CarrierReading.ForwardedTo -> ForwardState(ForwardMode.Always, always.number.orEmpty())
        CarrierReading.NotForwarded -> when (unanswered) {
            null, CarrierReading.NotForwarded -> ForwardState(ForwardMode.Off)
            is CarrierReading.ForwardedTo -> ForwardState(ForwardMode.WhenUnanswered, unanswered.number.orEmpty())
            else -> null
        }
        else -> null
    }

    /** After sending a change: did the carrier accept it? */
    fun accepted(reading: CarrierReading, mode: ForwardMode): Boolean = when (reading) {
        CarrierReading.Accepted -> true
        is CarrierReading.ForwardedTo -> mode != ForwardMode.Off
        CarrierReading.NotForwarded -> mode == ForwardMode.Off
        else -> false
    }

    /** A number to forward to, as the codes want it: digits and a leading +. */
    fun cleanNumber(typed: String): String? {
        val digits = typed.trim().let { t -> (if (t.startsWith("+")) "+" else "") + t.filter { it.isDigit() } }
        return digits.takeIf { it.count(Char::isDigit) in 3..15 }
    }
}

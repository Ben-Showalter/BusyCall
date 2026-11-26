package com.busycall.app.ui

import android.app.Notification
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.busycall.app.bridge.Bridges
import com.busycall.app.bridge.CallState
import com.tutpro.baresip.R

/**
 * The Kyocera outer display (cover screen) card for a ringing call (guide docs/platform.md,
 * "Outer display"; AGENTS §8). Ported from MatChat's working `CoverScreenNotifier`, which the
 * guide's rules came from: the OEM `jp.kyocera.sublcd.SubLcdManager` reached by reflection on
 * `Notification.Builder.extend()`. The card draws a square icon and **one line** only, so long
 * lines scroll by reposting the same card id. Everything is wrapped in try/catch: on any other
 * phone this does nothing.
 *
 * The card stays up only while the call rings: each frame checks the call, and the card is
 * cancelled once it's answered, declined, blocked or gone. While the flip is open (screen
 * interactive) nothing is posted, since the main screen shows the call.
 * Never call `SubLcdManager.notifyIconToAnnunciatorTray` (it crashed SystemUI on the DuraXV).
 */
object OuterDisplay {

    /** The rich-card template (`k_sublcd_template_5`), category and priority MatChat confirmed. */
    private const val LAYOUT_RICH_CARD = 0x010900af
    private const val CATEGORY = 2
    private const val PRIORITY = 0
    private const val CARD_ID = 7101

    /** Characters beside a 96 px icon (MatChat's ruler card on the DuraXV). */
    const val WINDOW = 9
    const val STEP_CHARS = 2
    const val PAUSE_FRAMES = 3
    private const val STEP_MS = 400L
    /** Each frame outlasts the step, so the card stays up between frames. */
    private const val HOLD_MS = 1_500
    /** A ringing call ends on its own long before this; a safety stop. */
    private const val MAX_RING_MS = 120_000L

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var ticker: Runnable? = null

    /** Shows "Anna Becker · Office" (scrolling) while call [callId] rings. */
    fun showRinging(context: Context, callId: Long, line: String) {
        val app = context.applicationContext
        main.post {
            stop(app)
            val frames = CoverText.tickerFrames(line, WINDOW, PAUSE_FRAMES, STEP_CHARS)
            val power = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val started = System.currentTimeMillis()
            val run = object : Runnable {
                private var frame = 0
                private var shown = false
                override fun run() {
                    val ringing = Bridges.current.calls().any { it.id == callId && it.state == CallState.Ringing }
                    if (!ringing || System.currentTimeMillis() - started > MAX_RING_MS) {
                        stop(app)
                        return
                    }
                    if (power?.isInteractive == true) {
                        // Flip open: the main screen shows the call. Clear the cover once.
                        if (shown) { cancel(app); shown = false }
                    } else {
                        post(app, frames[frame % frames.size])
                        shown = true
                        frame++
                    }
                    main.postDelayed(this, STEP_MS)
                }
            }
            ticker = run
            run.run()
        }
    }

    private fun stop(context: Context) {
        ticker?.let(main::removeCallbacks)
        ticker = null
        cancel(context)
    }

    private fun post(context: Context, text: String) {
        try {
            val managerClass = Class.forName("jp.kyocera.sublcd.SubLcdManager")
            val manager = managerClass.getMethod("getInstance", Context::class.java).invoke(null, context)
            managerClass.getMethod("notify", Int::class.javaPrimitiveType, Notification::class.java)
                .invoke(manager, CARD_ID, card(context, text))
        } catch (e: Throwable) {
            // Not a Kyocera, or a different OEM API: nothing to show.
        }
    }

    private fun cancel(context: Context) {
        try {
            val managerClass = Class.forName("jp.kyocera.sublcd.SubLcdManager")
            val manager = managerClass.getMethod("getInstance", Context::class.java).invoke(null, context)
            managerClass.getMethod("cancel", Int::class.javaPrimitiveType).invoke(manager, CARD_ID)
        } catch (e: Throwable) {
            // Nothing to clear.
        }
    }

    /** A Notification carrying the sub-LCD extender; never posted through NotificationManager. */
    @Suppress("DEPRECATION")
    private fun card(context: Context, text: String): Notification {
        val extenderClass = Class.forName("jp.kyocera.sublcd.SubLcdNotificationExtender")
        val extender = extenderClass.getConstructor(Context::class.java).newInstance(context)
        val int = Int::class.javaPrimitiveType
        extenderClass.getMethod("setCategory", int).invoke(extender, CATEGORY)
        extenderClass.getMethod("setLayout", int).invoke(extender, LAYOUT_RICH_CARD)
        extenderClass.getMethod("setPriority", int).invoke(extender, PRIORITY)
        // Resource id only, square, 96 px drawable-nodpi drew best (guide).
        extenderClass.getMethod("setIcon", int).invoke(extender, R.drawable.bc_cover_call)
        extenderClass.getMethod("setText", CharSequence::class.java).invoke(extender, text)
        extenderClass.getMethod("setDuration", int).invoke(extender, HOLD_MS)
        val builder = Notification.Builder(context)
            .setSmallIcon(R.drawable.bc_cover_call)
            .setContentText(text)
        Notification.Builder::class.java.getMethod("extend", Notification.Extender::class.java).invoke(builder, extender)
        return builder.build()
    }
}

/** The cover card's text, without Android (unit-tested). */
object CoverText {
    /**
     * One scroll pass over [text], [window] characters per frame: the start held [pauseSteps]
     * frames, [step] characters per frame to the end (the last frame lands exactly on the end),
     * the end held. The pass repeats from the start, never wrapping the end into the start.
     */
    fun tickerFrames(text: String, window: Int, pauseSteps: Int, step: Int = 1): List<String> {
        if (text.length <= window) return listOf(text)
        val lastStart = text.length - window
        val moving = (step until lastStart step step).toList()
        val starts = List(pauseSteps) { 0 } + moving + List(pauseSteps) { lastStart }
        return starts.map { text.substring(it, it + window) }
    }

    /** "Anna Becker · Office", with "Silent · " first for a call that rings silently. */
    fun line(name: String, numberLabel: String, silentPrefix: String?): String =
        listOfNotNull(silentPrefix, name, numberLabel.ifEmpty { null }).joinToString(" · ")
}

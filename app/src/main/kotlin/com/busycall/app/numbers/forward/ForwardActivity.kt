package com.busycall.app.numbers.forward

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.busycall.app.bridge.Bridges
import com.busycall.app.bridge.PeerName
import com.busycall.app.data.Prefs
import com.busycall.app.ui.FlipBaseActivity
import com.busycall.app.ui.MenuItem
import com.busycall.app.ui.Menus
import com.busycall.app.ui.RowTone
import com.busycall.app.ui.Rows
import com.tutpro.baresip.R

/**
 * Forward SIM calls (Numbers › Phone (SIM) › Forward calls…; owner, 2026-12-02): so the phone
 * system's "press 1" IVR can stop robocalls to the mobile number. Get status first; Forward and
 * To only appear once the state is known ([ForwardViewModel]). Options: Carrier codes….
 */
class ForwardActivity : FlipBaseActivity() {

    private lateinit var viewModel: ForwardViewModel
    private lateinit var statusText: TextView
    private lateinit var words: TextView
    private lateinit var rows: LinearLayout
    private var askOnResume = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.bc_activity_forward)
        findViewById<TextView>(R.id.bc_title).setText(R.string.bc_forward_title)
        findViewById<TextView>(R.id.bc_forward_note).text = getString(R.string.bc_forward_note, getString(R.string.app_name))
        statusText = findViewById(R.id.bc_forward_status)
        words = findViewById(R.id.bc_forward_words)
        rows = findViewById(R.id.bc_forward_rows)
        val bridge = Bridges.current
        viewModel = ForwardViewModel(
            PrefsForwardStore,
            runCode = { code, onReply -> bridge.runCarrierCode(this, code, onReply) },
            dial = { code ->
                askOnResume = true
                bridge.dialCarrierCode(this, code)
            },
        )
        findViewById<TextView>(R.id.bc_forward_get_status).apply {
            paint.isFakeBoldText = true
            setOnClickListener { viewModel.getStatus(::render) }
            post { if (currentFocus == null) requestFocus() }
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        // Back from the dialer: ask what the carrier said.
        if (askOnResume && viewModel.status is ForwardStatus.AskWhatHappened) {
            askOnResume = false
            askWhatHappened()
        }
    }

    private fun render() {
        val status = viewModel.status
        statusText.text = when (status) {
            ForwardStatus.NotChecked -> getString(R.string.bc_forward_not_checked)
            ForwardStatus.Working -> getString(R.string.bc_forward_working)
            is ForwardStatus.Known -> when (status.state.mode) {
                ForwardMode.Off -> getString(R.string.bc_forward_off)
                ForwardMode.Always -> getString(R.string.bc_forward_always, shown(status.state.target))
                ForwardMode.WhenUnanswered -> getString(R.string.bc_forward_unanswered, shown(status.state.target))
            }
            ForwardStatus.CantReport -> getString(R.string.bc_forward_cant_report)
            ForwardStatus.Unclear -> getString(R.string.bc_forward_unclear)
            ForwardStatus.NotAccepted -> getString(R.string.bc_forward_not_accepted)
            ForwardStatus.NoReply -> getString(R.string.bc_forward_no_reply)
            ForwardStatus.NeedsPermission -> getString(R.string.bc_forward_need_permission)
            ForwardStatus.NeedsCarrier -> getString(R.string.bc_forward_need_carrier)
            is ForwardStatus.AskWhatHappened -> getString(R.string.bc_forward_working)
        }
        Rows.tone(statusText, when (status) {
            ForwardStatus.Unclear, ForwardStatus.NotAccepted, ForwardStatus.NoReply -> RowTone.Alert
            else -> RowTone.Normal
        })
        val said = viewModel.carrierWords
        words.text = said?.let { getString(R.string.bc_forward_words, it) } ?: ""
        words.visibility = if (said.isNullOrBlank()) View.GONE else View.VISIBLE

        if (status == ForwardStatus.NeedsPermission) requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), PHONE_REQUEST)
        if (status == ForwardStatus.NeedsCarrier) chooseCarrier()

        // Forward and To only once the state is known (owner, 2026-12-02).
        val items = listOf(Row.Carrier) + when {
            viewModel.showSwitch -> listOf(Row.Mode, Row.To)
            status == ForwardStatus.CantReport -> listOf(Row.SetOffNow)
            else -> emptyList()
        }
        Rows.fill(rows, items) { row, title, subtitle, _, item ->
            when (item) {
                Row.Carrier -> {
                    Rows.setText(title, getString(R.string.bc_forward_carrier))
                    Rows.setText(subtitle, viewModel.carrier?.let(::carrierName) ?: getString(R.string.bc_forward_carrier_none))
                    row.setOnClickListener { chooseCarrier() }
                }
                Row.Mode -> {
                    Rows.setText(title, getString(R.string.bc_forward_mode))
                    Rows.setText(subtitle, modeName((status as ForwardStatus.Known).state.mode))
                    row.setOnClickListener { chooseMode() }
                }
                Row.To -> {
                    Rows.setText(title, getString(R.string.bc_forward_to))
                    Rows.setText(subtitle, viewModel.target?.let(::shown) ?: getString(R.string.bc_forward_to_none))
                    row.setOnClickListener { askNumber { resendIfForwarding() } }
                }
                Row.SetOffNow -> {
                    Rows.setText(title, getString(R.string.bc_forward_set_off_now))
                    Rows.setText(subtitle, null)
                    row.setOnClickListener { viewModel.setOffNow(::render) }
                }
            }
            Rows.tone(subtitle, RowTone.Muted)
        }
    }

    private enum class Row { Carrier, Mode, To, SetOffNow }

    private fun shown(number: String): String = if (number.isEmpty()) "—" else PeerName.format(number)

    private fun modeName(mode: ForwardMode): String = getString(when (mode) {
        ForwardMode.Off -> R.string.bc_forward_mode_off
        ForwardMode.Always -> R.string.bc_forward_mode_always
        ForwardMode.WhenUnanswered -> R.string.bc_forward_mode_unanswered
    })

    private fun chooseMode() {
        Menus.show(this, getString(R.string.bc_forward_mode), viewModel.modes.map { mode ->
            MenuItem(modeName(mode), if (mode == ForwardMode.WhenUnanswered) getString(R.string.bc_forward_mode_unanswered_sub) else null) {
                if (mode != ForwardMode.Off && viewModel.target == null) askNumber { viewModel.setMode(mode, ::render) }
                else viewModel.setMode(mode, ::render)
            }
        })
    }

    /** A new "To" while forwarding is on: send it again so the carrier has the new number. */
    private fun resendIfForwarding() {
        val known = (viewModel.status as? ForwardStatus.Known)?.state
        if (known != null && known.mode != ForwardMode.Off) viewModel.setMode(known.mode, ::render) else render()
    }

    /** The number to forward to: a plain phone-number field (guide §3). */
    private fun askNumber(then: () -> Unit) {
        val field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_PHONE
            hint = getString(R.string.bc_forward_to_hint)
            setText(viewModel.target.orEmpty())
        }
        AlertDialog.Builder(this, R.style.BcDialog)
            .setTitle(R.string.bc_forward_to_title)
            .setView(field)
            .setPositiveButton(R.string.bc_ok) { _, _ ->
                if (viewModel.setTarget(field.text.toString())) then()
                else Toast.makeText(this, R.string.bc_forward_bad_number, Toast.LENGTH_LONG).show()
            }
            .setNegativeButton(R.string.bc_cancel, null)
            .show()
    }

    private fun askWhatHappened() {
        val asked = viewModel.status as? ForwardStatus.AskWhatHappened ?: return
        if (asked.pending != null) {
            Menus.show(this, getString(R.string.bc_forward_ask_title), listOf(
                MenuItem(getString(R.string.bc_forward_worked)) { viewModel.dialerResult(true, onChange = ::render) },
                MenuItem(getString(R.string.bc_forward_didnt)) { viewModel.dialerResult(false, onChange = ::render) },
            ))
        } else {
            Menus.show(this, getString(R.string.bc_forward_ask_status), listOf(
                MenuItem(getString(R.string.bc_forward_said_off)) { viewModel.dialerResult(true, forwardedNow = false, onChange = ::render) },
                MenuItem(getString(R.string.bc_forward_said_on)) { viewModel.dialerResult(true, forwardedNow = true, onChange = ::render) },
            ))
        }
    }

    private fun carrierName(carrier: Carrier): String = getString(when (carrier) {
        Carrier.Verizon -> R.string.bc_carrier_verizon
        Carrier.Att -> R.string.bc_carrier_att
        Carrier.TMobile -> R.string.bc_carrier_tmobile
        Carrier.UsCellular -> R.string.bc_carrier_uscellular
        Carrier.Custom -> R.string.bc_carrier_custom
    })

    /** The owner says which carrier the SIM is on (owner, 2026-12-02: never detected). */
    private fun chooseCarrier() {
        fun item(c: Carrier, sub: Int) = MenuItem(carrierName(c), getString(sub)) { viewModel.chooseCarrier(c); render() }
        Menus.show(this, getString(R.string.bc_forward_carrier_title), listOf(
            item(Carrier.Verizon, R.string.bc_carrier_verizon_sub),
            item(Carrier.Att, R.string.bc_carrier_att_sub),
            item(Carrier.TMobile, R.string.bc_carrier_tmobile_sub),
            item(Carrier.UsCellular, R.string.bc_carrier_uscellular_sub),
            MenuItem(carrierName(Carrier.Custom), getString(R.string.bc_carrier_custom_sub)) { askCustomCodes() },
        ))
    }

    private fun askCustomCodes() {
        val current = PrefsForwardStore.custom
        fun field(hint: Int, value: String?) = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_PHONE
            this.hint = getString(hint)
            setText(value.orEmpty())
        }
        val always = field(R.string.bc_forward_custom_always, current?.always)
        val off = field(R.string.bc_forward_custom_off, current?.off)
        val status = field(R.string.bc_forward_custom_status, current?.statusAlways)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(always); addView(off); addView(status)
        }
        AlertDialog.Builder(this, R.style.BcDialog)
            .setTitle(R.string.bc_carrier_custom)
            .setView(box)
            .setPositiveButton(R.string.bc_ok) { _, _ ->
                val codes = CarrierCodes.decode(listOf(always.text, "", off.text, status.text, "").joinToString("|"))
                if (codes == null) Toast.makeText(this, R.string.bc_forward_custom_bad, Toast.LENGTH_LONG).show()
                else { viewModel.chooseCarrier(Carrier.Custom, codes); render() }
            }
            .setNegativeButton(R.string.bc_cancel, null)
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PHONE_REQUEST && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            viewModel.permissionGranted(::render)
        }
    }

    companion object {
        private const val PHONE_REQUEST = 4207
    }
}

/** Forward SIM calls' state in BusyCall's Prefs. */
object PrefsForwardStore : ForwardStore {
    override var confirmed: ForwardState?
        get() = ForwardState.decode(Prefs.forwardValue(Prefs.FORWARD_STATE))
        set(v) = Prefs.setForwardValue(Prefs.FORWARD_STATE, v?.encode())
    override var target: String?
        get() = Prefs.forwardValue(Prefs.FORWARD_TARGET)
        set(v) = Prefs.setForwardValue(Prefs.FORWARD_TARGET, v)
    override var carrier: Carrier?
        get() = Carrier.of(Prefs.forwardValue(Prefs.FORWARD_CODES))
        set(v) = Prefs.setForwardValue(Prefs.FORWARD_CODES, v?.key)
    override var custom: CarrierCodes?
        get() = CarrierCodes.decode(Prefs.forwardValue(Prefs.FORWARD_CUSTOM))
        set(v) = Prefs.setForwardValue(Prefs.FORWARD_CUSTOM, v?.encode())
}

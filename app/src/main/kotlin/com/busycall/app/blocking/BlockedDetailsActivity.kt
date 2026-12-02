package com.busycall.app.blocking

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import com.busycall.app.bridge.BlockedUi
import com.busycall.app.bridge.PeerName
import com.busycall.app.call.Calling
import com.busycall.app.calllog.ContactActions
import com.busycall.app.ui.FlipBaseActivity
import com.busycall.app.ui.PlaceMapView
import com.busycall.app.ui.RowTone
import com.busycall.app.ui.Rows
import com.tutpro.baresip.R

/**
 * Blocked details (OK on a Blocked calls row; owner, 2026-12-02), the same screen as Call details:
 * the caller, where the number is from with a small map, why and when it was blocked, then
 * Call back · Unblock · Add to contacts (or Open contact) · Delete. CALL calls back.
 */
class BlockedDetailsActivity : FlipBaseActivity() {

    private enum class Action { Unblock, AddToContacts, OpenContact, Delete }

    private val viewModel = BlockedViewModel()
    private var row: BlockedRow? = null

    override val handlesCallKey = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.bc_activity_call_details)
        findViewById<TextView>(R.id.bc_title).setText(R.string.bc_blocked_details_title)
        setFooterHint(getString(R.string.bc_details_footer))
        findViewById<TextView>(R.id.bc_details_call_back).apply {
            paint.isFakeBoldText = true
            setOnClickListener { callBack() }
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onCallKey() = callBack()

    private fun render() {
        val r = viewModel.find(intent.getStringExtra(EXTRA_PEER_URI).orEmpty(), intent.getLongExtra(EXTRA_TIME, -1L))
        if (r == null) {
            finish() // unblocked or deleted
            return
        }
        row = r
        val item = r.item
        findViewById<TextView>(R.id.bc_details_name).apply {
            text = item.peerName
            paint.isFakeBoldText = true
        }
        val number = PeerName.phoneNumber(item.peerUri)?.let { PeerName.format(it) }
        Rows.setText(findViewById(R.id.bc_details_number), number?.takeIf { it != item.peerName })
        findViewById<TextView>(R.id.bc_details_call).apply {
            text = getString(R.string.bc_blocked_details_line, BlockedText.line(this@BlockedDetailsActivity, r))
            Rows.tone(this, RowTone.Alert)
        }
        val place = item.place
        Rows.setText(findViewById(R.id.bc_details_place), place?.let { getString(R.string.bc_details_from, it.name) })
        findViewById<PlaceMapView>(R.id.bc_details_map).apply {
            visibility = if (place?.regions?.isNotEmpty() == true) View.VISIBLE else View.GONE
            show(place?.regions ?: emptyList())
        }
        val actions = buildList {
            add(Action.Unblock)
            if (PeerName.phoneNumber(item.peerUri) != null) add(if (item.inContacts) Action.OpenContact else Action.AddToContacts)
            add(Action.Delete)
        }
        Rows.fill(findViewById(R.id.bc_details_actions), actions) { rowView, title, subtitle, _, action ->
            Rows.setText(title, getString(when (action) {
                Action.Unblock -> R.string.bc_blocked_unblock
                Action.AddToContacts -> R.string.bc_details_add_contact
                Action.OpenContact -> R.string.bc_details_open_contact
                Action.Delete -> R.string.bc_calllog_delete
            }))
            Rows.setText(subtitle, if (action == Action.Unblock) getString(R.string.bc_blocked_unblock_sub) else null)
            Rows.tone(subtitle, RowTone.Muted)
            rowView.setOnClickListener { perform(action, r) }
        }
        val callBack = findViewById<View>(R.id.bc_details_call_back)
        if (currentFocus == null) callBack.post { if (currentFocus == null) callBack.requestFocus() }
    }

    private fun perform(action: Action, r: BlockedRow) {
        when (action) {
            Action.Unblock -> {
                viewModel.unblock(r)
                Toast.makeText(this, R.string.bc_blocked_unblocked, Toast.LENGTH_LONG).show()
                finish()
            }
            Action.AddToContacts -> ContactActions.addToContacts(this, r.item.peerUri)
            Action.OpenContact -> ContactActions.openContact(this, r.item.peerUri)
            Action.Delete -> {
                viewModel.delete(r)
                finish()
            }
        }
    }

    /** From the number it was to (AGENTS §6); emergency numbers follow their own rule. */
    private fun callBack() {
        val r = row ?: return
        val (fromId, dial) = viewModel.callBackTarget(r)
        Calling.start(this, dial, r.item.peerName, held = false, callBackFrom = fromId, onPlaced = { finish() })
    }

    companion object {
        private const val EXTRA_PEER_URI = "com.busycall.app.blocked_peer"
        private const val EXTRA_TIME = "com.busycall.app.blocked_time"

        fun open(activity: Activity, item: BlockedUi) {
            activity.startActivity(
                Intent(activity, BlockedDetailsActivity::class.java)
                    .putExtra(EXTRA_PEER_URI, item.peerUri)
                    .putExtra(EXTRA_TIME, item.timeMillis)
            )
        }
    }
}

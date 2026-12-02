package com.busycall.app.calllog

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import com.busycall.app.bridge.Bridges
import com.busycall.app.bridge.PeerName
import com.busycall.app.ui.MenuItem
import com.busycall.app.ui.Menus
import com.tutpro.baresip.R

/** Add to contacts (new or existing) and Open contact, in Android's own contacts app. */
object ContactActions {

    /** The number to put in a contact: `+13782343189` or `3782343189`. */
    fun numberOf(peerUri: String): String = PeerName.phoneNumber(peerUri) ?: PeerName.userPart(peerUri)

    fun addToContacts(activity: Activity, peerUri: String) {
        if (!Bridges.current.hasContactsPermission(activity)) {
            Toast.makeText(activity, R.string.bc_contacts_off, Toast.LENGTH_LONG).show()
            return
        }
        val number = numberOf(peerUri)
        Menus.show(
            activity, activity.getString(R.string.bc_details_add_contact),
            listOf(
                MenuItem(activity.getString(R.string.bc_details_new_contact)) {
                    launch(activity, Intent(ContactsContract.Intents.Insert.ACTION)
                        .setType(ContactsContract.RawContacts.CONTENT_TYPE)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, number))
                },
                MenuItem(activity.getString(R.string.bc_details_existing_contact)) {
                    launch(activity, Intent(Intent.ACTION_INSERT_OR_EDIT)
                        .setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, number))
                },
            ),
        )
    }

    fun openContact(activity: Activity, peerUri: String) {
        val uri = Bridges.current.contactUri(activity, peerUri)
        if (uri == null) {
            Toast.makeText(activity, R.string.bc_details_no_contact, Toast.LENGTH_LONG).show()
            return
        }
        launch(activity, Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
    }

    private fun launch(activity: Activity, intent: Intent) {
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.bc_details_no_contacts_app, Toast.LENGTH_LONG).show()
        }
    }
}

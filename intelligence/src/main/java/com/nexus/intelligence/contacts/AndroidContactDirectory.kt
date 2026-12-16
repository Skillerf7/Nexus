package com.nexus.intelligence.contacts

import android.content.Context
import android.provider.ContactsContract

class AndroidContactDirectory(private val context: Context) {
    fun loadAll(): List<ContactMatch> {
        val cr = context.contentResolver
        val phones = HashMap<String, MutableList<ContactMatch.PhoneEntry>>()
        cr.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE
            ), null, null, null
        )?.use { c ->
            val idIx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val numIx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val typeIx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
            while (c.moveToNext()) {
                val id = c.getString(idIx) ?: continue
                val num = c.getString(numIx) ?: continue
                val type = c.getInt(typeIx)
                val label = when (type) {
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> "Mobil"
                    ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "Privat"
                    ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "Arbeit"
                    else -> null
                }
                phones.getOrPut(id) { mutableListOf() }.add(ContactMatch.PhoneEntry(ContactResolver.normalizePhone(num), label))
            }
        }
        val emails = HashMap<String, MutableList<String>>()
        cr.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Email.CONTACT_ID, ContactsContract.CommonDataKinds.Email.ADDRESS),
            null, null, null
        )?.use { c ->
            val idIx = c.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
            val emIx = c.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
            while (c.moveToNext()) {
                val id = c.getString(idIx) ?: continue
                val em = c.getString(emIx) ?: continue
                emails.getOrPut(id) { mutableListOf() }.add(em)
            }
        }
        val out = ArrayList<ContactMatch>()
        cr.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
            null, null, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " ASC"
        )?.use { c ->
            val idIx = c.getColumnIndex(ContactsContract.Contacts._ID)
            val nameIx = c.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
            while (c.moveToNext()) {
                val id = c.getString(idIx) ?: continue
                val name = c.getString(nameIx) ?: continue
                out.add(ContactMatch(id, name, phones[id].orEmpty(), emails[id].orEmpty()))
            }
        }
        return out
    }
}

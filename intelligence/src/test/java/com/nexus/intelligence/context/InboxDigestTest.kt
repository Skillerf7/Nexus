package com.nexus.intelligence.context

import com.nexus.database.entity.IncomingNotificationEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxDigestTest {
    private val now = 1_800_000_000_000L

    private fun item(pkg: String, title: String, text: String, ageMs: Long = 60_000L) =
        IncomingNotificationEntity(packageName = pkg, title = title, textSummary = text, receivedAt = now - ageMs)

    @Test fun nothing_new_returns_null() {
        assertNull(InboxDigest.format(emptyList(), now))
    }

    @Test fun items_older_than_24_hours_are_ignored() {
        val old = item("com.whatsapp", "Jason", "alt", ageMs = InboxDigest.WINDOW_MS + 1)
        assertNull(InboxDigest.format(listOf(old), now))
    }

    @Test fun own_and_unrelated_apps_are_ignored() {
        val items = listOf(item("com.nexus.app", "NEXUS", "Erinnerung"), item("com.spotify.music", "Song", "läuft"))
        assertNull(InboxDigest.format(items, now))
    }

    @Test fun messages_are_grouped_by_sender() {
        val items = listOf(
            item("com.whatsapp", "Jason", "bist du da?", 1_000),
            item("com.whatsapp", "Jason", "hallo", 2_000),
            item("com.whatsapp", "Jason", "ping", 3_000),
            item("com.whatsapp", "Mama", "Essen ist fertig", 4_000)
        )
        val text = InboxDigest.format(items, now)!!
        assertTrue(text.contains("WhatsApp (4)"))
        assertTrue(text.contains("Jason (3): bist du da?"))
        assertTrue(text.contains("Mama: Essen ist fertig"))
        assertTrue(text.startsWith("4 neue Meldungen"))
    }

    @Test fun identical_repeats_count_once() {
        val items = listOf(
            item("com.whatsapp", "Jason", "hallo", 1_000),
            item("com.whatsapp", "Jason", "hallo", 2_000)
        )
        val text = InboxDigest.format(items, now)!!
        assertTrue(text.startsWith("1 neue Meldung "))
        assertFalse(text.contains("Jason (2)"))
    }

    @Test fun mails_get_their_own_section_and_urgent_ones_are_flagged() {
        val items = listOf(
            item("com.google.android.gm", "Stadtwerke", "Mahnung: Rechnung offen"),
            item("com.google.android.gm", "Newsletter", "Neue Angebote")
        )
        val text = InboxDigest.format(items, now)!!
        assertTrue(text.contains("E-Mail (2)"))
        assertTrue(text.contains("❗ Stadtwerke"))
        assertTrue(text.contains("davon 1 wichtig"))
        assertFalse(text.contains("❗ Newsletter"))
    }

    @Test fun category_mapping() {
        assertEquals(IncomingCategory.WHATSAPP, IncomingCategory.of("com.whatsapp.w4b"))
        assertEquals(IncomingCategory.MAIL, IncomingCategory.of("com.google.android.gm"))
        assertEquals(IncomingCategory.SMS, IncomingCategory.of("com.google.android.apps.messaging"))
        assertEquals(IncomingCategory.OTHER, IncomingCategory.of("com.google.android.gms"))
    }
}

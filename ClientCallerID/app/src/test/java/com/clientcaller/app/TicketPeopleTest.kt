package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** More handlers in a ticket and the ticket's WhatsApp group (TicketExtra), the groups seen in WhatsApp, the update text. */
class TicketPeopleTest {
    @Test fun addRemoveAndKeep() {
        val x = TicketExtra.parse("")
        assertTrue(x.add("\u05D7\u05E9\u05DE\u05DC\u05D0\u05D9", "0501234567", "\u05E1\u05E4\u05E7 \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8"))
        assertFalse(x.add("\u05E1\u05E4\u05E7 \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8", "", "\u05E1\u05E4\u05E7 \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8"))   // the main provider
        assertFalse(x.add("\u05D7\u05E9\u05DE\u05DC\u05D0\u05D9", "", "\u05E1\u05E4\u05E7 \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8"))        // already there
        assertFalse(x.add(" ", "", ""))
        x.find("\u05D7\u05E9\u05DE\u05DC\u05D0\u05D9")!!.status = "In progress"
        x.groupName = "\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05DB\u05D4\u05DF"; x.groupJid = "120363000000@g.us"; x.groupPkg = "com.whatsapp"
        val y = TicketExtra.parse(x.toJson())
        assertEquals(1, y.provs.size)
        assertEquals("In progress", y.find("\u05D7\u05E9\u05DE\u05DC\u05D0\u05D9")!!.status)
        assertEquals("0501234567", y.provs[0].phone)
        assertEquals("120363000000@g.us", y.groupJid)
        assertTrue(y.hasGroup())
        assertTrue(y.remove("\u05D7\u05E9\u05DE\u05DC\u05D0\u05D9"))
        assertNull(y.find("\u05D7\u05E9\u05DE\u05DC\u05D0\u05D9"))
    }

    @Test fun emptyAndBroken() {
        assertEquals("", TicketExtra.parse("").toJson())
        assertEquals(0, TicketExtra.parse("{not json").provs.size)
        assertFalse(TicketExtra.parse(null).hasGroup())
    }

    @Test fun groupsNewestFirstKeepTheirId() {
        var l = listOf<WaRecent.Group>()
        l = WaRecent.upsert(l, WaRecent.Group("\u05D0", "1@g.us", "com.whatsapp", 1))
        l = WaRecent.upsert(l, WaRecent.Group("\u05D1", "", "com.whatsapp", 2))
        l = WaRecent.upsert(l, WaRecent.Group("\u05D0", "", "", 3))      // the same group again, without an id this time
        assertEquals(listOf("\u05D0", "\u05D1"), l.map { it.name })
        assertEquals("1@g.us", l[0].jid)
        assertEquals("com.whatsapp", l[0].pkg)
    }

    @Test fun updateTextListsEveryHandler() {
        val more = listOf(TicketExtra.Prov("\u05D7\u05E9\u05DE\u05DC\u05D0\u05D9", "").also { it.status = "Done" })
        val s = TicketPeople.updateText(12, "\u05D0\u05D9\u05DF \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8", "\u05DB\u05D4\u05DF", "\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC", "\u05D1\u05D6\u05E7", "Sent", more)
        assertTrue(s.contains("#12"))
        assertTrue(s.contains("\u05DB\u05D4\u05DF"))
        assertTrue(s.contains("\u05D1\u05D6\u05E7"))
        assertTrue(s.contains("\u05D7\u05E9\u05DE\u05DC\u05D0\u05D9"))
    }
}

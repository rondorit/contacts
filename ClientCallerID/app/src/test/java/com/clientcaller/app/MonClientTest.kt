package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A monitored device's client: matching by phone / name, the client list for the filter, MAC and kind from the equipment list. */
class MonClientTest {
    @Test fun phonesCompareInAnyForm() {
        assertEquals("0501234567", MonLogic.phoneKey("+972-50-123-4567"))
        assertEquals("0501234567", MonLogic.phoneKey("050-1234567"))
        assertEquals("", MonLogic.phoneKey(null))
    }

    @Test fun byPhoneWhenBothHaveOne() {
        assertTrue(MonLogic.ofClient("Kibbutz office", "+972501234567", "\u05DE\u05E9\u05E8\u05D3\u05D9 \u05D4\u05E7\u05D9\u05D1\u05D5\u05E5", "050-1234567"))
        assertFalse(MonLogic.ofClient("Dana", "0501234567", "Dana", "0529999999"))   // same name, another client
    }

    @Test fun byNameWhenNoPhone() {
        assertTrue(MonLogic.ofClient("  Dana   Levi ", "", "dana levi", "0501234567"))
        assertFalse(MonLogic.ofClient("", "", "", ""))
        assertFalse(MonLogic.ofClient("Dana", "", "Dan", ""))
    }

    @Test fun clientsForTheFilter() {
        val w = MonLogic.clients(listOf("A" to "050-1234567", "A Ltd" to "+972501234567", "B" to "", "b" to "", "" to "", "C" to ""))
        assertEquals(3, w.size)
        assertEquals("A", w[0].name); assertEquals(2, w[0].n)
        assertEquals("B", w[1].name); assertEquals(2, w[1].n)
        assertEquals("C", w[2].name); assertEquals(1, w[2].n)
    }

    @Test fun aTicketsDevices() {
        // the ticket's own MAC, however it is written - also when the device carries no client
        assertTrue(MonLogic.ofTicket("aa:bb:cc:dd:ee:ff", "", "", "Dana", "050-1234567", "AA-BB-CC-DD-EE-FF"))
        // the client's other devices are the client's equipment too
        assertTrue(MonLogic.ofTicket("11:22:33:44:55:66", "Dana", "+972501234567", "Dana Levi", "050-1234567", "AA:BB:CC:DD:EE:FF"))
        assertFalse(MonLogic.ofTicket("11:22:33:44:55:66", "Other", "0529999999", "Dana", "050-1234567", "AA:BB:CC:DD:EE:FF"))
        assertFalse(MonLogic.ofTicket("", "", "", "", "", ""))                   // an empty ticket matches nothing
        assertFalse(MonLogic.ofTicket("AA:BB", "", "", "", "", "AA:BB"))         // half a MAC is not a MAC
    }

    @Test fun whatATicketSearchesTheMonitoringFor() {
        assertEquals("AA:BB:CC:DD:EE:FF", MonLogic.ticketFind("aabb.ccdd.eeff", "Dana"))   // the MAC first, written the usual way
        assertEquals("Dana Levi", MonLogic.ticketFind("", "  Dana   Levi "))
        assertEquals("Dana", MonLogic.ticketFind("not a mac", "Dana"))
        assertEquals("", MonLogic.ticketFind(null, null))
    }

    @Test fun macs() {
        assertEquals("AABBCCDDEEFF", MonLogic.macKey("aa:bb:cc:dd:ee:ff"))
        assertEquals("AABBCCDDEEFF", MonLogic.macKey("AA-BB-CC-DD-EE-FF"))
        assertEquals("", MonLogic.macKey("AA:BB"))
        assertEquals("", MonLogic.macKey(null))
    }

    @Test fun kindsFromTheEquipmentList() {
        assertEquals("router", MonLogic.kindOfEquip("\uD83D\uDCF6 \u05E8\u05D0\u05D5\u05D8\u05E8 / \u05DE\u05D5\u05D3\u05DD"))
        assertEquals("switch", MonLogic.kindOfEquip("\uD83D\uDD00 \u05DE\u05EA\u05D2"))
        assertEquals("ap", MonLogic.kindOfEquip("\uD83D\uDCE1 \u05E0\u05E7\u05D5\u05D3\u05EA \u05D2\u05D9\u05E9\u05D4"))
        assertEquals("ups", MonLogic.kindOfEquip("\uD83D\uDD0B UPS"))
        assertEquals("pc", MonLogic.kindOfEquip("\uD83D\uDCBB \u05DE\u05D7\u05E9\u05D1"))
        assertEquals("printer", MonLogic.kindOfEquip("\uD83D\uDDA8\uFE0F \u05DE\u05D3\u05E4\u05E1\u05EA"))
        assertEquals("other", MonLogic.kindOfEquip("\uD83D\uDCFA \u05DE\u05DE\u05D9\u05E8 / \u05E1\u05D8\u05E8\u05D9\u05DE\u05E8"))
        assertEquals("other", MonLogic.kindOfEquip(null))
    }
}

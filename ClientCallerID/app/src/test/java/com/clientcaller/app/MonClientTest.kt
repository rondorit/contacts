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
        assertTrue(MonLogic.ofClient("Kibbutz office", "+972501234567", "משרדי הקיבוץ", "050-1234567"))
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

    @Test fun macs() {
        assertEquals("AABBCCDDEEFF", MonLogic.macKey("aa:bb:cc:dd:ee:ff"))
        assertEquals("AABBCCDDEEFF", MonLogic.macKey("AA-BB-CC-DD-EE-FF"))
        assertEquals("", MonLogic.macKey("AA:BB"))
        assertEquals("", MonLogic.macKey(null))
    }

    @Test fun kindsFromTheEquipmentList() {
        assertEquals("router", MonLogic.kindOfEquip("📶 ראוטר / מודם"))
        assertEquals("switch", MonLogic.kindOfEquip("🔀 מתג"))
        assertEquals("ap", MonLogic.kindOfEquip("📡 נקודת גישה"))
        assertEquals("ups", MonLogic.kindOfEquip("🔋 UPS"))
        assertEquals("pc", MonLogic.kindOfEquip("💻 מחשב"))
        assertEquals("printer", MonLogic.kindOfEquip("🖨️ מדפסת"))
        assertEquals("other", MonLogic.kindOfEquip("📺 ממיר / סטרימר"))
        assertEquals("other", MonLogic.kindOfEquip(null))
    }
}

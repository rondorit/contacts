package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A location tapped in WhatsApp: the place from the geo: link, and the chat it came from (contact + text for the AI). */
class PlaceMeetingTest {
    @Test fun geoLinkWithLabel() {
        assertEquals("Office\nhttps://maps.google.com/?q=32.0853,34.7818", GeoUri.text("geo:32.0853,34.7818?q=32.0853,34.7818(Office)"))
        assertEquals("https://maps.google.com/?q=32.1,34.8", GeoUri.text("geo:32.1,34.8?z=15"))
        assertEquals("\u05D4\u05E8\u05E6\u05DC 5 \u05D7\u05D5\u05DC\u05D5\u05DF", GeoUri.text("geo:0,0?q=%D7%94%D7%A8%D7%A6%D7%9C+5+%D7%97%D7%95%D7%9C%D7%95%D7%9F"))
        assertEquals("https://maps.google.com/maps?q=32.1,34.8", GeoUri.text("https://maps.google.com/maps?q=32.1,34.8"))
        assertNull(GeoUri.text("geo:0,0"))
    }

    @Test fun locationMessages() {
        assertTrue(WaRecent.isLocation("\uD83D\uDCCD \u05DE\u05D9\u05E7\u05D5\u05DD"))
        assertTrue(WaRecent.isLocation("\uD83D\uDCCD Location"))
        assertTrue(WaRecent.isLocation("\u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05D6\u05DE\u05DF \u05D0\u05DE\u05EA"))
        assertFalse(WaRecent.isLocation("\u05D0\u05D7\u05DC\u05D4 \u05E7\u05D1\u05E2\u05E0\u05D5 \u05D1\u05E9\u05E2\u05D4 10.30"))
    }

    private fun chat(name: String, vararg m: Pair<Long, String>): WaRecent.Chat {
        val c = WaRecent.Chat(name)
        WaRecent.merge(c, m.map { WaRecent.Msg(it.first, name, it.second) }, NOW)
        return c
    }

    @Test fun theChatWithTheLatestLocation() {
        val a = chat("\u05D3\u05E0\u05D9", NOW - 10 * MIN to "\u05D0\u05D7\u05DC\u05D4 \u05E7\u05D1\u05E2\u05E0\u05D5 \u05D1\u05E9\u05E2\u05D4 10.30", NOW - 8 * MIN to "\uD83D\uDCCD \u05DE\u05D9\u05E7\u05D5\u05DD")
        val b = chat("\u05D9\u05D5\u05E1\u05D9", NOW - 2 * MIN to "\u05EA\u05D5\u05D3\u05D4")
        val old = chat("\u05E8\u05DE\u05D9", NOW - 5 * HOUR to "\uD83D\uDCCD \u05DE\u05D9\u05E7\u05D5\u05DD")
        assertEquals("\u05D3\u05E0\u05D9", WaRecent.forLocation(listOf(b, old, a), NOW)!!.name)
        assertNull(WaRecent.forLocation(listOf(b, old), NOW))
    }

    @Test fun mergeKeepsOrderWithoutDuplicates() {
        val c = chat("\u05D3\u05E0\u05D9", NOW - 3 * MIN to "\u05D1", NOW - 5 * MIN to "\u05D0")
        WaRecent.merge(c, listOf(WaRecent.Msg(NOW - 3 * MIN, "\u05D3\u05E0\u05D9", "\u05D1"), WaRecent.Msg(NOW - 50 * HOUR, "\u05D3\u05E0\u05D9", "\u05D9\u05E9\u05DF")), NOW)
        assertEquals(listOf("\u05D0", "\u05D1"), c.msgs.map { it.text })
        assertTrue(WaRecent.asText(c, NOW).contains("\u05D3\u05E0\u05D9: \u05D0"))
    }

    companion object {
        const val MIN = 60_000L
        const val HOUR = 3_600_000L
        val NOW = 1_767_000_000_000L
    }
}

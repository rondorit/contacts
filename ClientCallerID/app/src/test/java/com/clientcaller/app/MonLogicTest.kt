package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonLogicTest {
    @Test fun hosts() {
        assertTrue(MonLogic.hostOk("192.168.1.1"))
        assertTrue(MonLogic.hostOk("nas-office.local"))
        assertTrue(MonLogic.hostOk("fe80::1"))
        assertFalse(MonLogic.hostOk(""))
        assertFalse(MonLogic.hostOk(null))
        assertFalse(MonLogic.hostOk("1.1.1.1 & del *"))
        assertFalse(MonLogic.hostOk("host;rm"))
    }

    @Test fun durations() {
        assertEquals("0 \u05D3\u05E7'", MonLogic.dur(0))
        assertEquals("5 \u05D3\u05E7'", MonLogic.dur(5 * 60000L))
        assertEquals("2 \u05E9' 10 \u05D3\u05E7'", MonLogic.dur(130 * 60000L))
        assertEquals("1 \u05E9'", MonLogic.dur(60 * 60000L))
        assertEquals("3 \u05D9\u05DE\u05D9\u05DD", MonLogic.dur(3 * 1440 * 60000L))
    }

    @Test fun downOnlyAfterThreeFailures() {
        assertEquals("up", MonLogic.next("down", 0, true, false))
        assertEquals("up", MonLogic.next("up", 1, false, false))
        assertEquals("up", MonLogic.next("up", 2, false, false))
        assertEquals("down", MonLogic.next("up", 3, false, false))
        assertEquals("down", MonLogic.next("up", 2, false, true))
        assertEquals("unknown", MonLogic.next(null, 1, false, false))
    }

    @Test fun ports() {
        assertEquals(0, MonLogic.port(""))
        assertEquals(0, MonLogic.port("abc"))
        assertEquals(554, MonLogic.port(" 554 "))
        assertEquals(65535, MonLogic.port("99999"))
    }

    @Test fun portLists() {
        assertEquals(listOf(80, 443, 554), MonLogic.parsePorts("80, 443 554"))
        assertEquals(listOf(80), MonLogic.parsePorts("80,80, 0, 70000"))
        assertEquals(emptyList<Int>(), MonLogic.parsePorts(""))
        assertEquals(listOf(443), MonLogic.portsOf(null, 443))
        assertEquals(listOf(80, 554), MonLogic.portsOf(listOf(80L, 554L), 0))
        assertTrue(MonLogic.pingOf(false, emptyList()))
        assertFalse(MonLogic.pingOf(false, listOf(80)))
        assertFalse(MonLogic.pingOf(null, listOf(80)))
        assertEquals("ping \u00B7 80", MonLogic.checks(true, listOf(80)))
    }

    @Test fun slowness() {
        assertFalse(MonLogic.slow(40, 2, 0))       // a LAN device: 2ms usually, 40ms is still fine
        assertTrue(MonLogic.slow(200, 2, 0))       // +150ms over its usual
        assertFalse(MonLogic.slow(500, 0, 0))      // no usual time yet: never slow
        assertTrue(MonLogic.slow(900, 200, 0))     // 4x of 200ms
        assertFalse(MonLogic.slow(700, 200, 0))
        assertTrue(MonLogic.slow(120, 2, 100))     // own limit
        assertFalse(MonLogic.slow(90, 2, 100))
    }

    @Test fun defaultPortPrefers80() {
        assertEquals(80, MonLogic.defaultPort(listOf(22, 443, 80)))
        assertEquals(443, MonLogic.defaultPort(listOf(22, 443)))
        assertEquals(1234, MonLogic.defaultPort(listOf(1234)))
        assertEquals(null, MonLogic.defaultPort(emptyList()))
    }

    @Test fun disconnectionsReport() {
        val h = 3600000L; val d = 24 * h; val f = 100 * d; val to = f + 10 * d
        fun e(dev: String, from: String, st: String, at: Long, prev: Long) = MonLogic.Ev(dev, if (dev == "a") "router" else "cam", if (dev == "a") "Einat" else "Dani", if (dev == "a") "00:1A:2B:00:00:01" else "AA", "10.0.0.1", from, st, at, prev)
        val evs = listOf(e("a", "up", "down", f - 2 * h, 0), e("a", "down", "up", f + h, f - 2 * h), e("a", "up", "down", f + 5 * d, f + h),
            e("a", "down", "up", f + 5 * d + 600000, f + 5 * d), e("b", "up", "down", f + 9 * d, 0))
        val r = MonLogic.report(evs, setOf("b"), f, to, "", null, f + 9 * d + 2 * h)
        assertEquals(listOf("b", "a"), r.map { it.dev })
        assertEquals(1, r[1].downs); assertEquals(70 * 60000L, r[1].downMs); assertEquals(180 * 60000L, r[1].longest)
        assertTrue(r[0].open); assertEquals(120 * 60000L, r[0].downMs)
        assertEquals(listOf("a"), MonLogic.report(evs, emptySet(), f, to, "001a2b", null, to).map { it.dev })
        assertEquals(listOf("b"), MonLogic.report(evs, emptySet(), f, to, "dani", null, to).map { it.dev })
        assertEquals(listOf("a"), MonLogic.report(evs, emptySet(), f, to, "zzz", "a", to).map { it.dev })
        assertEquals(2, MonLogic.report(evs, emptySet(), f, to, "10.0.0.1", null, to).size)
        assertEquals(0, MonLogic.report(evs, emptySet(), f, to, "10.0.0.15", null, to).size)
    }

    @Test fun listSearch() {
        val t = listOf("router", "Einat Cohen", "00:1A:2B:3C:4D:5E", "175.16.3.1", "")
        assertTrue(MonLogic.find(t, "175.16.3.1", ""))
        assertTrue(MonLogic.find(t, "175.16.3.1", "175.16.3.1"))
        assertFalse(MonLogic.find(t, "175.16.3.15", "175.16.3.1"))
        assertTrue(MonLogic.find(t, "175.16.3.1", "001a2b"))
        assertTrue(MonLogic.find(t, "175.16.3.1", "3c-4d"))
        assertTrue(MonLogic.find(t, "175.16.3.1", "einat"))
        assertFalse(MonLogic.find(t, "175.16.3.1", "dani"))
    }

    @Test fun macSearchIsEasy() {
        val texts = listOf("Router", "BC:0F:9A:DD:5A:53")
        assertTrue(MonLogic.find(texts, "", "5a53"))            // the last bytes only
        assertTrue(MonLogic.find(texts, "", "bc0f9add5a53"))    // no separators
        assertTrue(MonLogic.find(texts, "", "BC-0F-9A"))        // other separators
        assertTrue(MonLogic.find(texts, "", "5\u05E953"))   // hebrew keyboard: 5 \u05E9 53 = 5a53
        assertTrue(MonLogic.find(texts, "", "\u05E0\u05D10\u05DB"))   // bc0f typed on a hebrew keyboard
        assertEquals(null, MonLogic.macQuery("\u05E8\u05D5\u05DF"))   // a hebrew name is not a MAC
        assertEquals("5a53", MonLogic.macQuery("5A:53"))
    }

    @Test fun unknownWhy() {
        assertEquals("forti", MonLogic.unknownWhy("SNMP", "fdb"))
        assertEquals("forti", MonLogic.unknownWhy("SNMP-new", "fdb"))
        assertEquals("behind", MonLogic.unknownWhy("", "behind"))
        assertEquals("", MonLogic.unknownWhy(null, null))
    }

    @Test fun behindGuess() {
        fun n(id: String, name: String = "", client: String = "", owner: String = "", share: String = "") = MonLogic.Near(id, name, client, owner, share)
        val sw = n("s", "\u05E0\u05E2\u05D5\u05E8\u05D9\u05DD 21-24", owner = "\u05DB\u05D4\u05DF \u05D3\u05E0\u05D4, \u05DC\u05D5\u05D9 \u05E8\u05D5\u05DF", share = "\u05E0\u05E2\u05D5\u05E8\u05D9\u05DD 21-24")
        assertEquals(listOf("a", "b", "c"), MonLogic.behindGuess(sw, listOf(sw, n("a", share = "\u05E0\u05E2\u05D5\u05E8\u05D9\u05DD  21-24"), n("b", client = "\u05DB\u05D4\u05DF \u05D3\u05E0\u05D4"), n("c", name = "\u05DC\u05D5\u05D9 \u05E8\u05D5\u05DF - \u05E0\u05EA\u05D1"), n("d", client = "\u05DB\u05D4\u05DF \u05D0\u05D1\u05D9"), n("e"))))
        assertEquals(emptyList<String>(), MonLogic.behindGuess(n("s", "21-24"), listOf(n("a", "21-24"), n("b"))))   // no place and no name: nothing is guessed
    }
}

package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The device file on the phone: the profile as text, and the request for an investigation. */
class DevFileTest {
    private val profile = mapOf<String, Any?>(
        "maker" to "TP-Link", "model" to "TL-SG108E", "fw" to "1.0.0", "serial" to "2215A8Q00123", "mac" to "50:C7:BF:12:34:56", "ip" to "10.0.0.2", "kind" to "switch",
        "ports" to listOf(22L, 80L), "snmpComm" to "public", "uptimeSec" to 90000L,
        "login" to mapOf("ok" to true, "user" to "admin", "src" to "factory", "kept" to true),
        "sshLogin" to mapOf("ok" to true, "user" to "admin", "dialect" to "cisco"),
        "lldp" to listOf(mapOf("port" to "Gi1/0/24", "name" to "SW-Core", "rport" to "Gi0/1")),
        "behind" to listOf(mapOf("mac" to "AA:BB:CC:00:00:07", "ip" to "10.0.0.7", "name" to "Dana-PC", "port" to "port 4", "vlan" to 10L), mapOf("mac" to "AA:BB:CC:00:00:08")),
        "behindN" to 2L, "changes" to listOf(mapOf("at" to 0L, "t" to "\u05E7\u05D5\u05E9\u05D7\u05D4: 0.9 \u2190 1.0.0")), "n" to 2L, "pc" to "OFFICE")

    @Test fun profileAsText() {
        val t = DevFile.text(profile, who = { if (it.endsWith("07")) "\u05D3\u05E0\u05D4 \u05DB\u05D4\u05DF" else "" }, kind = { "\u05DE\u05EA\u05D2" })
        assertTrue(t.contains("\u05D9\u05E6\u05E8\u05DF \u05D5\u05D3\u05D2\u05DD: TP-Link TL-SG108E"))
        assertTrue(t.contains("\u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9: 2215A8Q00123"))
        assertTrue(t.contains("\u05E1\u05D5\u05D2: \u05DE\u05EA\u05D2"))
        assertTrue(t.contains("\u05E4\u05D5\u05E2\u05DC \u05D1\u05E8\u05E6\u05E3: 1 \u05D9\u05DE\u05D9\u05DD 1 \u05E9\u05E2\u05D5\u05EA"))
        assertTrue(t.contains("\u05E4\u05D5\u05E8\u05D8\u05D9\u05DD \u05E4\u05EA\u05D5\u05D7\u05D9\u05DD: 22, 80"))
        assertTrue(t.contains("\u2705 admin \u00B7 \u05E1\u05D9\u05E1\u05DE\u05EA \u05D4\u05D9\u05E6\u05E8\u05DF (\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC!) \u26A0\uFE0F"))
        assertTrue(t.contains("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1-SSH: \u2705 admin \u00B7 cisco"))
        assertTrue(t.contains("Gi1/0/24 \u2190 SW-Core (Gi0/1)"))
        assertTrue(t.contains("\u05D4\u05E6\u05D9\u05D5\u05D3 \u05E9\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5 (2)"))
        assertTrue(t.contains("AA:BB:CC:00:00:07 \u00B7 10.0.0.7 \u00B7 Dana-PC \u00B7 port 4 \u00B7 VLAN 10 \u00B7 \u05D3\u05E0\u05D4 \u05DB\u05D4\u05DF"))
        assertTrue(t.contains("\u05E7\u05D5\u05E9\u05D7\u05D4: 0.9 \u2190 1.0.0"))
        assertTrue(t.contains("\u05EA\u05D5\u05D7\u05E7\u05E8 2 \u05E4\u05E2\u05DE\u05D9\u05DD"))
        assertFalse(t.contains("null"))
    }

    @Test fun emptyProfileSaysWhatIsMissing() {
        val t = DevFile.text(mapOf("mac" to "50:C7:BF:12:34:56", "login" to mapOf("ok" to false, "err" to "login", "tried" to 4L)))
        assertTrue(t.contains("\u274C \u05D0\u05E3 \u05E1\u05D9\u05E1\u05DE\u05D4 \u05DC\u05D0 \u05D4\u05EA\u05D0\u05D9\u05DE\u05D4 (4)"))
        assertTrue(t.contains("SNMP: \u05DC\u05D0 \u05E2\u05D5\u05E0\u05D4"))
        assertTrue(t.contains("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05E6\u05D9\u05D5\u05D3 \u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5"))
    }

    @Test fun request() {
        val a = DevFile.askOf("d1", "pc:OFFICE", "50:c7:bf:12:34:56", "10.0.0.5:8080", "", "", listOf(8080), "Router", "Dana", "router", "TP-Link", "u1", 5L)!!
        assertEquals("OFFICE", a["pc"]); assertEquals("10.0.0.5", a["host"]); assertEquals("http://10.0.0.5:8080", a["url"])
        assertEquals("ask", a["state"]); assertEquals("u1", a["by"]); assertEquals("50:C7:BF:12:34:56", a["mac"]); assertEquals(false, a["byMac"])
        assertEquals("https://10.0.0.9", DevFile.askOf("d", "pc:A", "50:C7:BF:12:34:56", "10.0.0.9", "", "", listOf(443), "", "", "", "", "u", 1L)!!["url"])
        // followed by its MAC on a switch: the host is the switch, not the device - the agent finds where it is
        val f = DevFile.askOf("d", "pc:A", "50:C7:BF:12:34:56", "10.9.9.1", "fdb", "", emptyList(), "", "", "", "", "u", 1L)!!
        assertEquals("", f["host"]); assertEquals("", f["url"]); assertEquals(true, f["byMac"])
        assertNull(DevFile.askOf("d", "cloud", "50:C7:BF:12:34:56", "1.1.1.1", "", "", emptyList(), "", "", "", "", "u", 1L))
        assertNull(DevFile.askOf("d", "pc:A", "", "10.0.0.1", "", "", emptyList(), "", "", "", "", "u", 1L))
    }

    @Test fun statusPerAgent() {
        val now = 100L * 60000
        val reqs = listOf(
            mapOf("pc" to "Ganim-Pc", "state" to "collecting", "name" to "Router A", "at" to now - 60000),
            mapOf("pc" to "Ganim-Pc", "state" to "queued", "name" to "B", "at" to now - 30000), mapOf("pc" to "Ganim-Pc", "state" to "queued", "name" to "C", "at" to now - 20000),
            mapOf("pc" to "Ganim-Pc", "state" to "done", "name" to "D", "at" to now - 600000), mapOf("pc" to "Ganim-Pc", "state" to "err", "name" to "E", "mac" to "AA", "err" to "\u05D0\u05D9\u05DF IP", "at" to now - 500000),
            mapOf("pc" to "OLD", "state" to "queued", "mac" to "AA:BB:CC:00:00:01", "at" to now - 20 * 60000),
            mapOf("pc" to "GONE", "state" to "queued", "name" to "X", "at" to now - 60000))
        val t = DevFile.statusText(reqs, mapOf("Ganim-Pc" to DevFile.Agent("1.9.23", now - 60000), "OLD" to DevFile.Agent("1.9.14", now - 60000)), now)
        assertTrue(t.contains("\uD83D\uDDA5\uFE0F Ganim-Pc \u00B7 \u05D2\u05E8\u05E1\u05D4 1.9.23"))
        assertTrue(t.contains("\u23F3 \u05DE\u05EA\u05D7\u05E7\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5: Router A"))
        assertTrue(t.contains("\u05D1\u05EA\u05D5\u05E8: 2 (\u05DB-4 \u05D3\u05E7\u05D5\u05EA) \u00B7 \u05D4\u05D5\u05E9\u05DC\u05DE\u05D5: 1 \u00B7 \u05E0\u05DB\u05E9\u05DC\u05D5: 1"))
        assertTrue(t.contains("\u274C E \u2013 \u05D0\u05D9\u05DF IP"))
        assertTrue(t.contains("\u26A0\uFE0F \u05D2\u05E8\u05E1\u05D4 \u05D9\u05E9\u05E0\u05D4"))                       // OLD: the queue cannot move
        assertTrue(t.contains("\u26A0\uFE0F \u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF \u05D4\u05D6\u05D4 \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8"))          // GONE
        assertFalse(t.substringBefore("\uD83D\uDDA5\uFE0F OLD").substringAfter("Ganim-Pc").contains("\u26A0\uFE0F"))
        // an agent PC that stopped reporting, and a queue that nobody takes
        assertTrue(DevFile.statusText(listOf(mapOf("pc" to "P", "state" to "queued", "at" to now)), mapOf("P" to DevFile.Agent("1.9.23", now - 30 * 60000)), now).contains("\u05D4\u05DE\u05D7\u05E9\u05D1 \u05DC\u05D0 \u05D3\u05D9\u05D5\u05D5\u05D7 30"))
        assertTrue(DevFile.statusText(listOf(mapOf("pc" to "P", "state" to "queued", "at" to now - 6 * 60000)), mapOf("P" to DevFile.Agent("1.9.23", now)), now).contains("\u05DE\u05DE\u05EA\u05D9\u05E0\u05D9\u05DD \u05D9\u05D5\u05EA\u05E8 \u05DE-5 \u05D3\u05E7\u05D5\u05EA"))
        assertEquals("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05EA\u05D1\u05E7\u05E9 \u05D0\u05E3 \u05EA\u05D7\u05E7\u05D5\u05E8 \u05D1\u05D9\u05D5\u05DE\u05D9\u05D9\u05DD \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D9\u05DD.", DevFile.statusText(emptyList(), emptyMap(), now))
    }

    @Test fun whatWasNotInvestigatedYet() {
        val devs = listOf(
            mapOf("site" to "pc:A", "mac" to "AA:BB:CC:00:00:01"), mapOf("site" to "pc:A", "mac" to "AA:BB:CC:00:00:02"), mapOf("site" to "pc:A", "mac" to "AA:BB:CC:00:00:03"),
            mapOf("site" to "cloud", "mac" to "AA:BB:CC:00:00:04"), mapOf("site" to "pc:A", "mac" to ""), mapOf("site" to "pc:A", "mac" to "AA:BB:CC:00:00:06", "on" to false))
        val td = DevFile.todo(devs, setOf("AABBCC000001"), listOf(mapOf("state" to "queued", "mac" to "aa:bb:cc:00:00:02"), mapOf("state" to "err", "mac" to "AA:BB:CC:00:00:03")))
        assertEquals(listOf("AA:BB:CC:00:00:03"), td.map { it["mac"] })   // 01 has a file, 02 is on its way; a failed one can be asked again
        // no address a day ago or less: not offered again; counted apart from the failures
        val gone = listOf(mapOf("pc" to "A", "state" to "err", "mac" to "AA:BB:CC:00:00:03", "err" to "\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05DB\u05EA\u05D5\u05D1\u05EA IP \u05DC\u05DE\u05DB\u05E9\u05D9\u05E8 (\u05DC\u05D0 \u05D1-Forti)", "at" to 1000L))
        assertTrue(DevFile.todo(devs, setOf("AABBCC000001", "AABBCC000002"), gone, 2000L).isEmpty())
        assertEquals(1, DevFile.todo(devs, setOf("AABBCC000001", "AABBCC000002"), gone, 1000L + 2 * 86400000L).size)
        val st = DevFile.statusText(gone, mapOf("A" to DevFile.Agent("1.9.24", 2000L)), 2000L)
        assertTrue(st.contains("\u05E0\u05DB\u05E9\u05DC\u05D5: 0 \u00B7 \u05D1\u05DC\u05D9 \u05DB\u05EA\u05D5\u05D1\u05EA IP (\u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8\u05D9\u05DD): 1"))
        assertFalse(st.contains("\u274C"))
        // a failure that was asked again and ended well (or whose device has a file by now) is history - not counted, not listed
        val again = listOf(mapOf("pc" to "A", "state" to "err", "mac" to "AA:BB:CC:00:00:05", "name" to "R5", "err" to "\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF \u05D1\u05D0\u05DE\u05E6\u05E2 \u05EA\u05D7\u05E7\u05D5\u05E8 \u05D0\u05D7\u05E8", "at" to 1000L),
            mapOf("pc" to "A", "state" to "done", "mac" to "AA:BB:CC:00:00:05", "name" to "R5", "at" to 1500L, "doneAt" to 1600L),
            mapOf("pc" to "A", "state" to "err", "mac" to "AA:BB:CC:00:00:06", "name" to "R6", "err" to "x", "at" to 1000L),
            mapOf("pc" to "A", "state" to "err", "mac" to "AA:BB:CC:00:00:07", "name" to "R7", "err" to "y", "at" to 1000L))
        val st2 = DevFile.statusText(again, mapOf("A" to DevFile.Agent("1.9.25", 2000L)), 2000L, setOf("AABBCC000006"))
        assertTrue(st2.contains("\u05D4\u05D5\u05E9\u05DC\u05DE\u05D5: 1 \u00B7 \u05E0\u05DB\u05E9\u05DC\u05D5: 1"))
        assertTrue(st2.contains("\u274C R7"))
        assertFalse(st2.contains("R5")); assertFalse(st2.contains("R6"))
        // a long queue that moves is not "standing still": something ended a minute ago
        val moving = listOf(mapOf("pc" to "A", "state" to "queued", "mac" to "AA:BB:CC:00:00:08", "at" to 0L), mapOf("pc" to "A", "state" to "done", "mac" to "AA:BB:CC:00:00:09", "at" to 0L, "doneAt" to 59L * 60000))
        assertFalse(DevFile.statusText(moving, mapOf("A" to DevFile.Agent("1.9.25", 60L * 60000)), 60L * 60000).contains("\u26A0\uFE0F"))
    }

    @Test fun addressByHand() {
        assertEquals(listOf("175.16.0.1", "10.0.0.5", "", "", "", "", "", ""), listOf("175.16.0.1", " 10.0.0.5 ", "10.0.0.256", "127.0.0.1", "0.1.1.1", "224.0.0.1", "10.0.0", "").map { DevFile.goodIp(it) })
        val m = DevFile.askExtra(listOf("aa:bb:cc:00:00:11", "x"), "10.0.0.8", "10.0.0.9", "AA:BB:CC:00:00:11")
        assertEquals(listOf("AABBCC000011"), m["alts"]); assertEquals("10.0.0.9", m["host"]); assertEquals(false, m["byMac"]); assertEquals(true, m["manual"]); assertEquals("AABBCC000011", m["okMac"])
        assertEquals(setOf("alts", "hint"), DevFile.askExtra(emptyList(), "").keys)
    }

    @Test fun whyNoAddress() {
        val find = mapOf("forti" to listOf(mapOf("host" to "f1", "n" to 0L, "err" to "no-pass"), mapOf("host" to "f2", "n" to 312L), mapOf("host" to "f3", "n" to 5L, "port" to "port7")),
            "nets" to listOf("192.168.1.0/24"), "swept" to 254L, "hint" to "10.0.0.8",
            "near" to listOf(mapOf("mac" to "AA:BB:CC:00:00:11", "ip" to "10.0.0.11"), mapOf("mac" to "AA:BB:CC:00:00:12", "ip" to "10.0.0.12"), mapOf("mac" to "AA:BB:CC:00:00:13", "ip" to "")))
        val r = mapOf("at" to 1L, "err" to "E", "data" to mapOf("find" to find))
        val x = DevFile.failText(r).lines()
        assertEquals(6, x.size)
        assertTrue(x[1].contains("f1") && x[2].contains("312") && x[3].contains("port7") && x[4].contains("254") && x[4].contains("192.168.1.0/24") && x[5].contains("10.0.0.8"))
        assertEquals(1, DevFile.failText(mapOf("at" to 1L, "err" to "E")).lines().size)
        // a neighbour that is known as another device is not offered, nor one without an address
        assertEquals(listOf("AA:BB:CC:00:00:11" to "10.0.0.11"), DevFile.nearOf(r, "AABBCC000010") { if (it.endsWith("12")) "someone" else "" })
    }
}

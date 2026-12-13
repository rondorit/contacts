package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The MAC delta report: seen MACs merged by address, identified by the network table / card / monitoring / scan, the rest unidentified. */
class MacDeltaTest {
    private val seen = listOf(
        MacDelta.Seen("aa:bb:cc:00:00:01", ip = "10.0.0.5", where = "scan pc1", at = 5),
        MacDelta.Seen("AABB.CC00.0001", where = "switch port 3", at = 9),   // the same MAC, other notation
        MacDelta.Seen("AA-BB-CC-00-00-02", ip = "10.0.0.6"),
        MacDelta.Seen("aabbcc000003"),
        MacDelta.Seen("aabbcc000004", owner = "Switcher boiler"),
        MacDelta.Seen("DA:11:22:33:44:55"),        // randomized (second digit A)
        MacDelta.Seen("00:00:00:00:00:00"),        // junk
        MacDelta.Seen("not a mac"))

    @Test fun mergesAndIdentifies() {
        val rows = MacDelta.build(seen, mapOf("AABBCC000001" to "Einat"), mapOf("AABBCC000002" to "Card client"), mapOf("AABBCC000003" to "Router"))
        assertEquals(5, rows.size)
        val r1 = rows.first { it.key == "AABBCC000001" }
        assertEquals(MacDelta.NET, r1.how)
        assertEquals(listOf("scan pc1", "switch port 3"), r1.wheres)
        assertEquals(9L, r1.at)
        assertEquals("AA:BB:CC:00:00:01", r1.mac)
        assertEquals(MacDelta.CARD, rows.first { it.key == "AABBCC000002" }.how)
        assertEquals(MacDelta.MON, rows.first { it.key == "AABBCC000003" }.how)
        assertEquals(MacDelta.SCAN, rows.first { it.key == "AABBCC000004" }.how)
        val rnd = rows.first { it.key == "DA1122334455" }
        assertFalse(rnd.identified)
        assertTrue(rnd.random)
        assertFalse(rows.first().identified)   // the unidentified come first
    }

    @Test fun registeredButUnseen() {
        val rows = MacDelta.build(seen, emptyMap(), emptyMap(), emptyMap())
        val u = MacDelta.notSeen(mapOf("AABBCC000001" to "Einat", "112233445566" to "Moshe"), rows)
        assertEquals(listOf("11:22:33:44:55:66" to "Moshe"), u)
    }

    @Test fun macsInCardText() {
        assertEquals(listOf("AABBCC000001", "001122AABBCC"), MacDelta.macsIn("router aa:bb:cc:00:00:01, PC 0011.22aa.bbcc phone 0521234567"))
    }

    @Test fun proxyArpIsNotADevice() {
        val seen = (1..20).map { MacDelta.Seen("00:FF:ED:5B:E0:ED", ip = "10.81.0.$it") } + MacDelta.Seen("aabbcc000009", ip = "10.81.0.200")
        val rows = MacDelta.build(seen, emptyMap(), emptyMap(), emptyMap())
        val gw = rows.first { it.key == "00FFED5BE0ED" }
        assertEquals(MacDelta.PROXY, gw.how)
        assertTrue(gw.identified)
        assertEquals(20, gw.ips.size)
        assertFalse(rows.first { it.key == "AABBCC000009" }.identified)
    }
}

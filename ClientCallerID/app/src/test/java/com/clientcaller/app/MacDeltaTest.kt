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

    @Test fun neighbourMacOfAKnownRouter() {
        // the table has the label MAC ...:10; the switch sees the LAN MAC ...:12
        val rows = MacDelta.build(listOf(MacDelta.Seen("00:11:22:33:44:12")), mapOf("001122334410" to "Einat"), emptyMap(), emptyMap())
        val r = rows.single()
        assertEquals(MacDelta.NEAR, r.how)
        assertEquals("Einat", r.who)
    }

    @Test fun neighbourOfTwoOwnersIsNotGuessed() {
        val rows = MacDelta.build(listOf(MacDelta.Seen("00:11:22:33:44:12")), mapOf("001122334410" to "Einat", "001122334414" to "Moshe"), emptyMap(), emptyMap())
        assertFalse(rows.single().identified)
        // the next block of 8 (another router) - not the same router
        assertFalse(MacDelta.build(listOf(MacDelta.Seen("001122334418")), mapOf("001122334417" to "Einat"), emptyMap(), emptyMap()).single().identified)
    }

    @Test fun byTheSwitchPort() {
        val seen = listOf(
            MacDelta.Seen("aabbcc000001", port = "forti|port5"),          // Einat's router (network table)
            MacDelta.Seen("DA:11:22:33:44:55", port = "forti|port5"),     // a phone behind it (random MAC)
            MacDelta.Seen("10:20:30:40:50:60", port = "forti|port5"),     // a TV behind it
            MacDelta.Seen("aabbcc000101", port = "forti|port7"), MacDelta.Seen("aabbcc000201", port = "forti|port7"),   // a shared switch: 2 owners
            MacDelta.Seen("10:20:30:40:50:77", port = "forti|port7"),
            MacDelta.Seen("10:20:30:40:50:99", port = "forti|port9"))     // nobody known on port 9
        val net = mapOf("AABBCC000001" to "Einat", "AABBCC000101" to "Moshe", "AABBCC000201" to "Dana")
        val rows = MacDelta.build(seen, net, emptyMap(), emptyMap()).associateBy { it.key }
        assertEquals(MacDelta.PORT, rows["DA1122334455"]!!.how)
        assertTrue(rows["DA1122334455"]!!.who.startsWith("Einat"))
        assertEquals(MacDelta.PORT, rows["102030405060"]!!.how)
        val shared = rows["102030405077"]!!
        assertEquals(MacDelta.PORT, shared.how)
        assertTrue(shared.who.contains("Moshe") && shared.who.contains("Dana"))
        assertFalse(rows["102030405099"]!!.identified)
    }

    @Test fun anUplinkPortSaysNothing() {
        val owners = (1..6).map { "aabbcc0000%02x".format(it) to "Owner$it" }
        val seen = owners.map { MacDelta.Seen(it.first, port = "forti|port40") } + MacDelta.Seen("102030405060", port = "forti|port40")
        val rows = MacDelta.build(seen, owners.associate { MacDelta.key(it.first) to it.second }, emptyMap(), emptyMap())
        assertFalse(rows.first { it.key == "102030405060" }.identified)
    }

    @Test fun dLinkLabelVsWanIsTheSameRouter() {
        // the kibbutz table: label MACs ...3 / ...B (vendor A) and ...2 / ...A (vendor B); the Forti sees another address of the block
        val net = mapOf("0A1B2C3D560B" to "Einat", "0C1D2E3F1E9A" to "Erez", "0C1D2E3F1E92" to "Dekel")
        val rows = MacDelta.build(listOf(MacDelta.Seen("0A:1B:2C:3D:56:0C", port = "forti|port3"), MacDelta.Seen("0C:1D:2E:3F:1E:98")), net, emptyMap(), emptyMap())
        val a = rows.first { it.key == "0A1B2C3D560C" }
        assertEquals(MacDelta.NEAR, a.how); assertEquals("Einat", a.who); assertEquals("0A1B2C3D560B", a.nearKey)
        assertEquals("Erez", rows.first { it.key == "0C1D2E3F1E98" }.who)   // 1E:92 (Dekel) is the block before
        // the routers seen by another address are not "in the table and not seen"
        assertEquals(listOf("0C:1D:2E:3F:1E:92"), MacDelta.notSeen(net, rows).map { it.first })
    }

    /** Seen only in a router's device list (its diagnosis): identified as being behind that member's router - the table / card still win. */
    @Test fun behindARouter() {
        val rows = MacDelta.build(listOf(
            MacDelta.Seen("A4:5E:60:11:22:33", "192.168.0.102", "DESKTOP-7K", behind = "Dora"),
            MacDelta.Seen("AA:BB:CC:00:00:09", behind = "Dora")), mapOf("AABBCC000009" to "Einat"), emptyMap(), emptyMap())
        val r = rows.first { it.key == "A45E60112233" }
        assertEquals(MacDelta.BEHIND, r.how)
        assertTrue(r.who.endsWith("Dora"))
        assertEquals(MacDelta.NET, rows.first { it.key == "AABBCC000009" }.how)
    }

    @Test fun whyNotSeen() {
        val nets = listOfNotNull(MacDelta.netRange("175.16.0.0/22"))
        assertEquals(175L * 16777216 + 16 * 65536 + 3 * 256 + 255, nets[0].last)
        assertEquals(MacDelta.W_NEAR, MacDelta.why("AABBCC000005", "", MacDelta.nearSeen("AABBCC000005", listOf("AABBCC000009")), null, false, nets))
        assertEquals(MacDelta.W_UP, MacDelta.why("AABBCC000005", "1.2.3.4", false, "up", true, nets))
        assertEquals(MacDelta.W_DOWN, MacDelta.why("AABBCC000005", "", false, "down", false, nets))
        assertEquals(MacDelta.W_SWITCH, MacDelta.why("AABBCC000005", "", false, null, true, nets))
        assertEquals(MacDelta.W_INSCAN, MacDelta.why("AABBCC000005", "175.16.2.9", false, null, false, nets))
        assertEquals(MacDelta.W_OUT, MacDelta.why("AABBCC000005", "31.154.172.10", false, null, false, nets))
        assertEquals(MacDelta.W_UNK, MacDelta.why("AABBCC000005", "", false, null, false, nets))
        assertFalse(MacDelta.nearSeen("AABBCC000005", listOf("AABBCC000040")))
        assertEquals(10L * 16777216 + 1, MacDelta.netRange("10.0.0.1-50")!!.first)
    }

    @Test fun nearestSeenKey() {
        assertEquals("AABBCC000007", MacDelta.nearSeenKey("AABBCC000005", listOf("AABBCC000010", "AABBCC000007", "AABBCD000005")))
        assertEquals(null, MacDelta.nearSeenKey("AABBCC000005", listOf("AABBCC000040")))
    }
}

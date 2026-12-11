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
}

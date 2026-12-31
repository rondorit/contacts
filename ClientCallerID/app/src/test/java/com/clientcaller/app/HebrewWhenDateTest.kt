package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A written date with or without a year (the appointment text messages write 06/01/27). */
class HebrewWhenDateTest {
    private fun find(s: String): List<String?>? {
        val m = HebrewWhen.DMY.matcher(" $s ")
        return if (m.find()) listOf(m.group(1), m.group(2), m.group(3)) else null
    }

    @Test fun dayMonthAndYear() {
        assertEquals(listOf("06", "01", "27"), find("\u05D1\u05EA\u05D0\u05E8\u05D9\u05DA 06/01/27 \u05D1\u05E9\u05E2\u05D4 11:05"))
        assertEquals(listOf("6", "1", "2027"), find("6.1.2027"))
        assertEquals(listOf("6", "1", null), find("\u05D1-6/1"))
        assertEquals(listOf("15", "3", "27"), find("15/3/27, 10:00"))
    }

    @Test fun notADate() {
        assertFalse(HebrewWhen.DMY.matcher(" 11:05 ").find())
        assertTrue(find("3 8") == null)
    }

    @Test fun years() {
        assertEquals(2027, HebrewWhen.year("27")); assertEquals(2027, HebrewWhen.year("2027")); assertEquals(0, HebrewWhen.year(null))
    }
}

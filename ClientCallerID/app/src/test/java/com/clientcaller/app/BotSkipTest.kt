package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The WhatsApp bot's exclusion list: the same matching rule as the server's (functions/gates.js botSkipMatch). */
class BotSkipTest {
    private val items = listOf(BotSkip.Item("\u05D0\u05DE\u05D0", "050-1234567"), BotSkip.Item("\u05E1\u05E4\u05E7 \u05D4\u05D3\u05E4\u05E1\u05D5\u05EA", ""))

    @Test fun byPhoneInAnyFormat() {
        assertEquals("\u05D0\u05DE\u05D0", BotSkip.match(items, listOf("", "+972 50 123 4567"), "Mom")!!.name)
        assertEquals("\u05D0\u05DE\u05D0", BotSkip.match(items, listOf("972501234567"), "")!!.name)
    }

    @Test fun byNameOnlyWhenTheEntryHasNoPhone() {
        assertEquals("\u05E1\u05E4\u05E7 \u05D4\u05D3\u05E4\u05E1\u05D5\u05EA", BotSkip.match(items, listOf(""), "\u05E1\u05E4\u05E7 \u05D4\u05D3\u05E4\u05E1\u05D5\u05EA")!!.name)
        assertNull(BotSkip.match(items, listOf("0529999999"), "\u05D0\u05DE\u05D0"))
        assertNull(BotSkip.match(items, listOf("0529999999"), "\u05DC\u05E7\u05D5\u05D7"))
    }

    @Test fun keptAsJson() {
        val back = BotSkip.parse(BotSkip.toJson(items))
        assertEquals(2, back.size)
        assertEquals("050-1234567", back[0].phone)
        assertEquals(0, BotSkip.parse("{broken").size)
        assertEquals(0, BotSkip.parse("[{\"name\":\"\",\"phone\":\"12\"}]").size)   // neither a name nor a phone
    }
}

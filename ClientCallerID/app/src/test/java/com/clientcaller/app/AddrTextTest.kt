package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** An address in a shared WhatsApp message: offered as a new meeting at that address. */
class AddrTextTest {
    @Test fun streetWithCity() {
        assertEquals("\u05E8\u05D7\u05D5\u05D1 \u05D4\u05E8\u05E6\u05DC 5, \u05EA\u05DC \u05D0\u05D1\u05D9\u05D1", AddrText.find("\u05E8\u05D7\u05D5\u05D1 \u05D4\u05E8\u05E6\u05DC 5, \u05EA\u05DC \u05D0\u05D1\u05D9\u05D1"))
        assertEquals("\u05E8\u05D7' \u05D5\u05D9\u05E6\u05DE\u05DF 3\u05D0, \u05DB\u05E4\u05E8 \u05E1\u05D1\u05D0", AddrText.find("\u05D1\u05E8\u05D7' \u05D5\u05D9\u05E6\u05DE\u05DF 3\u05D0, \u05DB\u05E4\u05E8 \u05E1\u05D1\u05D0"))
    }

    @Test fun addressInsideASentence() {
        assertEquals("\u05E9\u05D3\u05E8\u05D5\u05EA \u05E8\u05D5\u05D8\u05E9\u05D9\u05DC\u05D3 12, \u05EA\u05DC \u05D0\u05D1\u05D9\u05D1", AddrText.find("\u05E0\u05E4\u05D2\u05E9\u05D9\u05DD \u05DE\u05D7\u05E8 \u05D1\u05E9\u05D3\u05E8\u05D5\u05EA \u05E8\u05D5\u05D8\u05E9\u05D9\u05DC\u05D3 12 \u05EA\u05DC \u05D0\u05D1\u05D9\u05D1"))
        assertEquals("\u05E8\u05D7\u05D5\u05D1 \u05D4\u05E8\u05E6\u05DC 5", AddrText.find("\u05E8\u05D7\u05D5\u05D1 \u05D4\u05E8\u05E6\u05DC 5 \u05DE\u05D7\u05E8 \u05D1\u05E2\u05E9\u05E8 \u05D1\u05D1\u05D5\u05E7\u05E8"))
    }

    @Test fun labelledAndBare() {
        assertEquals("\u05D4\u05E9\u05E7\u05D3 4 \u05DE\u05D5\u05E9\u05D1 \u05D1\u05E0\u05D9 \u05D3\u05E8\u05D5\u05DD", AddrText.find("\u05DB\u05EA\u05D5\u05D1\u05EA: \u05D4\u05E9\u05E7\u05D3 4 \u05DE\u05D5\u05E9\u05D1 \u05D1\u05E0\u05D9 \u05D3\u05E8\u05D5\u05DD"))
        assertEquals("\u05D4\u05E8\u05E6\u05DC 5, \u05D7\u05D5\u05DC\u05D5\u05DF", AddrText.find("\u05D4\u05E8\u05E6\u05DC 5, \u05D7\u05D5\u05DC\u05D5\u05DF"))
        assertEquals("12 Main Street, Springfield", AddrText.find("12 Main Street, Springfield"))
    }

    @Test fun ordinaryMessagesAreNotAddresses() {
        assertNull(AddrText.find("\u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA \u05D4\u05D1\u05D9\u05EA\u05D4"))
        assertNull(AddrText.find("\u05EA\u05D2\u05D9\u05E2 \u05D1-10 \u05DC\u05D3\u05E8\u05DA"))
        assertNull(AddrText.find("\u05EA\u05EA\u05E7\u05E9\u05E8 \u05D0\u05DC\u05D9\u05D9 0501234567"))
        assertNull(AddrText.find("\u05E7\u05D1\u05E2\u05E0\u05D5 3 \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA, \u05DE\u05D7\u05E8"))
        assertNull(AddrText.find("\u05D0\u05E0\u05D9 \u05D1\u05E8\u05D7\u05D5\u05D1, \u05DE\u05D2\u05D9\u05E2 \u05D1\u05E2\u05D5\u05D3 5 \u05D3\u05E7\u05D5\u05EA"))
        assertNull(AddrText.find("https://maps.google.com/?q=32.1,34.8"))
        assertNull(AddrText.find(null))
    }
}

package com.clientcaller.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Asking the client for missing details: the message, when to wait for the cloud, and the request kept for the ticket screen. */
class AskClientTest {
    @Test fun defaultMessageListsEveryMissingDetail() {
        val m = AskClientText.request(null, 42, listOf("\u05DB\u05EA\u05D5\u05D1\u05EA", " ", "\u05DE\u05D9\u05D9\u05DC"))
        assertTrue(m.contains("#42"))
        assertTrue(m.endsWith("\n\u2022 \u05DB\u05EA\u05D5\u05D1\u05EA\n\u2022 \u05DE\u05D9\u05D9\u05DC"))
    }

    @Test fun ownIntroIsKept() {
        assertEquals("Hi\n\u2022 a", AskClientText.request("Hi ", 1, listOf("a")))
    }

    @Test fun technicianTicketDoesNotWaitForTheCloud() {
        assertFalse(AskClientText.waitForCloud(true, false, false))   // never reaches the cloud: straight to my WhatsApp
        assertTrue(AskClientText.waitForCloud(true, false, true))     // a manager's new ticket is on its way
        assertTrue(AskClientText.waitForCloud(true, true, false))
        assertFalse(AskClientText.waitForCloud(false, true, true))
    }

    @Test fun everyFailureHasAReason() {
        assertEquals("", AskClientText.reason("sent"))
        for (s in listOf("nobot", "nophone", "window", "empty", "nocloud", "offline", "", null)) assertTrue(AskClientText.reason(s).isNotEmpty())
        assertTrue(AskClientText.reason("window").contains("onit_update"))
        assertEquals("other", AskClientText.reason("other"))
    }

    @Test fun pendingRoundTrip() {
        val p = AskClientText.readPending(AskClientText.pending("0501234567", "text", "why"))
        assertArrayEquals(arrayOf("0501234567", "text", "why"), p)
        assertNull(AskClientText.readPending(AskClientText.pending("", "text", "why")))
        assertNull(AskClientText.readPending(""))
        assertNull(AskClientText.readPending("{broken"))
    }
}

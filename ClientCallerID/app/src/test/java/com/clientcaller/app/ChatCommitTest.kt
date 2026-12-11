package com.clientcaller.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** WhatsApp messages: which ones may set a time for a reminder / meeting (the quick check before the offer). */
class ChatCommitTest {
    @Test fun meetingAndCallLook() {
        assertTrue(ChatCommit.looks("\u05E0\u05E7\u05D1\u05E2 \u05E4\u05D2\u05D9\u05E9\u05D4 \u05DE\u05D7\u05E8 \u05D1-11"))
        assertTrue(ChatCommit.looks("\u05D0\u05EA\u05E7\u05E9\u05E8 \u05D0\u05DC\u05D9\u05DA \u05D1\u05E2\u05D5\u05D3 \u05E9\u05E2\u05EA\u05D9\u05D9\u05DD"))
    }

    @Test fun smallTalkDoesNot() {
        assertFalse(ChatCommit.looks("\u05E9\u05DC\u05D5\u05DD \u05DE\u05D4 \u05E0\u05E9\u05DE\u05E2"))
        assertFalse(ChatCommit.looks("\u05EA\u05D5\u05D3\u05D4 \u05E8\u05D1\u05D4"))
        assertFalse(ChatCommit.looks(null))
    }
}

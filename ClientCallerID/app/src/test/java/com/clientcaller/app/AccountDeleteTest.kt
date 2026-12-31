package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The phone forgets the account only when the server really deleted it. */
class AccountDeleteTest {
    @Test fun deletedOnlyOnOk() {
        assertNull(AccountDelete.reason(200, "{\"result\":{\"ok\":true}}"))
        assertEquals("http 200", AccountDelete.reason(200, "{\"result\":{}}"))
        assertEquals("http 200", AccountDelete.reason(200, "<html>captive portal</html>"))
        assertEquals("http 500", AccountDelete.reason(500, "{\"result\":{\"ok\":true}}"))
    }

    @Test fun ownerAndErrors() {
        assertEquals("owner", AccountDelete.reason(400, "{\"error\":{\"message\":\"owner\",\"status\":\"FAILED_PRECONDITION\"}}"))
        assertEquals("http 404", AccountDelete.reason(404, ""))
    }
}

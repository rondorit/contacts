package com.clientcaller.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The open receiver passes on the system's broadcasts only - never the app's own actions (done / snooze / status...). */
class SystemReceiverTest {
    @Test fun systemBroadcastsPass() {
        for (a in listOf("android.intent.action.BOOT_COMPLETED", "android.intent.action.MY_PACKAGE_REPLACED",
            "android.bluetooth.device.action.ACL_CONNECTED", "android.bluetooth.device.action.ACL_DISCONNECTED"))
            assertTrue(a, SystemReceiver.allowed(a))
    }

    @Test fun appActionsAreDropped() {
        for (a in listOf(null, "", "com.clientcaller.app.FOLLOWUP", "com.clientcaller.app.QUOTE_REMINDER",
            "com.clientcaller.app.TASK_DONE", "android.intent.action.BOOT_COMPLETED ", "android.intent.action.MAIN"))
            assertFalse(a ?: "null", SystemReceiver.allowed(a))
    }
}

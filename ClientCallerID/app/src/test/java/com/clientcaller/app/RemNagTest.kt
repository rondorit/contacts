package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reminders' nag and their own sound. */
class RemNagTest {
    @Test fun nagIsSetAfterTheReminderAndAfterEachRingUpToTheLimit() {
        assertTrue(RemNag.again(5, 0))
        assertTrue(RemNag.again(5, RemNag.MAX - 1))
        assertFalse(RemNag.again(5, RemNag.MAX))
        assertEquals(1_000L + 5 * 60_000L, RemNag.nextAt(1_000L, 5, 0))
        assertEquals(0L, RemNag.nextAt(1_000L, 5, RemNag.MAX))
    }

    @Test fun noNagWhenTurnedOff() {
        assertFalse(RemNag.again(0, 0))
        assertEquals(0L, RemNag.nextAt(1_000L, 0, 0))
        assertFalse(RemNag.ring(true, true, 0, 1))
    }

    @Test fun ringsOnlyWhileOpenAndStillOnTheScreen() {
        assertTrue(RemNag.ring(true, true, 5, 1))
        assertTrue(RemNag.ring(true, true, 5, RemNag.MAX))
        assertFalse(RemNag.ring(false, true, 5, 1))   // done / deleted / snoozed meanwhile
        assertFalse(RemNag.ring(true, false, 5, 1))   // swiped away (also from the watch)
        assertFalse(RemNag.ring(true, true, 5, RemNag.MAX + 1))
    }

    @Test fun eachSoundHasItsChannelAndThePhoneSoundKeepsTheOldOne() {
        assertEquals("reminders", RemNag.channelId(""))
        assertEquals("reminders", RemNag.channelId(null))
        val a = RemNag.channelId("content://media/internal/audio/media/11")
        val b = RemNag.channelId("content://media/internal/audio/media/12")
        assertTrue(a.startsWith(RemNag.OWN))
        assertNotEquals(a, b)
        assertEquals(a, RemNag.channelId("content://media/internal/audio/media/11"))
    }

    @Test fun onlyOtherReminderChannelsAreRemoved() {
        val cur = RemNag.channelId("content://x/1")
        assertTrue(RemNag.stale("reminders", cur))
        assertTrue(RemNag.stale(RemNag.channelId("content://x/2"), cur))
        assertFalse(RemNag.stale(cur, cur))
        assertFalse(RemNag.stale("ticket_updates", cur))
        assertFalse(RemNag.stale("recurring", "reminders"))
    }
}

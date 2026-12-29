package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** "Time to leave": minutes to arrive before - the meeting's own choice, else the phone's default. */
class LeaveMarginTest {
    @Test fun ownChoiceWins() {
        assertEquals(20, LeaveAlert.pickMargin(20, 10))
        assertEquals(0, LeaveAlert.pickMargin(0, 10))
    }

    @Test fun defaultWhenNotChosen() {
        assertEquals(10, LeaveAlert.pickMargin(-1, 10))
        assertEquals(30, LeaveAlert.pickMargin(-1, 30))
    }

    @Test fun keptInRange() {
        assertEquals(180, LeaveAlert.pickMargin(500, 10))
        assertEquals(0, LeaveAlert.pickMargin(-1, -5))
    }
}

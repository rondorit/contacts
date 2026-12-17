package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Swallowed errors are counted per place, and the report that leaves the phone carries no messages. */
class ErrTest {
    @Before fun clean() = Err.reset()

    private fun boom(msg: String) { try { throw IllegalStateException(msg) } catch (e: Exception) { Err.log(e) } }

    @Test fun countsPerPlace() {
        repeat(4) { boom("client Dana 0501234567") }
        try { "x".toInt() } catch (e: Exception) { Err.log(e) }
        assertEquals(5, Err.total())
        val s = Err.summary(5)
        assertTrue(s, s.startsWith("4x IllegalStateException @ ErrTest.boom:"))
        assertTrue(s, s.contains("client Dana"))
        assertTrue(s, s.contains("1x NumberFormatException"))
    }

    @Test fun briefHasNoMessages() {
        boom("client Dana 0501234567")
        val b = Err.brief(3)
        assertTrue(b, b.startsWith("IllegalStateException@ErrTest.boom:"))
        assertTrue(b, b.endsWith("x1"))
        assertFalse(b, b.contains("Dana"))
    }

    @Test fun neverThrowsAndStaysBounded() {
        Err.log(null)
        repeat(5000) { boom("m$it") }
        assertEquals(5000, Err.total())
        assertTrue(Err.summary(3).lines().size <= 3)
        assertEquals("", run { Err.reset(); Err.summary(3) })
    }
}

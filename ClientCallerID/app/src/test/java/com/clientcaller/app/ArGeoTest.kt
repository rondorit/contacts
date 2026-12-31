package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ArGeoTest {
    private val a = floatArrayOf(0f, -1.4f, -3f)     // the wall's left end, on the floor 1.4 m below the phone
    private val b = floatArrayOf(4f, -1.38f, -3f)    // its right end (the floor mark is 2 cm off in height)

    @Test fun widthIsAlongTheFloor() {
        assertEquals(4f, ArGeo.width(a, b), 0.001f)
        assertEquals(5f, ArGeo.width(floatArrayOf(0f, 0f, 0f), floatArrayOf(3f, 0.5f, 4f)), 0.001f)
    }

    @Test fun rayMeetsTheWallAtItsHeight() {
        // the phone at the origin looks up at the wall-ceiling line: 3 m ahead, 1.2 m up
        val p = ArGeo.rayWall(floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 1.2f, -3f), a, b)
        assertNotNull(p)
        assertEquals(-3f, p!![2], 0.001f)
        assertEquals(2.59f, ArGeo.height(p, a, b), 0.001f)   // 1.2 above the phone + 1.39 down to the floor
    }

    @Test fun noMeetingBesideOrBehindTheWall() {
        assertNull(ArGeo.rayWall(floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 0f, 0f), a, b))    // along the wall
        assertNull(ArGeo.rayWall(floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 0f, 1f), a, b))    // away from it
    }

    @Test fun screenPoint() {
        val id = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        val s = ArGeo.screen(id, floatArrayOf(0.5f, 0.5f, 0f), 1000, 2000)
        assertEquals(750f, s!![0], 0.01f); assertEquals(500f, s[1], 0.01f)
        val behind = id.clone(); behind[15] = 0f
        assertNull(ArGeo.screen(behind, floatArrayOf(0f, 0f, 0f), 1000, 2000))
    }

    @Test fun labels() {
        assertEquals("4.18 m", ArGeo.label(4.183f))
        assertEquals("85 cm", ArGeo.label(0.853f))
    }
}

package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** The road route on the map: the encoded line from the routing service, and the key that says when to fetch it again. */
class RoadTest {
    @Test fun decodesGoogleExample() {
        val p = RouteActivity.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, p.size)
        assertEquals(38.5, p[0][0], 1e-6); assertEquals(-120.2, p[0][1], 1e-6)
        assertEquals(40.7, p[1][0], 1e-6); assertEquals(-120.95, p[1][1], 1e-6)
        assertEquals(43.252, p[2][0], 1e-6); assertEquals(-126.453, p[2][1], 1e-6)
    }

    @Test fun brokenLineGivesWhatItCan() {
        assertEquals(0, RouteActivity.decode("").size)
    }

    @Test fun keyIsLngLatInOrder() {
        val k = RouteActivity.roadKeyOf(listOf(doubleArrayOf(32.4, 34.9), doubleArrayOf(32.1, 34.8)))
        assertEquals("34.90000,32.40000;34.80000,32.10000", k)
    }
}

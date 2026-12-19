package com.clientcaller.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** "My list" and today's route keep one order: only the items that are both on the list and stops trade places. */
class MyListOrderTest {
    private fun stop(kind: String, ref: String, done: Boolean = false) = JSONObject().put("id", "$kind$ref").put("kind", kind).put("ref", ref).put("done", done)
    private fun ids(a: JSONArray) = (0 until a.length()).joinToString(",") { a.getJSONObject(it).getString("id") }
    private val t1 = MyList.key(HubData.TICKET, "1")
    private val t2 = MyList.key(HubData.TICKET, "2")
    private val k7 = MyList.key(HubData.TASK, "7")
    private val r9 = MyList.key(HubData.REM, "r9")

    @Test fun listOrderMovesTheStopsAndLeavesMeetingsInPlace() {
        val st = JSONArray().put(stop("ticket", "1")).put(stop("meet", "m")).put(stop("task", "7")).put(stop("ticket", "2"))
        val out = MyList.routeOrder(st, listOf(t2, r9, k7, t1))
        assertEquals("ticket2,meetm,task7,ticket1", ids(out))
    }

    @Test fun sameOrderChangesNothing() {
        val st = JSONArray().put(stop("ticket", "1")).put(stop("meet", "m")).put(stop("task", "7"))
        assertNull(MyList.routeOrder(st, listOf(t1, r9, k7)))
        assertNull(MyList.listOrder(listOf(t1, r9, k7), st))
    }

    @Test fun doneStopsAndStopsOffTheListStay() {
        val st = JSONArray().put(stop("ticket", "1", done = true)).put(stop("ticket", "2")).put(stop("client", "c")).put(stop("task", "7"))
        val out = MyList.routeOrder(st, listOf(k7, t1, t2))
        assertEquals("ticket1,task7,clientc,ticket2", ids(out))
    }

    @Test fun oneSharedItemIsNothingToOrder() {
        val st = JSONArray().put(stop("ticket", "1")).put(stop("meet", "m"))
        assertNull(MyList.routeOrder(st, listOf(k7, t1)))
    }

    @Test fun routeOrderMovesTheListItemsAndLeavesTheRestInPlace() {
        val st = JSONArray().put(stop("task", "7")).put(stop("meet", "m")).put(stop("ticket", "2")).put(stop("ticket", "1"))
        assertEquals(listOf(k7, r9, t2, t1), MyList.listOrder(listOf(t1, r9, t2, k7), st))
    }

    @Test fun aReminderStopMatchesAReminderOnTheList() {
        val st = JSONArray().put(stop("rem", "r9")).put(stop("ticket", "1"))
        assertEquals("ticket1,remr9", ids(MyList.routeOrder(st, listOf(t1, r9))))
    }
}

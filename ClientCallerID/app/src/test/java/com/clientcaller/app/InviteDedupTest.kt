package com.clientcaller.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One invitation that reaches the phone through several calendars is one meeting. */
class InviteDedupTest {
    private fun m(id: String, title: String, from: String, notes: String = "head $from\nagenda", created: Long = 1000, updated: Long = 1000, start: Long = 10, end: Long = 20) =
        JSONObject().put("id", id).put("title", title).put("start", start).put("end", end).put("from", from).put("notes", notes).put("created", created).put("updated", updated)

    @Test fun sameTitleAndTimesFromAnotherCalendarIsTheSameMeeting() {
        val all = JSONArray().put(m("a", "Weekly  sync", "Outlook x@y"))
        assertEquals("a", InviteDedup.find(all, "weekly sync ", 10, 20))
        assertNull(InviteDedup.find(all, "weekly sync", 10, 30))
        assertNull(InviteDedup.find(all, "another", 10, 20))
    }

    @Test fun aMeetingTheUserMadeHimselfIsNotAnInvitation() {
        val own = JSONObject().put("id", "o").put("title", "Weekly sync").put("start", 10).put("end", 20)
        assertNull(InviteDedup.find(JSONArray().put(own), "Weekly sync", 10, 20))
        assertTrue(InviteDedup.extras(JSONArray().put(own).put(m("a", "Weekly sync", "Gmail"))).isEmpty())
    }

    @Test fun fourCopiesBecomeOne() {
        val all = JSONArray().put(m("a", "Sync", "Outlook x@y", created = 1)).put(m("b", "Sync", "Gmail x@y", created = 2))
            .put(m("c", "Sync", "Gmail x@y", created = 3)).put(m("d", "Sync", "Gmail x@y", created = 4)).put(m("e", "Other", "Gmail x@y"))
        val x = InviteDedup.extras(all)
        assertEquals(setOf("b", "c", "d"), x.keys)
        assertEquals(setOf("a"), x.values.toSet())
    }

    @Test fun theCopyWithTheUsersNotesOrRecordingStays() {
        val edited = m("b", "Sync", "Gmail", notes = "head\nagenda\nmy own long notes of the meeting", created = 2, updated = 900_000)
        val x = InviteDedup.extras(JSONArray().put(m("a", "Sync", "Outlook", created = 1)).put(edited))
        assertEquals(mapOf("a" to "b"), x)
        val rec = m("c", "Sync", "Gmail", created = 3).put("rec", JSONArray().put("f.m4a"))
        val y = InviteDedup.extras(JSONArray().put(edited).put(rec))
        assertTrue(y.isEmpty())   // the recorded one is kept, and the edited one differs from it: nothing is thrown away
    }

    @Test fun cancelledTitleIsTheSameInvitation() {
        assertEquals("a", InviteDedup.find(JSONArray().put(m("a", "\u274C Sync", "Gmail")), "Sync", 10, 20))
    }
}

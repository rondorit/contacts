package com.clientcaller.app

import com.healthmarketscience.jackcess.Database
import com.healthmarketscience.jackcess.DatabaseBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Writing the MAC report into an Access file: the table is built, rows updated by MAC, the user's own column kept. */
class AccessTableTest {
    private val cols = listOf(AccessTable.Col("MAC", "TEXT", 17), AccessTable.Col("IP", "TEXT", 100), AccessTable.Col("איפה_נראה", "MEMO", 0),
        AccessTable.Col("נראה_לאחרונה", "DATE", 0), AccessTable.Col("בדוח_האחרון", "BOOL", 0))
    private val flag = "בדוח_האחרון"
    private val name = "MAC_לא_מזוהים"

    @Test fun buildsThenUpdates() {
        val f = File.createTempFile("onit", ".accdb"); f.delete()
        DatabaseBuilder.create(Database.FileFormat.V2010, f).close()
        var r = AccessTable.write(f, name, cols, "MAC", flag, listOf(arrayOf<Any?>("AA:BB:CC:00:00:01", "10.0.0.5", "pc1", 1765650000000L, true),
            arrayOf<Any?>("AA:BB:CC:00:00:02", "", "", 0L, true)), false)
        assertTrue(r.created); assertEquals(2, r.inserted)
        // the user adds his own column in Access and fills it
        DatabaseBuilder.open(f).use { db -> com.healthmarketscience.jackcess.ColumnBuilder("הערה", com.healthmarketscience.jackcess.DataType.TEXT).addToTable(db.getTable(name))
            val t = db.getTable(name); for (row in t) { row["הערה"] = "x"; t.updateRow(row) } }
        r = AccessTable.write(f, name, cols, "MAC", flag, listOf(arrayOf<Any?>("aa:bb:cc:00:00:02", "10.0.0.9", "pc2", 0L, true),
            arrayOf<Any?>("AA:BB:CC:00:00:03", "", "", 0L, true)), false)
        assertFalse(r.created); assertEquals(1, r.inserted); assertEquals(1, r.updated)
        DatabaseBuilder.open(f).use { db ->
            val rows = db.getTable(name).associateBy { it["MAC"].toString().uppercase() }
            assertEquals(3, rows.size)
            assertEquals(false, rows["AA:BB:CC:00:00:01"]!![flag])        // not in this report
            assertEquals("10.0.0.9", rows["AA:BB:CC:00:00:02"]!!["IP"])
            assertEquals("x", rows["AA:BB:CC:00:00:02"]!!["הערה"])   // the user's column kept
        }
        r = AccessTable.write(f, name, cols, "MAC", flag, listOf(arrayOf<Any?>("AA:BB:CC:00:00:09", "", "", 0L, true)), true)
        assertEquals(1, r.inserted)
        DatabaseBuilder.open(f).use { db -> assertEquals(1, db.getTable(name).rowCount) }
        f.delete()
    }
}

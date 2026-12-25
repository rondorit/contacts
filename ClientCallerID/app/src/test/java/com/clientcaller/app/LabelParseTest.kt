package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading an equipment label photo: barcodes + printed text -> serial, MAC, model. */
class LabelParseTest {
    @Test fun routerLabelTextAndBarcodes() {
        val text = "TP-Link\nModel: Archer C6\nS/N: 2215A8Q00123\nMAC: 50-C7-BF-12-34-56\nPower 12V 1A"
        val f = LabelParse.parse(listOf("2215A8Q00123", "50C7BF123456", "6935364085100"), text)
        assertEquals("2215A8Q00123", f.serial)
        assertEquals("50:C7:BF:12:34:56", f.mac)
        assertEquals("Archer C6", f.model)
    }

    @Test fun barcodeCorrectsMisreadSerial() {
        // the printed text read O instead of 0 - the barcode is exact
        val f = LabelParse.parse(listOf("ABC1230O45".replace('O', '0')), "SN ABC123OO45")
        assertEquals("ABC1230045", f.serial)
    }

    @Test fun qrWithFields() {
        val f = LabelParse.parse(listOf("SN:CN12345678;MAC:001A2B3C4D5E;MODEL:XG-100"), "")
        assertEquals("CN12345678", f.serial)
        assertEquals("00:1A:2B:3C:4D:5E", f.mac)
        assertEquals("XG-100", f.model)
    }

    @Test fun macWithLetterOAndNoLabelOnSerial() {
        val f = LabelParse.parse(listOf("K7Y2-88341"), "MAC ID OO1A2B3C4D5E")
        assertEquals("00:1A:2B:3C:4D:5E", f.mac)
        assertEquals("K7Y2-88341", f.serial)
    }

    @Test fun productCodeAndPartNumberAreNotTheSerial() {
        val f = LabelParse.parse(listOf("012345678905", "PN-77812"), "P/N: PN-77812\nUPC 012345678905")
        assertEquals("", f.serial)
        assertEquals("", f.mac)   // a 12-digit UPC is not a MAC
    }

    @Test fun ciscoMacNotation() {
        val f = LabelParse.parse(emptyList(), "Base MAC aabb.cc00.0001\nSerial No.: FOC1234X0YZ")
        assertEquals("AA:BB:CC:00:00:01", f.mac)
        assertEquals("FOC1234X0YZ", f.serial)
    }

    @Test fun snmpWordIsNotASerial() {
        val f = LabelParse.parse(emptyList(), "SNMP enabled\nWi-Fi KEY: 12345678")
        assertTrue(f.empty())
    }

    @Test fun headingWithoutValueIgnored() {
        val f = LabelParse.parse(emptyList(), "S/N: Number\nS/N 9X8Y7Z6")
        assertEquals("9X8Y7Z6", f.serial)
    }
}

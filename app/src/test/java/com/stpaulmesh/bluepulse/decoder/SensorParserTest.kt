/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.decoder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

/**
 * Packets from real sensors, with the values the makers' documents or the Bluetooth-Devices parsers
 * (used by Home Assistant) give for them.
 */
class SensorParserTest {
    private val mac = "A4:C1:38:B4:94:4C"

    /** Fields as (type, payload hex), packed the way they're sent. */
    private fun packet(vararg fields: Pair<Int, String>): ParsedAdPacket {
        val bytes = fields.fold(byteArrayOf()) { all, (type, hex) ->
            val body = hex.hexToBytesOrNull()!!
            all + byteArrayOf((body.size + 1).toByte(), type.toByte()) + body
        }
        return AdvertisingPacketDecoder().decode(bytes)
    }

    private fun service(uuidLe: String, hex: String, address: String = mac) = SensorParser.parse(packet(0x16 to uuidLe + hex), null, address)
    private fun bthome(hex: String) = service("D2FC", hex)
    private fun xiaomi(hex: String, address: String = mac) = service("95FE", hex, address)
    private fun maker(company: Int, hex: String, name: String? = null) =
        SensorParser.parse(packet(0xFF to "%02X%02X".format(company and 0xFF, company shr 8) + hex), name, mac)

    /** "Temperature=21.3 °C, Humidity=44.2%" */
    private fun SensorReading?.show(): String? =
        this?.values?.joinToString(", ") { "${it.label}=${it.format(false, locale = Locale.US)}" }?.replace('\u00A0', ' ')

    // ---- BTHome

    @Test fun bthomeClimate() {
        assertEquals("Battery=93%, Temperature=24.0 °C, Humidity=63.3%", bthome("400009015D025D0903B718").show())
        assertEquals("Temperature=25.1 °C, Humidity=50.6%", bthome("4002CA0903BF13").show())
        assertEquals("Pressure=1008.8 hPa", bthome("4004138A01").show())
        assertEquals("Temperature=27.3 °C", bthome("40451101").show())
        assertEquals("BTHome sensor", bthome("4002CA09")!!.title)
    }

    @Test fun bthomeAirPowerAndMore() {
        assertEquals("CO₂=1250 ppm", bthome("4012E204").show())
        assertEquals("PM2.5=3090 µg/m³, PM10=7170 µg/m³", bthome("400D120C0E021C").show())
        assertEquals("Power=69.14 W", bthome("400B021B00").show())
        assertEquals("Energy=1346.067 kWh", bthome("400A138A14").show())
        assertEquals("Current=-5.63 A", bthome("405D02EA").show())
        assertEquals("Acceleration=-3.12 m/s²", bthome("406300 57D0FF".replace(" ", "")).show())
        assertEquals("Count=-365690134", bthome("405BEA0234EA").show())
    }

    /** Safety is the odd one out: 1 means safe. */
    @Test fun bthomeStates() {
        assertEquals("Window=Open", bthome("402D01").show())
        assertEquals("Opening=Closed", bthome("401100").show())
        assertEquals("Safety=Unsafe", bthome("402800").show())
        assertEquals("Lock=Unlocked", bthome("401F01").show())
    }

    @Test fun bthomeButtonsAreNumberedByPosition() {
        assertEquals("Button=Long press", bthome("403A04").show())
        assertEquals("Button 2=Pressed, Button 3=Pressed three times", bthome("403A003A013A03").show())
        // Nothing pressed: still a sensor, with nothing to report.
        assertEquals(emptyList<SensorValue>(), bthome("403A00")!!.values)
        assertEquals("Dial=Turned left", bthome("403C0103").show())
    }

    @Test fun bthomeSameKindTwice() {
        assertEquals("Temperature 1=25.1 °C, Temperature 2=25.1 °C", bthome("4002CA0902CF09").show())
    }

    @Test fun bthomeSkipsWhatItCannotRead() {
        // The MAC first, then the pressure.
        assertEquals("Pressure=1008.8 hPa", bthome("42B2188D38C1A404138A01").show())
        // An unknown object ends the reading; what came before stands.
        assertEquals("Battery=93%", bthome("40015DFE5D0903B718").show())
        assertNull(bthome("40FECA09"))
        // Cut off mid-value, wrong version, empty.
        assertEquals("Battery=93%", bthome("40015D02CA").show())
        assertNull(bthome("E102000C0404138A01"))
        assertNull(bthome(""))
        // Text and raw data carry their own length.
        assertEquals("Text=Hello World!, Battery=93%", bthome("40530C48656C6C6F20576F726C6421" + "5402ABCD" + "015D").show())
        assertEquals("Humidity over 100% isn't real", emptyList<SensorValue>(), bthome("40031C2F")!!.values)
    }

    @Test fun bthomeEncrypted() {
        val r = bthome("41A47266C95F730011223378237214")!!
        assertTrue(r.encrypted)
        assertTrue(r.values.isEmpty())
        assertNull(r.headline(false))
    }

    // ---- Ruuvi

    @Test fun ruuviTag() {
        assertEquals(
            "Temperature=24.3 °C, Humidity=53.5%, Pressure=1000.4 hPa, Battery voltage=2.98 V, Acceleration=1.04 g, Movements counted=66",
            maker(0x0499, "0512FC5394C37C0004FFFC040CAC364200CDCBB8334C884F").show()
        )
        assertEquals("Temperature=7.2 °C, Humidity=61.8%", maker(0x0499, "0505a060a0c89afd34028cff006376726976dead7b3fefaf").show()!!.substringBefore(", Pressure"))
        // The document's "invalid" packet: every value marked as missing.
        assertNull(maker(0x0499, "058000FFFFFFFF800080008000FFFFFFFFFFFFFFFFFFFFFF"))
        assertFalse(maker(0x0499, "0505a060a0c89a8000028cff006376726976dead7b3fefaf").show()!!.contains("Acceleration"))
    }

    @Test fun ruuviOlderAndAir() {
        assertEquals("Temperature=12.3 °C, Humidity=89%, Pressure=1017.4 hPa, Battery voltage=2.19 V, Acceleration=0.98 g",
            maker(0x0499, "03b20c1fca20007a002603d0088f").show())
        assertEquals(-1.69, maker(0x0499, "03b28145ca20007a002603d0088f")!!.values[0].value!!, 1e-9)
        val air = maker(0x0499, "06144E40F8C915000602193200A34BBDC0FF00FF")!!
        assertEquals("Ruuvi Air", air.title)
        assertEquals("Temperature=26.0 °C, Humidity=41.6%, CO₂=537 ppm, PM2.5=0.6 µg/m³, VOC index=101, NOx index=1, Pressure=1014.8 hPa, Light=1232 lx", air.show())
    }

    // ---- Govee

    private fun assertGovee(title: String, values: String, company: Int, hex: String, name: String?) {
        val r = maker(company, hex, name)
        assertEquals(title, r?.title)
        assertEquals(values, r.show())
    }

    private val rocks = "4c000215494e54454c4c495f524f434b535f48575075f2ff0c"

    @Test fun goveeModels() {
        assertGovee("Govee H5075", "Temperature=21.3 °C, Humidity=44.2%, Battery=100%", 0xEC88, "000341c26400$rocks", "GVH5075_2762")
        assertGovee("Govee thermometer", "Temperature=21.6 °C, Humidity=49.8%, Battery=100%", 0xEC88, "00034db26400", null)
        assertGovee("Govee H5074", "Temperature=25.3 °C, Humidity=48%, Battery=100%", 0xEC88, "00e609bc126402", "Govee_H5074_5FF4")
        assertGovee("Govee H5052", "Temperature=2.8 °C, Humidity=52.9%, Battery=59%", 0xEC88, "001c01a7143b000002", "Govee_H5052_E81B")
        assertGovee("Govee H5100", "Temperature=21.4 °C, Humidity=61.2%, Battery=100%", 0x0001, "010103465464", "GVH5100_7738")
        assertGovee("Govee H5108", "Temperature=24.7 °C, Humidity=60%, Battery=100%", 0x0001, "010103c730640000", "GV51085242")
        assertGovee("Govee H5140", "Temperature=21.2 °C, Humidity=46.2%, CO₂=574 ppm", 0x0001, "0101033dee023e00", "GV5140303A")
        assertGovee("Govee H5106", "Temperature=24.8 °C, Humidity=59.1%, PM2.5=0 µg/m³", 0x0001, "01010ed13298", "GVH5106_4E05")
        assertGovee("Govee H5106", "Temperature=-2.5 °C, Humidity=59.1%, PM2.5=0 µg/m³", 0x0001, "010181867cd8", "GVH5106_4E05")
        assertGovee("Govee H5178", "Temperature=1.0 °C, Humidity=99.9%, Battery=100%", 0x0001, "010100002af7640003", "B51782BC8")
        assertGovee("Govee H5178", "Temperature (remote)=1.0 °C, Humidity (remote)=99.9%, Battery (remote)=100%", 0x0001, "010101002af7640003", "B51782BC8")
        assertGovee("Govee H5179", "Temperature=25.7 °C, Humidity=17%, Battery=100%", 0x8801, "ec0001010a0aa40664", "Govee_H5179_3CD5")
        assertGovee("Govee H5179", "Temperature=24.2 °C, Humidity=45.2%, Battery=100%", 0x0001, "010103b31464", "GV5179_6319")
    }

    @Test fun goveeFaultsLeaveOutTheTemperature() {
        assertGovee("Govee H5075", "Battery=62%", 0xEC88, "00bc00043e27", "GVH5075_2762")
        assertGovee("Govee H5075", "Battery=59%", 0xEC88, "004a00283b00", "GVH5075_2762")
        assertGovee("Govee H5108", "Battery=100%", 0x0001, "010103c730e40000", "GV51085242")
        assertNull(maker(0x0001, "0101031abc025801", "GV5140303A"))
    }

    @Test fun goveeNextToAnIBeacon() {
        val apple = 0xFF to "4C000215494e54454c4c495f524f434b535f48575075f2ffc2"
        val own = 0xFF to "88EC00e609bc126402"
        for (p in listOf(packet(own, apple), packet(apple, own))) {
            assertEquals("Temperature=25.3 °C, Humidity=48%, Battery=100%", SensorParser.parse(p, "Govee_H5074_5FF4", mac).show())
        }
    }

    /** 0x0001 is really Nokia's, so a packet without a Govee name isn't read as a thermometer. */
    @Test fun nokiaIsNotAThermometer() {
        assertNull(maker(0x0001, "010103465464", "Nokia 105"))
        assertNull(maker(0x0001, "010103c730640000", null))
    }

    // ---- Xiaomi

    @Test fun xiaomiPlain() {
        val r = xiaomi("5020aa01a3bf2e3b342d580d1004b400950 20a10013b".replace(" ", ""), "58:2D:34:3B:2E:BF")!!
        assertEquals("Xiaomi LYWSDCGQ", r.title)
        assertEquals("Temperature=18.0 °C, Humidity=66.1%, Battery=59%", r.show())
        assertEquals("Temperature=27.2 °C, Humidity=49%", xiaomi("50305b04034c94b438c1a40d10041001ea01").show())
        assertNull("another device's address inside", xiaomi("50305b04034c94b438c1a40d10041001ea01", "11:22:33:44:55:66"))
    }

    @Test fun xiaomiPlantSensorSendsOneValueAtATime() {
        val at = "C4:7C:8D:6A:3E:7A"
        val packets = listOf("71209800667a3e6a8d7cc40d071003000000", "71209800687a3e6a8d7cc40d0910025702", "71209800477a3e6a8d7cc40d08100140", "71209800697a3e6a8d7cc40d041002f400")
        var r: SensorReading? = null
        packets.forEachIndexed { i, hex -> r = xiaomi(hex, at)!!.mergedWith(r, i * 1000L) }
        assertEquals("Light=0 lx, Soil conductivity=599 µS/cm, Soil moisture=64%, Temperature=24.4 °C", r.show())
        assertEquals("24.4\u00A0°C", r!!.headline(false, Locale.US))
    }

    @Test fun xiaomiEncrypted() {
        val r = xiaomi("5858480b685f12342d585a0b1841e2aa000e00a4964fb5", "5A:58:2D:34:12:5F")!!
        assertTrue(r.encrypted)
        assertEquals("Xiaomi CGG1", r.title)
        // An encrypted packet of a model that isn't a known sensor could be a lock or a lamp.
        assertNull(xiaomi("5858FFFF685f12342d585a0b1841e2aa000e00a4964fb5", "5A:58:2D:34:12:5F"))
    }

    /** Laid out as the ATC and pvvx documents describe: 21.5 °C, 45%, 87%, 2950 mV. */
    @Test fun customFirmware() {
        assertEquals("Temperature=21.5 °C, Humidity=45%, Battery=87%, Battery voltage=2.95 V", service("1A18", "A4C138B4944C00D72D570B8607").show())
        assertEquals("Temperature=-3.2 °C, Humidity=45.7%, Battery=87%, Battery voltage=2.95 V", service("1A18", "4C94B438C1A4C0FEDA11860B570705").show())
        assertNull("another device's environmental data", service("1A18", "112233445566 00D72D570B8607".replace(" ", "")))
    }

    // ---- shared

    /** Anyone in range can send anything: no packet may crash the scanner. */
    @Test fun noiseIsHarmless() {
        val random = Random(7)
        val heads = listOf("D2FC40", "D2FC42", "1A18", "95FE5020AA01", "95FE7120")
        repeat(20_000) {
            val tail = random.nextBytes(random.nextInt(0, 24)).toHex()
            SensorParser.parse(packet(0x16 to heads.random(random) + tail), null, mac)?.show()
            val company = listOf("9904", "88EC", "0100", "0188").random(random)
            val head = listOf("", "05", "03", "06").random(random)
            SensorParser.parse(packet(0xFF to company + head + tail), listOf(null, "GVH5075_1", "GV5140", "GVH5106", "B5178").random(random), mac)?.show()
        }
        assertNull(SensorParser.parse(packet(0x01 to "06"), "Heltec", mac))
    }

    @Test fun splitReadingsAreJoinedAndGoOutOfDate() {
        val temperature = bthome("4002CA09")!!.mergedWith(null, 0)
        val both = bthome("4003BF13")!!.mergedWith(temperature, 60_000)
        assertEquals("Temperature=25.1 °C, Humidity=50.6%", both.show())
        assertEquals("Humidity=50.6%", bthome("4003BF13")!!.mergedWith(both, 11 * 60_000L).show())
        // A press is over in seconds.
        val press = bthome("403A01")!!.mergedWith(null, 0)
        assertEquals("Button=Pressed, Battery=93%", bthome("40015D")!!.mergedWith(press, 5_000).show())
        assertEquals("Battery=93%", bthome("40015D")!!.mergedWith(press, 15_000).show())
        // An encrypted packet from another format doesn't wipe a reading.
        val encrypted = xiaomi("58585B05685f1234", "5A:58:2D:34:12:5F") ?: SensorReading("Xiaomi", "Xiaomi", encrypted = true)
        assertEquals(both, encrypted.mergedWith(both, 61_000))
    }

    @Test fun headlinesAndUnits() {
        val r = bthome("4002CA0903BF13")!!
        assertEquals("25.1\u00A0°C · 51%", r.headline(false, Locale.US))
        assertEquals("77.1\u00A0°F · 51%", r.headline(true, Locale.US))
        assertEquals("25,1\u00A0°C · 51%", r.headline(false, Locale.GERMANY))
        assertEquals("Window: Open · Battery: 93%", bthome("40015D2D01")!!.headline(false, Locale.US))
        assertEquals("0.0\u00A0°C", SensorValue("Temperature", -0.04, "°C").format(false, locale = Locale.US))
        assertEquals("32.0\u00A0°F", SensorValue("Temperature", 0.0, "°C").format(true, locale = Locale.US))
        assertNotNull(r)
    }
}

/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2026 Vitalii O. Kosharskyi. Ukraine, Kyiv
 *
 *    SECU-3  - An open source, free engine control unit
 *    Copyright (C) 2007-2026 Alexey A. Shabelnikov. Ukraine, Kyiv
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU General Public License as published by
 *    the Free Software Foundation, either version 3 of the License, or
 *    (at your option) any later version.
 *
 *    This program is distributed in the hope that it will be useful,
 *    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *    GNU General Public License for more details.
 *
 *    You should have received a copy of the GNU General Public License
 *    along with this program.  If not, see <http://www.gnu.org/licenses/>.
 *
 *    contacts:
 *                    http://secu-3.org
 *                    email: vetalkosharskiy@gmail.com
 */
package org.secu3.android.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.models.sensors.GaugeType

class SensorsPacketTest {
    @Test fun targetAfrRoundsToTenthsBeforeCalculatingBothDifferences() {
        val measuredAfr1 = 1857 // 14.5078125
        val measuredAfr2 = 1795 // 14.0234375
        val targets = listOf(1823 to 14.2f, 1824 to 14.3f, 1825 to 14.3f)

        targets.forEach { (rawTarget, expectedTarget) ->
            val payload = IntArray(116)
            payload[62] = measuredAfr1 ushr 8
            payload[63] = measuredAfr1 and 0xFF
            payload[93] = measuredAfr2 ushr 8
            payload[94] = measuredAfr2 and 0xFF
            payload[99] = rawTarget ushr 8
            payload[100] = rawTarget and 0xFF
            val packet = RawPacket(intArrayOf('@'.code, 'q'.code) + payload + intArrayOf(0, 0))
                .parse() as SensorsPacket

            assertEquals(measuredAfr1 / 128f, packet.afr, 0f)
            assertEquals(measuredAfr2 / 128f, packet.afr2, 0f)
            assertEquals(expectedTarget, GaugeType.WBO_AFR_TABL.getGaugeItem(packet), 0f)
            assertEquals(measuredAfr1 / 128f - expectedTarget, GaugeType.AFR_DIFF.getGaugeItem(packet), 0f)
            assertEquals(measuredAfr2 / 128f - expectedTarget, GaugeType.AFR_DIFF2.getGaugeItem(packet), 0f)
        }
    }

    @Test fun fuelAndOilTemperaturesUseIndependentSignedQuarterDegreeWords() {
        val goldenTemperatures = listOf(
            0xFFFC to -1f,
            0xFFD8 to -10f,
            0xFFFF to -.25f,
            0x0000 to 0f,
            0x0190 to 100f,
        )
        goldenTemperatures.forEachIndexed { index, (fuelRaw, fuelTemp) ->
            val (oilRaw, oilTemp) = goldenTemperatures[(index + 1) % goldenTemperatures.size]
            val payload = IntArray(116)
            payload[88] = fuelRaw ushr 8; payload[89] = fuelRaw and 255
            payload[90] = 0x01; payload[91] = 0x02; payload[92] = 0x03 // consumed-fuel alignment sentinel
            payload[110] = oilRaw ushr 8; payload[111] = oilRaw and 255
            payload[112] = 0x00; payload[113] = 0x64 // est torque sentinel: 50 Nm
            payload[114] = 0x00; payload[115] = 0xC8 // requested torque sentinel: 100 Nm
            val packet = RawPacket(intArrayOf('@'.code, 'q'.code) + payload + intArrayOf(0, 0))
                .parse() as SensorsPacket

            assertEquals(fuelTemp, packet.fts, .0001f)
            assertEquals(oilTemp, packet.ots, .0001f)
            assertEquals(50f, packet.estTorque, .0001f)
            assertEquals(100f, packet.reqTorque, .0001f)
        }
    }

    @Test fun exhaustTemperatureUsesSignedWordWithoutClampingAndKeepsNeighborChannelsAligned() {
        val goldenTemperatures = listOf(
            0xFFFC to -1f,
            0xFFD8 to -10f,
            0xFFFF to -.25f,
            0x0000 to 0f,
            0x0FA0 to 1000f,
            0x8000 to -8192f,
        )
        goldenTemperatures.forEach { (raw, temperature) ->
            val payload = IntArray(116)
            payload[75] = 0x00; payload[76] = 0x40 // fuel tank level = 1
            payload[77] = raw ushr 8; payload[78] = raw and 255
            payload[79] = 0x01; payload[80] = 0x00 // oil pressure = 1
            val packet = RawPacket(intArrayOf('@'.code, 'q'.code) + payload + intArrayOf(0, 0))
                .parse() as SensorsPacket

            assertEquals(temperature, packet.egts, .0001f)
            assertEquals(1f, packet.ftls, .0001f)
            assertEquals(1f, packet.ops, .0001f)
        }
    }

    @Test fun signedFlowPressureAirflowAndKnockWordsPreservePhysicalValuesAndSentinel() {
        fun parseWithWords(knock: Int, fuelLevel: Int, oilPressure: Int, maf: Int): SensorsPacket {
            val payload = IntArray(116)
            payload[12] = knock ushr 8; payload[13] = knock and 255
            payload[75] = fuelLevel ushr 8; payload[76] = fuelLevel and 255
            payload[79] = oilPressure ushr 8; payload[80] = oilPressure and 255
            payload[82] = maf ushr 8; payload[83] = maf and 255
            return RawPacket(intArrayOf('@'.code, 'q'.code) + payload + intArrayOf(0, 0))
                .parse() as SensorsPacket
        }

        val negative = parseWithWords(knock = 0xFFE0, fuelLevel = 0xFFC0, oilPressure = 0xFF00, maf = 0xFFC0)
        assertTrue(negative.knkret_use)
        assertEquals(-1f, negative.knockRetard, .0001f)
        assertEquals(-1f, negative.ftls, .0001f)
        assertEquals(-1f, negative.ops, .0001f)
        assertEquals(-1f, negative.maf, .0001f)

        val negativeOne = parseWithWords(knock = 0xFFFF, fuelLevel = 0xFFFF, oilPressure = 0xFFFF, maf = 0xFFFF)
        assertEquals(-1f / 32f, negativeOne.knockRetard, .0001f)
        assertEquals(-1f / 64f, negativeOne.ftls, .0001f)
        assertEquals(-1f / 256f, negativeOne.ops, .0001f)
        assertEquals(-1f / 64f, negativeOne.maf, .0001f)

        val positive = parseWithWords(knock = 0x0020, fuelLevel = 0x0040, oilPressure = 0x0100, maf = 0x0040)
        assertTrue(positive.knkret_use)
        assertEquals(1f, positive.knockRetard, .0001f)
        assertEquals(1f, positive.ftls, .0001f)
        assertEquals(1f, positive.ops, .0001f)
        assertEquals(1f, positive.maf, .0001f)

        val disabled = parseWithWords(knock = 0x7FFF, fuelLevel = 0, oilPressure = 0, maf = 0)
        assertFalse(disabled.knkret_use)
        assertEquals(0f, disabled.knockRetard, .0001f)
        assertEquals(0f, disabled.ftls, .0001f)
        assertEquals(0f, disabled.ops, .0001f)
        assertEquals(0f, disabled.maf, .0001f)
    }

    @Test fun fuelConsumptionUsesConfiguredPulsesPerLiterAndKeepsStoppedAndZeroFlowBehavior() {
        fun parseWithSpeedAndFlow(speedRaw: Int, flowRaw: Int, pulsesPerLitre: Int = 16_000): SensorsPacket {
            val payload = IntArray(116)
            payload[29] = speedRaw ushr 8; payload[30] = speedRaw and 255
            payload[34] = flowRaw ushr 8; payload[35] = flowRaw and 255
            return RawPacket(intArrayOf('@'.code, 'q'.code) + payload + intArrayOf(0, 0))
                .parse(pulsesPerLitre) as SensorsPacket
        }

        val at100Kmh = parseWithSpeedAndFlow(speedRaw = 3200, flowRaw = 2560)
        assertEquals(100f, at100Kmh.speed, .0001f)
        assertEquals(10f, at100Kmh.fuelFlowFrequency, .0001f)
        assertEquals(2.25f, at100Kmh.inj_ffh, .0001f)
        assertEquals(2.25f, at100Kmh.inj_ffd, .0001f)

        val at50Kmh = parseWithSpeedAndFlow(speedRaw = 1600, flowRaw = 2560)
        assertEquals(4.5f, at50Kmh.inj_ffd, .0001f)
        assertEquals(2.25f, at50Kmh.inj_ffh, .0001f)

        val stopped = parseWithSpeedAndFlow(speedRaw = 0, flowRaw = 2560)
        assertEquals(0f, stopped.inj_ffd, .0001f)
        assertEquals(2.25f, stopped.inj_ffh, .0001f)

        val noFlow = parseWithSpeedAndFlow(speedRaw = 3200, flowRaw = 0)
        assertEquals(0f, noFlow.inj_ffd, .0001f)
        assertEquals(0f, noFlow.inj_ffh, .0001f)

        val minCalibration = parseWithSpeedAndFlow(3200, 2560, 1_000)
        assertEquals(36f, minCalibration.inj_ffh, .0001f)
        assertEquals(36f, minCalibration.inj_ffd, .0001f)
        val ecuCalibration = parseWithSpeedAndFlow(3200, 2560, 8_000)
        assertEquals(4.5f, ecuCalibration.inj_ffh, .0001f)
        assertEquals(4.5f, ecuCalibration.inj_ffd, .0001f)
        val maxCalibration = parseWithSpeedAndFlow(3200, 2560, 32_000)
        assertEquals(1.125f, maxCalibration.inj_ffh, .0001f)
        assertEquals(1.125f, maxCalibration.inj_ffd, .0001f)

        val stoppedWithCalibration = parseWithSpeedAndFlow(0, 2560, 8_000)
        assertEquals(0f, stoppedWithCalibration.inj_ffd, .0001f)
        assertEquals(4.5f, stoppedWithCalibration.inj_ffh, .0001f)
    }
}

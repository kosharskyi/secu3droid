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
package org.secu3.android.domain.parameters

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.models.FnName
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.input.FnNameDatPacket
import org.secu3.android.models.packets.out.params.FunSetParamPacket

class FunctionsControlTest {
    @Test
    fun receiveIsPassiveAndAllFourteenNamedEditsUpdateOnlyTheirField() {
        var sends = 0
        val control = FunctionsControl(TestParameterSource(firmware = { null }, isDbwSupported = { true }) { it, _ -> sends++; true })
        val packet = FunSetParamPacket(
            loadLower = 1f, loadUpper = 2f,
            mapCurveOffset = 3f, mapCurveGradient = 4f,
            tpsCurveOffset = 5f, tpsCurveGradient = 6f,
            map2CurveOffset = 7f, map2CurveGradient = 8f,
            gpsCurveOffset = 9f, gpsCurveGradient = 10f,
            fpsCurveOffset = 11f, fpsCurveGradient = 12f,
            apps1CurveOffset = 13f, apps1CurveGradient = 14f,
        )
        control.receive(parameters(packet))
        assertEquals(0, sends)

        val edits: List<Pair<(Float) -> Boolean, Float>> = listOf(
            control::editLoadLower to 20.5f,
            control::editLoadUpper to 100.25f,
            control::editMapCurveOffset to -1.25f,
            control::editMapCurveGradient to -100f,
            control::editTpsCurveOffset to .5f,
            control::editTpsCurveGradient to -10f,
            control::editMap2CurveOffset to 1.5f,
            control::editMap2CurveGradient to 75f,
            control::editGpsCurveOffset to -2f,
            control::editGpsCurveGradient to 125f,
            control::editFpsCurveOffset to 2f,
            control::editFpsCurveGradient to 300f,
            control::editApps1CurveOffset to -3f,
            control::editApps1CurveGradient to -400f,
        )
        val expected = listOf(
            listOf(20.5f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, .5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, .5f, -10f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, .5f, -10f, 1.5f, 8f, 9f, 10f, 11f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, .5f, -10f, 1.5f, 75f, 9f, 10f, 11f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, .5f, -10f, 1.5f, 75f, -2f, 10f, 11f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, .5f, -10f, 1.5f, 75f, -2f, 125f, 11f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, .5f, -10f, 1.5f, 75f, -2f, 125f, 2f, 12f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, .5f, -10f, 1.5f, 75f, -2f, 125f, 2f, 300f, 13f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, .5f, -10f, 1.5f, 75f, -2f, 125f, 2f, 300f, -3f, 14f),
            listOf(20.5f, 100.25f, -1.25f, -100f, .5f, -10f, 1.5f, 75f, -2f, 125f, 2f, 300f, -3f, -400f),
        )
        edits.forEachIndexed { index, (edit, value) ->
            assertTrue(edit(value))
            assertEquals(index + 1, sends)
            val actual = control.values.value!!
            assertEquals(expected[index], listOf(
                actual.loadLower, actual.loadUpper, actual.mapCurveOffset, actual.mapCurveGradient,
                actual.tpsCurveOffset, actual.tpsCurveGradient, actual.map2CurveOffset,
                actual.map2CurveGradient, actual.gpsCurveOffset, actual.gpsCurveGradient,
                actual.fpsCurveOffset, actual.fpsCurveGradient, actual.apps1CurveOffset,
                actual.apps1CurveGradient,
            ))
        }
    }

    @Test
    fun resetClearsLoadedStateAndRejectsAllCommandsWithoutSending() {
        var sends = 0
        val control = FunctionsControl(TestParameterSource({ null }) { it, _ -> sends++; true })
        control.receive(parameters(FunSetParamPacket()))
        control.reset()
        assertNull(control.values.value)
        assertFalse(control.editMapCurveOffset(1f))
        assertFalse(control.setUseLoadGrid(true))
        assertFalse(control.selectGasolineMap(0))
        assertFalse(control.selectGasMap(0))
        assertFalse(control.selectLoadSource(0))
        assertFalse(control.selectMapsForPetrol(0))
        assertFalse(control.selectMapsForGas(0))
        assertFalse(control.selectBarometricCorrection(0))
        assertFalse(control.selectVe2Function(0))
        assertFalse(control.selectGasVoltageInput(0))
        assertFalse(control.updateMafEngineDisplacement(1f))
        assertEquals(0, sends)
    }

    @Test
    fun rejectedAndInvalidEditsDoNotMutateOrSendAndSnapshotsAreImmutable() {
        var accept = true
        val outputs = mutableListOf<org.secu3.android.models.packets.base.OutputPacket>()
        val control = FunctionsControl(TestParameterSource({ null }) { it, _ -> outputs += it; accept })
        val packet = FunSetParamPacket(mapCurveOffset = 1f, funcFlags = 0xFE, gasVUni = 6)
        control.receive(parameters(packet))

        assertFalse(control.editMapCurveOffset(Float.NaN))
        assertFalse(control.editMapCurveOffset(Float.POSITIVE_INFINITY))
        assertFalse(control.editMapCurveOffset(-5.01f))
        assertFalse(control.editMapCurveOffset(5.01f))
        assertTrue(outputs.isEmpty())

        assertTrue(control.editMapCurveOffset(2f))
        val firstFrame = outputs.single().pack()
        assertEquals(6, firstFrame[24]) // Unknown incoming raw code is preserved, not normalized to 15.
        accept = false
        assertFalse(control.editMapCurveOffset(3f))
        assertEquals(2f, packet.mapCurveOffset)
        assertEquals(2f, control.values.value?.mapCurveOffset)
        accept = true
        assertTrue(control.setUseLoadGrid(false))
        assertArrayEquals(firstFrame, outputs.first().pack())
        assertEquals(0xFE, packet.funcFlags)
    }

    @Test
    fun selectorsUseRawProtocolCodesAndPreserveSiblingMapNibble() {
        val frames = mutableListOf<IntArray>()
        val control = FunctionsControl(TestParameterSource({ null }) { it, _ -> frames += it.pack(); true })
        val packet = FunSetParamPacket(mapselUni = 0xA5)
        control.receive(parameters(packet))
        assertEquals(10, packet.mapselUniGas)

        for (code in 0..5) {
            packet.mapselUni = 0xA5
            assertTrue(control.selectMapsForPetrol(code))
            assertEquals(code, packet.mapselUniPetrol)
            assertEquals("mapsel raw=0x${packet.mapselUni.toString(16)}", 10, packet.mapselUniGas)
            assertTrue(control.selectMapsForGas(code))
            assertEquals(code, packet.mapselUniGas)
            assertEquals(code, packet.mapselUniPetrol)
            assertTrue(control.selectGasVoltageInput(code))
            assertEquals(code, packet.gasVUni)
        }
        assertTrue(control.selectMapsForPetrol(15))
        assertTrue(control.selectMapsForGas(15))
        assertTrue(control.selectGasVoltageInput(15))
        assertEquals(15, packet.mapselUniPetrol)
        assertEquals(15, packet.mapselUniGas)
        assertEquals(15, packet.gasVUni)
        assertFalse(control.selectMapsForPetrol(6))
        assertFalse(control.selectMapsForGas(-1))
        assertFalse(control.selectGasVoltageInput(6))
        assertFalse(control.selectGasolineMap(-1))
        assertFalse(control.selectGasolineMap(2))
        assertFalse(control.selectGasMap(-1))
        assertFalse(control.selectLoadSource(5))
        assertFalse(control.selectBarometricCorrection(4))
        assertEquals(15, packet.mapselUniPetrol)
        assertEquals(15, packet.mapselUniGas)
        assertEquals(15, packet.gasVUni)
        assertEquals(21, frames.size)
    }

    @Test
    fun allNumericBoundsAndLiveCapabilitiesRejectWithoutSending() {
        var firmware: FirmwareInfoPacket? = null
        var sends = 0
        val control = FunctionsControl(TestParameterSource({ firmware }) { it, _ -> sends++; true })
        control.receive(parameters(FunSetParamPacket()))
        val invalidFloats = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
        val cases = listOf(
            control::editLoadLower to listOf(.249f, 105.001f),
            control::editLoadUpper to listOf(.249f, 500.001f),
            control::editMapCurveOffset to listOf(-5.001f, 5.001f),
            control::editMapCurveGradient to listOf(-150.001f, 150.001f),
            control::editTpsCurveOffset to listOf(-5.001f, 5.001f),
            control::editTpsCurveGradient to listOf(-100.001f, 100.001f),
            control::editMap2CurveOffset to listOf(-5.001f, 5.001f),
            control::editMap2CurveGradient to listOf(-150.001f, 150.001f),
            control::editGpsCurveOffset to listOf(-5.001f, 5.001f),
            control::editGpsCurveGradient to listOf(-150.001f, 150.001f),
            control::editFpsCurveOffset to listOf(-5.001f, 5.001f),
            control::editFpsCurveGradient to listOf(-500.001f, 500.001f),
            control::editApps1CurveOffset to listOf(-5.001f, 5.001f),
            control::editApps1CurveGradient to listOf(-500.001f, 500.001f),
        ).map { (edit, bounds) -> edit to (bounds + invalidFloats) }
        cases.flatMap { (edit, values) -> values.map { edit to it } }
            .forEach { (edit, value) -> assertFalse("$value", edit(value)) }
        assertEquals(0, sends)

        val packet = FunSetParamPacket(loadSrcCfg = 0)
        control.receive(parameters(packet))
        firmware = FirmwareInfoPacket(options = 1 shl 17) // SECU-3T disables GPS/FPS/APPS.
        listOf(
            control::editGpsCurveOffset,
            control::editGpsCurveGradient,
            control::editFpsCurveOffset,
            control::editFpsCurveGradient,
            control::editApps1CurveOffset,
            control::editApps1CurveGradient,
        ).forEach { assertFalse(it(1f)) }
        assertFalse(control.selectVe2Function(1)) // FI is disabled.
        firmware = null // Unknown firmware remains permissive.
        assertTrue(control.editGpsCurveOffset(1f))
        assertTrue(control.selectVe2Function(1))
        assertEquals(2, sends)

        val gated = FunSetParamPacket(loadSrcCfg = 1).apply { useLoadGrid = true }
        control.receive(parameters(gated))
        assertFalse(control.editLoadLower(2f))
        assertFalse(control.editLoadUpper(2f))
        assertEquals(2, sends)
        assertTrue(control.setUseLoadGrid(false))
        assertFalse(control.editLoadUpper(2f)) // TPS remains a live upper-load gate.
        assertEquals(3, sends)
    }

    @Test
    fun parsedReplyPreservesReadOnlyTelemetryAndUnknownTailWhenEditing() {
        val actualReply = receiveFixture(FunSetParamPacket(), 0xFEDC, 0xABCD, intArrayOf(0xCA, 0xFE))
        val parsed = FunSetParamPacket().parse(actualReply) as FunSetParamPacket
        val frames = mutableListOf<IntArray>()
        val control = FunctionsControl(TestParameterSource({ null }) { it, _ -> frames += it.pack(); true })
        control.receive(parameters(parsed))
        assertTrue(control.editMapCurveOffset(1f))
        val command = frames.single()
        assertEquals(46, command.size)
        assertNotEquals("Read-only TPS telemetry is omitted", 0xFE, command[32])
        assertNotEquals("Read-only APPS telemetry is omitted", 0xAB, command.last())
        assertArrayEquals(intArrayOf(0xCA, 0xFE), command.takeLast(2).toIntArray())
    }

    @Test
    fun unsignedMafConstantSurvivesUnrelatedEditWithAllBitsIntact() {
        for (raw in listOf(0x0100_0001L, 0x8000_0001L, 0xFFFF_FFFFL)) {
            val bytes = IntArray(4) { (raw ushr (24 - 8 * it)).toInt() and 0xFF }
            val reply = receiveFixture(FunSetParamPacket())
            bytes.copyInto(reply, destinationOffset = 29)
            val packet = FunSetParamPacket().parse(reply) as FunSetParamPacket
            assertEquals(raw.toDouble(), packet.mafload_const, 0.0)

            val frames = mutableListOf<IntArray>()
            val control = FunctionsControl(TestParameterSource({ null }) { it, _ -> frames += it.pack(); true })
            control.receive(parameters(packet))

            assertTrue(control.editMapCurveOffset(1f))
            assertArrayEquals(bytes, frames.single().sliceArray(28..31))
        }
    }

    @Test
    fun mafRefusalRollsBackBothDependentFields() {
        val control = FunctionsControl(TestParameterSource({ FirmwareInfoPacket(options = 0) }) { it, _ -> false })
        val packet = FunSetParamPacket(loadSrcCfg = 4, ckpsEngineCyl = 4, injCylDisp = .5f, mafload_const = 2147483649.0)
        control.receive(parameters(packet))
        assertFalse(control.updateMafEngineDisplacement(3f))
        assertEquals(.5f, packet.injCylDisp, 0f)
        assertEquals(2147483649.0, packet.mafload_const, 0.0)
        assertArrayEquals(intArrayOf(0x80, 0, 0, 1), packet.pack().sliceArray(28..31))
        assertEquals(2f, requireNotNull(control.engineDisplacementForMafEditor()), 0f)
    }

    @Test
    fun incomingUnknownSelectorsStayUnselectedAndGasVoltageRawSixPacksUnchanged() {
        val packet = FunSetParamPacket(fnGasoline = 9, loadSrcCfg = 9, mapselUni = 0x66, gasVUni = 6)
        val parsed = FunSetParamPacket().parse(receiveFixture(packet)) as FunSetParamPacket
        assertEquals(6, parsed.gasVUni)
        assertEquals(6, parsed.pack()[24])
    }

    @Test
    fun mafEditorFollowsLiveLoadSourceAndFirmwareAndMatchesDesktopWireValues() {
        var firmware: FirmwareInfoPacket? = FirmwareInfoPacket(options = 0)
        val frames = mutableListOf<IntArray>()
        val control = FunctionsControl(TestParameterSource({ firmware }) { it, _ -> frames += it.pack(); true })
        val packet = FunSetParamPacket(loadSrcCfg = 4, ckpsEngineCyl = 4, injCylDisp = .5f)
        control.receive(parameters(packet))
        assertEquals(2f, requireNotNull(control.engineDisplacementForMafEditor()), 0f)
        for (invalid in listOf(.009f, 8.001f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertFalse(control.updateMafEngineDisplacement(invalid))
        }
        assertTrue(frames.isEmpty())

        assertTrue(control.updateMafEngineDisplacement(3f))
        assertEquals(.75f, packet.injCylDisp, 0f)
        assertEquals(430954.25, packet.mafload_const, 0.0)
        assertArrayEquals(intArrayOf(0x30, 0x00), frames.single().sliceArray(26..27))
        assertArrayEquals(intArrayOf(0x00, 0x06, 0x93, 0x6A), frames.single().sliceArray(28..31))

        assertTrue(control.selectLoadSource(0))
        assertNull(control.engineDisplacementForMafEditor())
        assertFalse(control.updateMafEngineDisplacement(2f))
        assertTrue(control.selectLoadSource(4))
        firmware = FirmwareInfoPacket(options = 1 shl 28)
        assertNull(control.engineDisplacementForMafEditor())
        assertFalse(control.updateMafEngineDisplacement(2f))

        firmware = FirmwareInfoPacket(options = 0)
        assertTrue(control.selectLoadSource(4))
        val noCylinders = FunSetParamPacket(loadSrcCfg = 4, ckpsEngineCyl = 0, injCylDisp = 1f)
        control.receive(parameters(noCylinders))
        assertNull(control.engineDisplacementForMafEditor())
        assertFalse(control.updateMafEngineDisplacement(2f))
    }

    @Test
    fun twoLiterMafConstantMatchesDesktopCalculation() {
        val control = FunctionsControl(TestParameterSource({ FirmwareInfoPacket(options = 0) }))
        val packet = FunSetParamPacket(loadSrcCfg = 4, ckpsEngineCyl = 4, injCylDisp = .5f)
        control.receive(parameters(packet))
        assertTrue(control.updateMafEngineDisplacement(2f))
        assertEquals(646431.375, packet.mafload_const, 0.0)
        assertArrayEquals(intArrayOf(0x00, 0x09, 0xDD, 0x1F), packet.pack().sliceArray(28..31))
    }

    @Test
    fun apps1EditsRequireConfirmedDbwWhilePressureEditsUseTheEcuFamily() {
        var dbwSupported = false
        val frames = mutableListOf<IntArray>()
        val control = FunctionsControl(TestParameterSource(
            firmware = { FirmwareInfoPacket(options = 0) },
            isDbwSupported = { dbwSupported },
        ) { it, _ -> frames += it.pack(); true })
        val packet = FunSetParamPacket()
        control.receive(parameters(packet))

        assertFalse(control.editApps1CurveOffset(1f))
        assertFalse(control.editApps1CurveGradient(25f))
        assertTrue(frames.isEmpty())
        assertTrue(control.editGpsCurveOffset(1f))
        assertTrue(control.editFpsCurveGradient(25f))

        dbwSupported = true
        assertTrue(control.editApps1CurveOffset(1f))
        assertTrue(control.editApps1CurveGradient(25f))
        dbwSupported = false
        assertFalse(control.editApps1CurveOffset(2f))
        assertEquals(1f, packet.apps1CurveOffset, 0f)
        assertEquals(4, frames.size)
    }

    @Test
    fun pressureCalibrationAppliesEachPairInOneCommandAndPreservesOtherBytes() {
        val frames = mutableListOf<IntArray>()
        val control = FunctionsControl(TestParameterSource({ null }) { it, _ -> frames += it.pack(); true })
        val packet = FunSetParamPacket(
            mapCurveOffset = 1f, mapCurveGradient = 10f,
            map2CurveOffset = 2f, map2CurveGradient = 20f,
            gpsCurveOffset = 3f, gpsCurveGradient = 30f,
            fpsCurveOffset = 4f, fpsCurveGradient = 40f,
            mapselUni = 0xA5, gasVUni = 6,
        )
        val parsed = FunSetParamPacket().parse(
            receiveFixture(packet, tail = intArrayOf(0xCA, 0xFE)),
        ) as FunSetParamPacket
        val expected = parsed.pack()
        control.receive(parameters(parsed))

        listOf(
            PressureSensor.MAP to 7, PressureSensor.MAP2 to 11,
            PressureSensor.GPS to 32, PressureSensor.FPS to 36,
        ).forEachIndexed { index, (sensor, offset) ->
            val preview = requireNotNull(control.previewPressureCurve(sensor, pressureInput()))
            assertEquals(.5f, preview.offsetVolts, .00001f)
            assertEquals(50f, preview.gradientKpaPerVolt, .00001f)
            assertEquals(index, frames.size)

            assertTrue(control.applyPressureCurve(sensor, pressureInput()))
            assertEquals(index + 1, frames.size)
            intArrayOf(0x00, 0xC8, 0x04, 0x00).copyInto(expected, offset)
            assertArrayEquals(expected, frames.last())
        }
    }

    @Test
    fun pressureCalibrationUsesNormalizedPointsAndRejectsUnrepresentableValues() {
        val control = FunctionsControl(TestParameterSource({ null }))
        control.receive(parameters(FunSetParamPacket()))
        val twoPoints = pressureInput().copy(
            knownGradient = false,
            pressure1 = "1", pressureUnit1 = PressureUnit.BAR, voltage1 = "1",
            pressure2 = "40", voltage2 = "3000", voltageUnit2 = VoltageUnit.MILLIVOLTS,
        )
        val preview = requireNotNull(control.previewPressureCurve(PressureSensor.MAP, twoPoints))
        assertEquals(-4.333333f, preview.offsetVolts, .00001f)
        assertEquals(-30f, preview.gradientKpaPerVolt, .00001f)
        val reciprocal = pressureInput().copy(
            gradient = "-20", gradientVoltageUnit = VoltageUnit.MILLIVOLTS, gradientReciprocal = true,
        )
        val reciprocalPreview = requireNotNull(control.previewPressureCurve(PressureSensor.MAP, reciprocal))
        assertEquals(-3.5f, reciprocalPreview.offsetVolts, .00001f)
        assertEquals(-50f, reciprocalPreview.gradientKpaPerVolt, .00001f)
        listOf(
            PressureUnit.PA to "100000",
            PressureUnit.MMHG to "750.06",
            PressureUnit.TECHNICAL_ATM to "1.0197",
            PressureUnit.PSI to "14.504",
        ).forEach { (unit, pressure) ->
            val input = pressureInput().copy(pressure1 = pressure, pressureUnit1 = unit)
            val result = requireNotNull(control.previewPressureCurve(PressureSensor.MAP, input))
            assertEquals(.5f, result.offsetVolts, .00001f)
        }
        listOf(
            twoPoints.copy(voltage2 = "1000"),
            twoPoints.copy(voltage2 = "999"),
            twoPoints.copy(voltage2 = "5501"),
            twoPoints.copy(pressure2 = "100"),
            twoPoints.copy(pressure2 = "100.001"),
            twoPoints.copy(pressure2 = "500", voltage2 = "1001"),
            twoPoints.copy(voltage1 = "0", pressure2 = "500", voltage2 = "1e-32", voltageUnit2 = VoltageUnit.VOLTS),
            pressureInput().copy(pressure1 = "500", gradient = "1"),
            pressureInput().copy(pressure1 = "NaN"),
            pressureInput().copy(gradient = "0"),
            pressureInput().copy(gradient = "501"),
        ).forEach { input ->
            assertNull(input.toString(), control.previewPressureCurve(PressureSensor.MAP, input))
        }

        val fps = pressureInput().copy(pressure1 = "10", pressureUnit1 = PressureUnit.BAR)
        assertNull(control.previewPressureCurve(PressureSensor.MAP, fps))
        assertNull(control.previewPressureCurve(PressureSensor.MAP2, fps))
        assertNull(control.previewPressureCurve(PressureSensor.GPS, fps))
        val fpsPreview = requireNotNull(control.previewPressureCurve(PressureSensor.FPS, fps))
        assertEquals(18.5f, fpsPreview.offsetVolts, .00001f)
        assertNull(control.previewPressureCurve(PressureSensor.FPS, fps.copy(pressure1 = "10.001")))
        val limits = pressureInput().copy(pressure1 = "500", voltage1 = "5.5", gradient = "500")
        val limitsPreview = requireNotNull(control.previewPressureCurve(PressureSensor.MAP, limits))
        assertEquals(-4.5f, limitsPreview.offsetVolts, .00001f)
        val mixedLowerLimit = pressureInput().copy(
            pressure1 = "50", gradient = "1", gradientPressureUnit = PressureUnit.PA,
            gradientVoltageUnit = VoltageUnit.MILLIVOLTS,
        )
        val lowerPreview = requireNotNull(control.previewPressureCurve(PressureSensor.MAP, mixedLowerLimit))
        assertEquals(1f, lowerPreview.gradientKpaPerVolt, .00001f)
    }

    @Test
    fun pressureCalibrationRechecksFirmwareAndRollsBackBothFieldsOnRefusal() {
        var firmware: FirmwareInfoPacket? = null
        val frames = mutableListOf<IntArray>()
        val control = FunctionsControl(TestParameterSource({ firmware }) { it, _ -> frames += it.pack(); false })
        val packet = FunSetParamPacket(gpsCurveOffset = 1f, gpsCurveGradient = 25f)
        val input = pressureInput().copy(gradient = "200")
        assertFalse(control.applyPressureCurve(PressureSensor.GPS, input))
        control.receive(parameters(packet))
        assertEquals(200f, requireNotNull(control.previewPressureCurve(PressureSensor.GPS, input)).gradientKpaPerVolt, 0f)

        firmware = FirmwareInfoPacket(options = 1 shl 17)
        assertFalse(control.applyPressureCurve(PressureSensor.GPS, input))
        assertFalse(control.applyPressureCurve(PressureSensor.FPS, input))
        assertTrue(frames.isEmpty())

        firmware = null
        assertFalse(control.applyPressureCurve(PressureSensor.GPS, input))
        assertArrayEquals(intArrayOf(0xFE, 0x70, 0x10, 0x00), frames.single().sliceArray(32..35))
        assertEquals(1f, packet.gpsCurveOffset, 0f)
        assertEquals(25f, packet.gpsCurveGradient, 0f)
        assertEquals(1f, control.values.value?.gpsCurveOffset)
        assertEquals(25f, control.values.value?.gpsCurveGradient)
    }

    private fun pressureInput() = PressureCurveInput(
        knownGradient = true,
        pressure1 = "100", pressureUnit1 = PressureUnit.KPA,
        voltage1 = "1.5", voltageUnit1 = VoltageUnit.VOLTS,
        gradient = "50", gradientPressureUnit = PressureUnit.KPA, gradientVoltageUnit = VoltageUnit.VOLTS,
        pressure2 = "100", pressureUnit2 = PressureUnit.KPA,
        voltage2 = "1.5", voltageUnit2 = VoltageUnit.VOLTS,
    )

    @Test
    fun tpsLearningPreviewsBothDirectionsAndSendsOnlyTheIntendedWords() = runBlocking {
        val samples = ArrayDeque(listOf(4.5f, .5f, .5f, 4.5f))
        val frames = mutableListOf<IntArray>()
        var active = false
        val control = FunctionsControl(TestParameterSource(
            firmware = { null },
            isFunctionsPageActive = { active },
            readPositionVoltage = { samples.removeFirst() },
        ) { it, _ -> frames += it.pack(); true })
        val parsed = FunSetParamPacket().parse(
            receiveFixture(FunSetParamPacket(mapselUni = 0xA5, gasVUni = 6), tail = intArrayOf(0xCA, 0xFE)),
        ) as FunSetParamPacket
        control.receive(parameters(parsed))
        control.startPositionLearning(PositionSensor.TPS)
        assertNull(control.positionLearning.value)
        active = true
        val expected = parsed.pack()

        for ((index, learn) in listOf(
            PositionLearningState.Review(PositionSensor.TPS, 4.5f, .5f, -.5f, 25f) to intArrayOf(0xFF, 0x38, 0x04, 0x00),
            PositionLearningState.Review(PositionSensor.TPS, .5f, 4.5f, -4.5f, -25f) to intArrayOf(0xF8, 0xF8, 0xFC, 0x00),
        ).withIndex()) {
            val (review, bytes) = learn
            control.startPositionLearning(PositionSensor.TPS)
            control.captureSensorPosition(this)
            control.captureSensorPosition(this)
            awaitPositionState(control, PositionLearningState.Measure(PositionSensor.TPS, fullVoltage = review.fullVoltage))
            assertFalse(control.applyPositionLearning())
            control.captureSensorPosition(this)
            awaitPositionState(control, review)
            assertEquals(index, frames.size)
            active = false
            assertFalse(control.applyPositionLearning())
            active = true
            assertTrue(control.applyPositionLearning())
            assertEquals(index + 1, frames.size)
            bytes.copyInto(expected, 15)
            assertArrayEquals(expected, frames.last())
            assertNull(control.positionLearning.value)
        }
    }

    @Test
    fun tpsLearningRetriesWithoutLosingFirstMeasurementAndRejectsInvalidCalibration() = runBlocking {
        val samples = listOf(.1f, null, 0f, .12f, 0f).iterator()
        val control = FunctionsControl(TestParameterSource(
            firmware = { null },
            isFunctionsPageActive = { true },
            readPositionVoltage = { samples.next() },
        ) { it, _ -> error("Invalid calibrations must never be sent") })
        control.receive(parameters(FunSetParamPacket()))
        control.startPositionLearning(PositionSensor.TPS)
        control.captureSensorPosition(this)
        awaitPositionState(control, PositionLearningState.Measure(PositionSensor.TPS, fullVoltage = .1f))
        control.captureSensorPosition(this)
        awaitPositionState(control, PositionLearningState.Measure(PositionSensor.TPS, .1f, PositionLearningState.Capture.Retry))
        control.captureSensorPosition(this)
        awaitPositionState(control, PositionLearningState.Invalid(PositionSensor.TPS, PositionLearningState.Error.SpanTooSmall))
        assertFalse(control.applyPositionLearning())
        control.startPositionLearning(PositionSensor.TPS)
        control.captureSensorPosition(this)
        awaitPositionState(control, PositionLearningState.Measure(PositionSensor.TPS, fullVoltage = .12f))
        control.captureSensorPosition(this)
        awaitPositionState(control, PositionLearningState.Invalid(PositionSensor.TPS, PositionLearningState.Error.OutsidePacketRange))
        assertFalse(control.applyPositionLearning())
    }

    @Test
    fun refusedTpsLearningRestoresBothValuesAndCancellationClearsThePreview() = runBlocking {
        val samples = ArrayDeque(listOf(4.5f, .5f))
        val packet = FunSetParamPacket(tpsCurveOffset = 1f, tpsCurveGradient = 10f)
        val control = FunctionsControl(TestParameterSource(
            firmware = { null },
            isFunctionsPageActive = { true },
            readPositionVoltage = { samples.removeFirst() },
        ) { it, _ -> false })
        control.receive(parameters(packet))
        control.startPositionLearning(PositionSensor.TPS)
        control.captureSensorPosition(this)
        awaitPositionState(control, PositionLearningState.Measure(PositionSensor.TPS, fullVoltage = 4.5f))
        control.captureSensorPosition(this)
        val review = PositionLearningState.Review(PositionSensor.TPS, 4.5f, .5f, -.5f, 25f)
        awaitPositionState(control, review)

        assertFalse(control.applyPositionLearning())
        assertEquals(review, control.positionLearning.value)
        assertEquals(1f, packet.tpsCurveOffset, 0f)
        assertEquals(10f, packet.tpsCurveGradient, 0f)
        control.cancelPositionLearning()
        assertFalse(control.applyPositionLearning())
        assertNull(control.positionLearning.value)
    }

    @Test
    fun apps1LearningRequiresLiveDbwAndOnlyWritesItsOwnCoefficientPair() = runBlocking {
        var dbwSupported = false
        val samples = ArrayDeque(listOf(4.5f, .5f))
        val frames = mutableListOf<IntArray>()
        val control = FunctionsControl(TestParameterSource(
            firmware = { FirmwareInfoPacket(options = 0) },
            isFunctionsPageActive = { true },
            readPositionVoltage = { sensor ->
                assertEquals(PositionSensor.APPS1, sensor)
                samples.removeFirst()
            },
            isDbwSupported = { dbwSupported },
        ) { it, _ -> frames += it.pack(); true })
        val packet = FunSetParamPacket(tpsCurveOffset = 1f, tpsCurveGradient = 10f, mapselUni = 0xA5)
        val expected = packet.pack()
        control.receive(parameters(packet))
        control.startPositionLearning(PositionSensor.APPS1)
        assertNull(control.positionLearning.value)

        dbwSupported = true
        control.startPositionLearning(PositionSensor.APPS1)
        control.captureSensorPosition(this)
        awaitPositionState(control, PositionLearningState.Measure(PositionSensor.APPS1, 4.5f))
        control.captureSensorPosition(this)
        awaitPositionState(control, PositionLearningState.Review(PositionSensor.APPS1, 4.5f, .5f, -.5f, 25f))
        assertTrue(frames.isEmpty())

        dbwSupported = false
        assertFalse(control.applyPositionLearning())
        assertTrue(frames.isEmpty())
        dbwSupported = true
        assertTrue(control.applyPositionLearning())
        intArrayOf(0xFF, 0x38, 0x04, 0x00).copyInto(expected, 40)
        assertArrayEquals(expected, frames.single())
        assertNull(control.positionLearning.value)

        control.startPositionLearning(PositionSensor.APPS1)
        dbwSupported = false
        control.discardUnavailableApps1Learning()
        assertNull(control.positionLearning.value)
    }

    private suspend fun awaitPositionState(control: FunctionsControl, expected: PositionLearningState) {
        withTimeout(3_000) { control.positionLearning.first { it == expected } }
    }

    @Test
    fun aSourceWithoutEcuCannotStartPositionLearningEvenWithDbwAvailable() {
        val source = object : TestParameterSource(isFunctionsPageActive = { true }, isDbwSupported = { true }) {
            override val ecu = null
        }
        val control = FunctionsControl(source)
        control.receive(parameters(FunSetParamPacket()))
        control.startPositionLearning(PositionSensor.TPS)
        assertNull(control.positionLearning.value)
        control.startPositionLearning(PositionSensor.APPS1)
        assertNull(control.positionLearning.value)
        assertTrue(control.editApps1CurveOffset(1f))
    }

    private fun parameters(packet: FunSetParamPacket): FunctionParameters = FunctionParameters(
        names = FnNameDatPacket().apply {
            tablesNumber = 2
            fnNameList = mutableListOf(FnName(0, "Alpha"), FnName(1, "Beta"))
        },
        settings = packet,
    )

    private fun receiveFixture(
        packet: FunSetParamPacket,
        tpsRaw: Int = 0x0190,
        appsRaw: Int = 400,
        tail: IntArray = intArrayOf(),
    ): IntArray {
        val command = packet.pack()
        return intArrayOf('@'.code) + command.copyOfRange(0, 32) +
            intArrayOf(tpsRaw ushr 8 and 0xFF, tpsRaw and 0xFF) +
            command.copyOfRange(32, command.size) +
            intArrayOf(appsRaw ushr 8 and 0xFF, appsRaw and 0xFF) + tail
    }
}

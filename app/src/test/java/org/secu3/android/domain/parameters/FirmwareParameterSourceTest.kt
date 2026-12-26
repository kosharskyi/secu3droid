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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.domain.firmware.FirmwareEditorSession
import org.secu3.android.domain.firmware.FirmwareEditorSession.Result
import org.secu3.android.domain.firmware.FirmwareFileStore
import org.secu3.android.domain.firmware.FirmwareImage
import org.secu3.android.domain.firmware.FirmwareParameters
import org.secu3.android.models.packets.out.params.AccelerationParamPacket
import org.secu3.android.models.packets.out.params.AdcCorrectionsParamPacket
import org.secu3.android.models.packets.out.params.AnglesParamPacket
import org.secu3.android.models.packets.out.params.CarburParamPacket
import org.secu3.android.models.packets.out.params.ChokeControlParPacket
import org.secu3.android.models.packets.out.params.CkpsParamPacket
import org.secu3.android.models.packets.out.params.DbwParamPacket
import org.secu3.android.models.packets.out.params.GasDoseParamPacket
import org.secu3.android.models.packets.out.params.IdlingParamPacket
import org.secu3.android.models.packets.out.params.InjctrParPacket
import org.secu3.android.models.packets.out.params.KnockParamPacket
import org.secu3.android.models.packets.out.params.LambdaParamPacket
import org.secu3.android.models.packets.out.params.LtftParamPacket
import org.secu3.android.models.packets.out.params.MiscellaneousParamPacket
import org.secu3.android.models.packets.out.params.SecurityParamPacket
import org.secu3.android.models.packets.out.params.StarterParamPacket
import org.secu3.android.models.packets.out.params.TemperatureParamPacket
import org.secu3.android.models.packets.out.params.UniOutParamPacket

import org.secu3.android.utils.prefs.FuelDensities

class FirmwareParameterSourceTest {
    private val firmware = FirmwareImage()
    private val editor = FirmwareEditorSession(firmware, FirmwareFileStore(firmware))
    private val source = FirmwareParameterSource()
    private val control = StarterControl(source)
    private val angles = AnglesControl(source)
    private val idling = IdlingControl(source)
    private val temperature = TemperatureControl(source)
    private val fuelCutoff = CarburControl(source)
    private val ckps = CkpsControl(source)
    private val knock = KnockControl(source)
    private val functions = FunctionsControl(source)
    private val adc = AdcCorrectionsControl(source)
    private val misc = MiscellaneousControl(source)
    private val outputs = UniversalOutputsControl(UniversalOutputConditions(), source)
    private val choke = ChokeControl(ManualPositionDelta(), source)
    private val dose = GasDoseControl(ManualPositionDelta(), source)
    private val security = SecurityControl(source)
    private val dbw = DbwControl(source)
    private val densities = MutableStateFlow<FuelDensities?>(FuelDensities(.710f, .536f))
    private val injection = FuelInjectionControl(densities, source)
    private val lambda = LambdaControl(source)
    private val acceleration = AccelerationControl(source)
    private val ltft = LtftControl(source)
    private val pages = listOf(
        ParameterPage.STARTER, ParameterPage.ANGLES, ParameterPage.IDLING, ParameterPage.TEMPERATURE,
        ParameterPage.FUEL_CUTOFF, ParameterPage.CKPS, ParameterPage.ADC_ERRORS, ParameterPage.KNOCK,
        ParameterPage.LAMBDA_CONTROL, ParameterPage.ACCELERATION, ParameterPage.LTFT,
        ParameterPage.FUNCTIONS, ParameterPage.MISCELLANEOUS, ParameterPage.SECURITY,
        ParameterPage.EL_THROTTLE, ParameterPage.FUEL_INJECTION, ParameterPage.UNIVERSAL_OUTPUTS,
    )

    private suspend fun load(scope: CoroutineScope, bytes: ByteArray = image()) {
        assertEquals(Result.Success, editor.openDump(bytes))
        assertTrue(source.open(editor))
        source.start(scope) { event ->
            if (event is ParameterSessionEvent.PageLoaded) {
                if (event.result is ParameterReadResult.Functions) {
                    assertEquals(ParameterPage.FUNCTIONS, event.page)
                    functions.receive(event.result.parameters)
                    return@start
                }
                val packet = (event.result as ParameterReadResult.Packet).packet
                when (event.page) {
                    ParameterPage.STARTER -> control.receive(packet as StarterParamPacket)
                    ParameterPage.ANGLES -> angles.receive(packet as AnglesParamPacket)
                    ParameterPage.IDLING -> idling.receive(packet as IdlingParamPacket)
                    ParameterPage.TEMPERATURE -> temperature.receive(packet as TemperatureParamPacket)
                    ParameterPage.FUEL_CUTOFF -> fuelCutoff.receive(packet as CarburParamPacket)
                    ParameterPage.CKPS -> ckps.receive(packet as CkpsParamPacket)
                    ParameterPage.KNOCK -> knock.receive(packet as KnockParamPacket)
                    ParameterPage.ADC_ERRORS -> adc.receive(packet as AdcCorrectionsParamPacket)
                    ParameterPage.MISCELLANEOUS -> misc.receive(packet as MiscellaneousParamPacket)
                    ParameterPage.UNIVERSAL_OUTPUTS -> outputs.receive(packet as UniOutParamPacket)
                    ParameterPage.CHOKE_CONTROL -> choke.receive(packet as ChokeControlParPacket)
                    ParameterPage.GAS_DOSE -> dose.receive(packet as GasDoseParamPacket)
                    ParameterPage.SECURITY -> security.receive(packet as SecurityParamPacket)
                    ParameterPage.EL_THROTTLE -> dbw.receive(packet as DbwParamPacket)
                    ParameterPage.FUNCTIONS -> error("Expected functions and table names")
                    ParameterPage.FUEL_INJECTION -> injection.receive(packet as InjctrParPacket)
                    ParameterPage.LAMBDA_CONTROL -> lambda.receive(packet as LambdaParamPacket)
                    ParameterPage.ACCELERATION -> acceleration.receive(packet as AccelerationParamPacket)
                    ParameterPage.LTFT -> ltft.receive(packet as LtftParamPacket)
                }
            }
        }
        source.activatePage(ParameterPage.STARTER)
    }

    @Test fun offlineInjectionOptionsAndEveryStarterFieldUseManagerUnitsAndMasks() = runBlocking {
        val bytes = image().apply { this[112522 + 429] = 0xA4.toByte() }
        load(this, bytes)
        assertNull(source.ecu)
        assertTrue(source.currentCapabilities.fuelInjection)
        assertEquals(pages, ParameterPage.entries.filter(source.currentCapabilities::supports))
        assertEquals(600, control.values.value!!.starterOff)
        assertTrue(control.editStarterOff(610))
        assertTrue(control.editSmapAbandon(700))
        assertTrue(control.editCrankToRunCold(1.25f))
        assertTrue(control.editCrankToRunHot(4.56f))
        assertTrue(control.editAfterstartPetrol(17))
        assertTrue(control.editAfterstartGas(18))
        assertTrue(control.editPrimeCold(.2f))
        assertTrue(control.editPrimeHot(6f))
        assertTrue(control.editPrimeDelay(2.5f))
        assertTrue(control.editFloodClearThreshold(75.5f))
        assertTrue(control.editStblCountdown(12))
        assertTrue(control.setAllowFloodClearStart(true))
        assertTrue(control.setLimitCrankingPw(true))
        val initial = checkNotNull(editor.state.value)
        assertFalse(initial.modified)
        assertArrayEquals(bytes, initial.image.originalBytes())

        source.pause()
        assertFalse(control.editStarterOff(620))
        source.closePageSession(preserveWrites = true)
        assertTrue(source.open(editor))
        source.activatePage(ParameterPage.STARTER)
        val values = checkNotNull(control.values.value)
        assertEquals(610, values.starterOff)
        assertEquals(16, values.afterstartPetrol)
        assertEquals(20, values.afterstartGas)
        assertEquals(.2016f, values.primeCold, .00001f)
        assertEquals(6f, values.primeHot, .00001f)
        assertEquals(4.56f, values.crankToRunHot, .00001f)
        assertEquals(75.5f, values.floodClearThreshold, .00001f)
        assertTrue(values.limitCrankingPw)
        assertTrue(values.allowFloodClearStart)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            putWord(this, 0, 610)
            putWord(this, 2, 700)
            putWord(this, 248, 63)
            putWord(this, 250, 1875)
            this[112522 + 252] = 25
            putWord(this, 253, 125)
            this[112522 + 255] = 4
            putWord(this, 354, 4832)
            this[112522 + 396] = 5
            this[112522 + 428] = 12
            this[112522 + 429] = 0xa7.toByte()
            putWord(this, 436, 456)
        }
        val changed = checkNotNull(editor.state.value)
        assertTrue(changed.modified)
        assertArrayEquals(expected, changed.image.originalBytes())
        assertEquals(firmware.crc16(expected, 0, 129022), changed.image.details.calculatedCrc)
        assertFalse(control.editStarterOff(630))
        assertEquals(Result.UnsavedChanges, editor.close())
    }

    @Test fun offlinePagesCanBeInspectedWithoutNormalizingUnsupportedOrOutOfRangeFields() = runBlocking {
        val bytes = image().apply {
            this[112515] = 0
            fill(0xff.toByte(), 112522, 112522 + 568)
            putWord(this, 71, 0)
        }
        load(this, bytes)
        val original = editor.state.value
        pages.forEach(source::activatePage)
        assertEquals(-1 / 32f, angles.values.value!!.minAngle)
        assertFalse(angles.editAngleCorrection(1f))
        assertEquals(-1, idling.values.value!!.deadBandRpm)
        assertEquals(-1 / 256f, idling.values.value!!.differential)
        assertEquals(Int.MAX_VALUE, temperature.values.value!!.pwmFrequency)
        assertEquals(655.35f, temperature.values.value!!.fanTimer)
        assertEquals(-1 / 64f, fuelCutoff.values.value!!.valvePressure)
        assertEquals(255, fuelCutoff.values.value!!.fuelCutOutput)
        assertEquals(65535 / 32f, ckps.values.value!!.hallDegreesBeforeTdc)
        assertEquals(-1 / 32f, ckps.values.value!!.hallWindowWidth)
        assertEquals(255, knock.values.value!!.bpfFrequencyCode)
        assertEquals(255, knock.values.value!!.useKnockChannel)
        assertFalse(knock.selectBpfFrequency(64))
        source.activatePage(ParameterPage.TEMPERATURE)
        assertFalse(temperature.editConditionerOn(1.5f))
        assertFalse(temperature.editPwmFrequency(50))
        source.activatePage(ParameterPage.FUEL_CUTOFF)
        assertFalse(fuelCutoff.selectFuelCutOutput(0))
        assertFalse(fuelCutoff.editRevLimitHighRpm(6500))
        assertEquals(Result.Success, source.apply())
        assertSame(original, editor.state.value)
        assertArrayEquals(bytes, editor.state.value!!.image.originalBytes())
    }

    @Test fun ignitionAndKnockKeepSignedHalfStepsAndUnknownBitsAcrossTabChanges() = runBlocking {
        val bytes = image().apply {
            this[112522 + 425] = 0xf8.toByte()
            this[112522 + 48] = 5
            this[112522 + 400] = 0x06
        }
        load(this, bytes)
        source.activatePage(ParameterPage.ANGLES)
        assertTrue(angles.setZeroAdvAngleWithCorr(true))
        assertTrue(angles.editMaxAngle(55.25f))
        assertTrue(angles.editMinAngle(-10.015625f))
        assertTrue(angles.editAngleCorrection(-1.5f))
        assertTrue(angles.editAngleDecSpeed(.125f))
        assertTrue(angles.editAngleIncSpeed(.25f))
        assertTrue(angles.editShiftIgnitionTiming(-2.75f))
        assertTrue(angles.setAlwaysUseIgnitionMap(true))
        assertTrue(angles.setApplyManualTimingCorrOnIdl(true))
        source.activatePage(ParameterPage.KNOCK)
        assertFalse(angles.editMaxAngle(50f))
        assertTrue(knock.setKnockEnabled(true))
        assertTrue(knock.selectBpfFrequency(63))
        assertTrue(knock.editWindowBegin(-4.015625f))
        assertTrue(knock.editWindowEnd(42.25f))
        assertTrue(knock.selectIntegrationTimeout(31))
        assertTrue(knock.editRetardStep(1.25f))
        assertTrue(knock.editAdvanceStep(.5f))
        assertTrue(knock.editMaxRetard(10.5f))
        assertTrue(knock.editVoltageThreshold(.13125f))
        assertTrue(knock.editRecoveryDelay(12))
        assertTrue(knock.selectChannel(7, true))
        assertTrue(knock.selectChannel(1, false))
        assertTrue(knock.editCoolantThreshold(-15.125f))
        source.activatePage(ParameterPage.ANGLES)
        assertEquals(-321 / 32f, angles.values.value!!.minAngle)
        assertTrue(angles.values.value!!.zeroAdvAngleWithCorr)
        source.activatePage(ParameterPage.KNOCK)
        assertEquals(.1325f, knock.values.value!!.voltageThreshold, .000001f)
        assertEquals(0x84, knock.values.value!!.selectedChannels)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            putWord(this, 38, 4)
            putWord(this, 40, 8)
            putWord(this, 42, 1768)
            putWord(this, 44, -321)
            putWord(this, 46, -48)
            this[112522 + 48] = 0
            this[112522 + 425] = 0xff.toByte()
            putWord(this, 426, -88)
            this[112522 + 127] = 1
            this[112522 + 128] = 63
            putWord(this, 129, -129)
            putWord(this, 131, 1352)
            this[112522 + 133] = 31
            putWord(this, 134, 40)
            putWord(this, 136, 16)
            putWord(this, 138, 336)
            putWord(this, 140, 53) // Manager divides by the 0.0025f ADC step, multiplying by 400 yields 52.
            this[112522 + 142] = 12
            this[112522 + 400] = 0x84.toByte()
            putWord(this, 401, -61)
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun idleRegulatorIndexesSignedTermsAndThresholdsUseAvrLayout() = runBlocking {
        val bytes = image().apply { this[112522 + 51] = 0x80.toByte() }
        load(this, bytes)
        source.activatePage(ParameterPage.IDLING)
        with(idling) {
            assertTrue(setRegulatorEnabled(true))
            assertTrue(setRegulatorOnGas(true))
            assertTrue(setClosedLoop(true))
            assertTrue(setProportionalMode(true))
            assertTrue(setClosedLoopOnGas(true))
            assertTrue(setWorksWithIacRegulator(true))
            assertTrue(editTargetRpm(950))
            assertTrue(editIFac1(1.25f))
            assertTrue(editIFac2(2.5f))
            assertTrue(editDeadBand(45))
            assertTrue(editMinAngle(-8.25f))
            assertTrue(editMaxAngle(17.5f))
            assertTrue(editTurnOnTemperature(-20.25f))
            assertTrue(editIacAddAfterExit(7.5f))
            assertTrue(setThrottleAssistMap(true))
            assertFalse(editIacAddAfterExit(15f))
            assertTrue(editRpmAddOnRun(125))
            assertTrue(editProportionalNegative(.25f))
            assertTrue(editProportionalPositive(.75f))
            assertTrue(editIntegralNegative(.125f))
            assertTrue(editIntegralPositive(.375f))
            assertTrue(editTransientThreshold1(1.5f))
            assertTrue(editTransientThreshold2(2.25f))
            assertTrue(editIntegratorRpmLimit(234))
            assertTrue(editMapThreshold(50.5f))
            assertTrue(editIacMinimumPosition(9.5f))
            assertTrue(editIacMaximumPosition(99f))
            assertTrue(editIacDeadBand(55))
            assertTrue(editDifferential(1.5f))
            assertTrue(editRigidityLoad(19.25f))
            assertTrue(editRigidityRpm(8.5f))
            assertTrue(editLoadThreshold(300.25f))
        }
        source.refreshPage(ParameterPage.IDLING)
        with(idling.values.value!!) {
            assertEquals(130, rpmAddOnRun)
            assertEquals(230, integratorRpmLimit)
            assertEquals(.25f, proportionalNegative)
            assertEquals(.375f, integralPositive)
            assertEquals(2.25f, transientThreshold2)
        }
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            this[112522 + 51] = 0xff.toByte()
            putWord(this, 52, 950)
            putWord(this, 54, 320)
            putWord(this, 56, 640)
            putWord(this, 58, 45)
            putWord(this, 60, -264)
            putWord(this, 62, 560)
            putWord(this, 64, -81)
            this[112522 + 297] = 15
            this[112522 + 298] = 13
            putWord(this, 299, 64)
            putWord(this, 301, 192)
            putWord(this, 303, 32)
            putWord(this, 305, 96)
            this[112522 + 307] = 64
            this[112522 + 308] = 160.toByte()
            this[112522 + 309] = 23
            putWord(this, 310, 3232)
            this[112522 + 316] = 19
            this[112522 + 317] = 198.toByte()
            putWord(this, 403, 55)
            putWord(this, 443, 384)
            putWord(this, 493, 616)
            putWord(this, 495, 272)
            putWord(this, 497, 19216)
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun temperatureAndCutoffApplyCoupledThresholdsAdcAndSelectorCodes() = runBlocking {
        val bytes = image().apply {
            this[112513] = 1 // COOLINGFAN_PWM
            this[112514] = 1 // THERMISTOR_CS
            this[112522 + 66] = 0xf8.toByte()
            putWord(this, 71, 10000)
            putWord(this, 356, 1234)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.TEMPERATURE)
        with(temperature) {
            assertTrue(setCoolantSensor(true))
            assertTrue(setSensorCurveTable(true))
            assertTrue(editFanOn(85f))
            assertTrue(editFanOff(90.25f))
            assertTrue(setPwmControl(true))
            assertTrue(editPwmFrequency(100))
            assertTrue(editConditionerOn(3.2f))
            assertTrue(editConditionerOff(.13125f))
            assertTrue(editConditionerMinRpm(800))
            assertEquals(12.34f, values.value!!.fanTimer)
            assertTrue(editFanTimer(101))
        }
        source.activatePage(ParameterPage.FUEL_CUTOFF)
        with(fuelCutoff) {
            assertTrue(editIdleLowRpm(1100))
            assertTrue(editIdleHighRpm(1600))
            assertTrue(editIdleLowGasRpm(1200))
            assertTrue(editIdleHighGasRpm(1800))
            assertTrue(setInverted(true))
            assertTrue(editCutoffDelay(.75f))
            assertTrue(editValvePressure(99.25f))
            assertTrue(editTpsThreshold(20.125f))
            assertTrue(editMapThreshold(110.25f))
            assertTrue(editCoolantThreshold(-20.125f))
            assertTrue(editRevLimitLowRpm(6000))
            assertTrue(editRevLimitHighRpm(6500))
            assertTrue(selectFuelCutOutput(6))
            assertTrue(selectIgnitionCutOutput(5))
        }
        source.refreshPage(ParameterPage.FUEL_CUTOFF)
        assertEquals(15, fuelCutoff.values.value!!.fuelCutOutput)
        assertEquals(-20.25f, fuelCutoff.values.value!!.coolantThreshold)
        source.activatePage(ParameterPage.TEMPERATURE)
        assertEquals(90.5f, temperature.values.value!!.fanOn)
        assertEquals(100, temperature.values.value!!.pwmFrequency)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            this[112522 + 66] = 0xff.toByte()
            putWord(this, 67, 362)
            putWord(this, 69, 361)
            putWord(this, 71, 5243)
            putWord(this, 340, 1280)
            putWord(this, 342, 53)
            putWord(this, 345, 800)
            putWord(this, 356, 10100)
            this[112522 + 16] = 1
            putWord(this, 21, 1288)
            putWord(this, 23, 1100)
            putWord(this, 25, 1600)
            putWord(this, 27, 1200)
            putWord(this, 29, 1800)
            putWord(this, 31, 6352)
            this[112522 + 33] = 75
            putWord(this, 34, 7056)
            putWord(this, 36, -81)
            putWord(this, 278, 6000)
            putWord(this, 280, 6500)
            this[112522 + 418] = 15
            this[112522 + 419] = 5
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun returningToOriginalPwmFrequencyRestoresNoncanonicalPeriodAfterReopening() = runBlocking {
        val bytes = image().apply {
            this[112513] = 1
            putWord(this, 71, 10000)
            putWord(this, 356, 1777)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.TEMPERATURE)
        assertEquals(52, temperature.values.value!!.pwmFrequency)
        assertTrue(temperature.setCoolantSensor(true))
        assertTrue(temperature.setCoolantSensor(false))
        assertTrue(temperature.editPwmFrequency(100))
        assertEquals(Result.Success, source.apply())
        assertTrue(editor.state.value!!.modified)
        assertArrayEquals(bytes.copyOf().apply { putWord(this, 71, 5243) }, editor.state.value!!.image.originalBytes())
        val reopened = FirmwareParameterSource()
        val fan = TemperatureControl(reopened)
        assertTrue(reopened.open(editor))
        reopened.start(this) { event ->
            val result = (event as ParameterSessionEvent.PageLoaded).result as ParameterReadResult.Packet
            fan.receive(result.packet as TemperatureParamPacket)
        }
        reopened.activatePage(ParameterPage.TEMPERATURE)
        assertTrue(fan.editPwmFrequency(52))
        assertEquals(Result.Success, reopened.apply())
        assertFalse(editor.state.value!!.modified)
        assertArrayEquals(bytes, editor.state.value!!.image.originalBytes())
    }

    @Test fun crankSensorGeometryAndMttfStayTogetherAndRejectOverflow() = runBlocking {
        val bytes = image().apply {
            this[112513] = 0x20 // PHASE_SENSOR
            this[112522 + 114] = 0xe0.toByte()
        }
        load(this, bytes)
        source.activatePage(ParameterPage.CKPS)
        with(ckps) {
            assertTrue(editWheel(60f))
            assertTrue(selectCylinders(4))
            assertTrue(selectTeethBeforeTdc(18))
            assertTrue(editIgnitionPulseCount(3f))
            assertFalse(editHallWindowWidth(10f))
            assertTrue(editMissingTeeth(2f))
            assertTrue(setCkpsEdge(true))
            assertFalse(setCamReference(true))
            assertTrue(setMergeOutputs(true))
            assertFalse(setRisingSpark(true))
            assertFalse(editMttf(Float.MAX_VALUE))
            assertEquals(2.5f, values.value!!.mttf)
            assertTrue(editMissingTeeth(0f))
            assertTrue(setCamReference(true))
            assertFalse(editMttf(2f))
            assertTrue(setReferenceEdge(true))
        }
        source.refreshPage(ParameterPage.CKPS)
        assertEquals(2.5f, ckps.values.value!!.mttf)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            byteArrayOf(18, 3, 4, 60, 0, 0xfe.toByte()).copyInto(this, 112522 + 109)
            putWord(this, 445, 640)
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun hallSyncKeepsUnsignedDegreesAndDiscardsRejectedEditsBeforeAnotherChange() = runBlocking {
        val bytes = image().apply {
            this[112512] = 0x82.toByte() // DWELL_CONTROL
            this[112515] = 1 // HALL_SYNC
            putWord(this, 318, 0xff00)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.CKPS)
        with(ckps) {
            assertEquals(2040f, values.value!!.hallDegreesBeforeTdc)
            assertFalse(editWheel(60f))
            assertFalse(editHallDegreesBeforeTdc(-1f))
            assertEquals(2040f, values.value!!.hallDegreesBeforeTdc)
            assertFalse(editHallWindowWidth(1024f))
            assertTrue(setRisingSpark(true))
            assertTrue(editHallWindowWidth(48.015625f))
            assertTrue(editHallDegreesBeforeTdc(65.125f))
        }
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            this[112522 + 114] = 1
            putWord(this, 115, 1537)
            putWord(this, 318, 2084)
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun disabledFieldsAndUnknownBytesSurviveEditingAndReversion() = runBlocking {
        val bytes = image().apply {
            this[112515] = 0
            fill(0xff.toByte(), 112526, 112522 + 568)
        }
        load(this, bytes)
        assertFalse(control.editPrimeCold(2f))
        assertFalse(control.editCrankToRunHot(4f))
        assertFalse(control.editAfterstartGas(24))
        assertFalse(control.setAllowFloodClearStart(false))
        assertFalse(control.setLimitCrankingPw(false))
        assertFalse(control.editStarterOff(6001))
        assertTrue(control.editStarterOff(610))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply { putWord(this, 0, 610) }, editor.state.value!!.image.originalBytes())

        val revert = FirmwareParameterSource()
        assertTrue(revert.open(editor))
        revert.start(this) { event ->
            val params = ((event as ParameterSessionEvent.PageLoaded).result as ParameterReadResult.Packet).packet
            assertTrue(revert.write((params as StarterParamPacket).apply { starterOff = 600 }))
        }
        revert.activatePage(ParameterPage.STARTER)
        assertEquals(Result.Success, revert.apply())
        assertArrayEquals(bytes, editor.state.value!!.image.originalBytes())
        assertFalse(editor.state.value!!.modified)
    }

    @Test fun missingAndCopyOnlyDocumentsCannotCreateAParameterDraft() = runBlocking {
        assertFalse(source.open(editor))
        assertEquals(Result.NoImage, source.apply())
        for (bytes in listOf(image().apply { this[112519] = 0x49 }, image().apply { this[129020] = 0 })) {
            val warning = editor.openDump(bytes, editor.state.value) as Result.Incompatible
            assertFalse(source.open(editor))
            assertEquals(Result.Success, editor.confirmCopy(warning))
            assertFalse(source.open(editor))
        }
    }

    @Test fun transferReservationAllowsRetryButReplacedRevisionRejectsEvenPreviouslyAdmittedDraft() = runBlocking {
        load(this)
        val original = checkNotNull(editor.state.value)
        assertTrue(control.editStarterOff(610))
        val transfer = checkNotNull(editor.usbWrite(original))
        assertTrue(transfer.reserve())
        try {
            assertFalse(FirmwareParameterSource().open(editor))
            assertEquals(Result.Busy, source.apply())
            assertSame(original, editor.state.value)
        } finally {
            transfer.release()
        }
        assertEquals(Result.Success, source.apply())
        assertEquals(0x62.toByte(), editor.state.value!!.image.originalBytes()[112522])

        val stale = FirmwareParameterSource()
        val staleControl = StarterControl(stale)
        assertTrue(stale.open(editor))
        stale.start(this) { event ->
            staleControl.receive(((event as ParameterSessionEvent.PageLoaded).result as ParameterReadResult.Packet).packet as StarterParamPacket)
        }
        stale.activatePage(ParameterPage.STARTER)
        assertTrue(staleControl.editStarterOff(620))
        assertEquals(Result.Success, editor.editData(112524, byteArrayOf(77)))
        val replacement = checkNotNull(editor.state.value)
        assertFalse(staleControl.editStarterOff(630))
        assertEquals(Result.Invalid, stale.apply())
        assertSame(replacement, editor.state.value)
    }

    @Test fun staleAndOperationalPacketsCannotReplaceTheCurrentPage() = runBlocking {
        assertEquals(Result.Success, editor.openDump(image()))
        val initial = editor.state.value
        assertTrue(source.open(editor))
        var packet: StarterParamPacket? = null
        source.start(this) { event ->
            packet = ((event as ParameterSessionEvent.PageLoaded).result as ParameterReadResult.Packet).packet as StarterParamPacket
        }
        source.activatePage(ParameterPage.STARTER)
        val first = checkNotNull(packet)
        source.refreshPage(ParameterPage.STARTER)
        first.starterOff = 610
        assertFalse(source.write(first))
        val active = checkNotNull(packet)
        active.starterOff = 620
        assertFalse(source.write(active, ParameterWrite.Operational))
        assertEquals(Result.Success, source.apply())
        assertSame(initial, editor.state.value)
    }

    @Test fun functionsReadCurrentOemNamesAndOnlyChangeSettingsAndCurveFields() = runBlocking {
        val bytes = image().apply {
            "Газ\u0000Unused".toByteArray(charset("IBM866")).copyInto(this, 117635)
            "                ".toByteArray().copyInto(this, 117635 + 2833)
            "123456789ABCDEFG".toByteArray().copyInto(this, 117635 + 3 * 2833)
            this[112522 + 296] = 0xb0.toByte()
            this[112522 + 395] = 0xa4.toByte()
            putWord(this, 6, -64)
            putLong(this, 413, -1)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.FUNCTIONS)
        with(functions) {
            val initial = values.value!!
            assertEquals(listOf("Газ", "<no name>", "<no name>", "123456789ABCDEFG", "eeprom_set1"), initial.functionNames)
            assertEquals(4294967295.0, initial.mafLoadConstant, 0.0)
            assertEquals(-1f, initial.loadUpper)
            assertFalse(selectGasolineMap(5))
            assertTrue(selectGasolineMap(4))
            assertTrue(selectGasMap(1))
            assertTrue(editLoadLower(22.25f))
            assertTrue(editLoadUpper(200.25f))
            assertTrue(selectLoadSource(1))
            assertFalse(editLoadUpper(20f))
            assertTrue(setUseLoadGrid(true))
            assertFalse(editLoadLower(90f))
            assertTrue(selectMapsForPetrol(15))
            assertTrue(selectMapsForGas(4))
            assertTrue(selectBarometricCorrection(3))
            assertTrue(selectGasVoltageInput(5))
            assertTrue(selectVe2Function(2))
            for (sensor in PressureSensor.entries) {
                val input = pressureCurveInput(sensor)!!.copy(pressure1 = "25", voltage1 = "2", gradient = "25")
                assertFalse(applyPressureCurve(sensor, input.copy(gradient = "0")))
                assertTrue(applyPressureCurve(sensor, input))
            }
            for (sensor in PositionSensor.entries) {
                startPositionLearning(sensor)
                assertNull(positionLearning.value)
            }
            assertTrue(editTpsCurveOffset(-.5f))
            assertTrue(editTpsCurveGradient(-25f))
            assertTrue(editApps1CurveOffset(1f))
            assertTrue(editApps1CurveGradient(50f))
        }
        source.refreshPage(ParameterPage.FUNCTIONS)
        assertEquals(-25f, functions.values.value!!.tpsCurveGradient)
        assertEquals(50f, functions.values.value!!.apps1CurveGradient)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            putWord(this, 4, 1424)
            putWord(this, 6, 12816)
            for (offset in listOf(8, 12, 438, 447)) {
                putWord(this, offset, -400)
                putWord(this, offset + 2, 512)
            }
            putWord(this, 17, -200)
            putWord(this, 19, -1024)
            putWord(this, 475, 400)
            putWord(this, 477, 2048)
            this[112522 + 49] = 4
            this[112522 + 50] = 1
            this[112522 + 296] = 0xb1.toByte()
            this[112522 + 352] = 0x4f
            this[112522 + 353] = 3
            this[112522 + 395] = 0xa5.toByte()
            this[112522 + 397] = 2
            this[112522 + 420] = 5
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun mafUsesTheDraftCylinderCountAndRoundsBothSharedFieldsWithoutOverflow() = runBlocking {
        val bytes = image().apply {
            this[112515] = 0
            this[112522 + 111] = 1
            this[112522 + 296] = 4
        }
        load(this, bytes)
        source.activatePage(ParameterPage.FUNCTIONS)
        assertEquals("eeprom_set1", functions.values.value!!.functionNames.last())
        assertFalse(functions.selectVe2Function(1))
        assertFalse(functions.updateMafEngineDisplacement(4f))
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(4))
        assertFalse(functions.updateMafEngineDisplacement(1.3f))
        source.activatePage(ParameterPage.FUNCTIONS)
        assertEquals(4, functions.values.value!!.engineCylinderCount)
        assertTrue(functions.updateMafEngineDisplacement(1.3f))
        source.refreshPage(ParameterPage.FUNCTIONS)
        assertEquals(5325f / 16384f, functions.values.value!!.engineDisplacementPerCylinder)
        assertEquals(994510.0, functions.values.value!!.mafLoadConstant, 0.0)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            this[112522 + 111] = 4
            putWord(this, 238, 5325)
            putLong(this, 413, 994510)
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun adcMapsAllTwelveChannelsAndRescalesSignedOffsetsWithCompensation() = runBlocking {
        val offsets = listOf(73, 79, 85, 91, 97, 103, 328, 334, 371, 377, 383, 389)
        val bytes = image().apply {
            this[112512] = 0x22
            this[112522 + 417] = 0xaa.toByte()
            offsets.forEach {
                putWord(this, it, 24576)
                putLong(this, it + 2, 8192)
            }
        }
        load(this, bytes)
        source.activatePage(ParameterPage.ADC_ERRORS)
        val edits = with(adc) {
            listOf(
                ::editMapCorrection, ::editVoltageCorrection, ::editCtsCorrection, ::editTpsCorrection,
                ::editAddI1Correction, ::editAddI2Correction, ::editAddI3Correction, ::editAddI4Correction,
                ::editAddI5Correction, ::editAddI6Correction, ::editAddI7Correction, ::editAddI8Correction,
            )
        }
        edits.forEachIndexed { index, edit -> assertTrue(edit((index - 6) * .0025f)) }
        assertTrue(adc.setCompensationMode(true))
        assertFalse(adc.editMapFactor(4f))
        assertTrue(adc.editMapFactor(2f))
        source.refreshPage(ParameterPage.ADC_ERRORS)
        assertEquals(-.015f, adc.values.value!!.mapCorrection, .0000001f)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            this[112522 + 417] = 0xab.toByte()
            putWord(this, 73, 32768)
            offsets.forEachIndexed { index, offset ->
                putLong(this, offset + 2, 8192 + (index - 6) * (if (index == 0) 32768 else 24576))
            }
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun zeroAdcFactorsHideTpsAndAiOffsetsUntilReactivatedWithoutRevealingGarbage() = runBlocking {
        val bytes = image().apply {
            putLong(this, 75, 24576)
            putLong(this, 93, 0x12345678)
            putLong(this, 99, -1234567)
            putLong(this, 105, 0x12345678)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.ADC_ERRORS)
        assertEquals(.0025f, adc.values.value!!.mapCorrection)
        assertEquals(0f, adc.values.value!!.tpsCorrection)
        assertEquals(0f, adc.values.value!!.addI1Correction)
        assertTrue(adc.editTpsFactor(1f))
        assertTrue(adc.editAddI1Factor(1f))
        source.activatePage(ParameterPage.STARTER)
        source.activatePage(ParameterPage.ADC_ERRORS)
        assertEquals(0f, adc.values.value!!.tpsCorrection)
        assertEquals(0f, adc.values.value!!.addI1Correction)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            putWord(this, 91, 16384)
            putWord(this, 97, 16384)
            putLong(this, 93, 8192)
            putLong(this, 99, 8192)
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun revertingCompensationAfterPageSwitchRestoresNoncanonicalAdcWords() = runBlocking {
        val bytes = image().apply {
            this[112522 + 417] = 1
            putWord(this, 73, 32768)
            putLong(this, 75, 8193)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.ADC_ERRORS)
        assertTrue(adc.setCompensationMode(false))
        source.activatePage(ParameterPage.STARTER)
        source.activatePage(ParameterPage.ADC_ERRORS)
        assertEquals(0f, adc.values.value!!.mapCorrection)
        assertTrue(adc.setCompensationMode(true))
        assertEquals(Result.Success, source.apply())
        assertFalse(editor.state.value!!.modified)
        assertArrayEquals(bytes, editor.state.value!!.image.originalBytes())
    }

    @Test fun miscellaneousUsesUnsignedCutoffSignedHallAndTheManagerReciprocals() = runBlocking {
        val bytes = image().apply {
            this[112514] = 8 // HALL_OUTPUT
            putWord(this, 118, 65535)
            this[112522 + 276] = 0xd0.toByte()
        }
        load(this, bytes)
        source.activatePage(ParameterPage.MISCELLANEOUS)
        with(misc) {
            assertFalse(values.value!!.hasValidationError)
            assertEquals(65535, values.value!!.cutoff)
            assertEquals(5000, values.value!!.pwm1)
            assertEquals(0f, values.value!!.vss)
            assertTrue(selectBaudDivisor(0x0040))
            assertTrue(editPeriod(145))
            assertFalse(editCutoff(7500))
            assertTrue(setIgnitionCutoff(true))
            assertTrue(editCutoff(7500))
            assertTrue(editStart(-3))
            assertTrue(editDuration(60))
            assertTrue(setPumpOffOnGas(true))
            assertTrue(setInjectorsOffOnGas(true))
            assertTrue(setInjectorsOffOnPetrol(true))
            assertTrue(editTimeout(2.5f))
            assertTrue(editPwm0(100))
            assertTrue(editPwm1(200))
            assertFalse(editVss(500))
            assertFalse(values.value!!.hasValidationError)
            assertTrue(editVss(6000))
            assertTrue(editEvapBegin(32768))
            assertTrue(editEvapEnd(65536))
        }
        source.refreshPage(ParameterPage.MISCELLANEOUS)
        assertEquals(140, misc.values.value!!.period)
        assertEquals(65536, misc.values.value!!.end)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            this[112522 + 117] = 1
            putWord(this, 118, 7500)
            putWord(this, 120, -96)
            putWord(this, 122, 1920)
            putWord(this, 124, 64)
            this[112522 + 126] = 14
            this[112522 + 276] = 0xd7.toByte()
            putWord(this, 320, 5461)
            putWord(this, 323, 1024)
            putWord(this, 325, 32768)
            this[112522 + 358] = 25
            putWord(this, 367, 5243)
            putWord(this, 369, 2621)
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun miscellaneousReturnsOriginalPeriodsAndDoesNotNormalizeAnUnusedEvapPair() = runBlocking {
        val bytes = image().apply {
            putWord(this, 367, 10000)
            putWord(this, 320, 32769)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.MISCELLANEOUS)
        assertTrue(misc.editPwm0(200))
        assertTrue(misc.editPwm1(400))
        assertTrue(misc.editVss(501))
        source.activatePage(ParameterPage.STARTER)
        assertFalse(misc.editPeriod(240))
        assertEquals(0, misc.values.value!!.period)
        source.activatePage(ParameterPage.MISCELLANEOUS)
        assertTrue(misc.editPwm0(52))
        assertTrue(misc.editPwm1(5000))
        assertTrue(misc.editVss(1000))
        assertEquals(Result.Success, source.apply())
        assertFalse(editor.state.value!!.modified)
        assertArrayEquals(bytes, editor.state.value!!.image.originalBytes())
    }

    @Test fun outputsKeepUnknownCodesAndDecodeAllSignedConditionsBeforeEditingRawWords() = runBlocking {
        val bytes = image().apply {
            listOf(0, 11, 14, 28, 30, 34, 39, 40).forEachIndexed { index, id ->
                val base = 164 + (index / 2) * 11
                this[112522 + base + 1 + index % 2] = id.toByte()
                putWord(this, base + 3 + (index % 2) * 4, -32)
                putWord(this, base + 5 + (index % 2) * 4, -16)
            }
            this[112522 + 164 + 44 + 1] = 0xfe.toByte()
            putWord(this, 164 + 44 + 3, 0xfffe)
            putWord(this, 164 + 55 + 9, -9)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.UNIVERSAL_OUTPUTS)
        with(outputs) {
            val fields = values.value!!.outputs
            assertEquals(-8f, fields[0].onThreshold1)
            assertEquals(-1f, fields[0].onThreshold2)
            assertEquals(-32f, fields[2].onThreshold2)
            assertTrue(fields.take(4).all { it.offThreshold1 == -4f && it.offThreshold2 < 0f })
            assertFalse(selectPairFunction(15))
            for (i in 1..6) assertTrue(setOutputEnabled(i, true))
            assertTrue(selectPairFunction(15))
            assertFalse(editOnThreshold(1, 1, 1, 100f))
            assertTrue(editOnThreshold(1, 1, 0, -20.25f))
            assertTrue(editOffThreshold(1, 2, 11, -3f))
            assertTrue(setConditionInverted(1, 1, true))
            assertTrue(setConditionInverted(1, 2, true))
            assertTrue(setResultInverted(1, true))
            assertTrue(selectLogicFunction(1, 15))
            assertFalse(editOffThreshold(1, 2, 11, 6f))
            assertFalse(selectCondition(6, 1, 7))
            assertTrue(selectCondition(6, 2, 7))
            assertTrue(editOnThreshold(6, 2, 7, 600f))
        }
        source.activatePage(ParameterPage.STARTER)
        assertFalse(outputs.editOnThreshold(1, 1, 0, 55f))
        assertEquals(-20.25f, outputs.values.value!!.outputs.first().onThreshold1)
        source.activatePage(ParameterPage.UNIVERSAL_OUTPUTS)
        assertEquals(600f, outputs.values.value!!.outputs.last().onThreshold2)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            this[112522 + 164] = 0xff.toByte()
            for (i in 1..5) this[112522 + 164 + 11 * i] = 4
            putWord(this, 167, -81)
            putWord(this, 173, -96)
            this[112522 + 221] = 7
            putWord(this, 226, 60000)
            putWord(this, 228, 500)
            this[112522 + 230] = 15
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())
    }

    @Test fun outputsUseManagerPrecisionForFlashAndKeepLivePrecisionForWireThresholds() = runBlocking {
        val bytes = image().apply {
            this[112522 + 164] = 4
            this[112522 + 165] = 15
            this[112522 + 166] = 18
        }
        load(this, bytes)
        source.activatePage(ParameterPage.UNIVERSAL_OUTPUTS)
        assertTrue(outputs.editOnThreshold(1, 1, 15, .01625f))
        assertTrue(outputs.editOnThreshold(1, 2, 18, .0112f))
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            putWord(this, 167, 6)
            putWord(this, 171, 3)
        }
        assertArrayEquals(expected, editor.state.value!!.image.originalBytes())

        val live = UniOutParamPacket(output1Condition1 = 15, output1Condition2 = 18).apply {
            output1OnThrd1 = .01625f
            output1OnThrd2 = .0112f
        }.checkpointRawFields()
        assertEquals(7, live[3])
        assertEquals(4, live[5])
    }

    @Test fun chokeSharesTheStarterDraftAndPreservesReservedFlags() = runBlocking {
        val bytes = image().apply {
            this[112514] = 0x40 // SM_CONTROL
            this[112515] = 0
            this[112522 + 277] = 0xa0.toByte()
            putWord(this, 253, 234)
            putWord(this, 436, 678)
        }
        load(this, bytes)
        assertTrue(source.currentCapabilities.supports(ParameterPage.CHOKE_CONTROL))
        assertFalse(source.currentCapabilities.supports(ParameterPage.GAS_DOSE))
        source.activatePage(ParameterPage.CHOKE_CONTROL)
        assertEquals(2.34f, choke.values.value!!.crankToRunDuration)
        assertFalse(choke.toggleTest())
        assertTrue(choke.editSteps(551f))
        assertTrue(choke.editRegulatorFactor(.125f))
        assertTrue(choke.editColdDuration(1.25f))
        assertTrue(choke.editHotDuration(.75f))
        assertTrue(choke.editCrankToRunDuration(4.56f))
        assertTrue(choke.setClosedLoopRegulator(true))
        assertTrue(choke.setRegulatorDisabledOnGas(true))
        assertTrue(choke.setThrottlePositionAtInit(true))
        assertTrue(choke.setMaximumFrequencyAtInit(true))
        assertTrue(choke.selectFrequency(3))
        source.activatePage(ParameterPage.STARTER)
        assertEquals(4.56f, control.values.value!!.crankToRunCold)
        assertEquals(6.78f, control.values.value!!.crankToRunHot)
        assertFalse(control.editCrankToRunCold(1f))
        source.activatePage(ParameterPage.CHOKE_CONTROL)
        assertEquals(.125f, choke.values.value!!.regulatorFactor)
        assertEquals(1.25f, choke.values.value!!.coldDuration)
        assertEquals(.75f, choke.values.value!!.hotDuration)
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            putWord(this, 143, 551)
            putWord(this, 145, 128)
            putWord(this, 147, 125)
            putWord(this, 149, 75)
            putWord(this, 253, 456)
            this[112522 + 277] = 0xaf.toByte()
            this[112522 + 327] = 3
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun injectionBuildUsesStarterTimeAndKeepsHiddenCarburetorFields() = runBlocking {
        val bytes = image().apply {
            this[112514] = 0x40
            this[112522 + 277] = 0xf3.toByte()
            putWord(this, 145, 0xffff)
        }
        load(this, bytes)
        assertTrue(control.editCrankToRunCold(2.34f))
        source.activatePage(ParameterPage.CHOKE_CONTROL)
        assertEquals(2.34f, choke.values.value!!.crankToRunDuration)
        assertFalse(choke.editCrankToRunDuration(1f))
        assertFalse(choke.setClosedLoopRegulator(false))
        assertTrue(choke.setThrottlePositionAtInit(true))
        assertFalse(control.editCrankToRunCold(1f))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            putWord(this, 253, 234)
            this[112522 + 277] = 0xf7.toByte()
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun gasDoseEditsUseFlashUnitsAndPreserveUnknownSelectorsUntilExplicitlyChanged() = runBlocking {
        val bytes = image().apply {
            this[112515] = 0x20 // GD_CONTROL
            this[112522 + 348] = 101
            putWord(this, 313, 1881)
            putWord(this, 290, 65535)
        }
        load(this, bytes)
        assertFalse(source.currentCapabilities.supports(ParameterPage.CHOKE_CONTROL))
        source.activatePage(ParameterPage.GAS_DOSE)
        assertEquals(101, dose.values.value!!.frequency)
        assertEquals(1881 / 128f, dose.values.value!!.stoichiometricRatio)
        assertFalse(dose.toggleTest())
        assertFalse(dose.selectFrequency(4))
        assertTrue(dose.editSteps(801f))
        assertTrue(dose.editFuelCutClosing(50.5f))
        source.refreshPage(ParameterPage.GAS_DOSE)
        assertEquals(101, dose.values.value!!.frequency)
        assertEquals(65535 * 100f / 512f, dose.values.value!!.correctionPositive)
        assertTrue(dose.editCorrectionPositive(12.5f))
        assertTrue(dose.editCorrectionNegative(.5f))
        assertTrue(dose.editStoichiometricRatio(14.7f))
        assertTrue(dose.selectFrequency(2))
        assertTrue(dose.setMaximumFrequency(true))
        source.refreshPage(ParameterPage.GAS_DOSE)
        assertEquals(1882 / 128f, dose.values.value!!.stoichiometricRatio)
        assertEquals(50.5f, dose.values.value!!.fuelCutClosing)
        assertEquals(3 * 100f / 512f, dose.values.value!!.correctionNegative)
        assertTrue(dose.values.value!!.maxFrequencyAtInit)
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            putWord(this, 270, 801)
            this[112522 + 286] = 101
            putWord(this, 290, 64)
            putWord(this, 292, 3)
            putWord(this, 313, 1882)
            this[112522 + 348] = 2
            this[112522 + 349] = 1
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun gasDoseReversionRecoversUnknownNonzeroMaximumFrequencyByteAcrossSessions() = runBlocking {
        val bytes = image().apply {
            this[112515] = 0x20
            this[112522 + 349] = 0x81.toByte()
        }
        load(this, bytes)
        source.activatePage(ParameterPage.GAS_DOSE)
        assertTrue(dose.values.value!!.maxFrequencyAtInit)
        assertTrue(dose.setMaximumFrequency(false))
        assertEquals(Result.Success, source.apply())
        val reopened = FirmwareParameterSource()
        val gas = GasDoseControl(ManualPositionDelta(), reopened)
        assertTrue(reopened.open(editor))
        reopened.start(this) { event ->
            if (event is ParameterSessionEvent.PageLoaded) {
                gas.receive((event.result as ParameterReadResult.Packet).packet as GasDoseParamPacket)
            }
        }
        reopened.activatePage(ParameterPage.GAS_DOSE)
        assertFalse(gas.values.value!!.maxFrequencyAtInit)
        assertTrue(gas.setMaximumFrequency(true))
        assertEquals(Result.Success, reopened.apply())
        assertFalse(editor.state.value!!.modified)
        assertArrayEquals(bytes, editor.state.value!!.image.originalBytes())
    }

    @Test fun flashSecurityWritesOnlyTheTwoValidatedKeysAndFiveSelectedSettings() = runBlocking {
        val bytes = image().apply {
            this[112514] = 2 // SECU3T
            this[112522 + 151] = 0xe0.toByte()
            this[112522 + 442] = 99
        }
        load(this, bytes)
        assertFalse(source.currentCapabilities.supports(ParameterPage.EL_THROTTLE))
        source.activatePage(ParameterPage.EL_THROTTLE)
        assertNull(dbw.values.value)
        source.activatePage(ParameterPage.SECURITY)
        assertEquals(99, security.values.value!!.btType)
        assertEquals(SecurityCredentialsResult.NOT_ADMITTED, security.applyCredentials("Test", "1234"))
        assertTrue(security.changeBluetooth(true))
        assertTrue(security.changeImmobilizer(true))
        assertTrue(security.changeReserveParams(true))
        assertTrue(security.changeFirmwareCrc(true))
        assertTrue(security.changeType(4))
        assertFalse(security.changeType(6))
        assertTrue(security.changeFirmwareKeys("A2b", "1234567890AB"))
        assertFalse(security.changeFirmwareKeys("", "A0"))
        assertFalse(security.changeFirmwareKeys("0", "ﬀ"))
        assertFalse(security.changeFirmwareKeys("XYZ", "1"))
        assertFalse(security.changeFirmwareKeys("0", "1234567890ABC"))
        source.refreshPage(ParameterPage.SECURITY)
        val loaded = security.values.value!!
        assertTrue(loaded.useReserveParams)
        assertTrue(loaded.checkFirmwareCrc)
        assertEquals("000000000A2B", loaded.key0)
        assertEquals("1234567890AB", loaded.key1)
        source.activatePage(ParameterPage.STARTER)
        assertFalse(security.changeFirmwareCrc(false))
        assertFalse(security.changeFirmwareKeys("1", "2"))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            this[112522 + 151] = 0xfd.toByte()
            byteArrayOf(0x2b, 10, 0, 0, 0, 0, 0xab.toByte(), 0x90.toByte(), 0x78, 0x56, 0x34, 0x12)
                .copyInto(this, 112522 + 152)
            this[112522 + 442] = 4
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun dbwUsesSignedIdleWordAndNeverWritesHomePosition() = runBlocking {
        val bytes = image().apply {
            putWord(this, 491, -80)
            putWord(this, 493, 0x5ac3)
            this[112522 + 488] = 17
            this[112522 + 489] = 27
        }
        load(this, bytes)
        source.activatePage(ParameterPage.EL_THROTTLE)
        assertEquals(-1.25f, dbw.values.value!!.frictionIdleAdditionMax)
        assertTrue(dbw.editEtcP(.125f))
        assertTrue(dbw.editEtcI(.25f))
        assertTrue(dbw.editEtcD(1.5f))
        assertTrue(dbw.editNegativeMaxDuty(33.5f))
        assertTrue(dbw.editPositiveMaxDuty(73f))
        assertTrue(dbw.editPidPeriod(.15f))
        source.refreshPage(ParameterPage.EL_THROTTLE)
        val current = dbw.values.value!!
        assertEquals(.125f, current.etcP)
        assertEquals(.25f, current.etcI)
        assertEquals(1.5f, current.etcD)
        assertEquals(33.5f, current.negativeMaxDuty)
        assertEquals(73f, current.positiveMaxDuty)
        assertEquals(.15f, current.pidPeriod)
        assertEquals(17 / 16f, current.frictionTorqueOpen)
        assertEquals(27 / 16f, current.frictionTorqueClose)
        assertEquals(-1.25f, current.frictionIdleAdditionMax)
        assertTrue(dbw.editFrictionTorqueOpen(2.1f))
        assertTrue(dbw.editFrictionTorqueClose(2.2f))
        assertTrue(dbw.editFrictionThreshold(8f))
        assertTrue(dbw.editFrictionIdleAdditionMax(1.5f))
        assertFalse(dbw.editPidPeriod(Float.NaN))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            putWord(this, 479, 512)
            putWord(this, 481, 1024)
            putWord(this, 483, 6144)
            byteArrayOf(67, 146.toByte(), 15, 34, 35, 8, 96, 0).copyInto(this, 112522 + 485)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun lambdaAndGasShareOneRatioAndSwitchingPagesDoesNotQuantizeAdjacentFields() = runBlocking {
        val bytes = image().apply {
            this[112515] = 0x30
            this[112522 + 347] = 0xf0.toByte()
            this[112522 + 435] = 0x81.toByte()
            this[112522 + 312] = 0xfe.toByte()
            putWord(this, 313, 1879)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.LAMBDA_CONTROL)
        assertEquals(1879 / 128f, lambda.values.value!!.stoichiometricRatio)
        assertTrue(lambda.editStoichiometricRatio(14.7f))
        source.activatePage(ParameterPage.GAS_DOSE)
        assertEquals(1882 / 128f, dose.values.value!!.stoichiometricRatio)
        assertFalse(lambda.editStoichiometricRatio(17f))
        assertTrue(dose.editStoichiometricRatio(15.5f))
        source.activatePage(ParameterPage.LAMBDA_CONTROL)
        with(lambda) {
            assertEquals(15.5f, values.value!!.stoichiometricRatio)
            assertTrue(editMsPerStep(129))
            assertTrue(editStrokesPerStep(5))
            assertFalse(editMsPerStep(700))
            assertTrue(editPositiveStep(2f))
            assertTrue(editNegativeStep(3f))
            assertTrue(editPositiveLimit(12.5f))
            assertTrue(editNegativeLimit(25f))
            assertTrue(editSwitchPoint(.45f))
            assertTrue(editDeadband(.1f))
            assertTrue(editCoolantThreshold(-2.125f))
            assertTrue(editRpmThreshold(1250))
            assertTrue(editActivationDelay(10))
            assertTrue(setHeatingVoltage(true))
            assertTrue(setChannelSelected(4, true))
            assertTrue(editColdHeatingTime(7))
            assertTrue(editHotHeatingTime(8))
            assertTrue(editHeatingTemperature(255))
            assertTrue(editHeatingPwmTime(1.5f))
            assertTrue(editAirFlowThreshold(336))
        }
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            this[112522 + 256] = 5
            this[112522 + 257] = 10
            putWord(this, 258, 64)
            putWord(this, 260, 180)
            putWord(this, 262, -9)
            putWord(this, 264, 1250)
            this[112522 + 266] = 10
            this[112522 + 287] = 15
            putWord(this, 288, 128)
            putWord(this, 294, 40)
            putWord(this, 313, 1984)
            this[112522 + 315] = 12
            this[112522 + 347] = 0xf1.toByte()
            this[112522 + 435] = 0x91.toByte()
            byteArrayOf(7, 8, -1, 150.toByte(), 11, 0).copyInto(this, 112522 + 359)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun carbAfrAllowsLambdaChannelsWithoutStoichiometryOrInjection() = runBlocking {
        val bytes = image().apply { this[112515] = 0x40 }
        load(this, bytes)
        assertTrue(source.currentCapabilities.supports(ParameterPage.LAMBDA_CONTROL))
        assertFalse(source.currentCapabilities.supports(ParameterPage.FUEL_INJECTION))
        assertFalse(source.currentCapabilities.supports(ParameterPage.LTFT))
        assertFalse(source.currentCapabilities.supports(ParameterPage.ACCELERATION))
        source.activatePage(ParameterPage.LAMBDA_CONTROL)
        assertFalse(lambda.editStoichiometricRatio(15.5f))
        assertTrue(lambda.setChannelSelected(7, true))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply { this[112522 + 435] = 0x80.toByte() }, editor.state.value!!.image.originalBytes())
    }

    @Test fun gdOnlyAllowsAccelerationButPreservesInjectionOnlyFieldsAndUnknownCodes() = runBlocking {
        val bytes = image().apply {
            this[112515] = 0x20
            this[112522 + 398] = 1
            this[112522 + 434] = 99
            putWord(this, 268, 0x8101)
        }
        load(this, bytes)
        assertTrue(source.currentCapabilities.supports(ParameterPage.ACCELERATION))
        assertFalse(source.currentCapabilities.supports(ParameterPage.FUEL_INJECTION))
        assertFalse(source.currentCapabilities.supports(ParameterPage.LTFT))
        source.activatePage(ParameterPage.ACCELERATION)
        assertFalse(acceleration.editAeTime(5))
        assertFalse(acceleration.selectWallwetModel(1))
        assertFalse(acceleration.editXtauStart(-5))
        assertTrue(acceleration.editTpsThreshold(33))
        assertTrue(acceleration.setBalance(100f))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            this[112522 + 267] = 33
            this[112522 + 430] = 0xff.toByte()
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun accelerationUsesUnsignedBalanceNegativeXtauAndApprovedModelGates() = runBlocking {
        val bytes = image()
        load(this, bytes)
        source.activatePage(ParameterPage.ACCELERATION)
        with(acceleration) {
            assertFalse(editAeTime(8))
            assertTrue(selectAeType(1))
            assertTrue(editAeTime(8))
            assertFalse(editXtauStart(-15))
            assertTrue(selectWallwetModel(2))
            assertTrue(editXtauStart(-15))
            assertTrue(editXtauFinish(-255))
            assertTrue(editColdMultiplier(150))
            assertTrue(editDecayTime(13))
            assertTrue(setBalance(75f))
            assertTrue(editMapdotThreshold(57))
        }
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            putWord(this, 268, 64)
            this[112522 + 344] = 13
            this[112522 + 398] = 1
            this[112522 + 399] = 8
            byteArrayOf(192.toByte(), 57, 15, -1, 2).copyInto(this, 112522 + 430)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun ltftWritesSignedWordsAndBothLoadPressureAndSpeedThresholdsWhileOff() = runBlocking {
        val bytes = image().apply { putWord(this, 452, -21) }
        load(this, bytes)
        source.activatePage(ParameterPage.LTFT)
        with(ltft) {
            assertEquals(-5.25f, values.value!!.lowerClt)
            assertTrue(editLowerClt(20f))
            assertTrue(editUpperClt(125f))
            assertTrue(editUpperIat(60.125f))
            assertTrue(editLearningGradient(.5f))
            assertTrue(editAbsoluteGasPressure(300.5f))
            assertTrue(editDifferentialGasPressure(175.75f))
            assertTrue(editBottomLimit(-12.5f))
            assertTrue(editTopLimit(24.6f))
            assertTrue(editLowerRpm(2500))
            assertTrue(editUpperRpm(7500))
            assertTrue(editLowerLoad(18.25f))
            assertTrue(editUpperLoad(499.75f))
            assertTrue(editNegativeInsensitivity(1f))
            assertTrue(editPositiveInsensitivity(2.5f))
            assertTrue(selectMode(3))
        }
        source.refreshPage(ParameterPage.LTFT)
        assertEquals(-12.5f, ltft.values.value!!.bottomLimit)
        assertEquals(60.25f, ltft.values.value!!.upperIat)
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            this[112522 + 451] = 3
            putWord(this, 452, 80)
            putWord(this, 454, 500)
            putWord(this, 456, 241)
            this[112522 + 458] = 128.toByte()
            putWord(this, 459, 19232)
            putWord(this, 461, 11248)
            this[112522 + 463] = -64
            this[112522 + 464] = 126
            putWord(this, 465, 2500)
            putWord(this, 467, 7500)
            putWord(this, 469, 1168)
            putWord(this, 471, 31984)
            this[112522 + 473] = 5
            this[112522 + 474] = 13
        }, editor.state.value!!.image.originalBytes())
    }

    private fun injectionImage() = image().apply {
        this[112522 + 111] = 4
        this[112522 + 231] = 0x80.toByte()
        this[112522 + 232] = 0x12
        this[112522 + 233] = 0x12
        putWord(this, 234, 200 * 64)
        putWord(this, 236, 200 * 64)
        putWord(this, 238, 6144)
        putLong(this, 240, 0x12345678)
        putLong(this, 244, 0x78563412)
        putLong(this, 405, 0x7777aaaa)
        putLong(this, 409, 0x33332222)
        putLong(this, 413, 0x11112222)
    }

    @Test fun allNineteenPagesKeepEveryByteWhenOnlyInspected() = runBlocking {
        val bytes = image().apply {
            this[112514] = 0x40
            this[112515] = 0x30
            fill(0xff.toByte(), 112522, 112522 + 568)
        }
        load(this, bytes)
        assertEquals(19, ParameterPage.entries.size)
        ParameterPage.entries.forEach { page ->
            assertTrue(page.name, source.currentCapabilities.supports(page))
            source.activatePage(page)
        }
        val original = editor.state.value
        assertEquals(Result.Success, source.apply())
        assertSame(original, editor.state.value)
        assertArrayEquals(bytes, editor.state.value!!.image.originalBytes())
    }

    @Test fun changingDensitiesIsPassiveAndOnlyTheNextEditedBankUsesThem() = runBlocking {
        val bytes = injectionImage()
        load(this, bytes)
        source.activatePage(ParameterPage.FUEL_INJECTION)
        densities.value = FuelDensities(.75f, .5f)
        assertTrue(injection.setAirDensity(true))
        assertTrue(injection.setAirDensity(false))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes, editor.state.value!!.image.originalBytes())
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertTrue(injection.editFlow(0, 210f))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            putWord(this, 234, 13440)
            putLong(this, 240, 77723)
            putLong(this, 405, 27902)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun injectorConstantsRoundAndOnlyAffectedBanksAreRecalculated() = runBlocking {
        val bytes = injectionImage()
        load(this, bytes)
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertEquals(1.5f, injection.values.value!!.engineDisplacement)
        assertTrue(injection.editFlow(1, 200.02f))
        assertTrue(injection.editEngineDisplacement(2f))
        source.activatePage(ParameterPage.FUNCTIONS)
        assertEquals(.5f, functions.values.value!!.engineDisplacementPerCylinder)
        assertEquals(646431.0, functions.values.value!!.mafLoadConstant, 0.0)
        assertFalse(injection.editFlow(0, 300f))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            putWord(this, 236, 12801)
            putWord(this, 238, 8192)
            putLong(this, 240, 114943)
            putLong(this, 244, 152241)
            putLong(this, 409, 40990)
            putLong(this, 413, 646431)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun injectorInvalidAndUnsupportedInputsCannotLeakIntoUnrelatedWrites() = runBlocking {
        val bytes = injectionImage().apply {
            this[112522 + 232] = 0xf0.toByte()
            this[112522 + 322] = 0xab.toByte()
            putWord(this, 272, -7)
            putWord(this, 284, -9)
            putWord(this, 365, 0xbbaa)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.FUEL_INJECTION)
        with(injection) {
            val bank = values.value!!.banks.first()
            assertEquals(15, bank.config)
            assertTrue(bank.pulseOptions.isEmpty())
            assertFalse(editEngineDisplacement(1.8f))
            assertEquals(InjectionWarning.INVALID_INPUT, values.value!!.warning)
            dismissWarning()
            assertEquals(1.5f, values.value!!.engineDisplacement)
            assertFalse(editFlow(0, Float.MAX_VALUE))
            assertFalse(editMinimumPulseWidth(0, 6.6f))
            assertFalse(editIncreaseRate(Float.MAX_VALUE))
            assertFalse(editTiming(0, -2049f))
            assertTrue(setAirDensity(true))
            assertTrue(changeAngleSpec(0, 2))
            assertTrue(editCrankingTiming(0, -1.03125f))
            assertTrue(editMinimumPulseWidth(1, .8f))
            assertTrue(editMaximumPulseWidth(1, .1f))
            assertTrue(editDecreaseRate(.02f))
            assertTrue(editIncreaseRate(.1f))
            assertTrue(editPulsesPerLiter(10000f))
        }
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            this[112522 + 231] = 0x88.toByte()
            this[112522 + 322] = 0xa2.toByte()
            putWord(this, 282, -17)
            this[112522 + 366] = 31
            putWord(this, 423, 31)
            putWord(this, 499, 6)
            putWord(this, 501, 31)
            putWord(this, 350, 10923)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun offlineFallbackAndBothLimitsFollowManagerAndUndoRestoresRawConstants() = runBlocking {
        val bytes = injectionImage().apply {
            this[112522 + 232] = 0x11
            putWord(this, 238, 8192)
        }
        load(this, bytes)
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertTrue(injection.changeConfig(0, 2))
        assertEquals(4, injection.values.value!!.banks[0].pulses)
        assertTrue(injection.changeConfig(0, 0))
        assertTrue(injection.changePulses(0, 1))
        assertTrue(injection.editFlow(0, 100f))
        assertEquals(InjectionWarning.BOTH_LIMITS, injection.values.value!!.warning)
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            this[112522 + 232] = 1
            putWord(this, 234, 6400)
            putLong(this, 240, 524288)
            putLong(this, 405, 412800)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun cylinderChangeRecalculatesBothBanksOnceOnTheNextInjectionEdit() = runBlocking {
        val bytes = injectionImage()
        load(this, bytes)
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(6))
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertEquals(2.25f, injection.values.value!!.engineDisplacement)
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply { this[112522 + 111] = 6 }, editor.state.value!!.image.originalBytes())

        val reopened = FirmwareParameterSource()
        val control = FuelInjectionControl(densities, reopened)
        assertTrue(reopened.open(editor))
        reopened.start(this) {
            val result = (it as ParameterSessionEvent.PageLoaded).result as ParameterReadResult.Packet
            control.receive(result.packet as InjctrParPacket)
        }
        reopened.activatePage(ParameterPage.FUEL_INJECTION)
        assertTrue(control.editFlow(0, 210f))
        densities.value = FuelDensities(.75f, .5f)
        reopened.refreshPage(ParameterPage.FUEL_INJECTION)
        assertTrue(control.setAirDensity(true))
        assertEquals(Result.Success, reopened.apply())
        assertArrayEquals(bytes.copyOf().apply {
            this[112522 + 111] = 6
            this[112522 + 231] = 0x88.toByte()
            putWord(this, 234, 13440)
            putLong(this, 240, 82102)
            putLong(this, 244, 114192)
            putLong(this, 405, 19649)
            putLong(this, 409, 27329)
            putLong(this, 413, 574606)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun cylinderChangeAndDisplacementRecalculateBothMafConstantsWithNoTimingLeakWhileDensityLoads() = runBlocking {
        val bytes = injectionImage()
        load(this, bytes)
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(6))
        source.activatePage(ParameterPage.FUEL_INJECTION)
        densities.value = null
        assertFalse(injection.editTiming(0, 10f))
        assertEquals(InjectionWarning.INVALID_INPUT, injection.values.value!!.warning)
        densities.value = FuelDensities(.710f, .536f)
        assertTrue(injection.editEngineDisplacement(3f))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            this[112522 + 111] = 6
            putWord(this, 238, 8192)
            putLong(this, 240, 114943)
            putLong(this, 244, 152256)
            putLong(this, 405, 20632)
            putLong(this, 409, 27329)
            putLong(this, 413, 430954)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun revertingCylindersBeforeAnyCalculationKeepsTheOriginalWordsWithoutDensities() = runBlocking {
        val bytes = injectionImage()
        load(this, bytes)
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(6))
        assertTrue(ckps.selectCylinders(4))
        densities.value = null
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertTrue(injection.editTiming(0, 10f))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply { putWord(this, 272, 160) }, editor.state.value!!.image.originalBytes())
    }

    @Test fun returningToFourCylindersRestoresOnlyMatchingInputsAndRecomputesChangedBank() = runBlocking {
        val bytes = injectionImage()
        load(this, bytes)
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(6))
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertTrue(injection.editFlow(0, 210f))
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(4))
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertTrue(injection.editTiming(0, 10f))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            putWord(this, 234, 13440)
            putWord(this, 272, 160)
            putLong(this, 240, 82102)
            putLong(this, 405, 29474)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun switchingBackAndForthBeforeTheNextCalculationKeepsOneConsistentSetOfConstants() = runBlocking {
        load(this, injectionImage())
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(6))
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertTrue(injection.editFlow(0, 210f))
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(4))
        assertTrue(ckps.selectCylinders(6))
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertTrue(injection.editTiming(0, 10f))
        assertEquals(Result.Success, source.apply())
        val fields = editor.beginParameters()!!.fields
        assertEquals(27329L, fields.read(FirmwareParameters.Field.INJ_MAF_CONST, 1))
        assertEquals(574606L, fields.read(FirmwareParameters.Field.MAFLOAD_CONST))
    }

    @Test fun aCylinderChangeCanInvalidateBothPulseSelectorsWithoutPreventingIndividualRepairs() = runBlocking {
        val bytes = injectionImage().apply {
            this[112522 + 232] = 0x14
            this[112522 + 233] = 0x14
        }
        load(this, bytes)
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(6))
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertFalse(injection.editFlow(0, 210f))
        assertTrue(injection.changePulses(0, 2))
        source.refreshPage(ParameterPage.FUEL_INJECTION)
        assertEquals(4, injection.values.value!!.banks[1].pulses)
        assertTrue(injection.changePulses(1, 2))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            this[112522 + 111] = 6
            this[112522 + 232] = 0x12
            this[112522 + 233] = 0x12
            putLong(this, 240, 86207)
            putLong(this, 244, 114192)
            putLong(this, 405, 20632)
            putLong(this, 409, 27329)
            putLong(this, 413, 574606)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun mafConfirmationAfterCylinderChangeStoresLoadEvenWhenPerCylinderWordIsUnchanged() = runBlocking {
        val bytes = injectionImage().apply { this[112515] = 0 }
        load(this, bytes)
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(6))
        source.activatePage(ParameterPage.FUNCTIONS)
        assertTrue(functions.selectLoadSource(4))
        source.refreshPage(ParameterPage.FUNCTIONS)
        assertEquals(0x11112222.toDouble(), functions.values.value!!.mafLoadConstant, 0.0)
        assertEquals(2.25f, functions.engineDisplacementForMafEditor())
        assertTrue(functions.updateMafEngineDisplacement(2.25f))
        source.refreshPage(ParameterPage.FUNCTIONS)
        assertEquals(574606.0, functions.values.value!!.mafLoadConstant, 0.0)
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply {
            this[112522 + 111] = 6
            this[112522 + 296] = 4
            putLong(this, 413, 574606)
        }, editor.state.value!!.image.originalBytes())
    }

    @Test fun injectorConstantsUndoRegardlessOfWhichInputWasRestoredLast() = runBlocking {
        val bytes = injectionImage().apply { this[112522 + 232] = 0x11 }
        load(this, bytes)
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(6))
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertEquals(2.25f, injection.values.value!!.engineDisplacement)
        assertTrue(injection.editFlow(0, 210f))
        assertTrue(injection.editFlow(0, 200f))
        assertTrue(injection.editEngineDisplacement(3f))
        assertTrue(injection.editEngineDisplacement(2.25f))
        source.activatePage(ParameterPage.CKPS)
        assertTrue(ckps.selectCylinders(4))
        source.activatePage(ParameterPage.FUEL_INJECTION)
        assertTrue(injection.editEngineDisplacement(2f))
        assertTrue(injection.editFlow(1, 225f))
        source.refreshPage(ParameterPage.FUEL_INJECTION)
        assertTrue(injection.editEngineDisplacement(1.5f))
        assertTrue(injection.editFlow(1, 200f))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes, editor.state.value!!.image.originalBytes())
        assertFalse(editor.state.value!!.modified)
    }

    @Test fun functionsReversionKeepsAnUnusualMafLoadThroughOtherEdits() = runBlocking {
        val bytes = injectionImage().apply {
            this[112515] = 0
            this[112522 + 296] = 4
        }
        load(this, bytes)
        source.activatePage(ParameterPage.FUNCTIONS)
        assertTrue(functions.updateMafEngineDisplacement(2f))
        assertTrue(functions.updateMafEngineDisplacement(1.5f))
        assertTrue(functions.selectGasolineMap(1))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply { this[112522 + 49] = 1 }, editor.state.value!!.image.originalBytes())
    }

    @Test fun sevenCylindersPreserveConfigurationAndBlockUnsupportedCalculations() = runBlocking {
        val bytes = injectionImage().apply {
            this[112522 + 111] = 7
            this[112522 + 232] = 0x47
        }
        load(this, bytes)
        source.activatePage(ParameterPage.FUEL_INJECTION)
        val first = injection.values.value!!.banks.first()
        assertTrue(first.configOptions.isEmpty())
        assertTrue(first.pulseOptions.isEmpty())
        assertFalse(injection.changePulses(0, 7))
        assertFalse(injection.changeConfig(1, 4))
        assertFalse(injection.editFlow(0, 200f))
        assertTrue(injection.changeAngleSpec(1, 1))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply { this[112522 + 322] = 16 }, editor.state.value!!.image.originalBytes())
    }

    private fun putLong(bytes: ByteArray, offset: Int, value: Int) {
        putWord(bytes, offset, value)
        putWord(bytes, offset + 2, value ushr 16)
    }

    private fun putWord(bytes: ByteArray, offset: Int, value: Int) {
        bytes[112522 + offset] = value.toByte()
        bytes[112523 + offset] = (value ushr 8).toByte()
    }

    private fun image(): ByteArray = ByteArray(131072).apply {
        "SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org".toByteArray().copyInto(this, 20)
        this[112509] = 0x45
        this[112510] = 0x70
        this[112511] = 0x03
        this[112512] = 2
        this[112515] = 0x10 // FUEL_INJECT
        this[112522] = 0x58
        this[112523] = 2
        this[112519] = 0x50
        this[112520] = 0x7a
        this[112521] = 0x03
        "ECU test".toByteArray(Charsets.US_ASCII).copyInto(this, 128967)
        this[129020] = 0x76
        this[129021] = 0x40
        fill(0xff.toByte(), fromIndex = 129024)
        "1284".toByteArray(Charsets.US_ASCII).copyInto(this, size - 4)
    }
}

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
import org.secu3.android.models.packets.out.params.AnglesParamPacket
import org.secu3.android.models.packets.out.params.CarburParamPacket
import org.secu3.android.models.packets.out.params.CkpsParamPacket
import org.secu3.android.models.packets.out.params.IdlingParamPacket
import org.secu3.android.models.packets.out.params.KnockParamPacket
import org.secu3.android.models.packets.out.params.StarterParamPacket
import org.secu3.android.models.packets.out.params.TemperatureParamPacket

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
    private val pages = listOf(
        ParameterPage.STARTER, ParameterPage.ANGLES, ParameterPage.IDLING, ParameterPage.TEMPERATURE,
        ParameterPage.FUEL_CUTOFF, ParameterPage.CKPS, ParameterPage.KNOCK,
    )

    private suspend fun load(scope: CoroutineScope, bytes: ByteArray = image()) {
        assertEquals(Result.Success, editor.openDump(bytes))
        assertTrue(source.open(editor))
        source.start(scope) { event ->
            if (event is ParameterSessionEvent.PageLoaded) {
                val packet = (event.result as ParameterReadResult.Packet).packet
                when (event.page) {
                    ParameterPage.STARTER -> control.receive(packet as StarterParamPacket)
                    ParameterPage.ANGLES -> angles.receive(packet as AnglesParamPacket)
                    ParameterPage.IDLING -> idling.receive(packet as IdlingParamPacket)
                    ParameterPage.TEMPERATURE -> temperature.receive(packet as TemperatureParamPacket)
                    ParameterPage.FUEL_CUTOFF -> fuelCutoff.receive(packet as CarburParamPacket)
                    ParameterPage.CKPS -> ckps.receive(packet as CkpsParamPacket)
                    ParameterPage.KNOCK -> knock.receive(packet as KnockParamPacket)
                    else -> error("Unexpected page: ${event.page}")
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

    @Test fun sevenPagesCanBeInspectedWithoutNormalizingUnsupportedOrOutOfRangeFields() = runBlocking {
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
            assertEquals(Result.Success, editor.openDump(bytes))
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

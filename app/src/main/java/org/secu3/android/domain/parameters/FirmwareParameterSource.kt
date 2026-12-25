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

import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.secu3.android.domain.firmware.FirmwareEditorSession
import org.secu3.android.domain.firmware.FirmwareEditorSession.Result
import org.secu3.android.domain.firmware.FirmwareParameters
import org.secu3.android.domain.firmware.FirmwareParameters.Field
import org.secu3.android.domain.firmware.FirmwareParameters.Field.*
import org.secu3.android.models.FnName
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.base.OutputPacket
import org.secu3.android.models.packets.base.Secu3Packet.Companion.ADC_DISCRETE
import org.secu3.android.models.packets.base.Secu3Packet.Companion.AFR_MULTIPLIER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.ANGLE_DIVIDER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.APPS_MULT
import org.secu3.android.models.packets.base.Secu3Packet.Companion.ETCPID_MULT
import org.secu3.android.models.packets.base.Secu3Packet.Companion.GAS_DOSE_MULTIPLIER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.LOAD_PHYSICAL_MAGNITUDE_MULTIPLIER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.MAP_MULTIPLIER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.PARINJTIM_DIVIDER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.TEMPERATURE_MULTIPLIER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.TPS_MULTIPLIER
import org.secu3.android.models.packets.base.protocolRoundToInt
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.input.FnNameDatPacket
import org.secu3.android.models.packets.out.params.AccelerationParamPacket
import org.secu3.android.models.packets.out.params.AdcCorrectionsParamPacket
import org.secu3.android.models.packets.out.params.AnglesParamPacket
import org.secu3.android.models.packets.out.params.CarburParamPacket
import org.secu3.android.models.packets.out.params.ChokeControlParPacket
import org.secu3.android.models.packets.out.params.CkpsParamPacket
import org.secu3.android.models.packets.out.params.DbwParamPacket
import org.secu3.android.models.packets.out.params.FunSetParamPacket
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

/** One local draft survives page lifecycles, but can only replace its original editor revision. */
internal class FirmwareParameterSource : ParameterSource {
    private var draft: FirmwareEditorSession.ParameterEdit? = null
    private var activePacket: InputPacket? = null
    private lateinit var send: (ParameterSessionEvent) -> Unit
    private var applying = false

    private fun supported(options: Int?) = ParameterCapabilities(
        firmware = options?.let { FirmwareInfoPacket(options = it) },
        dbwConfirmed = true,
    )

    override val capabilities = MutableStateFlow(supported(null))
    override val currentCapabilities get() = capabilities.value
    override val ready = capabilities.map { it.known }

    override fun start(scope: CoroutineScope, eventHandler: (ParameterSessionEvent) -> Unit) {
        send = eventHandler
    }

    fun open(editor: FirmwareEditorSession): Boolean {
        if (draft != null) return true
        val edit = editor.beginParameters() ?: return false
        draft = edit
        capabilities.value = supported(edit.options)
        return true
    }

    val changed get() = draft?.isCurrent == false
    val cylindersChanged get() = draft?.cylindersChanged == true

    suspend fun apply(): Result {
        val edit = draft ?: return Result.NoImage
        if (applying) return Result.Busy
        applying = true
        try {
            val result = edit.apply()
            if (result == Result.Success) deactivatePage()
            return result
        } finally {
            applying = false
        }
    }

    override fun activatePage(page: ParameterPage) {
        val edit = draft ?: return
        if (applying || !edit.isCurrent || !currentCapabilities.supports(page)) return
        val packet: InputPacket = when (page) {
            ParameterPage.STARTER -> readStarter(edit.fields)
            ParameterPage.ANGLES -> readAngles(edit.fields)
            ParameterPage.IDLING -> readIdling(edit.fields)
            ParameterPage.TEMPERATURE -> readTemperature(edit.fields)
            ParameterPage.FUEL_CUTOFF -> readFuelCutoff(edit.fields)
            ParameterPage.CKPS -> readCkps(edit.fields)
            ParameterPage.KNOCK -> readKnock(edit.fields)
            ParameterPage.FUNCTIONS -> readFunctions(edit.fields)
            ParameterPage.ADC_ERRORS -> readAdc(edit.fields)
            ParameterPage.MISCELLANEOUS -> readMiscellaneous(edit.fields)
            ParameterPage.UNIVERSAL_OUTPUTS -> readUniversalOutputs(edit.fields)
            ParameterPage.CHOKE_CONTROL -> readChoke(edit.fields)
            ParameterPage.GAS_DOSE -> readGasDose(edit.fields)
            ParameterPage.SECURITY -> readSecurity(edit.fields)
            ParameterPage.EL_THROTTLE -> readDbw(edit.fields)
            ParameterPage.FUEL_INJECTION -> readInjection(edit.fields)
            ParameterPage.LAMBDA_CONTROL -> readLambda(edit.fields)
            ParameterPage.ACCELERATION -> readAcceleration(edit.fields)
            ParameterPage.LTFT -> readLtft(edit.fields)
        }
        activePacket = packet
        val result = if (packet is FunSetParamPacket) {
            val names = edit.tableNames + "eeprom_set1"
            val tables = FnNameDatPacket(names.size)
            names.mapIndexedTo(tables.fnNameList) { index, name ->
                FnName(index, if (name.all { it == ' ' }) "<no name>" else name)
            }
            ParameterReadResult.Functions(FunctionParameters(tables, packet))
        } else ParameterReadResult.Packet(packet)
        send(ParameterSessionEvent.PageLoaded(page, result))
    }

    override fun refreshPage(page: ParameterPage) = activatePage(page)

    override fun deactivatePage() {
        activePacket = null
    }

    override fun pause() = deactivatePage()

    override fun closePageSession(preserveWrites: Boolean) {
        deactivatePage()
        send(ParameterSessionEvent.Invalidated)
    }

    private fun activeEdit(packet: InputPacket) =
        draft?.takeIf { !applying && it.isCurrent && packet === activePacket }

    override fun <P> write(parameters: P, kind: ParameterWrite): Boolean where P : InputPacket, P : OutputPacket {
        val edit = activeEdit(parameters) ?: return false
        if (kind != ParameterWrite.Configuration && !(kind == ParameterWrite.Key && parameters is SecurityParamPacket)) return false
        when (parameters) {
            is StarterParamPacket -> writeStarter(edit.fields, parameters)
            is AnglesParamPacket -> writeAngles(edit.fields, parameters)
            is IdlingParamPacket -> writeIdling(edit.fields, parameters)
            is TemperatureParamPacket -> writeTemperature(edit, parameters)
            is CarburParamPacket -> writeFuelCutoff(edit.fields, parameters)
            is CkpsParamPacket -> return writeCkps(edit, parameters)
            is KnockParamPacket -> writeKnock(edit.fields, parameters)
            is FunSetParamPacket -> writeFunctions(edit, parameters)
            is AdcCorrectionsParamPacket -> writeAdc(edit, parameters)
            is MiscellaneousParamPacket -> writeMiscellaneous(edit, parameters)
            is UniOutParamPacket -> writeUniversalOutputs(edit.fields, parameters)
            is ChokeControlParPacket -> writeChoke(edit.fields, parameters)
            is GasDoseParamPacket -> writeGasDose(edit, parameters)
            is SecurityParamPacket -> writeSecurity(edit.fields, parameters)
            is DbwParamPacket -> writeDbw(edit.fields, parameters)
            is InjctrParPacket -> writeInjection(edit, parameters)
            is LambdaParamPacket -> writeLambda(edit.fields, parameters)
            is AccelerationParamPacket -> writeAcceleration(edit.fields, parameters)
            is LtftParamPacket -> writeLtft(edit.fields, parameters)
            else -> return false
        }
        return true
    }

    private fun readStarter(data: FirmwareParameters) = StarterParamPacket(
        starterOff = data.read(STARTER_OFF).toInt(),
        smapAbandon = data.read(SMAP_ABANDON).toInt(),
        crankToRunTime = data.read(INJ_CRANKTORUN_TIME) / 100f,
        injAftstrStroke = data.read(INJ_AFTSTR_STROKES).toInt() * 4,
        injPrimeCold = data.read(INJ_PRIME_COLD) * 3.2f / 1000f,
        injPrimeHot = data.read(INJ_PRIME_HOT) * 3.2f / 1000f,
        injPrimeDelay = data.read(INJ_PRIME_DELAY) / 10f,
        injFloodclearTps = data.read(INJ_FLOODCLEAR_TPS).toFloat() / TPS_MULTIPLIER,
        injAftStrokes1 = data.read(INJ_AFTSTR_STROKES1).toInt() * 4,
        stblStrCnt = data.read(STBL_STR_CNT).toInt(),
        strtFlags = data.read(STRT_FLAGS).toInt(),
        injCrankToRun_time1 = data.read(INJ_CRANKTORUN_TIME1) / 100f,
    )

    private fun writeStarter(data: FirmwareParameters, packet: StarterParamPacket) {
        // Compare against FLASH precision. A neighboring edit must preserve even out-of-range raw values.
        val old = readStarter(data)
        with(packet) {
            if (starterOff != old.starterOff) data.write(STARTER_OFF, starterOff.toLong())
            if (smapAbandon != old.smapAbandon) data.write(SMAP_ABANDON, smapAbandon.toLong())
            if (crankToRunTime != old.crankToRunTime) data.write(INJ_CRANKTORUN_TIME, (crankToRunTime * 100f).protocolRoundToInt().toLong())
            if (injAftstrStroke != old.injAftstrStroke) data.write(INJ_AFTSTR_STROKES, (injAftstrStroke / 4f).protocolRoundToInt().toLong())
            if (injPrimeCold != old.injPrimeCold) data.write(INJ_PRIME_COLD, (injPrimeCold * 1000f / 3.2f).protocolRoundToInt().toLong())
            if (injPrimeHot != old.injPrimeHot) data.write(INJ_PRIME_HOT, (injPrimeHot * 1000f / 3.2f).protocolRoundToInt().toLong())
            if (injPrimeDelay != old.injPrimeDelay) data.write(INJ_PRIME_DELAY, (injPrimeDelay * 10f).protocolRoundToInt().toLong())
            if (injFloodclearTps != old.injFloodclearTps) data.write(INJ_FLOODCLEAR_TPS, (injFloodclearTps * TPS_MULTIPLIER).protocolRoundToInt().toLong())
            if (injAftStrokes1 != old.injAftStrokes1) data.write(INJ_AFTSTR_STROKES1, (injAftStrokes1 / 4f).protocolRoundToInt().toLong())
            if (stblStrCnt != old.stblStrCnt) data.write(STBL_STR_CNT, stblStrCnt.toLong())
            if (strtFlags != old.strtFlags) data.writeBits(STRT_FLAGS, 3, strtFlags and 3)
            if (injCrankToRun_time1 != old.injCrankToRun_time1) {
                data.write(INJ_CRANKTORUN_TIME1, (injCrankToRun_time1 * 100f).protocolRoundToInt().toLong())
            }
        }
    }

    private fun FirmwareParameters.writeRounded(field: Field, raw: Float, index: Int = 0) {
        write(field, raw.protocolRoundToInt().toLong(), index)
    }

    private fun readAngles(data: FirmwareParameters) = AnglesParamPacket(
        maxAngle = data.read(MAX_ANGLE).toFloat() / ANGLE_DIVIDER,
        minAngle = data.read(MIN_ANGLE).toFloat() / ANGLE_DIVIDER,
        angleCorrection = data.read(ANGLE_CORR).toFloat() / ANGLE_DIVIDER,
        angleDecSpeed = data.read(ANGLE_DEC_SPEED).toFloat() / ANGLE_DIVIDER,
        angleIncSpeed = data.read(ANGLE_INC_SPEED).toFloat() / ANGLE_DIVIDER,
        zeroAdvAngle = data.read(ZERO_ADV_ANG).toInt(),
        igntimFlags = data.read(IGNTIM_FLAGS).toInt(),
        shift_ingtim = data.read(SHIFT_IGNTIM).toFloat() / ANGLE_DIVIDER,
    )

    private fun writeAngles(data: FirmwareParameters, packet: AnglesParamPacket) {
        val old = readAngles(data)
        with(packet) {
            if (maxAngle != old.maxAngle) data.writeRounded(MAX_ANGLE, maxAngle * ANGLE_DIVIDER)
            if (minAngle != old.minAngle) data.writeRounded(MIN_ANGLE, minAngle * ANGLE_DIVIDER)
            if (angleCorrection != old.angleCorrection) data.writeRounded(ANGLE_CORR, angleCorrection * ANGLE_DIVIDER)
            if (angleDecSpeed != old.angleDecSpeed) data.writeRounded(ANGLE_DEC_SPEED, angleDecSpeed * ANGLE_DIVIDER)
            if (angleIncSpeed != old.angleIncSpeed) data.writeRounded(ANGLE_INC_SPEED, angleIncSpeed * ANGLE_DIVIDER)
            if (zeroAdvAngle != old.zeroAdvAngle) data.write(ZERO_ADV_ANG, zeroAdvAngle.toLong())
            if (igntimFlags != old.igntimFlags) data.writeBits(IGNTIM_FLAGS, 0x07, igntimFlags and 0x07)
            if (shift_ingtim != old.shift_ingtim) data.writeRounded(SHIFT_IGNTIM, shift_ingtim * ANGLE_DIVIDER)
        }
    }

    private fun readIdling(data: FirmwareParameters) = IdlingParamPacket(
        idlFlags = data.read(IDL_FLAGS).toInt(),
        iFac1 = data.read(IFAC1) / 256f,
        iFac2 = data.read(IFAC2) / 256f,
        minefr = data.read(MINEFR).toInt(),
        idlingRpm = data.read(IDLING_RPM).toInt(),
        idlregMinAngle = data.read(IDLREG_MIN_ANGLE).toFloat() / ANGLE_DIVIDER,
        idlregMaxAngle = data.read(IDLREG_MAX_ANGLE).toFloat() / ANGLE_DIVIDER,
        idlregTurnOnTemp = data.read(IDLREG_TURN_ON_TEMP).toFloat() / TEMPERATURE_MULTIPLIER,
        idlToRunAdd = data.read(IDL_TO_RUN_ADD) / 2f,
        rpmOnRunAdd = data.read(RPM_ON_RUN_ADD).toInt() * 10,
        idlRegP0 = data.read(IDL_REG_P, 0) / 256f,
        idlRegP1 = data.read(IDL_REG_P, 1) / 256f,
        idlRegI0 = data.read(IDL_REG_I, 0) / 256f,
        idlRegI1 = data.read(IDL_REG_I, 1) / 256f,
        coefThrd1 = data.read(IDL_COEF_THRD1) / 128f + 1f,
        coefThrd2 = data.read(IDL_COEF_THRD2) / 128f + 1f,
        integratorRpmLim = data.read(IDL_INTRPM_LIM).toInt() * 10,
        mapValue = data.read(IDL_MAP_VALUE).toFloat() / MAP_MULTIPLIER,
        iacMinPos = data.read(IDL_IACMINPOS) / 2f,
        iacMaxPos = data.read(IDL_IACMAXPOS) / 2f,
        iacRegDb = data.read(IAC_REG_DB).toInt(),
        idlRegD = data.read(IDL_REG_D) / 256f,
        irrKLoad = data.read(IRR_K_LOAD) / 32f,
        irrKRpm = data.read(IRR_K_RPM) / 32f,
        loadIdlThrd = data.read(LOAD_IDL_THRD).toFloat() / LOAD_PHYSICAL_MAGNITUDE_MULTIPLIER,
    )

    private fun writeIdling(data: FirmwareParameters, packet: IdlingParamPacket) {
        val old = readIdling(data)
        with(packet) {
            if (idlFlags != old.idlFlags) data.writeBits(IDL_FLAGS, 0x7f, idlFlags and 0x7f)
            if (iFac1 != old.iFac1) data.writeRounded(IFAC1, iFac1 * 256)
            if (iFac2 != old.iFac2) data.writeRounded(IFAC2, iFac2 * 256)
            if (minefr != old.minefr) data.write(MINEFR, minefr.toLong())
            if (idlingRpm != old.idlingRpm) data.write(IDLING_RPM, idlingRpm.toLong())
            if (idlregMinAngle != old.idlregMinAngle) data.writeRounded(IDLREG_MIN_ANGLE, idlregMinAngle * ANGLE_DIVIDER)
            if (idlregMaxAngle != old.idlregMaxAngle) data.writeRounded(IDLREG_MAX_ANGLE, idlregMaxAngle * ANGLE_DIVIDER)
            if (idlregTurnOnTemp != old.idlregTurnOnTemp) data.writeRounded(IDLREG_TURN_ON_TEMP, idlregTurnOnTemp * TEMPERATURE_MULTIPLIER)
            if (idlToRunAdd != old.idlToRunAdd) data.writeRounded(IDL_TO_RUN_ADD, idlToRunAdd * 2)
            if (rpmOnRunAdd != old.rpmOnRunAdd) data.writeRounded(RPM_ON_RUN_ADD, rpmOnRunAdd / 10f)
            if (idlRegP0 != old.idlRegP0) data.writeRounded(IDL_REG_P, idlRegP0 * 256, 0)
            if (idlRegP1 != old.idlRegP1) data.writeRounded(IDL_REG_P, idlRegP1 * 256, 1)
            if (idlRegI0 != old.idlRegI0) data.writeRounded(IDL_REG_I, idlRegI0 * 256, 0)
            if (idlRegI1 != old.idlRegI1) data.writeRounded(IDL_REG_I, idlRegI1 * 256, 1)
            if (coefThrd1 != old.coefThrd1) data.writeRounded(IDL_COEF_THRD1, (coefThrd1 - 1f) * 128f)
            if (coefThrd2 != old.coefThrd2) data.writeRounded(IDL_COEF_THRD2, (coefThrd2 - 1f) * 128f)
            if (integratorRpmLim != old.integratorRpmLim) data.writeRounded(IDL_INTRPM_LIM, integratorRpmLim / 10f)
            if (mapValue != old.mapValue) data.writeRounded(IDL_MAP_VALUE, mapValue * MAP_MULTIPLIER)
            if (iacMinPos != old.iacMinPos) data.writeRounded(IDL_IACMINPOS, iacMinPos * 2)
            if (iacMaxPos != old.iacMaxPos) data.writeRounded(IDL_IACMAXPOS, iacMaxPos * 2)
            if (iacRegDb != old.iacRegDb) data.write(IAC_REG_DB, iacRegDb.toLong())
            if (idlRegD != old.idlRegD) data.writeRounded(IDL_REG_D, idlRegD * 256)
            if (irrKLoad != old.irrKLoad) data.writeRounded(IRR_K_LOAD, irrKLoad * 32)
            if (irrKRpm != old.irrKRpm) data.writeRounded(IRR_K_RPM, irrKRpm * 32)
            if (loadIdlThrd != old.loadIdlThrd) data.writeRounded(LOAD_IDL_THRD, loadIdlThrd * LOAD_PHYSICAL_MAGNITUDE_MULTIPLIER)
        }
    }

    private fun pwmFrequency(period: Long, zero: Int = 5000): Int =
        if (period == 0L) zero else (524288.0 / period).roundToInt()

    private fun writePwm(edit: FirmwareEditorSession.ParameterEdit, field: Field, frequency: Int, index: Int = 0) {
        // Several periods can represent the same displayed frequency. Undo must recover the original bytes.
        val original = edit.savedValue(field, index)
        val zero = if (field == VENT_PWMFRQ) Int.MAX_VALUE else 5000
        val period = if (frequency == pwmFrequency(original, zero)) original else (524288.0 / frequency).roundToInt().toLong()
        edit.fields.write(field, period, index)
    }

    private fun readTemperature(data: FirmwareParameters) = TemperatureParamPacket(
        tmpFlags = data.read(TMP_FLAGS).toInt(),
        ventOn = data.read(VENT_ON).toFloat() / TEMPERATURE_MULTIPLIER,
        ventOff = data.read(VENT_OFF).toFloat() / TEMPERATURE_MULTIPLIER,
        ventPwmFrq = pwmFrequency(data.read(VENT_PWMFRQ), Int.MAX_VALUE),
        condPvtOn = data.read(COND_PVT_ON) * ADC_DISCRETE,
        condPvtOff = data.read(COND_PVT_OFF) * ADC_DISCRETE,
        condMinRpm = data.read(COND_MIN_RPM).toInt(),
        ventTmr = data.read(VENT_TMR) / 100f,
    )

    private fun writeTemperature(edit: FirmwareEditorSession.ParameterEdit, packet: TemperatureParamPacket) {
        val data = edit.fields
        val old = readTemperature(data)
        with(packet) {
            if (tmpFlags != old.tmpFlags) data.writeBits(TMP_FLAGS, 0x07, tmpFlags and 0x07)
            if (ventOn != old.ventOn) data.writeRounded(VENT_ON, ventOn * TEMPERATURE_MULTIPLIER)
            if (ventOff != old.ventOff) data.writeRounded(VENT_OFF, ventOff * TEMPERATURE_MULTIPLIER)
            if (ventPwmFrq != old.ventPwmFrq) writePwm(edit, VENT_PWMFRQ, ventPwmFrq)
            if (condPvtOn != old.condPvtOn) data.writeRounded(COND_PVT_ON, condPvtOn / ADC_DISCRETE)
            if (condPvtOff != old.condPvtOff) data.writeRounded(COND_PVT_OFF, condPvtOff / ADC_DISCRETE)
            if (condMinRpm != old.condMinRpm) data.write(COND_MIN_RPM, condMinRpm.toLong())
            if (ventTmr != old.ventTmr) data.writeRounded(VENT_TMR, ventTmr * 100)
        }
    }

    private fun readFuelCutoff(data: FirmwareParameters) = CarburParamPacket(
        ieLot = data.read(IE_LOT).toInt(),
        ieHit = data.read(IE_HIT).toInt(),
        carbInvers = data.read(CARB_INVERS).toInt(),
        feOnThresholds = data.read(FE_ON_THRESHOLD).toFloat() / MAP_MULTIPLIER,
        ieLotG = data.read(IE_LOT_G).toInt(),
        ieHitG = data.read(IE_HIT_G).toInt(),
        shutoffDelay = data.read(SHUTOFF_DELAY) / 100f,
        tpsThreshold = data.read(TPS_THRESHOLD).toFloat() / TPS_MULTIPLIER,
        fuelcutMapThrd = data.read(FUELCUT_MAP_THRD).toFloat() / MAP_MULTIPLIER,
        fuelcutCtsThrd = data.read(FUELCUT_CTS_THRD).toFloat() / TEMPERATURE_MULTIPLIER,
        revlimLot = data.read(REVLIM_LOT).toInt(),
        revlimHit = data.read(REVLIM_HIT).toInt(),
        fuelcut_uni = data.read(FUELCUT_UNI).toInt(),
        igncut_uni = data.read(IGNCUT_UNI).toInt(),
    )

    private fun writeFuelCutoff(data: FirmwareParameters, packet: CarburParamPacket) {
        val old = readFuelCutoff(data)
        with(packet) {
            if (ieLot != old.ieLot) data.write(IE_LOT, ieLot.toLong())
            if (ieHit != old.ieHit) data.write(IE_HIT, ieHit.toLong())
            if (carbInvers != old.carbInvers) data.write(CARB_INVERS, carbInvers.toLong())
            if (feOnThresholds != old.feOnThresholds) data.writeRounded(FE_ON_THRESHOLD, feOnThresholds * MAP_MULTIPLIER)
            if (ieLotG != old.ieLotG) data.write(IE_LOT_G, ieLotG.toLong())
            if (ieHitG != old.ieHitG) data.write(IE_HIT_G, ieHitG.toLong())
            if (shutoffDelay != old.shutoffDelay) data.writeRounded(SHUTOFF_DELAY, shutoffDelay * 100)
            if (tpsThreshold != old.tpsThreshold) data.writeRounded(TPS_THRESHOLD, tpsThreshold * TPS_MULTIPLIER)
            if (fuelcutMapThrd != old.fuelcutMapThrd) data.writeRounded(FUELCUT_MAP_THRD, fuelcutMapThrd * MAP_MULTIPLIER)
            if (fuelcutCtsThrd != old.fuelcutCtsThrd) data.writeRounded(FUELCUT_CTS_THRD, fuelcutCtsThrd * TEMPERATURE_MULTIPLIER)
            if (revlimLot != old.revlimLot) data.write(REVLIM_LOT, revlimLot.toLong())
            if (revlimHit != old.revlimHit) data.write(REVLIM_HIT, revlimHit.toLong())
            if (fuelcut_uni != old.fuelcut_uni) data.write(FUELCUT_UNI, fuelcut_uni.toLong())
            if (igncut_uni != old.igncut_uni) data.write(IGNCUT_UNI, igncut_uni.toLong())
        }
    }

    private fun fits(field: Field, raw: Float) =
        raw.isFinite() && raw.protocolRoundToInt().toLong() in field.type.range

    private fun readCkps(data: FirmwareParameters) = CkpsParamPacket(
        ckpsCogsBtdc = data.read(CKPS_COGS_BTDC).toInt(),
        ckpsIgnitCogs = data.read(CKPS_IGNIT_COGS).toInt(),
        ckpsEngineCyl = data.read(CKPS_ENGINE_CYL).toInt(),
        ckpsCogsNum = data.read(CKPS_COGS_NUM).toInt(),
        ckpsMissNum = data.read(CKPS_MISS_NUM).toInt(),
        hallFlags = data.read(HALL_FLAGS).toInt(),
        hallWndWidth = data.read(HALL_WND_WIDTH).toFloat() / ANGLE_DIVIDER,
        hallDegreesBtdc = data.read(HALL_DEGREES_BTDC).toFloat() / ANGLE_DIVIDER,
        mttf = data.read(CKPS_MTTF) / 256f,
    )

    private fun writeCkps(edit: FirmwareEditorSession.ParameterEdit, packet: CkpsParamPacket): Boolean {
        val data = edit.fields
        val old = readCkps(data)
        with(packet) {
            // CKPS accepts arbitrary finite Hall/MTTF inputs and publishes before admission.
            if (!fits(HALL_WND_WIDTH, hallWndWidth * ANGLE_DIVIDER) ||
                !fits(HALL_DEGREES_BTDC, hallDegreesBtdc * ANGLE_DIVIDER) ||
                !fits(CKPS_MTTF, mttf * 256)
            ) {
                activatePage(ParameterPage.CKPS)
                return false
            }
            if (ckpsCogsBtdc != old.ckpsCogsBtdc) data.write(CKPS_COGS_BTDC, ckpsCogsBtdc.toLong())
            if (ckpsIgnitCogs != old.ckpsIgnitCogs) data.write(CKPS_IGNIT_COGS, ckpsIgnitCogs.toLong())
            if (ckpsEngineCyl != old.ckpsEngineCyl) {
                data.write(CKPS_ENGINE_CYL, ckpsEngineCyl.toLong())
                restoreSavedConstants(edit)
            }
            if (ckpsCogsNum != old.ckpsCogsNum) data.write(CKPS_COGS_NUM, ckpsCogsNum.toLong())
            if (ckpsMissNum != old.ckpsMissNum) data.write(CKPS_MISS_NUM, ckpsMissNum.toLong())
            if (hallFlags != old.hallFlags) data.writeBits(HALL_FLAGS, 0x1f, hallFlags and 0x1f)
            if (hallWndWidth != old.hallWndWidth) data.writeRounded(HALL_WND_WIDTH, hallWndWidth * ANGLE_DIVIDER)
            if (hallDegreesBtdc != old.hallDegreesBtdc) data.writeRounded(HALL_DEGREES_BTDC, hallDegreesBtdc * ANGLE_DIVIDER)
            if (mttf != old.mttf) data.writeRounded(CKPS_MTTF, mttf * 256)
        }
        return true
    }

    private fun readKnock(data: FirmwareParameters) = KnockParamPacket(
        useKnockChannel = data.read(KNOCK_USE_KNOCK_CHANNEL).toInt(),
        bpfFrequency = data.read(KNOCK_BPF_FREQUENCY).toInt(),
        kWndBeginAngle = data.read(KNOCK_K_WND_BEGIN_ANGLE).toFloat() / ANGLE_DIVIDER,
        kWndEndAngle = data.read(KNOCK_K_WND_END_ANGLE).toFloat() / ANGLE_DIVIDER,
        intTimeCost = data.read(KNOCK_INT_TIME_CONST).toInt(),
        retardStep = data.read(KNOCK_RETARD_STEP).toFloat() / ANGLE_DIVIDER,
        advanceStep = data.read(KNOCK_ADVANCE_STEP).toFloat() / ANGLE_DIVIDER,
        maxRetard = data.read(KNOCK_MAX_RETARD).toFloat() / ANGLE_DIVIDER,
        threshold = data.read(KNOCK_THRESHOLD) * ADC_DISCRETE,
        recoveryDelay = data.read(KNOCK_RECOVERY_DELAY).toInt(),
        selectedChanels = data.read(KNOCK_SELCH).toInt(),
        knkctlThrd = data.read(KNKCLT_THRD).toFloat() / TEMPERATURE_MULTIPLIER,
    )

    private fun writeKnock(data: FirmwareParameters, packet: KnockParamPacket) {
        val old = readKnock(data)
        with(packet) {
            if (useKnockChannel != old.useKnockChannel) data.write(KNOCK_USE_KNOCK_CHANNEL, useKnockChannel.toLong())
            if (bpfFrequency != old.bpfFrequency) data.write(KNOCK_BPF_FREQUENCY, bpfFrequency.toLong())
            if (kWndBeginAngle != old.kWndBeginAngle) data.writeRounded(KNOCK_K_WND_BEGIN_ANGLE, kWndBeginAngle * ANGLE_DIVIDER)
            if (kWndEndAngle != old.kWndEndAngle) data.writeRounded(KNOCK_K_WND_END_ANGLE, kWndEndAngle * ANGLE_DIVIDER)
            if (intTimeCost != old.intTimeCost) data.write(KNOCK_INT_TIME_CONST, intTimeCost.toLong())
            if (retardStep != old.retardStep) data.writeRounded(KNOCK_RETARD_STEP, retardStep * ANGLE_DIVIDER)
            if (advanceStep != old.advanceStep) data.writeRounded(KNOCK_ADVANCE_STEP, advanceStep * ANGLE_DIVIDER)
            if (maxRetard != old.maxRetard) data.writeRounded(KNOCK_MAX_RETARD, maxRetard * ANGLE_DIVIDER)
            if (threshold != old.threshold) data.writeRounded(KNOCK_THRESHOLD, threshold / ADC_DISCRETE)
            if (recoveryDelay != old.recoveryDelay) data.write(KNOCK_RECOVERY_DELAY, recoveryDelay.toLong())
            if (selectedChanels != old.selectedChanels) data.write(KNOCK_SELCH, selectedChanels.toLong())
            if (knkctlThrd != old.knkctlThrd) data.writeRounded(KNKCLT_THRD, knkctlThrd * TEMPERATURE_MULTIPLIER)
        }
    }

    private fun readFunctions(data: FirmwareParameters) = FunSetParamPacket(
        fnGasoline = data.read(FN_GASOLINE).toInt(),
        fnGas = data.read(FN_GAS).toInt(),
        loadLower = data.read(LOAD_LOWER).toFloat() / MAP_MULTIPLIER,
        loadUpper = data.read(LOAD_UPPER).toFloat() / MAP_MULTIPLIER,
        loadSrcCfg = data.read(LOAD_SRC_CFG).toInt() and 0x0f,
        mapselUni = data.read(MAPSEL_UNI).toInt(),
        barocorrType = data.read(BAROCORR_TYPE).toInt(),
        funcFlags = data.read(FUNC_FLAGS).toInt(),
        ve2MapFunc = data.read(VE2_MAP_FUNC).toInt(),
        gasVUni = data.read(GAS_V_UNI).toInt(),
        ckpsEngineCyl = data.read(CKPS_ENGINE_CYL).toInt(),
        injCylDisp = data.read(INJ_CYL_DISP) / 16384f,
        mafload_const = data.read(MAFLOAD_CONST).toDouble(),
        mapCurveOffset = data.read(MAP_CURVE_OFFSET) * ADC_DISCRETE,
        mapCurveGradient = data.read(MAP_CURVE_GRADIENT) / (MAP_MULTIPLIER * ADC_DISCRETE * 128f),
        map2CurveOffset = data.read(MAP2_CURVE_OFFSET) * ADC_DISCRETE,
        map2CurveGradient = data.read(MAP2_CURVE_GRADIENT) / (MAP_MULTIPLIER * ADC_DISCRETE * 128f),
        tpsCurveOffset = data.read(TPS_CURVE_OFFSET) * ADC_DISCRETE,
        tpsCurveGradient = data.read(TPS_CURVE_GRADIENT) / ((TPS_MULTIPLIER * 2) * ADC_DISCRETE * 128f),
        gpsCurveOffset = data.read(GPS_CURVE_OFFSET) * ADC_DISCRETE,
        gpsCurveGradient = data.read(GPS_CURVE_GRADIENT) / (MAP_MULTIPLIER * ADC_DISCRETE * 128f),
        fpsCurveOffset = data.read(FPS_CURVE_OFFSET) * ADC_DISCRETE,
        fpsCurveGradient = data.read(FPS_CURVE_GRADIENT) / (MAP_MULTIPLIER * ADC_DISCRETE * 128f),
        apps1CurveOffset = data.read(APPS1_CURVE_OFFSET) * ADC_DISCRETE,
        apps1CurveGradient = data.read(APPS1_CURVE_GRADIENT) / ((APPS_MULT * 2) * ADC_DISCRETE * 128f),
    )

    private fun writeFunctions(edit: FirmwareEditorSession.ParameterEdit, packet: FunSetParamPacket) {
        val data = edit.fields
        val old = readFunctions(data)
        with(packet) {
            if (fnGasoline != old.fnGasoline) data.write(FN_GASOLINE, fnGasoline.toLong())
            if (fnGas != old.fnGas) data.write(FN_GAS, fnGas.toLong())
            if (loadLower != old.loadLower) data.writeRounded(LOAD_LOWER, loadLower * MAP_MULTIPLIER)
            if (loadUpper != old.loadUpper) data.writeRounded(LOAD_UPPER, loadUpper * MAP_MULTIPLIER)
            if (loadSrcCfg != old.loadSrcCfg) data.writeBits(LOAD_SRC_CFG, 0x0f, loadSrcCfg)
            if (mapselUni != old.mapselUni) data.write(MAPSEL_UNI, mapselUni.toLong())
            if (barocorrType != old.barocorrType) data.write(BAROCORR_TYPE, barocorrType.toLong())
            if (funcFlags != old.funcFlags) data.writeBits(FUNC_FLAGS, 1, funcFlags and 1)
            if (ve2MapFunc != old.ve2MapFunc) data.write(VE2_MAP_FUNC, ve2MapFunc.toLong())
            if (gasVUni != old.gasVUni) data.write(GAS_V_UNI, gasVUni.toLong())
            val displacement = (injCylDisp * 16384f).protocolRoundToInt().toLong()
            // MAF confirmation can change total displacement without changing the per-cylinder Q14 word.
            if (displacement != data.read(INJ_CYL_DISP) ||
                (edit.cylindersChanged && !currentCapabilities.fuelInjection && mafload_const != old.mafload_const)
            ) {
                data.write(INJ_CYL_DISP, displacement)
                data.writeRounded(MAFLOAD_CONST, mafload_const.toFloat())
                edit.constantCylinders = data.read(CKPS_ENGINE_CYL)
                restoreSavedConstants(edit)
            }
            if (mapCurveOffset != old.mapCurveOffset) data.writeRounded(MAP_CURVE_OFFSET, curveOffsetEncoding(mapCurveOffset))
            if (mapCurveGradient != old.mapCurveGradient) data.writeRounded(MAP_CURVE_GRADIENT, pressureGradientEncoding(mapCurveGradient))
            if (map2CurveOffset != old.map2CurveOffset) data.writeRounded(MAP2_CURVE_OFFSET, curveOffsetEncoding(map2CurveOffset))
            if (map2CurveGradient != old.map2CurveGradient) data.writeRounded(MAP2_CURVE_GRADIENT, pressureGradientEncoding(map2CurveGradient))
            if (tpsCurveOffset != old.tpsCurveOffset) data.writeRounded(TPS_CURVE_OFFSET, curveOffsetEncoding(tpsCurveOffset))
            if (tpsCurveGradient != old.tpsCurveGradient) data.writeRounded(TPS_CURVE_GRADIENT, tpsGradientEncoding(tpsCurveGradient))
            if (gpsCurveOffset != old.gpsCurveOffset) data.writeRounded(GPS_CURVE_OFFSET, curveOffsetEncoding(gpsCurveOffset))
            if (gpsCurveGradient != old.gpsCurveGradient) data.writeRounded(GPS_CURVE_GRADIENT, pressureGradientEncoding(gpsCurveGradient))
            if (fpsCurveOffset != old.fpsCurveOffset) data.writeRounded(FPS_CURVE_OFFSET, curveOffsetEncoding(fpsCurveOffset))
            if (fpsCurveGradient != old.fpsCurveGradient) data.writeRounded(FPS_CURVE_GRADIENT, pressureGradientEncoding(fpsCurveGradient))
            if (apps1CurveOffset != old.apps1CurveOffset) data.writeRounded(APPS1_CURVE_OFFSET, curveOffsetEncoding(apps1CurveOffset))
            if (apps1CurveGradient != old.apps1CurveGradient) data.writeRounded(APPS1_CURVE_GRADIENT, apps1GradientEncoding(apps1CurveGradient))
        }
    }

    private val adcFields = listOf(
        MAP_ADC_FACTOR to MAP_ADC_CORRECTION, UBAT_ADC_FACTOR to UBAT_ADC_CORRECTION,
        TEMP_ADC_FACTOR to TEMP_ADC_CORRECTION, TPS_ADC_FACTOR to TPS_ADC_CORRECTION,
        AI1_ADC_FACTOR to AI1_ADC_CORRECTION, AI2_ADC_FACTOR to AI2_ADC_CORRECTION,
        AI3_ADC_FACTOR to AI3_ADC_CORRECTION, AI4_ADC_FACTOR to AI4_ADC_CORRECTION,
        AI5_ADC_FACTOR to AI5_ADC_CORRECTION, AI6_ADC_FACTOR to AI6_ADC_CORRECTION,
        AI7_ADC_FACTOR to AI7_ADC_CORRECTION, AI8_ADC_FACTOR to AI8_ADC_CORRECTION,
    )

    private fun AdcCorrectionsParamPacket.correction(channel: Int, factor: Float, word: Long, mode: Boolean): Float {
        // Manager guards TPS and the additional inputs even when multiplication is off.
        if (factor == 0f && (mode || channel >= 3)) return 0f
        return decodeCorrection(word.toInt(), if (mode) factor else 1f)
    }

    private fun readAdc(data: FirmwareParameters) = AdcCorrectionsParamPacket(data.read(ADC_FLAGS).toInt()).apply {
        adcFields.forEachIndexed { index, (scale, offset) ->
            val factor = data.read(scale) / 16384f
            setChannel(index, factor, correction(index, factor, data.read(offset), adcCompMode))
        }
    }

    private fun writeAdc(edit: FirmwareEditorSession.ParameterEdit, packet: AdcCorrectionsParamPacket) {
        val data = edit.fields
        val oldMode = data.read(ADC_FLAGS) and 1L != 0L
        val newMode = packet.adcCompMode
        val changedChannel = packet.takeEditedChannel()
        val savedMode = edit.savedValue(ADC_FLAGS) and 1L != 0L
        packet.adcChannels().forEachIndexed { index, (factor, correction) ->
            if (changedChannel >= 0 && index != changedChannel) return@forEachIndexed
            val (scale, offset) = adcFields[index]
            val oldFactor = data.read(scale) / 16384f
            val oldCorrection = packet.correction(index, oldFactor, data.read(offset), oldMode)
            val newFactor = (factor * 16384f).protocolRoundToInt().toLong()
            if (newFactor != data.read(scale)) data.write(scale, newFactor)
            val divisor = if (newMode) factor else 1f
            val previous = if (oldMode) oldFactor else 1f
            val explicitZero = changedChannel == index && newMode && factor == 0f && oldFactor == 0f
            val zeroGuardChanged = index >= 3 && (oldFactor == 0f) != (newFactor == 0L)
            if (divisor == previous && correction == oldCorrection && !explicitZero && !zeroGuardChanged) return@forEachIndexed

            // Restore noncanonical words when a mode or factor change is undone.
            val savedFactor = edit.savedValue(scale)
            val savedOffset = edit.savedValue(offset)
            val original = packet.correction(index, savedFactor / 16384f, savedOffset, savedMode)
            val sameCount = (original / ADC_DISCRETE).protocolRoundToInt() == (correction / ADC_DISCRETE).protocolRoundToInt()
            val word = if (!explicitZero && savedMode == newMode && newFactor == savedFactor && sameCount) {
                savedOffset
            } else {
                packet.encodeCorrection(correction, divisor).toLong()
            }
            data.write(offset, word)
        }
        if (oldMode != newMode) data.writeBits(ADC_FLAGS, 1, packet.adcFlags and 1)
    }

    private fun readMiscellaneous(data: FirmwareParameters) = MiscellaneousParamPacket(
        uartDivisor = data.read(UART_DIVISOR).toInt(),
        uartPeriodTms = data.read(UART_PERIOD_T_MS).toInt() * 10,
        ignCutoff = data.read(IGN_CUTOFF).toInt(),
        ignCutoffThrd = data.read(IGN_CUTOFF_THRD).toInt(),
        hopStartAng = data.read(HOP_START_ANG).toFloat() / ANGLE_DIVIDER,
        hopDuratAng = data.read(HOP_DURAT_ANG).toFloat() / ANGLE_DIVIDER,
        flpmpFlags = data.read(FLPMP_FLAGS).toInt(),
        evapAfbegin = data.read(EVAP_AFBEGIN).toInt() * 32,
        evapAfslope = data.read(EVAP_AFSLOPE) / 1048576f / 32f,
        fpTimeoutStrt = data.read(FP_TIMEOUT_STRT) / 10f,
        pwmFrq0 = pwmFrequency(data.read(PWMFRQ, 0)),
        pwmFrq1 = pwmFrequency(data.read(PWMFRQ, 1)),
        vssPeriodDist = vssPulses(data.read(VSS_PERIOD_DIST)),
    )

    private fun vssPulses(period: Long) = if (period == 0L) 0f else 32768000f / period

    private fun writeMiscellaneous(edit: FirmwareEditorSession.ParameterEdit, packet: MiscellaneousParamPacket) {
        val data = edit.fields
        val old = readMiscellaneous(data)
        with(packet) {
            if (uartDivisor != old.uartDivisor) data.write(UART_DIVISOR, uartDivisor.toLong())
            if (uartPeriodTms != old.uartPeriodTms) data.write(UART_PERIOD_T_MS, uartPeriodTms / 10L)
            if (ignCutoff != old.ignCutoff) data.write(IGN_CUTOFF, ignCutoff.toLong())
            if (ignCutoffThrd != old.ignCutoffThrd) data.write(IGN_CUTOFF_THRD, ignCutoffThrd.toLong())
            if (hopStartAng != old.hopStartAng) data.writeRounded(HOP_START_ANG, hopStartAng * ANGLE_DIVIDER)
            if (hopDuratAng != old.hopDuratAng) data.writeRounded(HOP_DURAT_ANG, hopDuratAng * ANGLE_DIVIDER)
            if (flpmpFlags != old.flpmpFlags) data.writeBits(FLPMP_FLAGS, 7, flpmpFlags and 7)
            if (evapAfbegin != old.evapAfbegin) data.writeRounded(EVAP_AFBEGIN, evapAfbegin / 32f)
            if (evapAfslope != old.evapAfslope) data.writeRounded(EVAP_AFSLOPE, evapAfslope * 1048576f * 32f)
            if (fpTimeoutStrt != old.fpTimeoutStrt) data.writeRounded(FP_TIMEOUT_STRT, fpTimeoutStrt * 10f)
            if (pwmFrq0 != old.pwmFrq0) writePwm(edit, PWMFRQ, pwmFrq0, 0)
            if (pwmFrq1 != old.pwmFrq1) writePwm(edit, PWMFRQ, pwmFrq1, 1)
            if (vssPeriodDist != old.vssPeriodDist) {
                val original = edit.savedValue(VSS_PERIOD_DIST)
                if (vssPeriodDist == vssPulses(original).roundToInt().toFloat()) {
                    data.write(VSS_PERIOD_DIST, original)
                } else data.writeRounded(VSS_PERIOD_DIST, 32768000f / vssPeriodDist)
            }
        }
    }

    private fun readChoke(data: FirmwareParameters) = ChokeControlParPacket(
        smSteps = data.read(SM_STEPS).toInt(),
        rpmIf = data.read(CHOKE_RPM_IF) / 1024f,
        corrTime0 = data.read(CHOKE_CORR_TIME, 0) / 100f,
        corrTime1 = data.read(CHOKE_CORR_TIME, 1) / 100f,
        flags = data.read(CHOKE_FLAGS).toInt(),
        smFreq = data.read(SM_FREQ).toInt(),
        injCrankToRunTime = data.read(INJ_CRANKTORUN_TIME) / 100f,
    )

    private fun writeChoke(data: FirmwareParameters, packet: ChokeControlParPacket) {
        val old = readChoke(data)
        with(packet) {
            if (smSteps != old.smSteps) data.write(SM_STEPS, smSteps.toLong())
            if (rpmIf != old.rpmIf) data.writeRounded(CHOKE_RPM_IF, rpmIf * 1024)
            if (corrTime0 != old.corrTime0) data.writeRounded(CHOKE_CORR_TIME, corrTime0 * 100, 0)
            if (corrTime1 != old.corrTime1) data.writeRounded(CHOKE_CORR_TIME, corrTime1 * 100, 1)
            if (flags != old.flags) data.writeBits(CHOKE_FLAGS, 0x0f, flags and 0x0f)
            if (smFreq != old.smFreq) data.write(SM_FREQ, smFreq.toLong())
            if (injCrankToRunTime != old.injCrankToRunTime) data.writeRounded(INJ_CRANKTORUN_TIME, injCrankToRunTime * 100)
        }
    }

    private fun readGasDose(data: FirmwareParameters) = GasDoseParamPacket(
        steps = data.read(GD_STEPS).toInt(),
        fcClosing = data.read(GD_FC_CLOSING).toFloat() / GAS_DOSE_MULTIPLIER,
        lambdaCorrLimitP = data.read(GD_LAMBDA_CORR_LIMIT_P) * 100f / 512f,
        lambdaCorrLimitM = data.read(GD_LAMBDA_CORR_LIMIT_M) * 100f / 512f,
        lambdaStoichval = data.read(GD_LAMBDA_STOICHVAL).toFloat() / AFR_MULTIPLIER,
        freq = data.read(GD_FREQ).toInt(),
        maxFreqInit = data.read(GD_MAXFREQINIT).toInt(),
    )

    private fun writeGasDose(edit: FirmwareEditorSession.ParameterEdit, packet: GasDoseParamPacket) {
        val data = edit.fields
        val old = readGasDose(data)
        with(packet) {
            if (steps != old.steps) data.write(GD_STEPS, steps.toLong())
            if (fcClosing != old.fcClosing) data.writeRounded(GD_FC_CLOSING, fcClosing * GAS_DOSE_MULTIPLIER)
            if (lambdaCorrLimitP != old.lambdaCorrLimitP) data.writeRounded(GD_LAMBDA_CORR_LIMIT_P, lambdaCorrLimitP * 512f / 100f)
            if (lambdaCorrLimitM != old.lambdaCorrLimitM) data.writeRounded(GD_LAMBDA_CORR_LIMIT_M, lambdaCorrLimitM * 512f / 100f)
            if (lambdaStoichval != old.lambdaStoichval) data.writeRounded(GD_LAMBDA_STOICHVAL, lambdaStoichval * AFR_MULTIPLIER)
            if (freq != old.freq) data.write(GD_FREQ, freq.toLong())
            if (maxFreqInit != old.maxFreqInit) {
                val saved = edit.savedValue(GD_MAXFREQINIT)
                val value = if (maxFreqInit > 0 && saved > 0) saved else maxFreqInit.toLong()
                data.write(GD_MAXFREQINIT, value)
            }
        }
    }

    private fun readInjection(data: FirmwareParameters) = InjctrParPacket(
        flags = data.read(INJ_FLAGS).toInt(),
        config = IntArray(2) { data.read(INJ_CONFIG, it).toInt() },
        flowRate = FloatArray(2) { data.read(INJ_FLOW_RATE, it) / 64f },
        cylDisp = data.read(INJ_CYL_DISP) / 16384f,
        ckpsEngineCyl = data.read(CKPS_ENGINE_CYL).toInt(),
        timing = FloatArray(2) { data.read(INJ_TIMING, it).toFloat() / PARINJTIM_DIVIDER },
        timingCrk = FloatArray(2) { data.read(INJ_TIMING_CRK, it).toFloat() / PARINJTIM_DIVIDER },
        angleSpec = data.read(INJ_ANGLESPEC).toInt(),
        fffConst = data.read(FFF_CONST) / 65536f * 60000f,
        minPw = data.read(INJ_MIN_PW, 0).toInt() or (data.read(INJ_MIN_PW, 1).toInt() shl 8),
        injMaxPw = FloatArray(2) { data.read(INJ_MAX_PW, it) * (3.2f / 1000f) },
        injPwDecSpeed = data.read(INJPW_DEC_SPEED) * (3.2f / 1000f),
        injPwIncSpeed = data.read(INJPW_INC_SPEED) * (3.2f / 1000f),
    )

    // The last input restored may be on CKPS, Functions or either injection bank.
    private fun restoreSavedConstants(edit: FirmwareEditorSession.ParameterEdit) {
        val data = edit.fields
        if (data.read(CKPS_ENGINE_CYL) != edit.savedConstantCylinders) return
        val savedGeometry = data.read(INJ_CYL_DISP) == edit.savedValue(INJ_CYL_DISP)
        fun savedBank(bank: Int) = data.read(INJ_FLOW_RATE, bank) == edit.savedValue(INJ_FLOW_RATE, bank) &&
            data.read(INJ_CONFIG, bank) == edit.savedValue(INJ_CONFIG, bank)
        // Until the next calculation the constants must still describe a single cylinder count.
        if (edit.cylindersChanged && (!savedGeometry || currentCapabilities.fuelInjection && !(0..1).all(::savedBank))) return
        edit.constantCylinders = edit.savedConstantCylinders
        if (savedGeometry) data.write(MAFLOAD_CONST, edit.savedValue(MAFLOAD_CONST))
        if (!currentCapabilities.fuelInjection) return
        repeat(2) { bank ->
            if (savedBank(bank)) {
                data.write(INJ_MAF_CONST, edit.savedValue(INJ_MAF_CONST, bank), bank)
                if (savedGeometry) data.write(INJ_SD_IGL_CONST, edit.savedValue(INJ_SD_IGL_CONST, bank), bank)
            }
        }
    }

    fun writeAfterCylinderChange(packet: InjctrParPacket, calculatedBanks: BooleanArray): Boolean {
        val edit = activeEdit(packet) ?: return false
        writeInjection(edit, packet, calculatedBanks)
        return true
    }

    private fun writeInjection(
        edit: FirmwareEditorSession.ParameterEdit, packet: InjctrParPacket, calculatedBanks: BooleanArray? = null,
    ) {
        val data = edit.fields
        val old = readInjection(data)
        with(packet) {
            val displacement = (cylDisp * 16384f).protocolRoundToInt().toLong()
            val displacementChanged = displacement != data.read(INJ_CYL_DISP)
            if (displacementChanged || calculatedBanks != null) {
                data.write(INJ_CYL_DISP, displacement)
                data.write(MAFLOAD_CONST, mafloadConst.toLong())
                edit.constantCylinders = data.read(CKPS_ENGINE_CYL)
            }
            data.writeBits(INJ_FLAGS, 0x7f, flags and 0x7f)
            repeat(2) { bank ->
                val flow = (flowRate[bank] * 64f).protocolRoundToInt().toLong()
                val cfg = config[bank].toLong()
                val bankChanged = flow != data.read(INJ_FLOW_RATE, bank) || cfg != data.read(INJ_CONFIG, bank)
                val recalculate = bankChanged || calculatedBanks?.get(bank) == true
                if (recalculate || displacementChanged) data.write(INJ_SD_IGL_CONST, sdIglConst[bank].toLong(), bank)
                if (recalculate) {
                    data.write(INJ_CONFIG, cfg, bank)
                    data.write(INJ_FLOW_RATE, flow, bank)
                    data.write(INJ_MAF_CONST, injMafConst[bank].toLong(), bank)
                }
                if (timing[bank] != old.timing[bank]) data.writeRounded(INJ_TIMING, timing[bank] * PARINJTIM_DIVIDER, bank)
                if (timingCrk[bank] != old.timingCrk[bank]) data.writeRounded(INJ_TIMING_CRK, timingCrk[bank] * PARINJTIM_DIVIDER, bank)
                if (injMaxPw[bank] != old.injMaxPw[bank]) data.writeRounded(INJ_MAX_PW, injMaxPw[bank] * (1000f / 3.2f), bank)
                val shift = 8 * bank
                val width = (minPw shr shift) and 255
                if (width != ((old.minPw shr shift) and 255)) data.write(INJ_MIN_PW, width.toLong(), bank)
            }
            if (calculatedBanks != null || displacementChanged || !config.contentEquals(old.config) || !flowRate.contentEquals(old.flowRate)) {
                restoreSavedConstants(edit)
            }
            if (angleSpec != old.angleSpec) data.write(INJ_ANGLESPEC, angleSpec.toLong())
            if (fffConst != old.fffConst) data.writeRounded(FFF_CONST, fffConst / 60000f * 65536f)
            if (injPwDecSpeed != old.injPwDecSpeed) data.writeRounded(INJPW_DEC_SPEED, injPwDecSpeed * (1000f / 3.2f))
            if (injPwIncSpeed != old.injPwIncSpeed) data.writeRounded(INJPW_INC_SPEED, injPwIncSpeed * (1000f / 3.2f))
        }
    }

    private fun readLambda(data: FirmwareParameters) = LambdaParamPacket(
        strPerStp = data.read(INJ_LAMBDA_STR_PER_STP).toInt(),
        stepSizeP = data.read(INJ_LAMBDA_STEP_SIZE_P) * 100f / 512f,
        stepSizeM = data.read(INJ_LAMBDA_STEP_SIZE_M) * 100f / 512f,
        corrLimitP = data.read(INJ_LAMBDA_CORR_LIMIT_P) * 100f / 512f,
        corrLimitM = data.read(INJ_LAMBDA_CORR_LIMIT_M) * 100f / 512f,
        swtPoint = data.read(INJ_LAMBDA_SWT_POINT) * ADC_DISCRETE,
        tempThrd = data.read(INJ_LAMBDA_TEMP_THRD).toFloat() / TEMPERATURE_MULTIPLIER,
        rpmThrd = data.read(INJ_LAMBDA_RPM_THRD).toInt(),
        activDelay = data.read(INJ_LAMBDA_ACTIV_DELAY).toInt(),
        deadBand = data.read(INJ_LAMBDA_DEAD_BAND) * ADC_DISCRETE,
        senstype = data.read(INJ_LAMBDA_SENSTYPE).toInt(),
        msPerStp = data.read(INJ_LAMBDA_MS_PER_STP).toInt() * 10,
        flags = data.read(INJ_LAMBDA_FLAGS).toInt(),
        gdStoichval = data.read(GD_LAMBDA_STOICHVAL).toFloat() / AFR_MULTIPLIER,
        heatingTime0 = data.read(EH_HEATING_TIME, 0).toInt(),
        heatingTime1 = data.read(EH_HEATING_TIME, 1).toInt(),
        temperThrd = data.read(EH_TEMPER_THRD).toInt(),
        heatingAct = data.read(EH_HEATING_ACT) / 100f,
        aflowThrd = data.read(EH_AFLOW_THRD) * 32f,
        lambdaSelectedChanel = data.read(LAMBDA_SELCH).toInt(),
    )

    private fun writeLambda(data: FirmwareParameters, packet: LambdaParamPacket) {
        val old = readLambda(data)
        with(packet) {
            if (strPerStp != old.strPerStp) data.write(INJ_LAMBDA_STR_PER_STP, strPerStp.toLong())
            if (stepSizeP != old.stepSizeP) data.writeRounded(INJ_LAMBDA_STEP_SIZE_P, stepSizeP * 512f / 100f)
            if (stepSizeM != old.stepSizeM) data.writeRounded(INJ_LAMBDA_STEP_SIZE_M, stepSizeM * 512f / 100f)
            if (corrLimitP != old.corrLimitP) data.writeRounded(INJ_LAMBDA_CORR_LIMIT_P, corrLimitP * 512f / 100f)
            if (corrLimitM != old.corrLimitM) data.writeRounded(INJ_LAMBDA_CORR_LIMIT_M, corrLimitM * 512f / 100f)
            if (swtPoint != old.swtPoint) data.writeRounded(INJ_LAMBDA_SWT_POINT, swtPoint / ADC_DISCRETE)
            if (tempThrd != old.tempThrd) data.writeRounded(INJ_LAMBDA_TEMP_THRD, tempThrd * TEMPERATURE_MULTIPLIER)
            if (rpmThrd != old.rpmThrd) data.write(INJ_LAMBDA_RPM_THRD, rpmThrd.toLong())
            if (activDelay != old.activDelay) data.write(INJ_LAMBDA_ACTIV_DELAY, activDelay.toLong())
            if (deadBand != old.deadBand) data.writeRounded(INJ_LAMBDA_DEAD_BAND, deadBand / ADC_DISCRETE)
            if (senstype != old.senstype) data.write(INJ_LAMBDA_SENSTYPE, senstype.toLong())
            if (msPerStp != old.msPerStp) data.write(INJ_LAMBDA_MS_PER_STP, (msPerStp / 10).toLong())
            if (flags != old.flags) data.writeBits(INJ_LAMBDA_FLAGS, 0x0f, flags and 0x0f)
            if (gdStoichval != old.gdStoichval) data.writeRounded(GD_LAMBDA_STOICHVAL, gdStoichval * AFR_MULTIPLIER)
            if (heatingTime0 != old.heatingTime0) data.write(EH_HEATING_TIME, heatingTime0.toLong(), 0)
            if (heatingTime1 != old.heatingTime1) data.write(EH_HEATING_TIME, heatingTime1.toLong(), 1)
            if (temperThrd != old.temperThrd) data.write(EH_TEMPER_THRD, temperThrd.toLong())
            if (heatingAct != old.heatingAct) data.writeRounded(EH_HEATING_ACT, heatingAct * 100f)
            if (aflowThrd != old.aflowThrd) data.writeRounded(EH_AFLOW_THRD, aflowThrd / 32f)
            if (lambdaSelectedChanel != old.lambdaSelectedChanel) data.write(LAMBDA_SELCH, lambdaSelectedChanel.toLong())
        }
    }

    private fun readAcceleration(data: FirmwareParameters) = AccelerationParamPacket(
        injAeTpsdotThrd = data.read(INJ_AE_TPSDOT_THRD).toInt(),
        injAeColdaccMult = (data.read(INJ_AE_COLDACC_MULT) + 128f) / 128f * 100f,
        injAeDecayTime = data.read(INJ_AE_DECAY_TIME).toInt(),
        injAeType = data.read(INJ_AE_TYPE).toInt(),
        injAeTime = data.read(INJ_AE_TIME).toInt(),
        injAeBallance = data.read(INJ_AE_BALLANCE) / 2.56f,
        injAeMapdotThrd = data.read(INJ_AE_MAPDOT_THRD).toInt(),
        injXtauSThrd = -data.read(INJ_XTAU_S_THRD).toFloat(),
        injXtauFThrd = -data.read(INJ_XTAU_F_THRD).toFloat(),
        wallwetModel = data.read(WALLWET_MODEL).toInt(),
    )

    private fun writeAcceleration(data: FirmwareParameters, packet: AccelerationParamPacket) {
        val old = readAcceleration(data)
        with(packet) {
            if (injAeTpsdotThrd != old.injAeTpsdotThrd) data.write(INJ_AE_TPSDOT_THRD, injAeTpsdotThrd.toLong())
            if (injAeColdaccMult != old.injAeColdaccMult) data.writeRounded(INJ_AE_COLDACC_MULT, (injAeColdaccMult / 100f - 1f) * 128f)
            if (injAeDecayTime != old.injAeDecayTime) data.write(INJ_AE_DECAY_TIME, injAeDecayTime.toLong())
            if (injAeType != old.injAeType) data.write(INJ_AE_TYPE, injAeType.toLong())
            if (injAeTime != old.injAeTime) data.write(INJ_AE_TIME, injAeTime.toLong())
            if (injAeBallance != old.injAeBallance) data.write(INJ_AE_BALLANCE, (injAeBallance * 2.56f).protocolRoundToInt().coerceAtMost(255).toLong())
            if (injAeMapdotThrd != old.injAeMapdotThrd) data.write(INJ_AE_MAPDOT_THRD, injAeMapdotThrd.toLong())
            if (injXtauSThrd != old.injXtauSThrd) data.writeRounded(INJ_XTAU_S_THRD, -injXtauSThrd)
            if (injXtauFThrd != old.injXtauFThrd) data.writeRounded(INJ_XTAU_F_THRD, -injXtauFThrd)
            if (wallwetModel != old.wallwetModel) data.write(WALLWET_MODEL, wallwetModel.toLong())
        }
    }

    private fun readLtft(data: FirmwareParameters) = LtftParamPacket(
        mode = data.read(LTFT_MODE).toInt(),
        learnClt = data.read(LTFT_LEARN_CLT).toFloat() / TEMPERATURE_MULTIPLIER,
        learnCltUp = data.read(LTFT_LEARN_CLT_UP).toFloat() / TEMPERATURE_MULTIPLIER,
        learnIatUp = data.read(LTFT_LEARN_IAT_UP).toFloat() / TEMPERATURE_MULTIPLIER,
        learnGrad = data.read(LTFT_LEARN_GRAD) / 256f,
        learnGpa = data.read(LTFT_LEARN_GPA).toFloat() / MAP_MULTIPLIER,
        learnGpd = data.read(LTFT_LEARN_GPD).toFloat() / MAP_MULTIPLIER,
        min = data.read(LTFT_MIN) / (512f / 100f),
        max = data.read(LTFT_MAX) / (512f / 100f),
        learnRpm0 = data.read(LTFT_LEARN_RPM, 0).toInt(),
        learnRpm1 = data.read(LTFT_LEARN_RPM, 1).toInt(),
        learnLoad0 = data.read(LTFT_LEARN_LOAD, 0).toFloat() / MAP_MULTIPLIER,
        learnLoad1 = data.read(LTFT_LEARN_LOAD, 1).toFloat() / MAP_MULTIPLIER,
        deadBand0 = data.read(LTFT_DEAD_BAND, 0) / 512f * 100f,
        deadBand1 = data.read(LTFT_DEAD_BAND, 1) / 512f * 100f,
    )

    private fun writeLtft(data: FirmwareParameters, packet: LtftParamPacket) {
        val old = readLtft(data)
        with(packet) {
            if (mode != old.mode) data.write(LTFT_MODE, mode.toLong())
            if (learnClt != old.learnClt) data.writeRounded(LTFT_LEARN_CLT, learnClt * TEMPERATURE_MULTIPLIER)
            if (learnCltUp != old.learnCltUp) data.writeRounded(LTFT_LEARN_CLT_UP, learnCltUp * TEMPERATURE_MULTIPLIER)
            if (learnIatUp != old.learnIatUp) data.writeRounded(LTFT_LEARN_IAT_UP, learnIatUp * TEMPERATURE_MULTIPLIER)
            if (learnGrad != old.learnGrad) data.writeRounded(LTFT_LEARN_GRAD, learnGrad * 256f)
            if (learnGpa != old.learnGpa) data.writeRounded(LTFT_LEARN_GPA, learnGpa * MAP_MULTIPLIER)
            if (learnGpd != old.learnGpd) data.writeRounded(LTFT_LEARN_GPD, learnGpd * MAP_MULTIPLIER)
            if (min != old.min) data.writeRounded(LTFT_MIN, min / (100f / 512f))
            if (max != old.max) data.writeRounded(LTFT_MAX, max / (100f / 512f))
            if (learnRpm0 != old.learnRpm0) data.write(LTFT_LEARN_RPM, learnRpm0.toLong(), 0)
            if (learnRpm1 != old.learnRpm1) data.write(LTFT_LEARN_RPM, learnRpm1.toLong(), 1)
            if (learnLoad0 != old.learnLoad0) data.writeRounded(LTFT_LEARN_LOAD, learnLoad0 * MAP_MULTIPLIER, 0)
            if (learnLoad1 != old.learnLoad1) data.writeRounded(LTFT_LEARN_LOAD, learnLoad1 * MAP_MULTIPLIER, 1)
            if (deadBand0 != old.deadBand0) data.writeRounded(LTFT_DEAD_BAND, deadBand0 / 100f * 512f, 0)
            if (deadBand1 != old.deadBand1) data.writeRounded(LTFT_DEAD_BAND, deadBand1 / 100f * 512f, 1)
        }
    }

    private fun readSecurity(data: FirmwareParameters) = SecurityParamPacket(
        btFlags = data.read(BT_FLAGS).toInt(),
        iButton0 = List(IBTN_KEY_1.count) { data.read(IBTN_KEY_1, it).toInt() },
        iButton1 = List(IBTN_KEY_2.count) { data.read(IBTN_KEY_2, it).toInt() },
        btType = data.read(BT_TYPE).toInt(),
    )

    private fun writeSecurity(data: FirmwareParameters, packet: SecurityParamPacket) {
        val old = readSecurity(data)
        with(packet) {
            if (btFlags != old.btFlags) data.writeBits(BT_FLAGS, 0x1d, btFlags and 0x1d)
            if (btType != old.btType) data.write(BT_TYPE, btType.toLong())
            if (iButton0 != old.iButton0) iButton0.forEachIndexed { i, byte -> data.write(IBTN_KEY_1, byte.toLong(), i) }
            if (iButton1 != old.iButton1) iButton1.forEachIndexed { i, byte -> data.write(IBTN_KEY_2, byte.toLong(), i) }
        }
    }

    private fun readDbw(data: FirmwareParameters) = DbwParamPacket(
        etc_p = data.read(ETC_P).toFloat() / ETCPID_MULT,
        etc_i = data.read(ETC_I).toFloat() / ETCPID_MULT,
        etc_d = data.read(ETC_D).toFloat() / ETCPID_MULT,
        etc_nmax_duty = data.read(ETC_NMAX_DUTY) / 2f,
        etc_pmax_duty = data.read(ETC_PMAX_DUTY) / 2f,
        pid_period = data.read(ETC_PID_PERIOD) / 100f,
        frictorq_open = data.read(ETC_FRICTORQ_OP) / 16f,
        frictorq_close = data.read(ETC_FRICTORQ_CL) / 16f,
        frictorq_thrd = data.read(ETC_FRICTORQ_THRD).toFloat(),
        frictorq_idleadd_max = data.read(ETC_IDLEADD_MAX).toFloat() / TPS_MULTIPLIER,
    )

    private fun writeDbw(data: FirmwareParameters, packet: DbwParamPacket) {
        val old = readDbw(data)
        with(packet) {
            if (etc_p != old.etc_p) data.writeRounded(ETC_P, etc_p * ETCPID_MULT)
            if (etc_i != old.etc_i) data.writeRounded(ETC_I, etc_i * ETCPID_MULT)
            if (etc_d != old.etc_d) data.writeRounded(ETC_D, etc_d * ETCPID_MULT)
            if (etc_nmax_duty != old.etc_nmax_duty) data.writeRounded(ETC_NMAX_DUTY, etc_nmax_duty * 2)
            if (etc_pmax_duty != old.etc_pmax_duty) data.writeRounded(ETC_PMAX_DUTY, etc_pmax_duty * 2)
            if (pid_period != old.pid_period) data.writeRounded(ETC_PID_PERIOD, pid_period * 100)
            if (frictorq_open != old.frictorq_open) data.writeRounded(ETC_FRICTORQ_OP, frictorq_open * 16)
            if (frictorq_close != old.frictorq_close) data.writeRounded(ETC_FRICTORQ_CL, frictorq_close * 16)
            if (frictorq_thrd != old.frictorq_thrd) data.writeRounded(ETC_FRICTORQ_THRD, frictorq_thrd)
            if (frictorq_idleadd_max != old.frictorq_idleadd_max) data.writeRounded(ETC_IDLEADD_MAX, frictorq_idleadd_max * TPS_MULTIPLIER)
        }
    }

    // The packet checkpoint uses seven raw integers per output, followed by the paired logic code.
    private val outputFields = listOf(
        UNI_FLAGS, UNI_CONDITION1, UNI_CONDITION2, UNI_ON_THRD_1, UNI_OFF_THRD_1, UNI_ON_THRD_2, UNI_OFF_THRD_2,
    )

    private fun readUniversalOutputs(data: FirmwareParameters) = UniOutParamPacket().apply {
        val words = IntArray(UniOutParamPacket.UNI_OUTPUT_NUM * outputFields.size + 1)
        repeat(UniOutParamPacket.UNI_OUTPUT_NUM) { output ->
            outputFields.forEachIndexed { index, field ->
                words[output * outputFields.size + index] = data.read(field, output).toInt()
            }
        }
        words[words.lastIndex] = data.read(UNIOUT_12LF).toInt()
        loadFlashFields(words)
    }

    private fun writeUniversalOutputs(data: FirmwareParameters, packet: UniOutParamPacket) {
        val words = packet.checkpointRawFields()
        repeat(UniOutParamPacket.UNI_OUTPUT_NUM) { output ->
            outputFields.forEachIndexed { index, field ->
                val value = (words[output * outputFields.size + index] and 0xffff).toLong()
                if (value != data.read(field, output)) data.write(field, value, output)
            }
        }
        if (packet.logicFunction_1_2.toLong() != data.read(UNIOUT_12LF)) {
            data.write(UNIOUT_12LF, packet.logicFunction_1_2.toLong())
        }
    }
}

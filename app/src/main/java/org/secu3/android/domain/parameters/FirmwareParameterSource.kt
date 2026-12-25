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
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.base.OutputPacket
import org.secu3.android.models.packets.base.Secu3Packet.Companion.ADC_DISCRETE
import org.secu3.android.models.packets.base.Secu3Packet.Companion.ANGLE_DIVIDER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.LOAD_PHYSICAL_MAGNITUDE_MULTIPLIER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.MAP_MULTIPLIER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.TEMPERATURE_MULTIPLIER
import org.secu3.android.models.packets.base.Secu3Packet.Companion.TPS_MULTIPLIER
import org.secu3.android.models.packets.base.protocolRoundToInt
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.out.params.AnglesParamPacket
import org.secu3.android.models.packets.out.params.CarburParamPacket
import org.secu3.android.models.packets.out.params.CkpsParamPacket
import org.secu3.android.models.packets.out.params.IdlingParamPacket
import org.secu3.android.models.packets.out.params.KnockParamPacket
import org.secu3.android.models.packets.out.params.StarterParamPacket
import org.secu3.android.models.packets.out.params.TemperatureParamPacket

/** One local draft survives page lifecycles, but can only replace its original editor revision. */
internal class FirmwareParameterSource : ParameterSource {
    private var draft: FirmwareEditorSession.ParameterEdit? = null
    private var activePacket: InputPacket? = null
    private lateinit var send: (ParameterSessionEvent) -> Unit
    private var applying = false

    private fun supported(options: Int?) = ParameterCapabilities(
        firmware = options?.let { FirmwareInfoPacket(options = it) },
        dbwConfirmed = true,
        availablePages = setOf(
            ParameterPage.STARTER, ParameterPage.ANGLES, ParameterPage.IDLING, ParameterPage.TEMPERATURE,
            ParameterPage.FUEL_CUTOFF, ParameterPage.CKPS, ParameterPage.KNOCK,
        ),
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
            else -> return
        }
        activePacket = packet
        send(ParameterSessionEvent.PageLoaded(page, ParameterReadResult.Packet(packet)))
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

    override fun <P> write(parameters: P, kind: ParameterWrite): Boolean where P : InputPacket, P : OutputPacket {
        val edit = draft ?: return false
        if (applying || !edit.isCurrent || kind != ParameterWrite.Configuration) return false
        if (parameters !== activePacket) return false
        when (parameters) {
            is StarterParamPacket -> writeStarter(edit.fields, parameters)
            is AnglesParamPacket -> writeAngles(edit.fields, parameters)
            is IdlingParamPacket -> writeIdling(edit.fields, parameters)
            is TemperatureParamPacket -> writeTemperature(edit, parameters)
            is CarburParamPacket -> writeFuelCutoff(edit.fields, parameters)
            is CkpsParamPacket -> return writeCkps(edit.fields, parameters)
            is KnockParamPacket -> writeKnock(edit.fields, parameters)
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

    private fun fanFrequency(period: Long): Int =
        if (period == 0L) Int.MAX_VALUE else (524288.0 / period).roundToInt()

    private fun readTemperature(data: FirmwareParameters) = TemperatureParamPacket(
        tmpFlags = data.read(TMP_FLAGS).toInt(),
        ventOn = data.read(VENT_ON).toFloat() / TEMPERATURE_MULTIPLIER,
        ventOff = data.read(VENT_OFF).toFloat() / TEMPERATURE_MULTIPLIER,
        ventPwmFrq = fanFrequency(data.read(VENT_PWMFRQ)),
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
            if (ventPwmFrq != old.ventPwmFrq) {
                // Several periods can represent the same displayed frequency. Undo must recover the original bytes.
                val original = edit.savedValue(VENT_PWMFRQ)
                val period = if (ventPwmFrq == fanFrequency(original)) {
                    original
                } else {
                    (524288.0 / ventPwmFrq).roundToInt().toLong()
                }
                data.write(VENT_PWMFRQ, period)
            }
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

    private fun writeCkps(data: FirmwareParameters, packet: CkpsParamPacket): Boolean {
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
            if (ckpsEngineCyl != old.ckpsEngineCyl) data.write(CKPS_ENGINE_CYL, ckpsEngineCyl.toLong())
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
}

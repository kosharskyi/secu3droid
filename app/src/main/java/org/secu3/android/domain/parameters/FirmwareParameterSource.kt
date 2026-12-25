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
import kotlinx.coroutines.flow.map
import org.secu3.android.domain.firmware.FirmwareEditorSession
import org.secu3.android.domain.firmware.FirmwareEditorSession.Result
import org.secu3.android.domain.firmware.FirmwareParameters
import org.secu3.android.domain.firmware.FirmwareParameters.Field.*
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.base.OutputPacket
import org.secu3.android.models.packets.base.Secu3Packet.Companion.TPS_MULTIPLIER
import org.secu3.android.models.packets.base.protocolRoundToInt
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.out.params.StarterParamPacket

/** One local draft survives page lifecycles, but can only replace its original editor revision. */
internal class FirmwareParameterSource : ParameterSource {
    private var draft: FirmwareEditorSession.ParameterEdit? = null
    private var starter: StarterParamPacket? = null
    private lateinit var send: (ParameterSessionEvent) -> Unit
    private var applying = false

    private fun supported(options: Int?) = ParameterCapabilities(
        firmware = options?.let { FirmwareInfoPacket(options = it) },
        dbwConfirmed = true,
        availablePages = setOf(ParameterPage.STARTER),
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
        val packet = readStarter(edit.fields)
        starter = packet
        send(ParameterSessionEvent.PageLoaded(page, ParameterReadResult.Packet(packet)))
    }

    override fun refreshPage(page: ParameterPage) = activatePage(page)

    override fun deactivatePage() {
        starter = null
    }

    override fun pause() = deactivatePage()

    override fun closePageSession(preserveWrites: Boolean) {
        deactivatePage()
        send(ParameterSessionEvent.Invalidated)
    }

    override fun <P> write(parameters: P, kind: ParameterWrite): Boolean where P : InputPacket, P : OutputPacket {
        val edit = draft ?: return false
        if (applying || !edit.isCurrent || kind != ParameterWrite.Configuration) return false
        if (parameters !is StarterParamPacket || parameters !== starter) return false
        writeStarter(edit.fields, parameters)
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
}

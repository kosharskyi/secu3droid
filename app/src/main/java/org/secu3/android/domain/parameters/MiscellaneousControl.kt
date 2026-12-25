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

import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.secu3.android.models.packets.base.protocolRoundToInt
import org.secu3.android.models.packets.out.params.MiscellaneousParamPacket
import org.secu3.android.models.packets.out.params.MiscellaneousParamPacket.Companion.MIN_EVAP_AIRFLOW_DELTA
import kotlin.math.abs
import kotlin.math.roundToInt
import javax.inject.Inject

data class MiscellaneousValues(
    val baudDivisor: Int,
    val period: Int,
    val ignitionCutoff: Boolean,
    val cutoff: Int,
    val start: Float,
    val duration: Float,
    val pumpOffOnGas: Boolean,
    val injectorsOffOnGas: Boolean,
    val injectorsOffOnPetrol: Boolean,
    val begin: Int,
    val end: Int,
    val timeout: Float,
    val pwm0: Int,
    val pwm1: Int,
    val vss: Float,
    val hasValidationError: Boolean,
)

/** Owns Miscellaneous edits, firmware checks and validation. */
@ViewModelScoped
class MiscellaneousControl @Inject constructor(private val source: ParameterSource) {

    private val mutableValues = MutableStateFlow<MiscellaneousValues?>(null)
    val values: StateFlow<MiscellaneousValues?> = mutableValues.asStateFlow()
    private var packet: MiscellaneousParamPacket? = null

    fun reset() {
        packet = null
        mutableValues.value = null
    }

    fun receive(received: MiscellaneousParamPacket) {
        packet = received
        publishValues()
    }

    fun selectBaudDivisor(code: Int): Boolean {
        if (code !in BAUD_RATES) return false
        return edit { it.uartDivisor = code }
    }

    fun editPeriod(value: Int) = edit { packet ->
        require(value in PERIOD_MIN..PERIOD_MAX)
        packet.uartPeriodTms = value
    }

    fun editCutoff(value: Int): Boolean {
        if (packet?.ignCutoff?.let { it <= 0 } != false) return false
        return edit { packet ->
            require(value in CUTOFF_MIN..CUTOFF_MAX)
            packet.ignCutoffThrd = value
        }
    }

    fun editStart(value: Int) = edit(allowInvalidEvap = false, capability = { it.hallOutput }) { packet ->
        require(value in START_MIN..START_MAX)
        packet.hopStartAng = value.toFloat()
    }

    fun editDuration(value: Int) = edit(capability = { it.hallOutput }) { packet ->
        require(value in DURATION_MIN..DURATION_MAX)
        packet.hopDuratAng = value.toFloat()
    }

    fun editEvapBegin(value: Int) = edit(
        allowInvalidEvap = true,
        capability = { it.nonSecu3TFuelInjection },
    ) { packet ->
        require(value in EVAP_BEGIN_RANGE)
        val end = packet.evapAfEnd.coerceIn(value + MIN_EVAP_AIRFLOW_DELTA, EVAP_MAX)
        applyEvapPair(packet, value, end)
    }

    fun editEvapEnd(value: Int) = edit(
        allowInvalidEvap = true,
        capability = { it.nonSecu3TFuelInjection },
    ) { packet ->
        require(value in EVAP_END_RANGE)
        val begin = packet.evapAfbegin.coerceIn(EVAP_MIN, value - MIN_EVAP_AIRFLOW_DELTA)
        applyEvapPair(packet, begin, value)
    }

    fun editTimeout(value: Float) = edit { packet ->
        require(value.isFinite() && value in TIMEOUT_MIN..TIMEOUT_MAX)
        packet.fpTimeoutStrt = value
    }

    fun editPwm0(value: Int) = edit { packet ->
        require(value in PWM_MIN..PWM_MAX)
        packet.pwmFrq0 = value
    }

    fun editPwm1(value: Int) = edit { packet ->
        require(value in PWM_MIN..PWM_MAX)
        packet.pwmFrq1 = value
    }

    // At 500 pulses/km the reciprocal reaches 65536, one count beyond the FLASH word.
    val vssRange = (if (source.ecu == null) 501 else VSS_MIN)..VSS_MAX

    fun editVss(value: Int): Boolean {
        if (source.ecu == null && value !in vssRange) return false
        return edit {
            require(value in vssRange)
            it.vssPeriodDist = value.toFloat()
        }
    }

    fun setIgnitionCutoff(value: Boolean) = edit { it.ignCutoff = if (value) 1 else 0 }

    fun setPumpOffOnGas(value: Boolean) = edit { it.offPumpOnGas = value }

    fun setInjectorsOffOnGas(value: Boolean) = edit(capability = { it.fuelInjection }) { it.offInjOnGas = value }

    fun setInjectorsOffOnPetrol(value: Boolean) = edit(capability = { it.fuelInjection }) { it.offInjOnPetrol = value }

    private inline fun edit(
        allowInvalidEvap: Boolean = false,
        capability: (ParameterCapabilities) -> Boolean = { true },
        change: (MiscellaneousParamPacket) -> Unit,
    ): Boolean {
        val current = packet ?: return false
        if (!capability(source.currentCapabilities)) return false
        if (source.ecu != null && !allowInvalidEvap && !current.hasValidEvapRange()) {
            publishValues(validationError = true)
            return false
        }

        val before = current.copy()
        val admitted = try {
            change(current)
            if (source.ecu != null || allowInvalidEvap) require(current.hasValidEvapRange())
            source.write(current)
        } catch (_: IllegalArgumentException) {
            restore(current, before)
            publishValues(validationError = true)
            return false
        }

        if (!admitted && source.ecu == null) restore(current, before)
        publishValues()
        return admitted
    }

    private fun applyEvapPair(packet: MiscellaneousParamPacket, begin: Int, end: Int) {
        require(begin in EVAP_MIN..EVAP_MAX && end in EVAP_MIN..EVAP_MAX)
        require(end - begin >= MIN_EVAP_AIRFLOW_DELTA)
        val wireBegin = begin.div(32f).protocolRoundToInt() * 32
        val maxDelta = EVAP_MAX - maxOf(begin, wireBegin)
        require(maxDelta >= MIN_EVAP_AIRFLOW_DELTA)
        val delta = (end - maxOf(begin, wireBegin)).coerceIn(MIN_EVAP_AIRFLOW_DELTA, maxDelta)
        val targetSlope = 32f / delta
        require(targetSlope.isFinite())
        val requestedRaw = (targetSlope * 32f * 1048576f).roundToInt()
        require(requestedRaw in 1..0xFFFF)
        val representable = (-8..8).mapNotNull { offset ->
            val raw = requestedRaw + offset
            if (raw !in 1..0xFFFF) return@mapNotNull null
            val decodedSlope = raw.toFloat().div(1048576f).div(32f)
            val decodedModelEnd = (32f / decodedSlope + begin).roundToInt()
            val decodedWireEnd = (32f / decodedSlope + wireBegin).roundToInt()
            val decodedModelDelta = decodedModelEnd - begin
            val decodedWireDelta = decodedWireEnd - wireBegin
            if (decodedModelEnd in EVAP_MIN..EVAP_MAX &&
                decodedWireEnd in EVAP_MIN..EVAP_MAX &&
                decodedModelDelta >= MIN_EVAP_AIRFLOW_DELTA &&
                decodedWireDelta >= MIN_EVAP_AIRFLOW_DELTA
            ) raw to decodedSlope else null
        }
        val (raw, decodedSlope) = representable.minByOrNull { (candidateRaw, _) -> abs(candidateRaw - requestedRaw) }
            ?: throw IllegalArgumentException("EVAP slope has no safe wire representation")
        require((decodedSlope * 32f * 1048576f).roundToInt() == raw)
        packet.evapAfbegin = begin
        packet.evapAfslope = decodedSlope
    }

    private fun restore(target: MiscellaneousParamPacket, snapshot: MiscellaneousParamPacket) {
        target.uartDivisor = snapshot.uartDivisor
        target.uartPeriodTms = snapshot.uartPeriodTms
        target.ignCutoff = snapshot.ignCutoff
        target.ignCutoffThrd = snapshot.ignCutoffThrd
        target.hopStartAng = snapshot.hopStartAng
        target.hopDuratAng = snapshot.hopDuratAng
        target.flpmpFlags = snapshot.flpmpFlags
        target.evapAfbegin = snapshot.evapAfbegin
        target.evapAfslope = snapshot.evapAfslope
        target.fpTimeoutStrt = snapshot.fpTimeoutStrt
        target.pwmFrq0 = snapshot.pwmFrq0
        target.pwmFrq1 = snapshot.pwmFrq1
        target.vssPeriodDist = snapshot.vssPeriodDist
    }

    private fun publishValues(validationError: Boolean = false) {
        val current = packet ?: return
        mutableValues.value = MiscellaneousValues(
            baudDivisor = current.uartDivisor,
            period = current.uartPeriodTms,
            ignitionCutoff = current.ignCutoff > 0,
            cutoff = current.ignCutoffThrd,
            start = current.hopStartAng,
            duration = current.hopDuratAng,
            pumpOffOnGas = current.offPumpOnGas,
            injectorsOffOnGas = current.offInjOnGas,
            injectorsOffOnPetrol = current.offInjOnPetrol,
            begin = current.evapAfbegin,
            end = current.evapAfEnd,
            timeout = current.fpTimeoutStrt,
            pwm0 = current.pwmFrq0,
            pwm1 = current.pwmFrq1,
            vss = current.vssPeriodDist,
            hasValidationError = validationError,
        )
    }

    companion object {
        val BAUD_RATES: Map<Int, Int> = linkedMapOf(
            0x0411 to 2400, 0x0208 to 4800, 0x0103 to 9600, 0x00AD to 14400, 0x0081 to 19200,
            0x0056 to 28800, 0x0040 to 38400, 0x002A to 57600, 0x0015 to 115200, 0x0009 to 250000,
            0x0004 to 500000,
        )

        const val PERIOD_MIN = 0
        const val PERIOD_MAX = 500
        const val CUTOFF_MIN = 1000
        const val CUTOFF_MAX = 30000
        const val START_MIN = -36
        const val START_MAX = 72
        const val DURATION_MIN = 6
        const val DURATION_MAX = 180
        const val PWM_MIN = 10
        const val PWM_MAX = 5000
        const val VSS_MIN = 100
        const val VSS_MAX = 60000
        const val TIMEOUT_MIN = 0.1f
        const val TIMEOUT_MAX = 25.5f
        private const val EVAP_MIN = 100
        private const val EVAP_MAX = 2_000_000
        internal val EVAP_BEGIN_RANGE = EVAP_MIN..(EVAP_MAX - MIN_EVAP_AIRFLOW_DELTA)
        internal val EVAP_END_RANGE = (EVAP_MIN + MIN_EVAP_AIRFLOW_DELTA)..EVAP_MAX
    }
}

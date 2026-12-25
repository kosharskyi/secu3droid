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
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.secu3.android.models.packets.out.params.InjctrParPacket
import org.secu3.android.models.packets.base.protocolRoundToInt
import javax.inject.Inject
import org.secu3.android.utils.prefs.FuelDensities
import org.secu3.android.utils.prefs.ParameterSettingsPrefs

data class FuelBankValues(
    val flow: Float,
    val config: Int,
    val pulses: Int,
    val timing: Float,
    val cranking: Float,
    val useMap: Boolean,
    val angleSpec: Int,
    val minPw: Float,
    val maxPw: Float,
    val configOptions: List<Int>,
    val pulseOptions: List<Int>,
)

enum class InjectionWarning { INVALID_INPUT, SD_LIMIT, MAF_LIMIT, BOTH_LIMITS }

data class FuelInjectionValues(
    val engineDisplacement: Float,
    val banks: List<FuelBankValues>,
    val pulsesPerLiter: Float,
    val additionalCorrections: Boolean,
    val airDensity: Boolean,
    val differentialPressure: Boolean,
    val switchRows: Boolean,
    val fullSequentialAfterStart: Boolean,
    val decreaseRate: Float,
    val increaseRate: Float,
    val canEditDerivedConstants: Boolean = true,
    val warning: InjectionWarning? = null,
)

/** Owns Fuel Injection edits and guards derived calculations at admission. */
@ViewModelScoped
class FuelInjectionControl internal constructor(
    private val densities: StateFlow<FuelDensities?>,
    private val source: ParameterSource,
) {
    @Inject
    constructor(parameterSettingsPrefs: ParameterSettingsPrefs, source: ParameterSource) :
        this(parameterSettingsPrefs.settings, source)

    private val mutableValues = MutableStateFlow<FuelInjectionValues?>(null)
    val values: StateFlow<FuelInjectionValues?> = mutableValues.asStateFlow()

    private var packet: InjctrParPacket? = null
    private var warning: InjectionWarning? = null
    private var settingsJob: Job? = null

    fun start(scope: CoroutineScope) {
        if (settingsJob?.isActive == true) return
        settingsJob = scope.launch { densities.collect { publishValues() } }
    }

    fun reset() {
        packet = null
        mutableValues.value = null
    }

    fun dismissWarning() {
        warning = null
        publishValues()
    }

    fun receive(received: InjctrParPacket) {
        warning = null
        packet = received
        publishValues()
    }

    fun editEngineDisplacement(value: Float): Boolean {
        if (!canControl() || !value.isFinite()) return false
        if (source.ecu == null && value !in ENGINE_DISPLACEMENT_MIN..ENGINE_DISPLACEMENT_MAX) return false
        val current = packet ?: return false
        val density = densities.value ?: return false
        if (current.ckpsEngineCyl <= 0 || value <= 0f) return false
        val oldCalculation = current.snapshotCalculation()
        current.engineDisp = value
        return sendDerived(current, oldCalculation, density)
    }

    fun editFlow(bank: Int, value: Float): Boolean {
        if (!canControl() || bank !in 0..1 || !value.isFinite()) return false
        if (source.ecu == null && value !in FLOW_MIN..FLOW_MAX) return false
        val current = packet ?: return false
        val density = densities.value ?: return false
        val oldCalculation = current.snapshotCalculation()
        current.flowRate[bank] = value
        return sendDerived(current, oldCalculation, density, bank, flowChanged = true)
    }

    fun editTiming(bank: Int, value: Float): Boolean {
        if (!canControl() || bank !in 0..1 || !value.isFinite()) return false
        if (source.ecu == null && value !in -2048f..2047.9375f) return false
        val current = packet ?: return false
        if (if (bank == 0) current.useTimingMap else current.useTimingMapG) return false
        current.timing[bank] = value
        return sendOrdinary(current)
    }

    fun editCrankingTiming(bank: Int, value: Float): Boolean {
        if (!canControl() || bank !in 0..1 || !value.isFinite()) return false
        if (source.ecu == null && value !in -2048f..2047.9375f) return false
        val current = packet ?: return false
        current.timingCrk[bank] = value
        return sendOrdinary(current)
    }

    fun editMinimumPulseWidth(bank: Int, value: Float): Boolean {
        if (!canControl() || bank !in 0..1 || !value.isFinite()) return false
        if (source.ecu == null && value !in MINIMUM_PULSE_WIDTH_MIN..MINIMUM_PULSE_WIDTH_MAX) return false
        val current = packet ?: return false
        if (bank == 0) current.minPw0 = value else current.minPw1 = value
        return sendOrdinary(current)
    }

    fun editMaximumPulseWidth(bank: Int, value: Float): Boolean {
        if (!canControl() || bank !in 0..1 || !value.isFinite()) return false
        if (source.ecu == null && value !in MAXIMUM_PULSE_WIDTH_MIN..MAXIMUM_PULSE_WIDTH_MAX) return false
        val current = packet ?: return false
        current.injMaxPw[bank] = value
        return sendOrdinary(current)
    }

    fun editPulsesPerLiter(value: Float): Boolean {
        if (!canControl() || !value.isFinite()) return false
        if (source.ecu == null && value !in PULSES_PER_LITER_MIN..PULSES_PER_LITER_MAX) return false
        val current = packet ?: return false
        current.fffConst = value
        return sendOrdinary(current)
    }

    fun editDecreaseRate(value: Float): Boolean {
        if (!canControl() || !value.isFinite()) return false
        if (source.ecu == null && value !in RATE_MIN..RATE_MAX) return false
        val current = packet ?: return false
        current.injPwDecSpeed = value
        return sendOrdinary(current)
    }

    fun editIncreaseRate(value: Float): Boolean {
        if (!canControl() || !value.isFinite()) return false
        if (source.ecu == null && value !in RATE_MIN..RATE_MAX) return false
        val current = packet ?: return false
        current.injPwIncSpeed = value
        return sendOrdinary(current)
    }

    fun changeConfig(bank: Int, config: Int): Boolean {
        if (!canControl() || bank !in 0..1) return false
        val current = packet ?: return false
        val density = densities.value ?: return false
        if (config !in current.validConfigurations()) return false
        val pulseChoices = current.allowedPulses(config)
        if (pulseChoices.isEmpty()) return false
        val oldPulses = if (bank == 0) current.config0Pulses else current.config1Pulses
        val nextPulses = oldPulses.takeIf(pulseChoices::contains)
            ?: pulseChoices[if (source.ecu == null) pulseChoices.size / 2 else 0]
        val oldCalculation = current.snapshotCalculation()
        if (bank == 0) {
            current.config0Pulses = nextPulses
            current.config0 = config
        } else {
            current.config1Pulses = nextPulses
            current.config1 = config
        }
        return sendDerived(current, oldCalculation, density, bank)
    }

    fun changePulses(bank: Int, pulses: Int): Boolean {
        if (!canControl() || bank !in 0..1) return false
        val current = packet ?: return false
        val density = densities.value ?: return false
        val config = if (bank == 0) current.config0 else current.config1
        if (pulses !in current.allowedPulses(config)) return false
        val oldCalculation = current.snapshotCalculation()
        if (bank == 0) current.config0Pulses = pulses else current.config1Pulses = pulses
        return sendDerived(current, oldCalculation, density, bank)
    }

    fun changeAngleSpec(bank: Int, value: Int): Boolean {
        if (!canControl() || bank !in 0..1 || value !in 0..2) return false
        val current = packet ?: return false
        if (bank == 0) current.angleSpec0 = value else current.angleSpec1 = value
        return sendOrdinary(current)
    }

    fun setUseMap(bank: Int, value: Boolean): Boolean {
        if (!canControl() || bank !in 0..1) return false
        val current = packet ?: return false
        if (bank == 0) current.useTimingMap = value else current.useTimingMapG = value
        return sendOrdinary(current)
    }

    fun setAdditionalCorrections(value: Boolean): Boolean {
        if (!canControl() || !source.currentCapabilities.nonSecu3T) return false
        val current = packet ?: return false
        current.useAdditionalCorrections = value
        return sendOrdinary(current)
    }

    fun setAirDensity(value: Boolean): Boolean {
        if (!canControl()) return false
        val current = packet ?: return false
        current.useAirDensity = value
        return sendOrdinary(current)
    }

    fun setDifferentialPressure(value: Boolean): Boolean {
        if (!canControl() || !source.currentCapabilities.nonSecu3T) return false
        val current = packet ?: return false
        current.useDifferentialPressure = value
        return sendOrdinary(current)
    }

    fun setSwitchRows(value: Boolean): Boolean {
        if (!canControl() || !source.currentCapabilities.nonSecu3T) return false
        val current = packet ?: return false
        current.switchSecondInjRow = value
        return sendOrdinary(current)
    }

    fun setFullSequentialAfterStart(value: Boolean): Boolean {
        if (!canControl()) return false
        val current = packet ?: return false
        current.fullSequentialAfterStart = value
        return sendOrdinary(current)
    }

    private fun canControl(): Boolean {
        if (!source.currentCapabilities.fuelInjection) return false
        if (densities.value == null && packet?.needsCylinderCalculation() == true) {
            warning = InjectionWarning.INVALID_INPUT
            publishValues()
            return false
        }
        return true
    }

    private fun InjctrParPacket.needsCylinderCalculation() = source is FirmwareParameterSource &&
        source.cylindersChanged && supportedCylinders() && cylDisp > 0f

    private fun sendOrdinary(current: InjctrParPacket): Boolean {
        if (current.needsCylinderCalculation()) {
            return sendDerived(current, current.snapshotCalculation(), densities.value ?: return false, ordinary = true)
        }
        publishValues()
        return source.write(current)
    }

    private fun InjctrParPacket.supportedCylinders() = source.ecu != null || ckpsEngineCyl in 1..6 || ckpsEngineCyl == 8

    private fun InjctrParPacket.allowedPulses(config: Int): List<Int> =
        if (supportedCylinders()) validPulses(config) else emptyList()

    private fun sendDerived(
        current: InjctrParPacket,
        old: InjctrParPacket.CalculationSnapshot,
        density: FuelDensities,
        bank: Int? = null,
        flowChanged: Boolean = false,
        ordinary: Boolean = false,
    ): Boolean {
        val firmware = (source as? FirmwareParameterSource)?.takeIf { it.cylindersChanged }
        val calculatedBanks = firmware?.let { BooleanArray(2) }
        if (source.ecu != null) {
            if (bank == null || flowChanged) current.recalculateDerivedConstants(density.primary, density.secondary)
            else current.recalculateBankConstants(bank, density.forBank(bank))
        } else if (!calculateFlash(current, density, bank, calculatedBanks, ordinary)) {
            current.restoreCalculation(old)
            warning = InjectionWarning.INVALID_INPUT
            publishValues()
            return false
        }
        val written = if (firmware != null) firmware.writeAfterCylinderChange(current, checkNotNull(calculatedBanks))
            else source.write(current)
        if (!written) {
            current.restoreCalculation(old)
            return false
        }
        publishValues()
        return true
    }

    private fun calculateFlash(
        current: InjctrParPacket, density: FuelDensities, bank: Int?, calculatedBanks: BooleanArray?, ordinary: Boolean,
    ): Boolean {
        if (!current.supportedCylinders() || !current.cylDisp.isFinite() ||
            current.cylDisp <= 0f || (current.cylDisp * 16384f).protocolRoundToInt() !in 1..65535
        ) return false
        var sdLimited = false
        var mafLimited = false
        repeat(2) { index ->
            if (calculatedBanks == null && bank != null && index != bank) return@repeat
            val flow = current.flowRate[index]
            val pulses = current.config[index] and 15
            val constants = current.bankConstants(index, pulses, density.forBank(index))
            if (!flow.isFinite() || (flow * 64f).protocolRoundToInt() !in 1..65535 ||
                constants == null || !constants.sd.isFinite() || !constants.maf.isFinite()
            ) {
                // A new count can invalidate both pulse lists. Let the user repair one bank at a time.
                if (ordinary || (bank != null && bank != index)) return@repeat
                return false
            }
            calculatedBanks?.set(index, true)
            sdLimited = sdLimited || constants.sd > InjctrParPacket.SD_LIMIT
            current.sdIglConst[index] = constants.sd.coerceAtMost(InjctrParPacket.SD_LIMIT.toFloat()).protocolRoundToInt()
            if (bank != null || calculatedBanks != null) {
                mafLimited = mafLimited || constants.maf > InjctrParPacket.MAF_LIMIT
                current.injMafConst[index] = constants.maf.coerceAtMost(InjctrParPacket.MAF_LIMIT.toFloat()).protocolRoundToInt()
            }
        }
        if (bank == null || calculatedBanks != null) current.mafloadConst = current.calculateMafLoad().toFloat().protocolRoundToInt()
        warning = when {
            sdLimited && mafLimited -> InjectionWarning.BOTH_LIMITS
            sdLimited -> InjectionWarning.SD_LIMIT
            mafLimited -> InjectionWarning.MAF_LIMIT
            else -> null
        }
        return true
    }

    private fun publishValues() {
        val current = packet ?: return
        val canCalculate = current.supportedCylinders()
        mutableValues.value = FuelInjectionValues(
            engineDisplacement = current.engineDisp,
            banks = (0..1).map { bank ->
                val config = if (bank == 0) current.config0 else current.config1
                FuelBankValues(
                    flow = current.flowRate[bank],
                    config = config,
                    pulses = if (bank == 0) current.config0Pulses else current.config1Pulses,
                    timing = current.timing[bank],
                    cranking = current.timingCrk[bank],
                    useMap = if (bank == 0) current.useTimingMap else current.useTimingMapG,
                    angleSpec = if (bank == 0) current.angleSpec0 else current.angleSpec1,
                    minPw = if (bank == 0) current.minPw0 else current.minPw1,
                    maxPw = current.injMaxPw[bank],
                    configOptions = if (canCalculate) current.validConfigurations() else emptyList(),
                    pulseOptions = current.allowedPulses(config),
                )
            },
            pulsesPerLiter = current.fffConst,
            additionalCorrections = current.useAdditionalCorrections,
            airDensity = current.useAirDensity,
            differentialPressure = current.useDifferentialPressure,
            switchRows = current.switchSecondInjRow,
            fullSequentialAfterStart = current.fullSequentialAfterStart,
            decreaseRate = current.injPwDecSpeed,
            increaseRate = current.injPwIncSpeed,
            canEditDerivedConstants = densities.value != null && canCalculate,
            warning = warning,
        )
    }

    private fun FuelDensities.forBank(bank: Int) = if (bank == 0) primary else secondary

    companion object {
        // Current editor bounds; command methods separately preserve accepted finite protocol values.
        const val ENGINE_DISPLACEMENT_MIN = .01f
        const val ENGINE_DISPLACEMENT_MAX = 8f
        const val FLOW_MIN = 50f
        const val FLOW_MAX = 1023f
        const val TIMING_MIN = 0f
        const val TIMING_MAX = 720f
        const val MINIMUM_PULSE_WIDTH_MIN = .1f
        const val MINIMUM_PULSE_WIDTH_MAX = 6.5f
        const val MAXIMUM_PULSE_WIDTH_MIN = 0f
        const val MAXIMUM_PULSE_WIDTH_MAX = 100f
        const val PULSES_PER_LITER_MIN = 8000f
        const val PULSES_PER_LITER_MAX = 32000f
        const val RATE_MIN = .01f
        const val RATE_MAX = 10f
    }
}

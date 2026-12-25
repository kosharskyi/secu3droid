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
package org.secu3.android.ui.parameters

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.secu3.android.R
import org.secu3.android.domain.parameters.ParameterCapabilities
import org.secu3.android.domain.parameters.MiscellaneousControl
import org.secu3.android.models.packets.out.params.InjctrParPacket
import org.secu3.android.models.packets.out.params.UniOutParamPacket
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.domain.parameters.ParameterPage
import org.secu3.android.domain.parameters.PositionSensor
import org.secu3.android.ui.compose.ConfirmationDialog
import org.secu3.android.ui.parameters.pages.*
import kotlin.math.roundToInt
import org.secu3.android.ui.parameters.pages.compose.*
import org.secu3.android.ui.parameters.compose.ParameterReadError

/** Direct Compose rendering for every ViewModel-owned parameter page. */
@Composable
internal fun ParameterPageContent(
    page: ParameterPage,
    viewModel: ParamsViewModel,
    capabilities: ParameterCapabilities,
    isActive: Boolean,
    isActiveNow: () -> Boolean,
    onEdit: (ParameterEditRequest) -> Unit,
    onOpenLtftMaps: (() -> Unit)? = null,
    saving: Boolean = false,
    injectionTimingMode: InjectionTimingMode = InjectionTimingMode.Default,
) {
    if (viewModel.failedPage == page && page != ParameterPage.LTFT) {
        ParameterReadError(onRetry = { viewModel.refreshPage(page) })
        return
    }
    val resources = LocalResources.current
    fun intEdit(title: Int, value: Int, step: Int, max: Int, min: Int, change: (Int) -> Unit) =
        onEdit(ParameterEditRequest.IntValue(resources.getString(title), value, min, max, step, change))
    fun floatEdit(title: Int, value: Float, step: Float, max: Float, min: Float, precision: Int, change: (Float) -> Unit) =
        onEdit(ParameterEditRequest.FloatValue(resources.getString(title), value, min, max, step, precision, change))

    when (page) {
        ParameterPage.STARTER -> {
            val values by viewModel.starterControl.values.collectAsStateWithLifecycle()
            StarterScreen(values, { n ->
                val v = values ?: return@StarterScreen
                if (n.integer) {
                    intEdit(n.titleRes, n.value(v).toInt(), n.step.toInt(), n.max.toInt(), n.min.toInt()) { viewModel.editStarterInt(n, it) }
                } else {
                    floatEdit(n.titleRes, n.value(v), n.step, n.max, n.min, n.precision) { viewModel.editStarterFloat(n, it) }
                }
            }, viewModel::setStarterFlag, capabilities = capabilities)
        }
        ParameterPage.ANGLES -> {
            val values by viewModel.anglesControl.values.collectAsStateWithLifecycle()
            AnglesScreen(values, { number ->
                values?.let { current ->
                    floatEdit(number.titleRes, number.value(current), number.step, number.max, number.min, number.precision) {
                        viewModel.editAngles(number, it.toFloat())
                    }
                }
            }, viewModel::setAnglesFlag)
        }
        ParameterPage.IDLING -> {
            val values by viewModel.idlingControl.values.collectAsStateWithLifecycle()
            IdlingScreen(values, { number ->
                values?.let { current ->
                    if (number.integer) {
                        intEdit(number.titleRes, number.value(current).toInt(), number.step.toInt(), number.max.toInt(), number.min.toInt()) {
                            viewModel.editIdlingInt(number, it)
                        }
                    } else {
                        floatEdit(number.titleRes, number.value(current), number.step, number.max, number.min, number.precision) {
                            viewModel.editIdlingFloat(number, it)
                        }
                    }
                }
            }, viewModel::setIdlingFlag, capabilities = capabilities)
        }
        ParameterPage.FUNCTIONS -> {
            val values by viewModel.functionsControl.values.collectAsStateWithLifecycle()
            val positionLearning by viewModel.functionsControl.positionLearning.collectAsStateWithLifecycle()
            LaunchedEffect(capabilities.dbw) {
                viewModel.functionsControl.discardUnavailableApps1Learning()
            }
            FunctionsScreen(
                values = values,
                onEdit = { number ->
                    values?.let { current ->
                        floatEdit(number.titleRes, number.value(current), number.step, number.max, number.min, number.precision) {
                            viewModel.editFunctions(number, it.toFloat())
                        }
                    }
                },
                onFlag = viewModel::setFunctionsLoadGrid,
                onChoice = { selector, code ->
                    if (viewModel.selectFunctionsChoice(selector, code) && selector == FunctionsChoices.Selector.LOAD_SOURCE) {
                        viewModel.functionsControl.engineDisplacementForMafEditor()?.let { value ->
                            floatEdit(
                                R.string.injctr_par_enjine_displacement_title,
                                value,
                                .0001f,
                                viewModel.functionsControl.maxMafDisplacement,
                                .01f,
                                4,
                                viewModel::updateFunctionsMafEngineDisplacement,
                            )
                        }
                    }
                },
                capabilities = capabilities,
                isActive = isActive,
                onOpenPressureCurve = { sensor ->
                    if (isActiveNow()) viewModel.functionsControl.pressureCurveInput(sensor) else null
                },
                onPreviewPressureCurve = viewModel.functionsControl::previewPressureCurve,
                onApplyPressureCurve = { sensor, input ->
                    isActiveNow() && viewModel.applyFunctionsPressureCurve(sensor, input)
                },
                onStartPositionLearning = if (viewModel.hasEcuActions) {
                    { if (isActiveNow()) viewModel.functionsControl.startPositionLearning(it) }
                } else null,
            )
            if (viewModel.hasEcuActions && isActive) {
                positionLearning?.takeIf { it.sensor == PositionSensor.TPS || capabilities.dbw }?.let { state ->
                    PositionLearningDialog(
                        state = state,
                        onCapture = { if (isActiveNow()) viewModel.captureSensorPosition() },
                        onApply = { if (isActiveNow()) viewModel.applyPositionLearning() },
                        onRestart = { if (isActiveNow()) viewModel.functionsControl.startPositionLearning(state.sensor) },
                        onCancel = viewModel.functionsControl::cancelPositionLearning,
                    )
                }
            }
        }
        ParameterPage.TEMPERATURE -> {
            val values by viewModel.temperatureControl.values.collectAsStateWithLifecycle()
            TemperatureScreen(values, { number ->
                values?.let { current ->
                    if (number.integer) {
                        intEdit(number.titleRes, number.value(current).roundToInt(), number.step.toInt(), number.max.toInt(), number.min.toInt()) {
                            viewModel.editTemperatureInt(number, it)
                        }
                    } else {
                        floatEdit(number.titleRes, number.value(current), number.step, number.max, number.min, number.precision) {
                            viewModel.editTemperatureFloat(number, it.toFloat())
                        }
                    }
                }
            }, viewModel::setTemperatureFlag, capabilities = capabilities)
        }
        ParameterPage.FUEL_CUTOFF -> {
            val values by viewModel.carburControl.values.collectAsStateWithLifecycle()
            CarburScreen(
                values = values,
                options = (1..6).map(Int::toString) + "no",
                selectorCodes = viewModel.carburControl.selectorCodes,
                onEdit = { number ->
                    if (number.integer) {
                        intEdit(number.title, number.value(requireNotNull(values)).toInt(), number.step.toInt(), number.max.toInt(), number.min.toInt()) {
                            viewModel.editCarburInt(number, it)
                        }
                    } else {
                        floatEdit(number.title, number.value(requireNotNull(values)), number.step, number.max, number.min, number.precision) {
                            viewModel.editCarburFloat(number, it.toFloat())
                        }
                    }
                },
                onInvers = viewModel::setCarburInverted,
                onSelector = viewModel::selectCarburOutput,
                capabilities = capabilities,
            )
        }
        ParameterPage.ADC_ERRORS -> {
            val control = viewModel.adcCorrectionsControl
            val values by control.values.collectAsStateWithLifecycle()
            AdcErrorsCorrectionsScreen(values, { number ->
                values?.let { current ->
                    onEdit(ParameterEditRequest.FloatValue(number.title, number.value(current), number.min, number.max, number.step, number.precision) {
                        viewModel.editAdc(number, it.toFloat())
                    })
                }
            }, viewModel::setAdcCompensationMode, capabilities = capabilities)
        }
        ParameterPage.CKPS -> {
            val values by viewModel.ckpsControl.values.collectAsStateWithLifecycle()
            CkpsScreen(values, { n -> values?.let { v -> if (n.integer) intEdit(n.title, n.value(v).toInt(), n.step.toInt(), n.max.toInt(), n.min.toInt()) { viewModel.editCkps(n, it.toFloat()) } else floatEdit(n.title, n.value(v), n.step, n.max, n.min, n.precision) { viewModel.editCkps(n, it.toFloat()) } } }, viewModel::toggleCkps, viewModel::selectCkpsChoice, capabilities = capabilities)
        }
        ParameterPage.KNOCK -> {
            val control = viewModel.knockControl
            val values by control.values.collectAsStateWithLifecycle()
            KnockScreen(
                values = values,
                bpfOptions = stringArrayResource(R.array.knock_filter_frequencies).toList(),
                integrationOptions = stringArrayResource(R.array.knock_integration_timeouts).toList(),
                onEdit = { number ->
                    val current = values ?: return@KnockScreen
                    if (number == KnockNumber.DELAY) {
                        intEdit(number.title, current.recoveryDelay, number.step.toInt(), number.max.toInt(), number.min.toInt()) {
                            viewModel.editKnockDelay(it)
                        }
                    } else {
                        val value = number.value(current)
                        floatEdit(number.title, value, number.step, number.max, number.min, number.precision) {
                            viewModel.editKnockFloat(number, it)
                        }
                    }
                },
                onEnable = viewModel::setKnockEnabled,
                onChannel = viewModel::selectKnockChannel,
                onSelector = viewModel::selectKnock,
            )
        }
        ParameterPage.MISCELLANEOUS -> {
            val control = viewModel.miscellaneousControl
            val values by control.values.collectAsStateWithLifecycle()
            val rates = MiscellaneousControl.BAUD_RATES.mapValues { it.value.toString() }
            MiscellaneousScreen(values, rates, { key ->
                val current = values ?: return@MiscellaneousScreen
                val (title, value, range) = when (key) {
                    MiscField.PERIOD -> Triple(R.string.miscel_period_title, current.period, MiscellaneousControl.PERIOD_MIN..MiscellaneousControl.PERIOD_MAX)
                    MiscField.CUTOFF -> Triple(R.string.miscel_ignition_cutoff_rpm_title, current.cutoff, MiscellaneousControl.CUTOFF_MIN..MiscellaneousControl.CUTOFF_MAX)
                    MiscField.START -> Triple(R.string.miscel_start_rel_to_tdc_title, current.start.roundToInt(), MiscellaneousControl.START_MIN..MiscellaneousControl.START_MAX)
                    MiscField.DURATION -> Triple(R.string.miscel_hall_output_delay_title, current.duration.roundToInt(), MiscellaneousControl.DURATION_MIN..MiscellaneousControl.DURATION_MAX)
                    MiscField.BEGIN -> Triple(R.string.miscel_evap_starting_air_flow_title, current.begin, MiscellaneousControl.EVAP_BEGIN_RANGE)
                    MiscField.END -> Triple(R.string.miscel_evap_ending_air_flow_title, current.end, MiscellaneousControl.EVAP_END_RANGE)
                    MiscField.PWM0 -> Triple(R.string.miscel_pwmfrq1_title, current.pwm0, MiscellaneousControl.PWM_MIN..MiscellaneousControl.PWM_MAX)
                    MiscField.PWM1 -> Triple(R.string.miscel_pwmfrq2_title, current.pwm1, MiscellaneousControl.PWM_MIN..MiscellaneousControl.PWM_MAX)
                    MiscField.VSS -> Triple(R.string.miscel_num_vss_pulsed_per_dist_title, current.vss.roundToInt(), control.vssRange)
                    MiscField.TIMEOUT -> error("Float parameter routed through integer editor")
                }
                intEdit(title, value.coerceIn(range), if (key == MiscField.PERIOD) 10 else 1, range.last, range.first) {
                    viewModel.editMiscellaneous(key, it)
                }
            }, { values?.let { current -> floatEdit(R.string.miscel_fuel_pump_working_time_title, current.timeout, MiscellaneousControl.TIMEOUT_MIN, MiscellaneousControl.TIMEOUT_MAX, .1f, 1) { viewModel.editMiscellaneousTimeout(it.toFloat()) } } }, viewModel::selectMiscellaneousBaud, viewModel::toggleMiscellaneous, capabilities = capabilities)
        }
        ParameterPage.CHOKE_CONTROL -> {
            val values by viewModel.chokeControl.values.collectAsStateWithLifecycle()
            ChokeScreen(values, { number ->
                values?.let { current ->
                    if (number == ChokeNumber.STEPS) {
                        intEdit(number.title, number.value(current).toInt(), 1, number.max.toInt(), number.min.toInt()) {
                            viewModel.editChoke(number, it.toFloat())
                        }
                    } else {
                        floatEdit(number.title, number.value(current), number.step, number.max, number.min, number.precision) {
                            viewModel.editChoke(number, it)
                        }
                    }
                }
            }, viewModel::toggleChoke, viewModel::selectChokeFrequency,
                { if (isActiveNow()) viewModel.stepChoke(it) }, { if (isActiveNow()) viewModel.flushChokeManual() },
                { if (isActiveNow()) viewModel.finishChokeManual() }, viewModel::cancelChokeManual,
                viewModel::toggleChokeTest, isActive = isActive, capabilities = capabilities, ecuActions = viewModel.hasEcuActions)
        }
        ParameterPage.SECURITY -> {
            val values by viewModel.securityControl.values.collectAsStateWithLifecycle()
            var expanded by remember { mutableStateOf(false) }
            SecurityScreen(values, viewModel.securityName, viewModel.securityPassword,
                viewModel.securityKey0, viewModel.securityKey1,
                listOf("BC417", "BK3231", "BK3231S (JDY-31)", "BC352 (HC-05)", "BK3432", "BK3431S"), expanded, viewModel.securityError, viewModel::isSecurityKeyValid,
                { expanded = it }, viewModel::changeSecurityType, viewModel::changeSecurityBluetooth,
                viewModel::changeSecurityImmobilizer, viewModel::changeSecurityName, viewModel::changeSecurityPassword,
                { viewModel.changeSecurityKey(0, it) }, { viewModel.changeSecurityKey(1, it) },
                viewModel::applySecurityCredentials.takeIf { viewModel.hasEcuActions }, viewModel::requestSecurityKey.takeIf { viewModel.hasEcuActions },
                if (viewModel.hasEcuActions) null else { value -> viewModel.securityControl.changeReserveParams(value) },
                if (viewModel.hasEcuActions) null else { value -> viewModel.securityControl.changeFirmwareCrc(value) })
            if (isActive && values != null) viewModel.pendingSecurityKey?.let { index ->
                ConfirmationDialog(
                    title = if (index == 0) R.string.sec_key1_confirm else R.string.sec_key2_confirm,
                    message = R.string.sec_key_confirm_message,
                    confirmLabel = R.string.apply,
                    onConfirm = { if (isActiveNow()) viewModel.confirmSecurityKey(index) },
                    onCancel = viewModel::dismissSecurityKey,
                )
            }
        }
        ParameterPage.UNIVERSAL_OUTPUTS -> {
            val values by viewModel.universalOutputsControl.values.collectAsStateWithLifecycle()
            UniversalOutputsScreen(values, UniOutParamPacket.CONDITION.entries.associate { it.id to resources.getString(it.strId) },
                stringArrayResource(R.array.logical_functions).toList(), viewModel.universalOutputConditions,
                viewModel::setUniversalOutputEnabled, viewModel::selectUniversalOutputCondition,
                viewModel::setUniversalOutputConditionInverted, viewModel::setUniversalOutputResultInverted,
                viewModel::selectUniversalOutputLogicFunction, viewModel::editUniversalOutputThreshold,
                viewModel::selectUniversalOutputsPairFunction)
        }
        ParameterPage.FUEL_INJECTION -> {
            val values by viewModel.fuelInjectionControl.values.collectAsStateWithLifecycle()
            FuelInjectionScreen(values, InjctrParPacket.InjConfig.entries.associate { it.id to resources.getString(it.strId) }, { number ->
                values?.let { current ->
                    if (number.isTiming) {
                        val rawValue = number.value(current)
                        val displayValue = injectionTimingMode.transform(rawValue).roundToInt()
                        intEdit(number.title, displayValue, 1, injectionTimingMode.maxValue.toInt(), injectionTimingMode.minValue.toInt()) {
                            if (it != displayValue) {
                                viewModel.editFuelInjection(number, injectionTimingMode.toEcuAngle(it.toFloat()))
                            }
                        }
                    } else if (number.integer) intEdit(number.title, number.value(current).roundToInt(), number.step.toInt(), number.max.toInt(), number.min.toInt()) { viewModel.editFuelInjection(number, it.toFloat()) }
                    else floatEdit(number.title, number.value(current), number.step, number.max, number.min, number.precision) { viewModel.editFuelInjection(number, it) }
                }
            }, viewModel::changeFuelInjectionConfig, viewModel::changeFuelInjectionPulses, viewModel::changeFuelInjectionAngleSpec, viewModel::changeFuelInjectionFlag, capabilities, injectionTimingMode, viewModel.fuelInjectionControl::dismissWarning)
        }
        ParameterPage.LAMBDA_CONTROL -> {
            val values by viewModel.lambdaControl.values.collectAsStateWithLifecycle()
            val sensorTypes = stringArrayResource(R.array.lambda_sensors_types).toList()
            LambdaControlScreen(values, sensorTypes, capabilities, { number -> values?.let { current ->
                if (number.integer) intEdit(number.title, number.value(current).toInt(), number.step.toInt(), number.max.toInt(), number.min.toInt()) {
                    viewModel.editLambdaInt(number, it)
                } else floatEdit(number.title, number.value(current), number.step, number.max, number.min, number.precision) {
                    viewModel.editLambdaFloat(number, it)
                }
            } }, viewModel::setLambdaFlag, viewModel::selectLambdaSensorType, viewModel::setLambdaChannel)
        }
        ParameterPage.ACCELERATION -> {
            val values by viewModel.accelerationControl.values.collectAsStateWithLifecycle()
            AccelerationScreen(values, { number ->
                values?.let { current ->
                    val initial = if (number == AccelerationNumber.COLD_MULTIPLIER) number.value(current).roundToInt() else number.value(current).toInt()
                    intEdit(number.titleRes, initial, number.step.toInt(), number.max.toInt(), number.min.toInt()) {
                        viewModel.editAcceleration(number, it)
                    }
                }
            }, viewModel::selectAccelerationAeType, viewModel::selectAccelerationWallwetModel, viewModel::setAccelerationBalance, capabilities = capabilities)
        }
        ParameterPage.GAS_DOSE -> {
            val values by viewModel.gasDoseControl.values.collectAsStateWithLifecycle()
            GasDoseScreen(values, capabilities, { n -> values?.let { v ->
                if (n.integer) intEdit(n.title, n.value(v).toInt(), n.step.toInt(), n.max.toInt(), n.min.toInt()) { viewModel.editGasDose(n, it.toFloat()) }
                else floatEdit(n.title, n.value(v), n.step, n.max, n.min, n.precision) { viewModel.editGasDose(n, it.toFloat()) }
            } }, viewModel::selectGasDoseFrequency, viewModel::setGasDoseMaximumFrequency,
                { if (isActiveNow()) viewModel.stepGasDose(it) }, viewModel::finishGasDoseManual, viewModel::cancelGasDoseManual,
                viewModel::toggleGasDoseTest, { if (isActiveNow()) viewModel.flushGasDoseManual() }, isActive = isActive, ecuActions = viewModel.hasEcuActions)
        }
        ParameterPage.LTFT -> {
            val values by viewModel.ltftControl.values.collectAsStateWithLifecycle()
            LtftScreen(values, { number ->
                values?.let { current ->
                    if (number.integer) intEdit(number.titleRes, number.value(current).toInt(), number.step.toInt(), number.max.toInt(), number.min.toInt()) {
                        viewModel.editLtftInt(number, it)
                    } else floatEdit(number.titleRes, number.value(current), number.step, number.max, number.min, number.precision) {
                        viewModel.editLtftFloat(number, it)
                    }
                }
            }, viewModel::selectLtftMode,
                onOpenMaps = onOpenLtftMaps.takeIf { viewModel.hasEcuActions },
                mapsEnabled = isActive && !saving && (values != null || viewModel.failedPage == ParameterPage.LTFT),
                readFailed = viewModel.failedPage == ParameterPage.LTFT,
                onRetry = { viewModel.refreshPage(ParameterPage.LTFT) },
            )
        }
        ParameterPage.EL_THROTTLE -> {
            val values by viewModel.dbwControl.values.collectAsStateWithLifecycle()
            DbwScreen(values, capabilities, { number ->
                values?.let { current ->
                    floatEdit(number.titleRes, number.value(current), number.step, number.max, number.min, number.precision) {
                        viewModel.editDbw(number, it.toFloat())
                    }
                }
            }, onRefresh = if (viewModel.hasEcuActions) {
                { viewModel.refreshPage(ParameterPage.EL_THROTTLE) }
            } else null, showHomePosition = viewModel.hasEcuActions)
        }
    }
}

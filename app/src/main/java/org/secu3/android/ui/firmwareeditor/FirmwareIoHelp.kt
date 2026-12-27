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
package org.secu3.android.ui.firmwareeditor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.secu3.android.R

@Composable
internal fun ioPinDescription(name: String, secu3T: Boolean): String = when (name) {
    "IGN_OUT1", "IGN_OUT2", "IGN_OUT3", "IGN_OUT4", "IGN_O1", "IGN_O2", "IGN_O3", "IGN_O4", "IGN_O5" ->
        stringResource(R.string.io_help_spark, name.last())
    "INJ_O1", "INJ_O2", "INJ_O3", "INJ_O4", "INJ_O5" -> stringResource(R.string.io_help_fuel, name.last())
    "ADD_I1", "ADD_I2", "ADD_I3", "ADD_I4", "ADD_I5", "ADD_I6", "ADD_I7", "ADD_I8" ->
        stringResource(R.string.io_help_analog, name.last())
    "ADD_O1" -> stringResource(R.string.io_help_spark, 5)
    "ADD_O2" -> if (secu3T) stringResource(R.string.io_help_spark, 6) else stringResource(R.string.io_help_relay)
    "ECF" -> stringResource(if (secu3T) R.string.io_help_ecf else R.string.io_help_fan)
    "BL" -> stringResource(if (secu3T) R.string.io_help_boot else R.string.io_help_bl)
    "DE" -> stringResource(if (secu3T) R.string.io_help_reset else R.string.io_help_de)
    "GPA4_I" -> stringResource(R.string.io_help_digital)
    "GPA6_O" -> stringResource(R.string.io_help_add_ox)
    "STBL_O", "ST_BLOCK" -> stringResource(R.string.io_help_stbl_o)
    "CEL_O", "CE" -> stringResource(R.string.io_help_cel_o)
    "FPMP_O" -> stringResource(R.string.io_help_fpmp_o)
    "PWRR_O" -> stringResource(R.string.io_help_pwrr_o)
    "EVAP_O" -> stringResource(R.string.io_help_evap_o)
    "O2SH_O" -> stringResource(R.string.io_help_o2sh_o)
    "COND_O" -> stringResource(R.string.io_help_cond_o)
    "IE" -> stringResource(R.string.io_help_ie)
    "FE" -> stringResource(R.string.io_help_fe)
    "TACH_O" -> stringResource(R.string.io_help_tach_o)
    "KSP_CS" -> stringResource(R.string.io_help_ksp_cs)
    "PS" -> stringResource(R.string.io_help_ps)
    "REF_S" -> stringResource(R.string.io_help_ref_s)
    "CKPS" -> stringResource(R.string.io_help_ckps)
    "GAS_V" -> stringResource(R.string.io_help_gas_v)
    "IGN_I" -> stringResource(R.string.io_help_ign)
    "COND_I" -> stringResource(R.string.io_help_cond_i)
    "EPAS_I" -> stringResource(R.string.io_help_epas_i)
    "MAP_S", "MAP_I" -> stringResource(R.string.io_help_map_s)
    else -> ""
}

@Composable
internal fun ioPinHint(name: String, secu3T: Boolean): String? = when (name) {
    "IE", "FE" -> stringResource(R.string.io_help_inject_hint)
    "ECF" -> stringResource(R.string.io_help_fan_hint)
    "CKPS" -> stringResource(R.string.io_help_ckps_hint)
    "REF_S" -> stringResource(R.string.io_help_ref_hint)
    "BL", "DE", "IGN_O5", "INJ_O5", "ADD_O1" -> stringResource(R.string.io_help_pwm_hint)
    "ADD_O2" -> if (secu3T) stringResource(R.string.io_help_pwm_hint) else null
    "TACH_O" -> stringResource(R.string.io_help_tach_hint) + " " + stringResource(R.string.io_help_knock_hint)
    "KSP_CS" -> stringResource(R.string.io_help_knock_hint)
    "ADD_I4" -> stringResource(R.string.io_help_chip_hint, "TPIC8101") +
        if (secu3T) " " + stringResource(R.string.io_help_ego_hint) else ""
    "ADD_I5", "ADD_I6", "ADD_I7", "ADD_I8" -> stringResource(R.string.io_help_chip_hint, "MCP3204")
    else -> null
}

@Composable
internal fun FirmwareIoGuide(onDismiss: () -> Unit) {
    val scroll = rememberScrollState()
    val resources = LocalResources.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(resources.getString(R.string.io_help_guide)) },
        text = {
            CompositionLocalProvider(LocalResources provides resources) {
                Column(Modifier.verticalScroll(scroll)) {
                    Group(R.string.editor_io_outputs)
                    Term("IGN_Ox / IGN_OUTx", R.string.io_help_ign_ox)
                    Term("INJ_Ox / INJ_OUTx", R.string.io_help_inj_ox)
                    Term("ADD_Ox / IGN_ADD_IOx / GPA6_O", R.string.io_help_add_ox)
                    Term("ECF", R.string.io_help_ecf)
                    Term("IE", R.string.io_help_ie)
                    Term("FE", R.string.io_help_fe)
                    Term("STBL_O / ST_BLOCK", R.string.io_help_stbl_o)
                    Term("FPMP_O / FL_PUMP", R.string.io_help_fpmp_o)
                    Term("PWRR_O / PWRRELAY", R.string.io_help_pwrr_o)
                    Term("CEL_O / CE", R.string.io_help_cel_o)
                    Term("EVAP_O", R.string.io_help_evap_o)
                    Term("O2SH_O", R.string.io_help_o2sh_o)
                    Term("COND_O", R.string.io_help_cond_o)
                    Term("TACH_O", R.string.io_help_tach_o)
                    Term("UNI_OUTx", R.string.io_help_uni_outx)
                    Term("SM_DIR", R.string.io_help_sm_dir)
                    Term("SM_STP", R.string.io_help_sm_stp)
                    Term("GD_DIR", R.string.io_help_gd_dir)
                    Term("GD_STP", R.string.io_help_gd_stp)
                    Term("IAC_PWM", R.string.io_help_iac_pwm)
                    Term("GD_PWM", R.string.io_help_gd_pwm)
                    Term("GASVAL_O", R.string.io_help_gasval_o)
                    Term("GRHEAT", R.string.io_help_grheat)
                    Term("VTACHOM", R.string.io_help_vtachom)
                    Term("HALL_OUT", R.string.io_help_hall_out)
                    Term("INTK_HEAT", R.string.io_help_intk_heat)
                    Term("STROBE", R.string.io_help_strobe)
                    Term("PWM1 / PWM2", R.string.io_help_pwm1)
                    Term("FL_CONS", R.string.io_help_fl_cons)
                    Term("KSP_CS", R.string.io_help_ksp_cs)
                    Term("CAN_CS", R.string.io_help_can_cs)
                    Term("ETC_PWM1", R.string.io_help_etc_pwm1)
                    Term("ETC_PWM2", R.string.io_help_etc_pwm2)
                    Group(R.string.editor_io_inputs)
                    Term("BL", R.string.io_help_bl)
                    Term("DE", R.string.io_help_de)
                    Term("CKPS", R.string.io_help_ckps)
                    Term("PS", R.string.io_help_ps)
                    Term("REF_S", R.string.io_help_ref_s)
                    Term("GAS_V", R.string.io_help_gas_v)
                    Term("IGN / IGN_I", R.string.io_help_ign)
                    Term("EPAS_I", R.string.io_help_epas_i)
                    Term("COND_I", R.string.io_help_cond_i)
                    Term("MAP_S / MAP_I", R.string.io_help_map_s)
                    Term("ADD_Ix", R.string.io_help_add_ix)
                    Term("GPA4_I", R.string.io_help_gpa4_i)
                    Term("LAMBDA", R.string.io_help_lambda)
                    Term("LAMBDA2", R.string.io_help_lambda2)
                    Term("AIR_TEMP", R.string.io_help_air_temp)
                    Term("SPD_SENS", R.string.io_help_spd_sens)
                    Term("MAP2", R.string.io_help_map2)
                    Term("GPS", R.string.io_help_gps)
                    Term("TEMP2", R.string.io_help_temp2)
                    Term("GRTEMP", R.string.io_help_grtemp)
                    Term("MAF", R.string.io_help_maf)
                    Term("MAPSEL0", R.string.io_help_mapsel0)
                    Term("BC_INPUT", R.string.io_help_bc_input)
                    Term("IGNTIM", R.string.io_help_igntim)
                    Term("INJPWC_I", R.string.io_help_injpwc_i)
                    Term("AUTO_I", R.string.io_help_auto_i)
                    Term("INPUTx", R.string.io_help_inputx)
                    Term("FTLS_I", R.string.io_help_ftls_i)
                    Term("EGTS_I", R.string.io_help_egts_i)
                    Term("OPS_I", R.string.io_help_ops_i)
                    Term("FTS_I", R.string.io_help_fts_i)
                    Term("REFPRS_I", R.string.io_help_refprs_i)
                    Term("ALTRN_I", R.string.io_help_altrn_i)
                    Term("FPS", R.string.io_help_fps)
                    Term("TPS2", R.string.io_help_tps2)
                    Term("APPS1", R.string.io_help_apps1)
                    Term("APPS2", R.string.io_help_apps2)
                    Term("OTS_I", R.string.io_help_ots_i)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(resources.getString(R.string.close)) } },
    )
}

@Composable
private fun Group(@StringRes title: Int) {
    Text(
        stringResource(title), Modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun Term(name: String, @StringRes description: Int) {
    Text(name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
    Text(stringResource(description), style = MaterialTheme.typography.bodyMedium)
}

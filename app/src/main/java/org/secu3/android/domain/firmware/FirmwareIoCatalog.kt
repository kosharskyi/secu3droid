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
package org.secu3.android.domain.firmware

/** Ordered choices and control availability for one FLASH revision, following FWIORemappingController. */
internal class FirmwareIoCatalog(private val io: FirmwareIoRemapping) {
    // A null label is the localized NONE choice, still backed by a real plug.
    data class Choice(val plugId: Int, val label: String?)

    data class Pin(
        val slot: FirmwareIoRemapping.Slot,
        val name: String,
        val isInput: Boolean,
        val enabled: Boolean,
        val inversionEnabled: Boolean,
        val choices: List<Choice>,
    )

    val pins = if (io.isSecu3T) secu3T() else secu3i()

    // The visible slots and their own plugs have identical direction and numbering.
    fun isInput(plugId: Int): Boolean = if (io.isSecu3T) {
        when (plugId) {
            in 10..12, in 16..20, 53, 56, 59, 60, 62, 63, 80, 85, in 87..92 -> true
            else -> false
        }
    } else {
        when (plugId) {
            in 21..31, in 34..39, in 69..73, in 78..80, 84, 86, in 89..104, 107 -> true
            else -> false
        }
    }

    // Manager uses the same set for inversion checks and protecting relocated default plugs.
    fun canMoveDefault(id: Int): Boolean = if (io.isSecu3T) {
        id in 0..6 || id in 8..10 || id == 13 || id == 18
    } else {
        id in 0..10 || id == 16 || id == 20 || id == 21 || id == 23
    }

    private fun pin(id: Int, names: List<String>, extra: List<String>, ids: List<Int>): Pin {
        val slot = io.slots[id]
        val addI4 = if (io.isSecu3T) 20 else 31
        val enabled = when {
            id == addI4 -> io.hasExtraIo
            id in 34..37 -> io.hasSpiAdc
            else -> true
        }
        val mapSensor = if (io.isSecu3T) 19 else 38
        val canInvert = enabled && id != mapSensor && (!canMoveDefault(id) || io.hasNonzeroInitMatch(id))
        val choices = buildList {
            for (plug in ids) {
                if (plug == id || !available(plug)) continue
                val label = when {
                    io.isSecu3T && id == 15 && plug in 4..5 -> "IGN_ADD_IO${plug - 3}"
                    !io.isSecu3T && id == 10 && plug == 86 -> "VTACHOM" // Manager uses IOP_VTACHOM here.
                    plug < FirmwareImage.SLOTS -> names[plug]
                    else -> extra[plug - FirmwareImage.SLOTS]
                }
                add(Choice(plug, label))
            }
            add(Choice(id, null))
        }
        return Pin(slot, names[id], isInput(id), enabled, canInvert, choices)
    }

    private fun available(plug: Int): Boolean {
        if (io.isSecu3T) return plug != 18 || io.canRemapCkps
        return when (plug) {
            23 -> io.canRemapCkps
            99 -> io.version >= 0x41
            100 -> io.version >= 0x42
            101 -> io.version >= 0x43
            in 102..106 -> io.version >= 0x44
            107 -> io.version >= 0x45
            else -> true
        }
    }

    private fun secu3T(): List<Pin> {
        val names = listOf(
            "IGN_OUT1", "IGN_OUT2", "IGN_OUT3", "IGN_OUT4", "ADD_O1", "ADD_O2", "ECF", "ST_BLOCK",
            "IE", "FE", "PS", "ADD_I1", "ADD_I2", "CE", "BL", "DE", "GAS_V", "REF_S", "CKPS", "MAP_S", "ADD_I4",
        )
        // Additional plug IDs start at 49 on both platforms.
        val extra = listOf(
            "FL_PUMP", "HALL_OUT", "STROBE", "PWRRELAY", "IGN", "IGN_OUT7", "IGN_OUT8", "BC_INPUT",
            "SM_DIR", "SM_STP", "MAPSEL0", "SPD_SENS", "INTK_HEAT", "LAMBDA", "AIR_TEMP",
            "UNI_OUT1", "UNI_OUT2", "UNI_OUT3", "UNI_OUT4", "UNI_OUT5", "UNI_OUT6",
            "INJ_OUT1", "INJ_OUT2", "INJ_OUT3", "INJ_OUT4", "IAC_PWM", "GD_DIR", "GD_STP", "GD_PWM",
            "INJ_OUT5", "INJ_OUT6", "COND_I", "O2SH_O", "PWM1", "PWM2", "FL_CONS", "AUTO_I", "VTACHOM",
            "INPUT1", "INPUT2", "MAF", "LAMBDA2", "IGNTIM", "MAP2",
        )
        val relays = listOf(49, 50, 51, 52)
        val ignition = listOf(0, 1, 2, 3, 4, 5, 54, 55)
        val injection = listOf(70, 71, 72, 73, 78, 79)
        val universal = listOf(64, 65, 66, 67, 68, 69)
        val outputs = relays + ignition + listOf(57, 58, 61)
        val common = outputs + injection + universal
        val pwm = listOf(75, 76, 81, 82, 83, 84, 86)
        val inputs = listOf(80, 85, 87, 88)
        return names.indices.map { id ->
            val ids = when (id) {
                0 -> relays + injection + ignition + listOf(57, 58)
                1 -> relays + listOf(57, 58, 61) + universal + injection + listOf(75, 76) + ignition + listOf(8, 9)
                2, 3 -> relays + listOf(57, 58, 61) + injection + universal + listOf(75, 76) + ignition + 81
                4, 5 -> common + pwm
                6 -> common + listOf(74, 77, 75, 76, 81)
                7 -> common + listOf(75, 76, 81, 6)
                8 -> common + listOf(75, 76, 81, 13, 6)
                9 -> common + listOf(75, 76, 81, 13)
                10 -> listOf(53, 56, 59, 60, 18) + inputs
                11 -> listOf(53, 56, 59, 62) + inputs
                12 -> listOf(53, 56, 59, 63) + inputs + 90
                13 -> common + listOf(75, 76, 81)
                14, 15 -> outputs + universal + pwm
                16 -> listOf(53, 56, 59) + inputs
                17 -> listOf(53, 10, 18, 56, 59, 60) + inputs
                18 -> emptyList()
                19 -> listOf(89)
                20 -> listOf(53, 90, 89, 91, 92)
                else -> error("Unknown SECU-3T slot $id")
            }
            pin(id, names, extra, ids)
        }
    }

    private fun secu3i(): List<Pin> {
        val names = listOf(
            "IGN_O1", "IGN_O2", "IGN_O3", "IGN_O4", "IGN_O5", "ECF", "INJ_O1", "INJ_O2", "INJ_O3", "INJ_O4",
            "INJ_O5", "BL", "DE", "STBL_O", "CEL_O", "FPMP_O", "PWRR_O", "EVAP_O", "O2SH_O", "COND_O", "ADD_O2",
            "PS", "REF_S", "CKPS", "ADD_I1", "ADD_I2", "ADD_I3", "GAS_V", "IGN_I", "COND_I", "EPAS_I", "ADD_I4",
            "TACH_O", "KSP_CS", "ADD_I5", "ADD_I6", "ADD_I7", "ADD_I8", "MAP_I", "GPA4_I", "GPA6_O",
        )
        val extra = listOf(
            "IGN_O6", "IGN_O7", "IGN_O8", "SM_DIR", "SM_STP", "GD_DIR", "GD_STP", "GD_PWM", "IAC_PWM",
            "HALL_OUT", "STROBE", "INTK_HEAT", "UNI_OUT1", "UNI_OUT2", "UNI_OUT3", "UNI_OUT4", "UNI_OUT5",
            "UNI_OUT6", "IE", "FE", "BC_INPUT", "MAPSEL0", "SPD_SENS", "LAMBDA", "AIR_TEMP", "CAN_CS",
            "INJ_O6", "INJ_O7", "INJ_O8", "IGNTIM", "MAP2", "TEMP2", "PWM1", "PWM2", "FL_CONS", "AUTO_I",
            "VTACHOM", "GRTEMP", "GRHEAT", "GASVAL_O", "FTLS_I", "EGTS_I", "OPS_I", "INJPWC_I",
            "INPUT1", "INPUT2", "REFPRS_I", "MAF", "FTS_I", "LAMBDA2", "GPS", "ALTRN_I", "FPS", "TPS2",
            "APPS1", "APPS2", "ETC_PWM1", "ETC_PWM2", "OTS_I",
        )
        val ignition = listOf(0, 1, 2, 3, 4, 49, 50, 51)
        val injection = listOf(6, 7, 8, 9, 10, 75, 76, 77)
        val universal = listOf(61, 62, 63, 64, 65, 66)
        val relays = listOf(60) + universal + listOf(67, 68)
        val outputs = listOf(52, 53, 54, 55, 58, 59) + relays
        val pwm = listOf(81, 82, 83, 85, 87)
        val inputs = listOf(84, 93, 94, 95)
        val sensors = listOf(93, 94, 96, 97, 72, 98, 99, 100, 101, 102, 103, 104, 107)
        return names.indices.map { id ->
            val ids = when (id) {
                0 -> outputs + ignition
                1 -> outputs + ignition + injection
                2, 3 -> outputs + ignition + injection + pwm
                4 -> outputs + 74 + injection + ignition + pwm + 106
                5 -> ignition + listOf(56, 57) + outputs + 74 + injection + 105
                6, 7 -> ignition + outputs + injection
                8, 9 -> ignition + outputs + injection + 87
                10 -> ignition + outputs + 74 + injection + listOf(81, 82, 83, 86, 87)
                11, 12 -> ignition + outputs + 74 + injection + listOf(81, 82, 83, 85)
                13, 14, 15, 17, 19 -> relays + listOf(87, 88)
                16 -> relays + listOf(87, 88, 20, 5)
                18 -> relays + listOf(87, 88, 5)
                20 -> relays + listOf(5, 87, 88, 16)
                21 -> listOf(69, 70, 71, 23) + inputs
                22 -> listOf(21, 23, 69, 70, 71) + inputs
                23 -> emptyList()
                24, 25 -> listOf(69, 70, if (id == 24) 72 else 73, 84, 93, 94, 86, 89, 90, 91, 92, 107, 97, 101)
                26 -> listOf(69, 70, 78, 80, 79, 84, 72, 98, 92, 90, 93, 94, 95, 89, 99, 100, 101, 102, 86, 91, 107, 97)
                27 -> listOf(69, 70) + inputs
                28, 30, 39 -> listOf(69, 70) + inputs + 100
                29 -> listOf(69, 70, 84, 93, 94, 100)
                31 -> listOf(69, 70, 78, 79, 80, 84, 90, 92, 93, 94, 96, 72, 98, 99, 100, 101, 102, 86, 91, 89, 107, 97)
                32 -> listOf(74) + universal + listOf(52, 53, 54, 55, 59, 60, 58) + injection + ignition + pwm
                33 -> listOf(74)
                34 -> listOf(78, 84, 86, 80, 79, 89, 90, 91, 92) + sensors
                35 -> listOf(84, 86, 89, 90, 91, 92, 80, 79) + sensors
                36, 37 -> listOf(84, 86, 80, 79, 89, 90, 91, 92) + sensors
                38 -> listOf(96)
                40 -> universal + listOf(60, 87)
                else -> error("Unknown SECU-3i slot $id")
            }
            pin(id, names, extra, ids)
        }
    }
}

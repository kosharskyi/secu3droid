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
package org.secu3.android.ui.sensors

import org.secu3.android.models.packets.input.FirmwareInfoPacket

/** Firmware-dependent availability of the additional raw ADC channels. Null means unknown. */
data class RawSensorCapabilities(
    val isSecu3T: Boolean? = null,
    val isTpic8101Enabled: Boolean? = null,
    val isAtmega1284: Boolean? = null,
) {
    fun isChannelVisible(channel: Int): Boolean = when {
        channel == 3 || channel in 5..8 -> isSecu3T != true
        else -> true
    }

    fun isChannelSupported(channel: Int): Boolean = when (channel) {
        3 -> isSecu3T != true
        4 -> isTpic8101Enabled != false
        in 5..8 -> isAtmega1284 != false && isSecu3T != true
        else -> true
    }

    companion object {
        val Unknown = RawSensorCapabilities()

        fun from(firmware: FirmwareInfoPacket?): RawSensorCapabilities = firmware?.let {
            RawSensorCapabilities(
                isSecu3T = it.isSecu3T,
                isTpic8101Enabled = it.isTPIC8101,
                isAtmega1284 = it.isATMEGA1284,
            )
        } ?: Unknown
    }
}

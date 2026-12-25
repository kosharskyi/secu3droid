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
package org.secu3.android.connection

import java.util.Locale

/** Shared normalization for Bluetooth identities stored in preferences and exposed by Android. */
internal object BluetoothDeviceAddress {
    fun normalize(value: String?): String? {
        val address = value?.trim()?.uppercase(Locale.ROOT) ?: return null
        return address.takeIf { ADDRESS_PATTERN.matches(it) }
    }

    fun matches(first: String?, second: String?): Boolean =
        normalize(first) != null && normalize(first) == normalize(second)

    fun <T> find(address: String?, candidates: Iterable<T>, candidateAddress: (T) -> String?): T? {
        val normalized = normalize(address) ?: return null
        return candidates.firstOrNull { matches(candidateAddress(it), normalized) }
    }

    private val ADDRESS_PATTERN = Regex("(?:[0-9A-F]{2}:){5}[0-9A-F]{2}")
}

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

import javax.inject.Inject

/** Accumulates one controller's unsent manual movement until it is flushed or discarded. */
class ManualPositionDelta @Inject constructor() {
    private var pending = 0

    fun add(direction: Int) {
        pending = (pending + direction.coerceIn(-1, 1)).coerceIn(MIN, MAX)
    }

    fun take(): Int = pending.also { pending = 0 }

    fun clear() {
        pending = 0
    }

    companion object {
        const val MIN = -127
        const val MAX = 127
    }
}

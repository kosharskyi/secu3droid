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
package org.secu3.android.models

/** Display convention for the ECU's 0...720 degree injection timing values. */
enum class InjectionTimingMode(
    val preferenceValue: String,
    val minValue: Float,
    val maxValue: Float,
) {
    Btdc720("btdc_720", 0f, 720f),
    Atdc720("atdc_720", 0f, 720f),
    Btdc360("btdc_360", -360f, 360f),
    Atdc360("atdc_360", -360f, 360f);

    /** Converts the ECU phase into the selected display convention, matching desktop behavior. */
    fun transform(source: Float): Float {
        if (!source.isFinite()) return source
        if (source > 720f) {
            val wrapped = source - 720f
            return when (this) {
                Btdc720 -> wrapped
                Atdc720 -> 720f - wrapped
                Btdc360 -> wrapped
                Atdc360 -> -wrapped
            }.let { if (it == 0f) 0f else it }
        }
        val transformed = when (this) {
            Btdc720 -> source
            Atdc720 -> 720f - source
            Btdc360 -> if (source < 360f) source else -(720f - source)
            Atdc360 -> -(if (source < 360f) source else -(720f - source))
        }
        return if (transformed == 0f) 0f else transformed
    }

    /** Converts an edited display angle to the ECU packet representation used by desktop. */
    fun toEcuAngle(display: Float): Float = when (this) {
        Btdc720 -> display
        Atdc720 -> 720f - display
        Btdc360 -> 720f + display
        Atdc360 -> 720f - display
    }

    companion object {
        val Default: InjectionTimingMode = Btdc720

        fun fromPreference(value: String?): InjectionTimingMode =
            entries.firstOrNull { it.preferenceValue == value } ?: Default
    }
}

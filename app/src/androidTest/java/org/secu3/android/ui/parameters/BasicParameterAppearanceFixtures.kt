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

import org.secu3.android.domain.parameters.TemperatureValues
import org.secu3.android.domain.parameters.IdlingValues

import androidx.compose.runtime.Composable
import org.secu3.android.domain.parameters.StarterValues
import org.secu3.android.domain.parameters.AnglesValues
import org.secu3.android.domain.parameters.CarburValues
import org.secu3.android.domain.parameters.KnockValues
import org.secu3.android.domain.parameters.AdcCorrectionsValues
import org.secu3.android.models.packets.out.params.KnockParamPacket
import org.secu3.android.ui.parameters.pages.compose.*

/** Loaded UI samples for rendering every basic parameter page outside ECU navigation. */
internal fun basicParameterAppearanceFixtures(): List<ParameterAppearanceFixture> = listOf(
    ParameterAppearanceFixture("starter") {
        StarterScreen(
            StarterValues(1, 2, 3f, 4f, 5, 6, 7f, 8f, 9f, 10f, 11, false, true),
            onEdit = {},
            onFlagChanged = { _, _ -> },
        )
    },
    ParameterAppearanceFixture("angles") {
        AnglesScreen(
            AnglesValues(1.25f, 2.25f, 3.25f, 4.25f, 5.25f, 0, false, true, false, 6.25f),
            onEdit = {},
            onFlagChanged = { _, _ -> },
        )
    },
    ParameterAppearanceFixture("idling") {
        IdlingScreen(
            IdlingValues(
                iFac1 = 1.5f, iFac2 = 2.5f, maxAngle = 3.5f, minAngle = 4.5f, targetRpm = 5,
                deadBandRpm = 6, turnOnTemperature = 7.5f, iacAddAfterExit = 8.5f, rpmAddOnRun = 9,
                proportionalNegative = 1.1f, integralNegative = 1.2f, proportionalPositive = 1.3f,
                integralPositive = 1.4f, transientThreshold1 = 1.5f, transientThreshold2 = 1.6f,
                integratorRpmLimit = 12, mapThreshold = 13.5f, iacMinimumPosition = 14.5f,
                iacMaximumPosition = 15.5f, iacDeadBandRpm = 16, differential = 1.7f,
                rigidityLoad = 1.8f, rigidityRpm = 1.9f, loadThreshold = 20.5f,
                regulatorEnabled = true, regulatorOnGas = false, proportionalMode = true,
                closedLoop = false, throttleAssistMap = true, closedLoopOnGas = false,
                worksWithIacRegulator = true,
            ),
            onEdit = {},
            onFlagChanged = { _, _ -> },
        )
    },
    ParameterAppearanceFixture("temperature") {
        TemperatureScreen(
            TemperatureValues(20f, 25f, 100, 2f, 3f, 900, 60f, true, false, true),
            onEdit = {},
            onFlagChanged = { _, _ -> },
        )
    },
    ParameterAppearanceFixture("adc-errors-corrections") {
        AdcErrorsCorrectionsScreen(
            AdcCorrectionsValues(
                1f, .125f, 1.1f, .25f, 1.2f, .375f, 1.3f, .5f,
                1.4f, .625f, 1.5f, .75f, 1.6f, .875f, 1.7f, 1f,
                1.8f, 1.125f, 1.9f, 1.25f, 2f, 1.375f, 2.1f, 1.5f, true,
            ),
            onEdit = {},
            onCompModeChanged = {},
        )
    },
    ParameterAppearanceFixture("dbw") {
        DbwScreen(
            org.secu3.android.domain.parameters.DbwValues(1f, 2f, 3f, 45f, 50f, .12f, 6f, 7f, 8f, 9f, 12.5f),
            org.secu3.android.domain.parameters.ParameterCapabilities.All,
            onEdit = {},
        )
    },
    ParameterAppearanceFixture("ltft") {
        LtftScreen(
            org.secu3.android.domain.parameters.LtftValues(0, 1f, 2f, 3f, .25f, 100f, 12f, -10f, 15f,
                800, 5000, 20f, 300f, 1.2f, 3.4f),
            onEdit = {},
            onMode = {},
        )
    },
    ParameterAppearanceFixture("knock") {
        KnockScreen(
            values = KnockValues.from(KnockParamPacket(
                useKnockChannel = 1, bpfFrequency = 0, kWndBeginAngle = 1.25f, kWndEndAngle = 2.25f,
                intTimeCost = 0, retardStep = 3.25f, advanceStep = 4.25f, maxRetard = 5.25f,
                threshold = 1.5f, recoveryDelay = 8, selectedChanels = 0xA5, knkctlThrd = 9.25f,
            )),
            bpfOptions = listOf("1 kHz", "2 kHz"),
            integrationOptions = listOf("10 ms", "20 ms"),
            onEdit = {},
            onEnable = {},
            onChannel = { _, _ -> },
            onSelector = { _, _ -> },
        )
    },
    ParameterAppearanceFixture("carbur") {
        CarburScreen(
            CarburValues(800, 1200, 850, 1250, .25f, 6.25f, 5f, 20f, 15f, 8000, 8100, false, 0, 15),
            options = listOf("1", "2", "3", "4", "5", "6", "no"),
            selectorCodes = listOf(0, 1, 2, 3, 4, 5, 15),
            onEdit = {},
            onInvers = {},
            onSelector = { _, _ -> },
        )
    },
)

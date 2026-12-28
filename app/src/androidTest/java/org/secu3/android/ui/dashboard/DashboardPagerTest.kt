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
package org.secu3.android.ui.dashboard

import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import org.secu3.android.domain.dashboard.DashboardTemplate
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.domain.dashboard.DashboardDeck
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.domain.dashboard.DashboardPages
import org.secu3.android.ui.compose.SecuComposeTheme

class DashboardPagerTest {
    @get:Rule val compose = createComposeRule()
    private val ids = listOf("A", "B", "C")
    private val settings = mutableStateOf(DashboardPages(true, ids))
    private val active = mutableStateOf("A")
    private val selections = mutableListOf<String>()
    private val pager get() = compose.onNodeWithTag("dashboard-pager")

    private fun show(fail: Boolean = false) {
        compose.setContent {
            SecuComposeTheme {
                DashboardPager(DashboardDeck(active.value, settings.value, ids.associateWith { DashboardLayout() },
                    ids.associateWith { it }), true, { _, to ->
                    if (fail) throw IOException()
                    selections += to
                    active.value = to
                }) { Text("Design $it") }
            }
        }
    }

    @Test fun requiresParallelFingersAndRejectsPinchingThirdContactAndStaggeredStarts() {
        show()
        pager.performTouchInput { swipeLeft() }
        for (case in 0..4) pager.performTouchInput {
            val first = Offset(width * .8f, height * .38f)
            val second = first.copy(y = height * .62f)
            down(0, first)
            if (case == 0) advanceEventTime(330)
            down(1, second)
            updatePointerTo(0, first.copy(x = width * .35f))
            updatePointerTo(1, second.copy(x = width * when (case) { 1 -> .8f; 2 -> .95f; else -> .35f }))
            move()
            if (case == 3) { down(2, center); up(2) }
            if (case == 4) cancel() else { up(0); up(1) }
        }
        compose.runOnIdle { assertEquals(emptyList<String>(), selections) }
        pager.performTouchInput {
            down(0, Offset(width * .8f, height * .38f))
            down(1, Offset(width * .8f, height * .62f))
            updatePointerTo(0, Offset(width * .25f, height * .38f))
            updatePointerTo(1, Offset(width * .25f, height * .62f))
            move()
            up(1)
            up(0)
        }
        compose.runOnIdle { assertEquals(listOf("B"), selections) }
    }

    @Test fun distanceAndHysteresisControlTheCommitWithoutFling() {
        show()
        for (percent in listOf(20, 30, 40)) {
            compose.runOnIdle { settings.value = settings.value.copy(twoFingers = false, thresholdPercent = percent) }
            fun drag(vararg distances: Int) = pager.performTouchInput {
                val start = Offset(width * .78f, center.y)
                down(start)
                distances.forEach { moveTo(start.copy(x = start.x - width * it / 100f), 10) }
                up()
            }
            drag(percent - 2)
            drag(percent + 3, percent - 7)
            pager.performTouchInput { swipe(center, Offset(width * .1f, height * .1f)) }
            compose.runOnIdle { assertEquals("A", active.value) }
            drag(percent + 3, percent - 3)
            compose.runOnIdle { assertEquals("B", active.value) }
            compose.runOnIdle { active.value = "A" }
        }
        assertEquals(listOf("B", "B", "B"), selections)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun onlyTwoCanvasesDuringSwipeAndResizeCancelsAcrossWindows() {
        val windows = listOf(DpSize(360.dp, 800.dp), DpSize(800.dp, 360.dp), DpSize(800.dp, 1280.dp),
            DpSize(1280.dp, 800.dp), DpSize(320.dp, 460.dp))
        val size = mutableStateOf(windows.first())
        val layouts = ids.zip(listOf(DashboardTemplate.Classic, DashboardTemplate.Monitoring, DashboardTemplate.Sport))
            .associate { (id, template) -> id to template.layout() }
        val deck = DashboardDeck("A", settings.value.copy(twoFingers = false), layouts, ids.associateWith { it })
        val catalog = SensorPresentationCatalog()
        val renderer = GaugeDialRenderer()
        val bars = DashboardBarRenderer()
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size.value)) {
                SecuComposeTheme {
                    DashboardPager(deck, true, { _, id -> selections += id }) {
                        DashboardCanvas(layouts.getValue(it), catalog, renderer, bars, Modifier.fillMaxSize())
                    }
                }
            }
        }
        val canvases = compose.onAllNodesWithTag("dashboard-canvas")
        for ((index, window) in windows.withIndex()) {
            compose.runOnIdle { size.value = window }
            canvases.assertCountEquals(1)
            pager.performTouchInput {
                down(Offset(width * .8f, center.y))
                moveTo(Offset(width * .35f, center.y))
            }
            canvases.assertCountEquals(2)
            compose.onNodeWithTag("dashboard-page-indicator").assertIsDisplayed()
            compose.runOnIdle { size.value = windows[(index + 1) % windows.size] }
            pager.performTouchInput { up() }
            canvases.assertCountEquals(1)
            compose.runOnIdle { assertEquals(emptyList<String>(), selections) }
        }
    }

    @Test fun failedWriteReturnsToActivePage() {
        settings.value = settings.value.copy(twoFingers = false)
        show(fail = true)
        pager.performTouchInput { swipe(Offset(width * .8f, center.y), Offset(width * .2f, center.y)) }
        compose.onNodeWithText("Design A").assertIsDisplayed()
        compose.onNodeWithText("Design B").assertDoesNotExist()
        compose.onNodeWithTag("dashboard-page-indicator").assertIsDisplayed()
    }
}

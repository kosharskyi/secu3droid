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

import android.content.pm.ActivityInfo
import android.view.Window
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardTelemetry
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.compose.SecuComposeTheme

@Composable
internal fun DashboardRoute(
    entry: NavBackStackEntry,
    isCurrent: Boolean,
    showTripSummary: Boolean,
    onBannerBlocked: (Boolean) -> Unit,
    activity: MainActivity,
    darkTheme: Boolean?,
    restricted: Boolean = false,
    onOpenSettings: () -> Unit,
) {
    val viewModel: DashboardViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val saved by viewModel.layout.collectAsStateWithLifecycle(initialValue = null)
    val timingMode = viewModel.timingMode.collectAsStateWithLifecycle(initialValue = null).value
    val deck = saved?.getOrNull()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Keep the same subscription on the first swipe from an unlisted gallery design.
    val selected = remember(deck) {
        if (deck?.pages?.available == true) deck.layouts.filterKeys { it in deck.pages.designIds }
        else deck?.layouts
    }
    val layouts = remember(selected, isCurrent) { deck?.layouts }
    var readings by remember(layouts, isCurrent, timingMode) { mutableStateOf(emptyMap<String, DashboardTelemetry>()) }
    val telemetry = readings[deck?.activeId] ?: DashboardTelemetry()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val player = rememberAlertPlayer()
    LaunchedEffect(lifecycle, layouts, timingMode, viewModel, isCurrent, showTripSummary) {
        if (!isCurrent || layouts == null || timingMode == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                val active = snapshotFlow { saved?.getOrNull()?.activeId ?: layouts.keys.first() }
                viewModel.telemetry(layouts, active, timingMode, showTripSummary) { band ->
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) player.play(band)
                }.collect {
                    if (it[saved?.getOrNull()?.activeId]?.alerts.isNullOrEmpty()) player.stop()
                    readings = it
                }
            } finally {
                player.stop()
                readings = emptyMap()
            }
        }
    }
    val result = summary.takeIf { showTripSummary && isCurrent && !restricted }
    SideEffect { onBannerBlocked(result != null) }
    DashboardTheme(darkTheme = darkTheme) {
        if (!restricted) TripMessages(viewModel)
        Surface(color = MaterialTheme.colorScheme.background) {
            if (result != null) {
                DashboardTripSummary(result, viewModel::dismissSummary)
                return@Surface
            }
            Box(
                if (restricted) Modifier.fillMaxSize()
                else Modifier.fillMaxSize().tripResetKey(telemetry.trip.resetKey, viewModel::resetTrip),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    deck != null && timingMode != null -> DashboardPager(
                        deck, enabled = isCurrent && !restricted, onSelect = viewModel::selectPage,
                    ) { id ->
                        DashboardCanvas(
                            deck.layouts.getValue(id), viewModel.presentationCatalog, viewModel.gaugeDialRenderer,
                            viewModel.barRenderer, Modifier.fillMaxSize(),
                            telemetry = readings[id] ?: DashboardTelemetry(), timingMode = timingMode,
                            animateAlerts = id == deck.activeId && isCurrent,
                        )
                    }
                    saved == null || timingMode == null -> CircularProgressIndicator()
                    else -> Text(stringResource(R.string.dashboard_editor_load_error))
                }
                DashboardControls(onClick = onOpenSettings, label = R.string.dashboard_settings_title)
            }
        }
    }
}

@Composable
internal fun DashboardTheme(darkTheme: Boolean?, content: @Composable () -> Unit) {
    SecuComposeTheme(darkTheme = darkTheme) {
        val inheritedColors = MaterialTheme.colorScheme
        val warmLightColors = inheritedColors.copy(
            background = Color(0xFFD9C7AC),
            onBackground = Color(0xFF2E241B),
            surface = Color(0xFFE9DCC8),
            onSurface = Color(0xFF2E241B),
            surfaceDim = Color(0xFFD0BFA5),
            surfaceBright = Color(0xFFF2E7D6),
            surfaceContainerLowest = Color(0xFFF4EADB),
            surfaceContainerLow = Color(0xFFEFE3D1),
            surfaceContainer = Color(0xFFE9DCC8),
            surfaceContainerHigh = Color(0xFFE3D4BD),
            surfaceContainerHighest = Color(0xFFDDCDB4),
            surfaceVariant = Color(0xFFE3D4BD),
            onSurfaceVariant = Color(0xFF493A2C),
            outline = Color(0xFF786550),
            outlineVariant = Color(0xFFC2AF93),
        )
        val colors = if (inheritedColors.background.luminance() >= 0.5f) {
            warmLightColors
        } else {
            inheritedColors
        }
        MaterialTheme(colorScheme = colors) {
            CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
        }
    }
}

@Composable
internal fun DashboardWindowEffect(activity: MainActivity) {
    val previous = rememberSaveable(saver = DashboardWindowState.Saver) {
        DashboardWindowState.capture(activity.window)
    }
    DisposableEffect(activity) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            if (!activity.isChangingConfigurations) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
    LaunchedEffect(activity) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            previous.enterDashboard(activity.window)
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                previous.restore(activity.window)
            }
        }
    }
}

@Composable
internal fun DashboardSystemBars(window: Window, fullscreen: Boolean) {
    LifecycleResumeEffect(window, fullscreen) {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            if (fullscreen) {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            } else {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                show(WindowInsetsCompat.Type.systemBars())
            }
        }
        // DashboardWindowEffect restores the original window only when leaving the flow.
        onPauseOrDispose {}
    }
}

private data class DashboardWindowState(
    val systemBarsBehavior: Int,
    val visibleSystemBarsMask: Int,
) {
    fun enterDashboard(window: Window) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
    }

    fun restore(window: Window) {
        WindowCompat.setDecorFitsSystemWindows(window, true)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = this@DashboardWindowState.systemBarsBehavior
            show(visibleSystemBarsMask)
            hide(WindowInsetsCompat.Type.systemBars() and visibleSystemBarsMask.inv())
        }
    }

    companion object {
        val Saver = mapSaver(
            save = { state ->
                mapOf(
                    "systemBarsBehavior" to state.systemBarsBehavior,
                    "visibleSystemBarsMask" to state.visibleSystemBarsMask,
                )
            },
            restore = { saved ->
                DashboardWindowState(
                    systemBarsBehavior = saved.getValue("systemBarsBehavior") as Int,
                    visibleSystemBarsMask = saved.getValue("visibleSystemBarsMask") as Int,
                )
            },
        )

        fun capture(window: Window): DashboardWindowState {
            val rootInsets = ViewCompat.getRootWindowInsets(window.decorView)
            val systemBarTypes = listOf(
                WindowInsetsCompat.Type.statusBars(),
                WindowInsetsCompat.Type.navigationBars(),
                WindowInsetsCompat.Type.captionBar(),
                WindowInsetsCompat.Type.systemOverlays(),
            )
            return DashboardWindowState(
                systemBarsBehavior = WindowInsetsControllerCompat(window, window.decorView).systemBarsBehavior,
                visibleSystemBarsMask = systemBarTypes.fold(0) { mask, type ->
                    if (rootInsets?.isVisible(type) != false) mask or type else mask
                },
            )
        }
    }
}

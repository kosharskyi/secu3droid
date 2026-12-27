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
package org.secu3.android.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import org.secu3.android.ui.start.StartRoute
import org.secu3.android.ui.start.ConnectionEntryEffect
import org.secu3.android.ui.home.HomeRoute
import org.secu3.android.ui.appupdate.AppUpdateBanner
import org.secu3.android.ui.appupdate.AppUpdateRoute
import org.secu3.android.ui.appupdate.AppUpdateViewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.navigation
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.collect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.secu3.android.utils.prefs.AppearanceMode
import org.secu3.android.utils.prefs.UserPrefs
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.ui.errors.ErrorsRoute
import org.secu3.android.ui.firmware.FirmwareRoute
import org.secu3.android.ui.logger.SecuLogsRoute
import org.secu3.android.ui.logger.player.LOG_FILENAME_ARGUMENT
import org.secu3.android.ui.logger.player.LogPlayerRoute
import org.secu3.android.ui.logger.settings.LogSettingsRoute
import org.secu3.android.ui.ltft.LtftMapsRoute
import org.secu3.android.ui.parameters.ParametersRoute
import org.secu3.android.domain.parameters.ParameterSourceModule
import org.secu3.android.ui.firmwareeditor.firmwareEditorViewModel
import org.secu3.android.ui.firmwareeditor.FirmwareIoRoute
import org.secu3.android.ui.parameters.settings.ParameterSettingsRoute
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.settings.AboutScreen
import org.secu3.android.ui.settings.ThirdPartyLicensesScreen
import org.secu3.android.ui.settings.LicenseDetailsScreen
import org.secu3.android.ui.settings.SettingsRoute
import org.secu3.android.ui.dashboard.DASHBOARD_DESIGN_ID_ARGUMENT
import org.secu3.android.ui.dashboard.DashboardTransferDialog
import org.secu3.android.ui.dashboard.DashboardRoute
import org.secu3.android.ui.dashboard.DashboardSettingsRoute
import org.secu3.android.ui.dashboard.DashboardTripRoute
import org.secu3.android.ui.dashboard.DashboardSystemBars
import org.secu3.android.ui.dashboard.DashboardWindowEffect
import org.secu3.android.ui.dashboard.DashboardEditorRoute
import org.secu3.android.ui.sensors.SensorsRoute
import org.secu3.android.ui.sensors.settings.SensorsSettingsRoute
import org.secu3.android.ui.diagnostics.DiagnosticsRoute
import org.secu3.android.ui.diagnostics.DiagnosticsViewModel
import org.secu3.android.ui.diagnostics.DiagnosticAdditionalDialogContent

internal const val FIRMWARE_TOOLS_ROUTE = "firmware-tools"
internal const val FIRMWARE_EDITOR_ROUTE = "firmware-editor"
internal const val FIRMWARE_IO_ROUTE = "firmware-io"
internal const val FIRMWARE_PARAMETERS_ROUTE = "firmware-parameters"
internal const val START_ROUTE = "start"
internal const val APP_UPDATE_ROUTE = "app_update"
internal const val HOME_ROUTE = "home"
internal const val PARAMETERS_ROUTE = "parameters"
internal const val PARAMETER_SETTINGS_ROUTE = "parameter-settings"
internal const val SETTINGS_ROUTE = "settings"
internal const val ABOUT_ROUTE = "about"
internal const val LICENSES_ROUTE = "third-party-licenses"
internal const val LICENSE_DETAILS_ROUTE = "$LICENSES_ROUTE/{componentId}"
internal const val ERRORS_ROUTE = "errors"
internal const val LTFT_MAPS_ROUTE = "ltft-maps"
internal const val LOGS_ROUTE = "logs"
private const val LOG_PLAYER_PATH = "log-player"
internal const val LOG_PLAYER_ROUTE = "$LOG_PLAYER_PATH/{$LOG_FILENAME_ARGUMENT}"
internal const val LOG_SETTINGS_ROUTE = "log-settings"
internal const val FIRMWARE_ROUTE = "firmware"
internal const val DASHBOARD_ROUTE = "dashboard"
internal const val DASHBOARD_TRIP_ROUTE = "dashboard-trip"
internal const val OFFLINE_DASHBOARDS_ROUTE = "offline-dashboards"
internal const val DASHBOARD_SETTINGS_ROUTE = "dashboard-settings"
internal const val DASHBOARD_EDITOR_PATH = "dashboard-editor"
internal const val DASHBOARD_EDITOR_ROUTE = "$DASHBOARD_EDITOR_PATH/{$DASHBOARD_DESIGN_ID_ARGUMENT}"
internal const val DASHBOARD_WAKE_HANDLED = "dashboard-wake-handled"
private const val DASHBOARD_DARK_THEME_KEY = "dashboard-dark-theme"
internal const val SENSORS_ROUTE = "sensors"
internal const val SENSOR_SETTINGS_ROUTE = "sensor-settings"
internal const val DIAGNOSTICS_GRAPH_ROUTE = "diagnostics-graph"
internal const val DIAGNOSTICS_ROUTE = "diagnostics"
internal const val DIAGNOSTICS_ADDITIONAL_ROUTE = "diagnostics-additional"

@Composable
internal fun RootNavigation(activity: MainActivity) {
    fun openLink(url: String, scope: String) {
        fun reportFailure() {
            activity.uiMessageQueue.publish(R.string.about_link_unavailable, UiMessageDuration.SHORT, scope = scope)
        }
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            reportFailure()
        } catch (_: SecurityException) {
            reportFailure()
        }
    }

    var settings by remember(activity.userPrefs) { mutableStateOf<UserPrefs.Settings?>(null) }
    var loadFailed by remember(activity.userPrefs) { mutableStateOf(false) }
    LaunchedEffect(activity.userPrefs) {
        activity.userPrefs.observeSettings { loadFailed = true }.collect {
            settings = it
            loadFailed = false
        }
    }
    if (settings == null) {
        SecuComposeTheme(darkTheme = isSystemInDarkTheme()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (loadFailed) {
                    Text(
                        text = stringResource(R.string.preferences_storage_error),
                        modifier = Modifier.padding(16.dp),
                    )
                } else CircularProgressIndicator()
            }
        }
        return
    }
    val startDestination = rememberSaveable {
        when {
            activity.restoreFirmwareTools -> FIRMWARE_TOOLS_ROUTE
            settings!!.isDashboardModeEnabled -> DASHBOARD_ROUTE
            else -> START_ROUTE
        }
    }
    val appearance = settings!!.appearanceMode
    val systemDark = isSystemInDarkTheme()
    val dark = when (appearance) {
        AppearanceMode.System -> systemDark
        AppearanceMode.Light -> false
        AppearanceMode.Dark -> true
    }
    val navController = rememberNavController()
    val currentEntry by navController.currentBackStackEntryAsState()
    // Start ↔ Home may replace the entire graph, including its ViewModelStore.
    val updates: AppUpdateViewModel = viewModel(viewModelStoreOwner = activity)
    val update by updates.uiState.collectAsStateWithLifecycle()
    val tag = update.release?.tagName
    val route = currentEntry?.destination?.route
    val locked = activity.lockedDashboard
    val allowsBanner = !locked && (route == START_ROUTE || route == HOME_ROUTE || route == DASHBOARD_ROUTE)
    val lifecycleState by activity.lifecycle.currentStateAsState()
    var bannerBlocked by remember(currentEntry) { mutableStateOf(false) }
    val openUpdate: (() -> Unit)? = tag?.let { releaseTag ->
        {
            updates.dismissBanner(releaseTag)
            navController.navigate(APP_UPDATE_ROUTE) { launchSingleTop = true }
        }
    }
    LaunchedEffect(route, bannerBlocked) {
        if (route == null) return@LaunchedEffect
        if (!allowsBanner || bannerBlocked) updates.hideShownBanner()
        if (route != APP_UPDATE_ROUTE) updates.cancelPendingPermission()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (!activity.isChangingConfigurations) updates.hideShownBanner()
    }
    var trackedEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    SideEffect { activity.updateActiveComposeRoute(route) }
    LaunchedEffect(currentEntry, locked) {
        activity.onRootDestinationChanged(currentEntry?.destination)
        val entryId = currentEntry?.id
        val screen = when (route) {
            FIRMWARE_TOOLS_ROUTE -> "firmware_tools"
            FIRMWARE_EDITOR_ROUTE -> "firmware_editor"
            FIRMWARE_IO_ROUTE -> "firmware_io"
            FIRMWARE_PARAMETERS_ROUTE -> "firmware_parameters"
            START_ROUTE -> "start"
            APP_UPDATE_ROUTE -> "app_update"
            HOME_ROUTE -> "home"
            PARAMETERS_ROUTE -> "parameters"
            PARAMETER_SETTINGS_ROUTE -> "parameter_settings"
            SETTINGS_ROUTE -> "settings"
            ERRORS_ROUTE -> "errors"
            LTFT_MAPS_ROUTE -> "ltft_maps"
            LOGS_ROUTE -> "logs"
            LOG_PLAYER_ROUTE -> "log_player"
            LOG_SETTINGS_ROUTE -> "log_settings"
            FIRMWARE_ROUTE -> "firmware"
            DASHBOARD_ROUTE -> "dashboard"
            DASHBOARD_SETTINGS_ROUTE, OFFLINE_DASHBOARDS_ROUTE -> "dashboard_settings"
            DASHBOARD_TRIP_ROUTE -> "dashboard_trip"
            DASHBOARD_EDITOR_ROUTE -> "dashboard_editor"
            SENSORS_ROUTE -> "sensors"
            SENSOR_SETTINGS_ROUTE -> "sensor_settings"
            DIAGNOSTICS_ROUTE -> "diagnostics"
            else -> null
        }
        if (entryId != null && entryId != trackedEntryId) {
            trackedEntryId = entryId
            screen?.let(activity.usageAnalytics::logScreenOpened)
        }
    }
    DisposableEffect(navController, activity) {
        activity.attachRootNavController(navController)
        onDispose {
            activity.detachRootNavController(navController)
        }
    }
    SideEffect { activity.applyAppearance(dark) }
    if (activity.isDashboardRoute(route)) {
        DashboardWindowEffect(activity)
        if (route == DASHBOARD_ROUTE || route == DASHBOARD_TRIP_ROUTE) {
            DashboardSystemBars(activity.window, fullscreen = route == DASHBOARD_ROUTE)
        }
    }
    SecuComposeTheme(darkTheme = dark) {
      if (!locked) DashboardTransferDialog(activity.dashboardTransfer, settings!!.injectionTimingMode)
      Box(Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
        ) {
            composable(START_ROUTE) { entry ->
                StartRoute(
                    entry, activity,
                    onDashboards = {
                        if (navController.currentBackStackEntry === entry) navController.navigate(OFFLINE_DASHBOARDS_ROUTE)
                    },
                    onAppUpdate = openUpdate,
                ) { blocked ->
                    if (currentEntry === entry) bannerBlocked = blocked
                }
            }
            composable(FIRMWARE_TOOLS_ROUTE) { entry ->
                org.secu3.android.ui.firmwaretools.FirmwareToolsRoute(
                    entry, activity,
                    onBack = { if (navController.currentBackStackEntry === entry) activity.openStart() },
                    onEditor = {
                        if (navController.currentBackStackEntry === entry) navController.navigate(FIRMWARE_EDITOR_ROUTE)
                    },
                )
            }
            composable(FIRMWARE_EDITOR_ROUTE) { entry ->
                val parent = remember(entry) { navController.getBackStackEntry(FIRMWARE_TOOLS_ROUTE) }
                org.secu3.android.ui.firmwareeditor.FirmwareEditorRoute(
                    firmwareEditorViewModel(parent, activity),
                    onParameters = {
                        if (navController.currentBackStackEntry === entry) navController.navigate(FIRMWARE_PARAMETERS_ROUTE)
                    },
                    onIoRemapping = {
                        if (navController.currentBackStackEntry === entry) navController.navigate(FIRMWARE_IO_ROUTE)
                    },
                    onBack = { if (navController.currentBackStackEntry === entry) navController.popBackStack() },
                )
            }
            composable(FIRMWARE_IO_ROUTE) { entry ->
                val parent = remember(entry) { navController.getBackStackEntry(FIRMWARE_TOOLS_ROUTE) }
                FirmwareIoRoute(firmwareEditorViewModel(parent, activity)) {
                    if (navController.currentBackStackEntry === entry) navController.popBackStack()
                }
            }
            composable(HOME_ROUTE) { entry ->
                HomeRoute(
                    entry, activity, activeRoute = currentEntry?.destination?.route,
                    onAppUpdate = openUpdate,
                    onBannerBlocked = { if (currentEntry === entry) bannerBlocked = it },
                    onStart = { activity.openStart() },
                    onDashboard = { activity.openDashboard() },
                    onSensors = { activity.openSensors() },
                    onParameters = { activity.openParameters() },
                    onErrors = { activity.openErrors() },
                    onLogs = { activity.openLogs() },
                    onSettings = { activity.openSettings() },
                    onFirmware = { activity.openFirmware() },
                    onDiagnostics = { activity.openDiagnostics() },
                )
            }
            composable(APP_UPDATE_ROUTE) {
                AppUpdateRoute(updates, activity, onBack = { navController.popBackStack() })
            }
            composable(PARAMETERS_ROUTE) { entry ->
                ParametersRoute(
                    entry,
                    activity,
                    injectionTimingMode = settings!!.injectionTimingMode,
                    onNavigateUp = { navController.popBackStack() },
                    onOpenLtftMaps = { navController.navigate(LTFT_MAPS_ROUTE) { launchSingleTop = true } },
                    onOpenSettings = { navController.navigate(PARAMETER_SETTINGS_ROUTE) { launchSingleTop = true } },
                )
            }
            composable(
                FIRMWARE_PARAMETERS_ROUTE,
                arguments = listOf(navArgument(ParameterSourceModule.FIRMWARE_ARGUMENT) {
                    type = NavType.BoolType
                    defaultValue = true
                }),
            ) { entry ->
                val parent = remember(entry) { navController.getBackStackEntry(FIRMWARE_TOOLS_ROUTE) }
                val editor = firmwareEditorViewModel(parent, activity)
                ParametersRoute(
                    entry, activity, editor = editor,
                    injectionTimingMode = settings!!.injectionTimingMode,
                    onNavigateUp = { if (navController.currentBackStackEntry === entry) navController.popBackStack() },
                    onOpenLtftMaps = {},
                    onOpenSettings = {
                        if (navController.currentBackStackEntry === entry) navController.navigate(PARAMETER_SETTINGS_ROUTE)
                    },
                )
            }
            composable(PARAMETER_SETTINGS_ROUTE) { entry ->
                ParameterSettingsRoute(entry, activity, onNavigateUp = { navController.popBackStack() })
            }
            composable(SETTINGS_ROUTE) { entry ->
                SettingsRoute(
                    entry,
                    activity,
                    onNavigateUp = { navController.popBackStack() },
                    onOpenAbout = { navController.navigate(ABOUT_ROUTE) { launchSingleTop = true } },
                )
            }
            composable(ABOUT_ROUTE) {
                AboutScreen(
                    onNavigateUp = { navController.popBackStack() },
                    onOpenLink = { openLink(it, ABOUT_ROUTE) },
                    onOpenLicenses = { navController.navigate(LICENSES_ROUTE) { launchSingleTop = true } },
                )
            }
            composable(LICENSES_ROUTE) {
                ThirdPartyLicensesScreen(
                    activity.thirdPartyLicenses,
                    onNavigateUp = { navController.popBackStack() },
                    onOpenComponent = { id -> navController.navigate("$LICENSES_ROUTE/$id") { launchSingleTop = true } },
                )
            }
            composable(LICENSE_DETAILS_ROUTE) { entry ->
                LicenseDetailsScreen(
                    activity.thirdPartyLicenses,
                    entry.arguments?.getString("componentId").orEmpty(),
                    onNavigateUp = { navController.popBackStack() },
                    onOpenLink = { openLink(it, LICENSE_DETAILS_ROUTE) },
                )
            }
            composable(ERRORS_ROUTE) { entry ->
                ErrorsRoute(
                    entry,
                    activity,
                    onNavigateUp = { navController.popBackStack() },
                )
            }
            composable(LTFT_MAPS_ROUTE) { entry ->
                LtftMapsRoute(entry, activity, onNavigateUp = { navController.popBackStack() })
            }
            composable(LOGS_ROUTE) { entry ->
                SecuLogsRoute(
                    entry,
                    activity,
                    onNavigateUp = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(LOG_SETTINGS_ROUTE) { launchSingleTop = true } },
                    onOpenLog = { file ->
                        if (navController.currentDestination?.route == LOGS_ROUTE) {
                            navController.navigate("$LOG_PLAYER_PATH/${Uri.encode(file.name)}")
                        }
                    },
                )
            }
            composable(
                route = LOG_PLAYER_ROUTE,
                arguments = listOf(navArgument(LOG_FILENAME_ARGUMENT) { type = NavType.StringType }),
            ) { entry ->
                LogPlayerRoute(entry, activity, onNavigateUp = { navController.popBackStack() })
            }
            composable(LOG_SETTINGS_ROUTE) { entry ->
                LogSettingsRoute(entry, activity, onNavigateUp = { navController.popBackStack() })
            }
            dialog(FIRMWARE_ROUTE, dialogProperties = DialogProperties(usePlatformDefaultWidth = false)) { entry ->
                FirmwareRoute(entry, activity, onDismiss = { navController.popBackStack() })
            }
            composable(DASHBOARD_ROUTE) { entry ->
                LaunchedEffect(entry) {
                    if (navController.currentBackStackEntry !== entry) return@LaunchedEffect
                    if (entry.savedStateHandle.get<Boolean>(DASHBOARD_WAKE_HANDLED) == true) return@LaunchedEffect
                    entry.savedStateHandle[DASHBOARD_WAKE_HANDLED] = true
                    // Automatic cold starts need a verified token. External files must never wake the screen.
                    val startup = startDestination == DASHBOARD_ROUTE && navController.previousBackStackEntry == null
                    if (!startup || activity.intent.action == Intent.ACTION_MAIN) {
                        activity.wakeScreen(allowLockedDashboard = false)
                    }
                }
                if (settings!!.isDashboardModeEnabled) ConnectionEntryEffect(entry, activity)
                BackHandler(enabled = locked || navController.previousBackStackEntry == null) {
                    if (locked) activity.requestUnlock {
                        if (navController.currentBackStackEntry === entry) {
                            if (navController.previousBackStackEntry == null) activity.leaveStartupDashboard()
                            else navController.popBackStack()
                        }
                    } else activity.leaveStartupDashboard()
                }
                val darkTheme by entry.savedStateHandle
                    .getStateFlow<Boolean?>(DASHBOARD_DARK_THEME_KEY, null)
                    .collectAsStateWithLifecycle()
                DashboardRoute(
                    entry = entry,
                    isCurrent = currentEntry === entry,
                    onBannerBlocked = { if (currentEntry === entry) bannerBlocked = it },
                    restricted = locked,
                    showTripSummary = settings!!.isDashboardModeEnabled && settings!!.showTripSummary,
                    activity = activity,
                    darkTheme = darkTheme,
                    onOpenSettings = {
                        val open = {
                            if (navController.currentBackStackEntry === entry) {
                                navController.navigate(DASHBOARD_SETTINGS_ROUTE) { launchSingleTop = true }
                            }
                        }
                        if (activity.lockedDashboard) activity.requestUnlock(open) else open()
                    },
                )
                if (locked && currentEntry === entry && settings!!.canShowLockedDashboard) {
                    DisposableEffect(activity) {
                        activity.showDashboardOverKeyguard(true)
                        activity.revealDashboard()
                        onDispose { activity.showDashboardOverKeyguard(false) }
                    }
                }
            }
            for (galleryRoute in listOf(DASHBOARD_SETTINGS_ROUTE, OFFLINE_DASHBOARDS_ROUTE)) {
                composable(galleryRoute) { entry ->
                    if (navController.currentBackStackEntry !== entry) return@composable
                    val offline = galleryRoute == OFFLINE_DASHBOARDS_ROUTE
                    val dashboardState = remember(entry) {
                        if (offline) entry.savedStateHandle else navController.getBackStackEntry(DASHBOARD_ROUTE).savedStateHandle
                    }
                    val darkTheme by dashboardState
                        .getStateFlow<Boolean?>(DASHBOARD_DARK_THEME_KEY, null)
                        .collectAsStateWithLifecycle()
                    DashboardSettingsRoute(
                        entry = entry,
                        onOpenTrip = if (offline) null else {
                            { navController.navigate(DASHBOARD_TRIP_ROUTE) { launchSingleTop = true } }
                        },
                        activity = activity,
                        darkTheme = darkTheme,
                        timingMode = settings!!.injectionTimingMode,
                        onDarkThemeChange = { dashboardState[DASHBOARD_DARK_THEME_KEY] = it },
                        onOpenEditor = { id ->
                            if (navController.currentBackStackEntry === entry) {
                                navController.navigate("$DASHBOARD_EDITOR_PATH/${Uri.encode(id)}")
                            }
                        },
                        onNavigateUp = { navController.popBackStack() },
                    )
                }
            }
            composable(DASHBOARD_TRIP_ROUTE) { entry ->
                val dashboardEntry = remember(entry) { navController.getBackStackEntry(DASHBOARD_ROUTE) }
                val darkTheme by dashboardEntry.savedStateHandle
                    .getStateFlow<Boolean?>(DASHBOARD_DARK_THEME_KEY, null)
                    .collectAsStateWithLifecycle()
                DashboardTripRoute(dashboardEntry, activity, darkTheme, onNavigateUp = { navController.popBackStack() })
            }
            composable(
                route = DASHBOARD_EDITOR_ROUTE,
                arguments = listOf(navArgument(DASHBOARD_DESIGN_ID_ARGUMENT) { type = NavType.StringType }),
            ) { entry ->
                if (navController.currentBackStackEntry !== entry) return@composable
                val gallery = navController.previousBackStackEntry ?: return@composable
                val dashboardState = remember(entry) {
                    if (gallery.destination.route == OFFLINE_DASHBOARDS_ROUTE) gallery.savedStateHandle
                    else navController.getBackStackEntry(DASHBOARD_ROUTE).savedStateHandle
                }
                val darkTheme by dashboardState
                    .getStateFlow<Boolean?>(DASHBOARD_DARK_THEME_KEY, null)
                    .collectAsStateWithLifecycle()
                DashboardEditorRoute(
                    entry = entry,
                    darkTheme = darkTheme,
                    timingMode = settings!!.injectionTimingMode,
                    activity = activity,
                    onNavigateUp = { navController.popBackStack() },
                )
            }
            composable(SENSORS_ROUTE) { entry ->
                SensorsRoute(
                    entry = entry,
                    activity = activity,
                    onNavigateUp = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(SENSOR_SETTINGS_ROUTE) },
                )
            }
            composable(SENSOR_SETTINGS_ROUTE) { entry ->
                SensorsSettingsRoute(entry, activity, onNavigateUp = { navController.popBackStack() })
            }
            navigation(route = DIAGNOSTICS_GRAPH_ROUTE, startDestination = DIAGNOSTICS_ROUTE) {
                composable(DIAGNOSTICS_ROUTE) { entry ->
                    val graphEntry = androidx.compose.runtime.remember(entry) { navController.getBackStackEntry(DIAGNOSTICS_GRAPH_ROUTE) }
                    val viewModel: DiagnosticsViewModel = viewModel(
                        viewModelStoreOwner = graphEntry,
                        factory = activity.defaultViewModelProviderFactory,
                        extras = graphEntry.defaultViewModelCreationExtras,
                    )
                    DiagnosticsRoute(
                        viewModel = viewModel,
                        onNavigateUp = { navController.popBackStack() },
                        onAdditionalSettings = { navController.navigate(DIAGNOSTICS_ADDITIONAL_ROUTE) },
                    )
                }
                dialog(DIAGNOSTICS_ADDITIONAL_ROUTE, dialogProperties = DialogProperties(usePlatformDefaultWidth = false)) { entry ->
                    val graphEntry = androidx.compose.runtime.remember(entry) { navController.getBackStackEntry(DIAGNOSTICS_GRAPH_ROUTE) }
                    val viewModel: DiagnosticsViewModel = viewModel(
                        viewModelStoreOwner = graphEntry,
                        factory = activity.defaultViewModelProviderFactory,
                        extras = graphEntry.defaultViewModelCreationExtras,
                    )
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val firmware by viewModel.firmwareInfo.collectAsStateWithLifecycle()
                    LaunchedEffect(state.controlsEnabled, entry) {
                        if (!state.controlsEnabled && navController.currentBackStackEntry === entry) navController.popBackStack()
                    }
                    SecuComposeTheme {
                        DiagnosticAdditionalDialogContent(
                            initialEnableBlDe = state.enableBlDe,
                            initialEnableTachO = state.enableTachO,
                            showTachO = firmware?.isSecu3T != true,
                            onOk = { blDe, tachO ->
                                if (state.controlsEnabled && navController.currentBackStackEntry === entry) {
                                    viewModel.applyAdditionalOptions(blDe, tachO)
                                    navController.popBackStack()
                                }
                            },
                            onCancel = {
                                if (navController.currentBackStackEntry === entry) navController.popBackStack()
                            },
                        )
                    }
                }
            }
        }
        if (allowsBanner && !bannerBlocked && tag != null && openUpdate != null) {
            AppUpdateBanner(
                tag = tag,
                visible = lifecycleState == Lifecycle.State.RESUMED && update.bannerTag == tag,
                onShown = updates::markShown,
                onDismiss = { updates.dismissBanner(tag) },
                onOpen = openUpdate,
                modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }
        if (loadFailed) {
            Text(
                text = stringResource(R.string.preferences_storage_error),
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
            )
        }
      }
    }
}

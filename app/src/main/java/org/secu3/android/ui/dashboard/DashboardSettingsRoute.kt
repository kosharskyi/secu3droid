package org.secu3.android.ui.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.MainActivity

@Composable
internal fun DashboardSettingsRoute(
    entry: NavBackStackEntry,
    onOpenTrip: () -> Unit,
    activity: MainActivity,
    darkTheme: Boolean?,
    timingMode: InjectionTimingMode,
    onDarkThemeChange: (Boolean) -> Unit,
    onOpenEditor: (String) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val viewModel: DashboardSettingsViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    DashboardSettingsScreen(
        state = state,
        darkTheme = darkTheme,
        timingMode = timingMode,
        presentationCatalog = viewModel.presentationCatalog,
        gaugeDialRenderer = viewModel.gaugeDialRenderer,
        onDarkThemeChange = onDarkThemeChange,
        onShowDialog = viewModel::showDialog,
        isValidDesignName = viewModel::isValidDesignName,
        onErrorHoldChange = viewModel::setErrorHold,
        onSaveName = viewModel::saveName,
        onSelectDesign = viewModel::selectDesign,
        onDeleteDesign = viewModel::deleteDesign,
        onOpenEditor = onOpenEditor,
        onNavigateUp = onNavigateUp,
        onOpenTrip = onOpenTrip,
    )
}

package org.secu3.android.ui.dashboard

import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.MainActivity

internal const val DASHBOARD_DESIGN_ID_ARGUMENT = "designId"

@Composable
internal fun DashboardEditorRoute(
    entry: NavBackStackEntry,
    activity: MainActivity,
    darkTheme: Boolean?,
    timingMode: InjectionTimingMode,
    onNavigateUp: () -> Unit,
) {
    val viewModel: DashboardEditorViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pendingIconElement by rememberSaveable { mutableStateOf<String?>(null) }
    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val elementId = pendingIconElement
        pendingIconElement = null
        if (uri != null && elementId != null) viewModel.importIcon(elementId, uri)
    }
    LaunchedEffect(state.saved, entry) {
        if (state.saved) onNavigateUp()
    }
    var previewing by rememberSaveable { mutableStateOf(false) }
    DashboardSystemBars(activity.window, fullscreen = previewing)
    // Android 15 can resize a letterboxed activity even with edge-to-edge enabled.
    // On older Android versions adjustResize is needed to deliver IME insets.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        DisposableEffect(activity.window) {
            val window = activity.window
            val original = window.attributes.softInputMode
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            onDispose { window.setSoftInputMode(original) }
        }
    }
    DashboardTheme(darkTheme) {
        DashboardEditorScreen(
            state = state,
            previewing = previewing,
            onPreviewingChange = { previewing = it },
            timingMode = timingMode,
            presentationCatalog = viewModel.presentationCatalog,
            gaugeDialRenderer = viewModel.gaugeDialRenderer,
            onNavigateUp = onNavigateUp,
            onSave = viewModel::save,
            onReload = viewModel::load,
            onRecover = viewModel::recover,
            onSelect = viewModel::select,
            onAdd = viewModel::add,
            onAddReadout = viewModel::addReadout,
            onChange = viewModel::change,
            onTransformStart = viewModel::beginTransform,
            onTransform = viewModel::transform,
            onTransformEnd = viewModel::endTransform,
            onGroup = viewModel::group,
            onArrange = viewModel::arrange,
            onUngroup = viewModel::ungroup,
            onDuplicate = viewModel::duplicate,
            onDelete = viewModel::delete,
            onLayer = viewModel::layer,
            onMoveLayer = viewModel::moveLayer,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onToggleSnap = viewModel::toggleSnap,
            onToggleGuides = viewModel::toggleGuides,
            onPreview = viewModel::preview,
            onFuelAverage = viewModel::setFuelAverage,
            onNew = viewModel::newLayout,
            onReset = viewModel::reset,
            onImportIcon = {
                pendingIconElement = state.selection.singleOrNull()
                if (pendingIconElement != null) iconPicker.launch(arrayOf("image/png"))
            },
        )
    }
}

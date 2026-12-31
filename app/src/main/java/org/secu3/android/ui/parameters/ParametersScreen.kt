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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.connection.Connected
import org.secu3.android.connection.Disconnected
import org.secu3.android.connection.Connecting
import org.secu3.android.connection.Reconnecting
import org.secu3.android.connection.UsbReconnecting
import org.secu3.android.connection.UsbReconnectingAwaitingEcu
import org.secu3.android.domain.parameters.ParameterSaveState
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.firmwareeditor.FirmwareEditorViewModel
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.compose.SecuTabRow
import org.secu3.android.ui.parameters.dialogs.NumericEditDialog
import org.secu3.android.ui.parameters.settings.ParameterSettingsRoute

@Composable
internal fun ParametersRoute(
    entry: NavBackStackEntry,
    activity: MainActivity,
    injectionTimingMode: InjectionTimingMode,
    onNavigateUp: () -> Unit,
    onOpenLtftMaps: () -> Unit,
    onOpenSettings: () -> Unit,
    editor: FirmwareEditorViewModel? = null,
) {
    val viewModel: ParamsViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val saveState by viewModel.saveState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel, editor) {
        if (editor != null && !viewModel.openFirmware(editor.session)) onNavigateUp()
    }
    LaunchedEffect(viewModel.exitConfirmed) {
        if (viewModel.exitConfirmed) {
            if (viewModel.firmwareChanged) editor?.parametersApplied()
            onNavigateUp()
        }
    }
    val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
    val pages = remember(capabilities) { viewModel.parameterPages(capabilities) }
    val connectionState = viewModel.connectionState?.collectAsStateWithLifecycle(initialValue = null)?.value
    val ready = if (viewModel.hasEcuActions) {
        connectionState == Connected
    } else {
        viewModel.ready.collectAsStateWithLifecycle(initialValue = false).value && capabilities.known
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    DisposableEffect(lifecycle, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                viewModel.pausePageSession()
                viewModel.cancelManualCommands()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (activity.isChangingConfigurations) {
                viewModel.retainSecurityDraftsForRotation()
                viewModel.deactivatePage()
                viewModel.cancelManualCommands()
            } else {
                viewModel.clearPageState(preserveWrites = entry.lifecycle.currentState != Lifecycle.State.DESTROYED)
            }
        }
    }
    SecuComposeTheme {
        if (viewModel.firmwareConflict) {
            AlertDialog(
                onDismissRequest = {},
                text = { Text(stringResource(R.string.editor_parameters_stale)) },
                confirmButton = {
                    TextButton(onClick = onNavigateUp) { Text(stringResource(android.R.string.ok)) }
                },
            )
        }
        ParametersScreen(
            titles = pages.map { stringResource(it.titleRes) },
            pageKeys = pages.map { it.titleRes },
            connectionState = connectionState,
            ready = ready,
            hasEcuActions = viewModel.hasEcuActions,
            editorSession = viewModel.parameterEditSession,
            onEditConfirm = viewModel::acceptParameterEditor,
            onEditDismiss = viewModel::dismissParameterEditor,
            onBack = if (editor == null) onNavigateUp else viewModel::applyFirmware,
            applying = viewModel.applyingFirmware || viewModel.exitConfirmed,
            saveState = saveState,
            failedPageTitles = viewModel.failedPageTitles(saveState),
            onSave = { viewModel.savePacket() },
            onSaveAndExit = { viewModel.savePacket(leaveAfterSave = true) },
            onOpenSettings = onOpenSettings,
            onPageSettled = { index -> pages.getOrNull(index)?.page?.let(viewModel::activatePage) },
            onPageUnsettled = viewModel::deactivatePage,
            pageContent = { index, active, isActiveNow -> pages.getOrNull(index)?.let { page ->
                ParameterPageContent(
                    page.page, viewModel, capabilities, active, isActiveNow,
                    viewModel::openParameterEditor,
                    onOpenLtftMaps = { if (isActiveNow()) onOpenLtftMaps() },
                    saving = saveState.saving,
                    injectionTimingMode = injectionTimingMode,
                )
            } },
        )
    }
}

@Composable
internal fun ParametersScreen(
    titles: List<String>,
    pageKeys: List<Int> = titles.indices.toList(),
    connectionState: org.secu3.android.connection.ConnectionState?,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onPageSettled: (Int) -> Unit,
    pageContent: @Composable (Int, Boolean, () -> Boolean) -> Unit,
    editorSession: ParameterEditSession? = null,
    onEditConfirm: (Long, Number) -> Unit = { _, _ -> },
    onEditDismiss: (Long) -> Unit = {},
    onPageUnsettled: () -> Unit = {},
    saveState: ParameterSaveState = ParameterSaveState(),
    failedPageTitles: List<Int> = emptyList(),
    onSaveAndExit: () -> Unit = onSave,
    ready: Boolean = connectionState == Connected,
    hasEcuActions: Boolean = true,
    applying: Boolean = false,
) {
    val saving = applying || (hasEcuActions && saveState.saving)
    val warnOnExit = hasEcuActions && saveState.needsConfirmation && ready
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(warnOnExit) {
        if (!warnOnExit) confirmExit = false
    }
    val requestExit: () -> Unit = {
        if (!saving) {
            if (warnOnExit) confirmExit = true else onBack()
        }
    }
    BackHandler(enabled = !hasEcuActions || saving || warnOnExit, onBack = requestExit)
    if (confirmExit && warnOnExit && !saving) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text(stringResource(R.string.parameter_eeprom_exit_title)) },
            text = {
                val message = if (failedPageTitles.isEmpty()) {
                    stringResource(R.string.parameter_eeprom_exit_message)
                } else {
                    val names = failedPageTitles.map { stringResource(it) }.joinToString("\n") { "• $it" }
                    stringResource(R.string.parameter_eeprom_exit_failed, names)
                }
                Text(message, Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = {
                FlowRow(horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { confirmExit = false; onBack() }) {
                        Text(stringResource(R.string.parameter_eeprom_leave))
                    }
                    TextButton(onClick = { confirmExit = false }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    TextButton(enabled = saveState.canSave, onClick = { confirmExit = false; onSaveAndExit() }) {
                        Text(stringResource(R.string.save))
                    }
                }
            },
        )
    }

    fun clampPageIndex(index: Int, pageCount: Int): Int =
        if (pageCount <= 0) 0 else index.coerceIn(0, pageCount - 1)

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { titles.size })
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var hostResumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            hostResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var pagerSize by remember { mutableStateOf(IntSize.Zero) }
    val settledIndex = clampPageIndex(pagerState.settledPage, titles.size)
    val updatedSettled by rememberUpdatedState(onPageSettled)
    val updatedUnsettled by rememberUpdatedState(onPageUnsettled)
    val updatedReady by rememberUpdatedState(ready)
    val updatedPageKeys by rememberUpdatedState(pageKeys)
    LaunchedEffect(lifecycle, pagerState) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var activeKey: Int? = null
            try {
                snapshotFlow {
                    val index = pagerState.settledPage
                    val key = updatedPageKeys.getOrNull(index)
                    val visible = updatedReady && pagerSize.width > 0 && pagerSize.height > 0 &&
                        pagerState.layoutInfo.visiblePagesInfo.any { it.index == index && it.key == key }
                    Triple(index, pagerState.isScrollInProgress, key.takeIf { visible })
                }.distinctUntilChanged().collect { (index, scrolling, visibleKey) ->
                    val next = when {
                        !updatedReady -> null
                        scrolling -> activeKey
                        else -> visibleKey
                    }
                    if (next != activeKey) {
                        if (activeKey != null) updatedUnsettled()
                        activeKey = next
                        if (next != null) updatedSettled(index)
                    }
                }
            } finally {
                if (activeKey != null) updatedUnsettled()
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        ParametersToolbar(connectionState, requestExit, onSave, onOpenSettings, saveState.takeIf { hasEcuActions }, saving)
        SecuTabRow(
            titles = titles,
            selectedIndex = clampPageIndex(pagerState.currentPage, titles.size),
            selectionPosition = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
            onSelected = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
            scrollable = true,
            testTag = "parameters-tabs",
            badge = { index ->
                if (hasEcuActions && pageKeys.getOrNull(index) in failedPageTitles) {
                    val error = stringResource(R.string.parameter_write_failed)
                    Badge(
                        modifier = Modifier.padding(4.dp).semantics { contentDescription = error },
                        containerColor = MaterialTheme.colorScheme.error,
                    )
                }
            },
        )
        HorizontalPager(
            state = pagerState,
            key = { index -> pageKeys.getOrElse(index) { index } },
            beyondViewportPageCount = 1,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .testTag("params-pager")
                .onSizeChanged { pagerSize = it },
        ) { index ->
            val rendered = remember(index) { mutableStateOf(false) }
            val readyToRender by remember(index, pagerState) {
                derivedStateOf {
                    rendered.value || !pagerState.isScrollInProgress ||
                        index in minOf(pagerState.currentPage, pagerState.targetPage)..maxOf(pagerState.currentPage, pagerState.targetPage) ||
                        pagerState.layoutInfo.visiblePagesInfo.any { it.index == index }
                }
            }
            if (updatedReady && readyToRender && !rendered.value) {
                SideEffect { rendered.value = true }
            }
            val active = hostResumed && index == settledIndex &&
                !pagerState.isScrollInProgress && pagerSize != IntSize.Zero && updatedReady &&
                pagerState.layoutInfo.visiblePagesInfo.any { it.index == index }
            val isActiveNow = {
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && pagerState.settledPage == index &&
                    !pagerState.isScrollInProgress && pagerSize != IntSize.Zero && updatedReady &&
                    pagerState.layoutInfo.visiblePagesInfo.any { it.index == index }
            }
            if (updatedReady && readyToRender) {
                pageContent(index, active, isActiveNow)
            } else if (updatedReady || !hasEcuActions) {
                Box(Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().testTag("parameters-unavailable"), contentAlignment = Alignment.Center) {
                    Text(stringResource(if (connectionState == Connecting || connectionState == Reconnecting || connectionState == UsbReconnecting || connectionState == UsbReconnectingAwaitingEcu) R.string.home_connection_connecting else R.string.home_connection_disconnected))
                }
            }
        }
    }
    editorSession?.takeIf { ready }?.let { session ->
        NumericEditDialog(
            request = session.request,
            sessionId = session.id,
            onConfirm = { onEditConfirm(session.id, it) },
            onDismiss = { onEditDismiss(session.id) },
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun ParametersToolbar(
    connectionState: org.secu3.android.connection.ConnectionState?,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onOpenSettings: () -> Unit,
    state: ParameterSaveState?,
    saving: Boolean,
) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    if (state == null && showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text(stringResource(R.string.editor_parameters)) },
            text = { Text(stringResource(R.string.editor_parameters_help), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { showHelp = false }) { Text(stringResource(android.R.string.ok)) }
            },
        )
    }
    SecuTopAppBar(
        title = stringResource(if (state == null) R.string.editor_reserve else R.string.title_activity_param),
        connectionState = connectionState,
        onNavigateUp = onBack,
        showStatus = state != null,
        actions = {
            if (state == null) {
                IconButton(onClick = { showHelp = true }, enabled = !saving) {
                    Icon(painterResource(R.drawable.ic_info), contentDescription = stringResource(R.string.editor_parameter_help_title))
                }
            }
            IconButton(onClick = onOpenSettings, enabled = !saving, modifier = Modifier.testTag("parameters-settings")) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.parameter_settings_title))
            }
            if (state == null) return@SecuTopAppBar
            val label = stringResource(R.string.parameter_eeprom_save)
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(label) } },
                state = rememberTooltipState(),
            ) {
                IconButton(onClick = onSave, enabled = connectionState == Connected && state.canSave) {
                    if (state.saving) {
                        CircularProgressIndicator(Modifier.size(24.dp).testTag("parameter-eeprom-progress"), strokeWidth = 2.dp)
                    } else {
                        BadgedBox(badge = {
                            if (state.needsConfirmation) Badge(Modifier.testTag("parameter-eeprom-badge"))
                        }) {
                            Icon(painterResource(R.drawable.ic_toolbar_save), contentDescription = label)
                        }
                    }
                }
            }
        },
    )
}

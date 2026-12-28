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

import androidx.compose.runtime.mutableStateOf
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.secu3.android.domain.dashboard.DashboardLayoutRepository
import org.secu3.android.utils.prefs.UserPrefs
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardDesign
import org.secu3.android.domain.dashboard.DashboardDesignPreview
import org.secu3.android.domain.dashboard.DashboardDesignSource
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.domain.dashboard.DashboardTemplate
import org.secu3.android.domain.dashboard.DashboardLayoutRepository.Companion.DEFAULT_DESIGN_ID
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

class DashboardSettingsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val main = DashboardDesignPreview(DashboardDesign(DEFAULT_DESIGN_ID), DashboardLayout.factory(), true)
    private val track = DashboardDesignPreview(DashboardDesign("track", "Track"), DashboardLayout(), false)
    private val state = mutableStateOf(DashboardSettingsState())
    private val previewId = mutableStateOf<String?>(null)
    private var editedId: String? = null
    private var deletedId: String? = null
    private var selectedId: String? = null
    private val submittedNames = mutableListOf<String>()

    private var importing = false
    private var exported: String? = null

    private fun show(vararg items: DashboardDesignPreview, dark: Boolean = false) {
        state.value = DashboardSettingsState(gallery = items.toList(), errorHoldMillis = 3_000)
        val catalog = SensorPresentationCatalog()
        val renderer = GaugeDialRenderer()
        compose.setContent {
            DashboardSettingsScreen(
                state = state.value, darkTheme = dark, timingMode = InjectionTimingMode.Default,
                presentationCatalog = catalog, gaugeDialRenderer = renderer, barRenderer = DashboardBarRenderer(),
                preview = state.value.gallery?.find { it.design.id == previewId.value }?.layout,
                onPreview = { previewId.value = it },
                onDarkThemeChange = {},
                onShowDialog = { state.value = state.value.copy(dialog = it) },
                isValidDesignName = { it.isNotBlank() },
                onErrorHoldChange = {
                    state.value = state.value.copy(errorHoldMillis = it, dialog = DashboardSettingsDialog.General, saveFailed = false)
                },
                onSavePages = { state.value = state.value.copy(pages = it, dialog = DashboardSettingsDialog.General) },
                onSaveName = { name ->
                    submittedNames.add(name)
                    state.value = state.value.copy(saveFailed = true)
                },
                onSelectDesign = { selectedId = it },
                onDeleteDesign = { deletedId = it },
                onOpenEditor = { editedId = it },
                onImport = { importing = true },
                onExport = { id, _ -> exported = id },
                onNavigateUp = {},
            )
        }
    }

    @Test fun pagesDialogSelectsAndReordersDesigns() {
        show(main, track)
        compose.onNodeWithTag("dashboard-general").performClick()
        compose.onNodeWithTag("dashboard-pages").performScrollTo().performClick()
        compose.onNodeWithTag("pages-enabled").performScrollTo().performClick()
        compose.onNodeWithTag("pages-item-$DEFAULT_DESIGN_ID").performScrollTo().performClick()
        compose.onNodeWithTag("pages-item-track").performScrollTo().performClick()
        compose.onNodeWithTag("pages-drag-track").performScrollTo().performTouchInput {
            swipe(center, center.copy(y = center.y - height * 1.4f))
        }
        compose.onNodeWithTag("pages-save").performClick()
        compose.runOnIdle {
            assertEquals(listOf("track", DEFAULT_DESIGN_ID), state.value.pages.designIds)
            assertEquals(true, state.value.pages.enabled)
        }
    }

    private fun scrollTo(id: String) {
        compose.onNodeWithTag("dashboard-gallery").performScrollToKey(id)
    }

    private fun enterName(name: String) {
        val field = compose.onNodeWithTag("dashboard-design-name")
        field.assertIsNotFocused().performClick().assertIsFocused()
        field.performTextReplacement(name)
        field.performImeAction()
        field.assertIsNotFocused()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("dashboard-create-design").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun failedDurationWriteKeepsTheDialogAndPreviousSelectionUntilRetry() {
        val store = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            var fail = true
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (fail) throw IOException()
                return transform(data.value).also { data.value = it }
            }
        }
        val prefs = UserPrefs(context, store)
        val model = DashboardSettingsViewModel(
            prefs, DashboardLayoutRepository(store, context), SensorPresentationCatalog(), GaugeDialRenderer(), DashboardBarRenderer(),
        )
        try {
            compose.waitUntil(5_000) { model.state.value.errorHoldMillis == 3_000 }
            compose.runOnIdle {
                model.showDialog(DashboardSettingsDialog.ErrorHold)
                model.setErrorHold(15_000)
            }
            compose.waitUntil(5_000) { model.state.value.saveFailed }
            assertEquals(3_000, model.state.value.errorHoldMillis)
            assertEquals(DashboardSettingsDialog.ErrorHold, model.state.value.dialog)
            compose.runOnIdle {
                store.fail = false
                model.setErrorHold(15_000)
            }
            compose.waitUntil(5_000) { model.state.value.errorHoldMillis == 15_000 && model.state.value.dialog == DashboardSettingsDialog.General }
        } finally {
            model.viewModelScope.cancel()
        }
    }

    @Test
    fun errorDurationReturnsToGeneralSettingsOnCancelAndSave() {
        show(main, track)
        compose.onNodeWithTag("dashboard-error-hold").assertDoesNotExist()
        compose.onNodeWithTag("dashboard-general").performClick()
        val row = compose.onNodeWithTag("dashboard-error-hold")
        val unit = context.getString(R.string.units_sec)
        row.assertTextContains("3 $unit").performClick()
        compose.onNodeWithTag("dashboard-error-hold-3000").performScrollTo().assertIsSelected()
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        row.assertTextContains("3 $unit").performClick()
        compose.runOnIdle { state.value = state.value.copy(saveFailed = true) }
        compose.onNodeWithText(context.getString(R.string.preferences_storage_error)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("dashboard-error-hold-3000").assertIsSelected()
        val longest = compose.onNodeWithTag("dashboard-error-hold-30000")
        longest.performScrollTo().assertIsDisplayed().performClick()
        row.assertTextContains("30 $unit").performClick()
        longest.performScrollTo().assertIsSelected()
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.onNodeWithTag("dashboard-general-close").performClick()
        scrollTo("track")
        compose.onNodeWithTag("dashboard-open-editor-track").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun addedDesignAndPreviewKeepSelectionAndScrollPosition() {
        show(main)
        compose.onNodeWithTag("dashboard-select-design-$DEFAULT_DESIGN_ID").assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(gallery = listOf(main, track)) }
        compose.onNodeWithTag("dashboard-select-design-track").performScrollTo().assertIsDisplayed()
        val many = (1..24).map { track.copy(design = DashboardDesign("d$it", "Design $it")) }
        compose.runOnIdle { state.value = state.value.copy(gallery = listOf(main, track) + many) }
        compose.waitForIdle()
        val last = compose.onNodeWithTag("dashboard-thumbnail-d24")
        last.assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals("d24", previewId.value)
            assertNull(selectedId)
            assertNull(editedId)
        }
        compose.onNodeWithTag("dashboard-close-preview").performClick()
        last.assertIsDisplayed()
        compose.onNodeWithTag("dashboard-add-design").assertIsDisplayed()
        compose.onNodeWithTag("dashboard-import").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(gallery = listOf(main)) }
        compose.onNodeWithTag("dashboard-open-editor-$DEFAULT_DESIGN_ID").assertIsDisplayed()
    }

    @Test
    fun gallerySelectsAndEditsSeparatelyAndConfirmsDeletion() {
        show(main, track)
        compose.onNodeWithTag("dashboard-thumbnail-$DEFAULT_DESIGN_ID").assertIsSelected()
        compose.onNodeWithTag("dashboard-thumbnail-$DEFAULT_DESIGN_ID", useUnmergedTree = true).assertIsDisplayed()
        scrollTo("track")
        compose.onNodeWithTag("dashboard-open-editor-track").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals("track", editedId)
            assertNull(selectedId)
        }
        compose.onNodeWithTag("dashboard-select-design-track").performClick()
        compose.runOnIdle { assertEquals("track", selectedId) }
        val menu = compose.onNodeWithTag("dashboard-design-menu-track")
        menu.performScrollTo().performClick()
        val delete = compose.onNodeWithTag("dashboard-delete-design-track")
        delete.performClick()
        compose.onNodeWithText(context.getString(R.string.dashboard_confirm_delete_design, "Track")).assertIsDisplayed()
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.runOnIdle { assertNull(deletedId) }
        menu.performClick()
        delete.performClick()
        compose.onNodeWithTag("dashboard-confirm-delete-design").performClick()
        compose.runOnIdle { assertEquals("track", deletedId) }
    }

    @Test
    fun newDesignPreservesTypedNameWhenSwitchingSourceAndRetrying() {
        show(main)
        compose.onNodeWithTag("dashboard-add-design").performClick()
        val create = compose.onNodeWithTag("dashboard-create-design")
        create.assertIsNotEnabled()
        val field = compose.onNodeWithTag("dashboard-design-name")
        enterName("City")
        val options = compose.onNodeWithTag("dashboard-design-source")
        for (expected in DashboardTemplate.entries + DashboardDesignSource.Copy(DEFAULT_DESIGN_ID)) {
            val tag = if (expected is DashboardTemplate) expected.name else DEFAULT_DESIGN_ID
            options.performScrollToKey(tag)
            compose.onNodeWithTag("dashboard-design-source-$tag").performClick().assertIsSelected()
            field.assertTextContains("City")
            compose.runOnIdle { assertEquals(DashboardSettingsDialog.AddDesign(expected), state.value.dialog) }
        }
        create.performClick()
        create.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("City", "City"), submittedNames) }
    }

    @Test
    fun darkGallerySelectsTravelAndDoesNotCopyUnreadableDesigns() {
        show(main, track.copy(layout = null), dark = true)
        compose.onNodeWithTag("dashboard-add-design").performClick()
        val grid = compose.onNodeWithTag("dashboard-design-source")
        grid.performScrollToKey("Travel")
        compose.onNodeWithTag("dashboard-design-source-Travel").performClick().assertIsSelected()
        grid.performScrollToKey(DEFAULT_DESIGN_ID)
        compose.onNodeWithTag("dashboard-design-source-track").assertDoesNotExist()
        compose.onNodeWithTag("dashboard-design-source-$DEFAULT_DESIGN_ID").assertIsDisplayed()
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.runOnIdle {
            assertNull(state.value.dialog)
            assertNull(selectedId)
        }
    }

    @Test
    fun onlyDesignCanBeRenamedAndDuplicatedButNotDeleted() {
        show(main)
        val menu = compose.onNodeWithTag("dashboard-design-menu-$DEFAULT_DESIGN_ID")
        menu.performScrollTo().performClick()
        compose.onNodeWithTag("dashboard-delete-design-$DEFAULT_DESIGN_ID").assertDoesNotExist()
        compose.onNodeWithTag("dashboard-rename-design-$DEFAULT_DESIGN_ID").performClick()
        val field = compose.onNodeWithTag("dashboard-design-name")
        val mainName = context.getString(R.string.dashboard_default_design)
        field.assertTextContains(mainName)
        compose.onNodeWithTag("dashboard-create-design").assertIsNotEnabled()
        enterName("Road")
        compose.onNodeWithTag("dashboard-create-design").performClick()
        compose.runOnIdle {
            assertEquals(DashboardSettingsDialog.RenameDesign(main.design), state.value.dialog)
            assertEquals(listOf("Road"), submittedNames)
        }
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        menu.performClick()
        compose.onNodeWithTag("dashboard-duplicate-design-$DEFAULT_DESIGN_ID").performClick()
        field.assertTextContains(context.getString(R.string.dashboard_copy_name, mainName))
        compose.runOnIdle {
            assertEquals(DashboardSettingsDialog.AddDesign(DashboardDesignSource.Copy(DEFAULT_DESIGN_ID)), state.value.dialog)
        }
    }

    @Test
    fun transferActionsTargetTheSelectedCardWithoutActivatingIt() {
        show(main, track)
        compose.onNodeWithTag("dashboard-import").assertIsDisplayed().performClick()
        scrollTo("track")
        compose.onNodeWithTag("dashboard-design-menu-track").performScrollTo().performClick()
        compose.onNodeWithTag("dashboard-export-track").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(true, importing)
            assertEquals("track", exported)
            assertNull(selectedId)
        }
    }

    @Test
    fun brokenPreviewStillOffersRecoveryAndKeepsOtherDesignsVisible() {
        show(main, track.copy(layout = null))
        compose.onNodeWithTag("dashboard-thumbnail-$DEFAULT_DESIGN_ID").assertIsDisplayed()
        scrollTo("track")
        compose.onNodeWithTag("dashboard-select-design-track").assertIsNotEnabled()
        compose.onNodeWithTag("dashboard-open-editor-track").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("track", editedId) }
        compose.onNodeWithTag("dashboard-design-menu-track").performClick()
        compose.onNodeWithTag("dashboard-duplicate-design-track").assertIsNotEnabled()
        compose.onNodeWithTag("dashboard-export-track").assertIsNotEnabled()
        compose.onNodeWithTag("dashboard-delete-design-track").assertIsDisplayed()
    }
}

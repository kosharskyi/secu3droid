package org.secu3.android.ui.dashboard

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
    private var editedId: String? = null
    private var deletedId: String? = null
    private var selectedId: String? = null
    private val submittedNames = mutableListOf<String>()

    private fun show(vararg items: DashboardDesignPreview, dark: Boolean = false) {
        state.value = DashboardSettingsState(gallery = items.toList())
        val catalog = SensorPresentationCatalog()
        val renderer = GaugeDialRenderer()
        compose.setContent {
            DashboardSettingsScreen(
                state = state.value, darkTheme = dark, timingMode = InjectionTimingMode.Default,
                presentationCatalog = catalog, gaugeDialRenderer = renderer,
                onDarkThemeChange = {},
                onShowDialog = { state.value = state.value.copy(dialog = it) },
                isValidDesignName = { it.isNotBlank() },
                onSaveName = { name ->
                    submittedNames.add(name)
                    state.value = state.value.copy(saveFailed = true)
                },
                onSelectDesign = { selectedId = it },
                onDeleteDesign = { deletedId = it },
                onOpenEditor = { editedId = it },
                onNavigateUp = {},
            )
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
    fun gallerySelectsAndEditsSeparatelyAndConfirmsDeletion() {
        show(main, track)
        compose.onNodeWithTag("dashboard-select-design-$DEFAULT_DESIGN_ID").assertIsSelected()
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
    fun brokenPreviewStillOffersRecoveryAndKeepsOtherDesignsVisible() {
        show(main, track.copy(layout = null))
        compose.onNodeWithTag("dashboard-select-design-$DEFAULT_DESIGN_ID").assertIsDisplayed()
        scrollTo("track")
        compose.onNodeWithTag("dashboard-select-design-track").assertIsNotEnabled()
        compose.onNodeWithTag("dashboard-open-editor-track").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("track", editedId) }
        compose.onNodeWithTag("dashboard-design-menu-track").performClick()
        compose.onNodeWithTag("dashboard-duplicate-design-track").assertIsNotEnabled()
        compose.onNodeWithTag("dashboard-delete-design-track").assertIsDisplayed()
    }
}

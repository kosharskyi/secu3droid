package org.secu3.android.ui.dashboard

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertTextEquals
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardDesign
import org.secu3.android.domain.dashboard.DashboardDesignCatalog
import org.secu3.android.domain.dashboard.DashboardLayoutRepository.Companion.DEFAULT_DESIGN_ID

class DashboardSettingsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun settingsShowsThemeFirstAndManagesDesignsFromTheList() {
        val main = DashboardDesign(DEFAULT_DESIGN_ID)
        val track = DashboardDesign("track", "Track")
        val catalog = DashboardDesignCatalog(listOf(main), main.id)
        val state = mutableStateOf(DashboardSettingsState(catalog = catalog))
        val submittedNames = mutableListOf<String>()
        var editedId: String? = null
        var deletedId: String? = null
        compose.setContent {
            DashboardSettingsScreen(
                state = state.value,
                darkTheme = false,
                onDarkThemeChange = {},
                onShowDialog = { state.value = state.value.copy(dialog = it) },
                isValidDesignName = { it.isNotBlank() },
                onCreateDesign = { name ->
                    submittedNames.add(name)
                    state.value = if (submittedNames.size == 1) {
                        state.value.copy(saveFailed = true)
                    } else DashboardSettingsState(catalog = catalog.copy(designs = listOf(main, track)))
                },
                onSelectDesign = { id ->
                    state.value = DashboardSettingsState(catalog = state.value.catalog!!.copy(activeDesignId = id))
                },
                onDeleteDesign = { id ->
                    deletedId = id
                    state.value = DashboardSettingsState(catalog = catalog)
                },
                onOpenEditor = { editedId = it },
                onNavigateUp = {},
            )
        }

        val activeSummary = compose.onNodeWithTag("dashboard-active-design-summary", useUnmergedTree = true)
        val themeRow = compose.onNodeWithTag("dashboard-theme-toggle-row")
        val activeRow = compose.onNodeWithTag("dashboard-active-design-row")
        assertTrue(themeRow.fetchSemanticsNode().boundsInRoot.bottom <= activeRow.fetchSemanticsNode().boundsInRoot.top)
        val mainDelete = compose.onNodeWithTag("dashboard-delete-design-$DEFAULT_DESIGN_ID")
        mainDelete.assertDoesNotExist()
        val mainName = context.getString(R.string.dashboard_default_design)
        activeSummary.assertTextEquals(mainName)
        compose.onNodeWithTag("dashboard-add-design").performScrollTo().performClick()
        val create = compose.onNodeWithTag("dashboard-create-design")
        create.assertIsNotEnabled()
        compose.onNodeWithTag("dashboard-design-name").performTextInput("Track")
        create.performClick()
        create.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("Track", "Track"), submittedNames) }

        compose.onNodeWithTag("dashboard-open-editor-track").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(track.id, editedId) }
        activeSummary.assertTextEquals(mainName)

        activeRow.performScrollTo().performClick()
        compose.onNodeWithTag("dashboard-select-design-$DEFAULT_DESIGN_ID").assertIsSelected()
        compose.onNodeWithTag("dashboard-select-design-track").performClick()
        activeSummary.assertTextEquals("Track")

        val trackDelete = compose.onNodeWithTag("dashboard-delete-design-track")
        trackDelete.performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.dashboard_confirm_delete_design, "Track")).assertIsDisplayed()
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.runOnIdle { assertNull(deletedId) }

        trackDelete.performClick()
        compose.onNodeWithTag("dashboard-confirm-delete-design").performClick()
        compose.runOnIdle { assertEquals(track.id, deletedId) }
        activeSummary.assertTextEquals(mainName)
        mainDelete.assertDoesNotExist()
        trackDelete.assertDoesNotExist()
    }
}

package org.secu3.android.ui.compose

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.domain.dashboard.TripComputer
import java.io.IOException

class FuelCalibrationDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun refuellingFreezesTheTripAndKeepsTheDraftAfterFailedSave() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            var fail = true
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                if (fail) throw IOException()
                return transform(data.value).also { data.value = it }
            }
        }
        val computer = TripComputer(store)
        val litres = mutableStateOf<Float?>(36.04f)
        val open = mutableStateOf(true)
        compose.setContent {
            if (open.value) FuelCalibrationDialog(computer, 1f, litres.value, manageKeyboard = true) { open.value = false }
        }
        val factor = compose.onNodeWithTag("calibration-factor")
        factor.assertIsNotFocused()
        factor.performTextReplacement("1.4")
        factor.performImeAction()
        factor.assertIsNotFocused().assertTextContains("1.4")
        compose.onNodeWithTag("calibration-restore").performScrollTo().performClick()
        compose.onNodeWithTag("calibration-factor").assertTextContains("%.3f".format(1f))
        compose.onNodeWithTag("calibration-refill").performScrollTo().performClick()
        compose.runOnIdle { litres.value = null }
        val filled = compose.onNodeWithTag("calibration-filled")
        filled.performScrollTo().performTextReplacement("40")
        val apply = compose.onNodeWithTag("calibration-apply")
        apply.performClick()
        compose.onNodeWithText(context.getString(R.string.preferences_storage_error)).performScrollTo().assertIsDisplayed()
        filled.assertTextContains("40")
        compose.runOnIdle { store.fail = false }
        apply.performClick()
        compose.waitUntil(5000) { !open.value }
        assertEquals(1.11f, runBlocking { computer.correction.first() })
    }
}

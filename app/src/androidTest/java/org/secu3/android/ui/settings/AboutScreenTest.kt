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
package org.secu3.android.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.secu3.android.domain.licenses.ThirdPartyLicenses
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.BuildConfig
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuComposeTheme
import kotlin.math.min

class AboutScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun contentUsesTheAvailableWidthUpToItsReadingWidth() {
        compose.setContent {
            SecuComposeTheme { AboutScreen(onNavigateUp = {}, onOpenLicenses = {}, onOpenLink = {}) }
        }
        val viewport = compose.onNodeWithTag("about-viewport").getUnclippedBoundsInRoot()
        val content = compose.onNodeWithTag("about-content").getUnclippedBoundsInRoot()
        val viewportWidth = (viewport.right - viewport.left).value
        val contentWidth = (content.right - content.left).value
        assertEquals(min(640f, viewportWidth - 32f), contentWidth, 1f)
        assertEquals((content.left - viewport.left).value, (viewport.right - content.right).value, 1f)
        compose.onNodeWithText(context.getString(R.string.pref_about_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.about_version, BuildConfig.VERSION_NAME))
            .assertIsDisplayed()
    }

    @Test fun returningToTheWindowRestoresScrollAfterTemporaryViewportGrowth() {
        val focused = mutableStateOf(true)
        val height = mutableStateOf(240.dp)
        val window = object : WindowInfo {
            override val isWindowFocused get() = focused.value
        }
        compose.setContent {
            CompositionLocalProvider(LocalWindowInfo provides window) {
                Box(Modifier.height(height.value)) {
                    SecuComposeTheme { AboutScreen(onNavigateUp = {}, onOpenLicenses = {}, onOpenLink = {}) }
                }
            }
        }
        val viewport = compose.onNodeWithTag("about-viewport")
        fun range() = viewport.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]

        val before = range().maxValue()
        viewport.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, before) }
        assertEquals(before, range().value(), 0f)
        compose.runOnIdle { focused.value = false }
        compose.runOnIdle { height.value = 320.dp }
        assertTrue("The larger viewport must clamp the scroll offset", range().value() < before)
        compose.runOnIdle { height.value = 240.dp }
        compose.runOnIdle { focused.value = true }
        assertEquals(before, range().value(), 0f)
    }

    @Test fun licenseAssetsAndBothRobotoNoticesAreReadableOffline() = runBlocking {
        val licenses = ThirdPartyLicenses(context)
        val catalog = licenses.catalog()
        assertEquals(5, catalog.count { it.isFont })
        for (component in catalog) {
            val documents = licenses.documents(component)
            assertTrue(documents.all { !it.paragraphs.isNullOrEmpty() })
            if (component.id == "robotocondensed") {
                assertEquals(listOf("SIL Open Font License 1.1", "Apache License 2.0"), documents.map { it.title })
            }
        }
        val missing = catalog.first().copy(documents = mapOf("missing" to "Missing"))
        assertEquals(null, licenses.documents(missing).single().paragraphs)
    }

    @Test fun groupedLibrariesExposeModuleVersionsBeforeLongNotices() {
        val licenses = ThirdPartyLicenses(context)
        compose.setContent {
            SecuComposeTheme { LicenseDetailsScreen(licenses, "gms", {}, {}) }
        }
        val modules = context.getString(R.string.about_modules)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(modules).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(modules).performClick()
        compose.onNodeWithText("com.google.android.gms:play-services-base").assertExists()
    }

    @Test fun bothRobotoDocumentsAreReachableFromTheSameReader() {
        val licenses = ThirdPartyLicenses(context)
        compose.setContent {
            SecuComposeTheme { LicenseDetailsScreen(licenses, "robotocondensed", {}, {}) }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("SIL Open Font License 1.1").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("license-reader").performScrollToNode(hasText("Apache License 2.0"))
        compose.onNodeWithText("Apache License 2.0").assertIsDisplayed()
    }

    @Test fun invalidLicenseIdShowsErrorAndKeepsBackAvailable() {
        var back = false
        val licenses = ThirdPartyLicenses(context)
        compose.setContent {
            SecuComposeTheme { LicenseDetailsScreen(licenses, "../unknown", { back = true }, {}) }
        }
        val message = context.getString(R.string.about_component_missing)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(message).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        assertTrue(back)
    }

    @Test fun linkRowsOpenTheirDestinations() {
        val expectedLinks = mapOf(
            R.string.about_forum to "https://secu-3.org/forum/viewtopic.php?f=8&t=11&start=2147483647",
            R.string.about_telegram to "https://t.me/+JrqNrXQddPQzOThi",
            R.string.about_website to "http://secu-3.org",
            R.string.about_license to "http://www.gnu.org/licenses/gpl-3.0-standalone.html",
            R.string.about_sources to "https://github.com/kosharskyi/secu3droid",
        )
        val opened = mutableListOf<String>()
        compose.setContent {
            SecuComposeTheme { AboutScreen(onNavigateUp = {}, onOpenLicenses = {}, onOpenLink = { opened += it }) }
        }
        expectedLinks.keys.forEach { label ->
            compose.onNodeWithText(context.getString(label))
                .performScrollTo().assertIsDisplayed().performClick()
        }
        compose.runOnIdle { assertEquals(expectedLinks.values.toList(), opened) }
    }
}

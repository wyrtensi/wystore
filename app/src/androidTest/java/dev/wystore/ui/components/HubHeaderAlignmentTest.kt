package dev.wystore.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import dev.wystore.settings.AppSettings
import dev.wystore.ui.theme.WyStoreTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HubHeaderAlignmentTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun eyebrowAndTitleStayAlignedAcrossPillIconAndTrailingLessHeaders() {
        assertHeaderVerticalParity(fontScale = 1.0f)
    }

    @Test fun eyebrowAndTitleStayAlignedAtLargeFontScale() {
        assertHeaderVerticalParity(fontScale = 1.15f)
    }

    private fun assertHeaderVerticalParity(fontScale: Float) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                WyStoreTheme(AppSettings()) {
                    Box(Modifier.fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().testTag("updates-header")) {
                            HubHeader(
                                title = "Updates",
                                eyebrow = WyStoreWordmarkSpec.CONTENT_DESCRIPTION,
                                insetStatusBar = false,
                                trailing = { HubHeaderPill(text = "Check now", onClick = {}) }
                            )
                        }
                        Box(Modifier.fillMaxWidth().testTag("search-header")) {
                            HubHeader(
                                title = "Search apps",
                                eyebrow = WyStoreWordmarkSpec.CONTENT_DESCRIPTION,
                                insetStatusBar = false,
                                trailing = {
                                    HubHeaderIconButton(
                                        icon = Icons.Outlined.Add,
                                        contentDescription = "Add repository",
                                        onClick = {}
                                    )
                                }
                            )
                        }
                        Box(Modifier.fillMaxWidth().testTag("settings-header")) {
                            HubHeader(
                                title = "Settings",
                                eyebrow = WyStoreWordmarkSpec.CONTENT_DESCRIPTION,
                                insetStatusBar = false
                            )
                        }
                    }
                }
            }
        }

        val updatesTitle = compose.onNodeWithText("Updates", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val searchTitle = compose.onNodeWithText("Search apps", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val settingsTitle = compose.onNodeWithText("Settings", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

        assertEquals("Search title top must match Updates at scale $fontScale", updatesTitle.top, searchTitle.top, 1f)
        assertEquals("Settings title top must match Updates at scale $fontScale", updatesTitle.top, settingsTitle.top, 1f)

        val wordmarks = compose.onAllNodes(
            hasContentDescription(WyStoreWordmarkSpec.CONTENT_DESCRIPTION),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertEquals(3, wordmarks.size)
        val expectedWordmarkTop = wordmarks.first().boundsInRoot.top
        wordmarks.forEach { node ->
            assertEquals(
                "Wy Store eyebrow top must match across all headers at scale $fontScale",
                expectedWordmarkTop,
                node.boundsInRoot.top,
                1f
            )
        }
    }
}

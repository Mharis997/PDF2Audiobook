package app.pdfaudio.ui

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Launches the real activity and app container: guards against startup and navigation crashes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppLaunchTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun libraryShowsEmptyStateAndOpensSettings() {
        rule.onNodeWithText("Open a PDF to start listening.").assertExists()
        rule.onNodeWithText("Open PDF", useUnmergedTree = true).assertExists()
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.onNodeWithText("Skip repeated headers and page numbers").assertExists()
    }

    @Test
    fun playerScreenOpensWithNothingPlaying() {
        rule.onNodeWithContentDescription("Now playing").performClick()
        rule.onNodeWithText("Nothing playing yet. Open a PDF and tap Listen.").assertExists()
    }
}

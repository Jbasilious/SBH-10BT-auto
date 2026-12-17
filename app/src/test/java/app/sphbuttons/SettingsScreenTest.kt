package app.sphbuttons

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onAllNodesWithText
import app.sphbuttons.ui.AppState
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37])
class SettingsScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Before
    fun reset() {
        TestReset.all()
        AppState.tickerEnabled = false
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = File(System.getProperty("shots.dir", "build/shots")).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    @Config(qualifiers = "w411dp-h3200dp-notnight-xxhdpi")
    fun lightFull() = shot("settings_light")

    @Test
    @Config(qualifiers = "w411dp-h3200dp-night-xxhdpi")
    fun darkFull() = shot("settings_dark")

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun changingAButtonAction() {
        val list = rule.onNode(hasScrollAction())
        list.performScrollToNode(hasText("Navi (hold)"))
        rule.onNodeWithText("Navi", useUnmergedTree = true).performClick()
        rule.onNode(hasText("Open music app") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performClick()
        val c = RuntimeEnvironment.getApplication()
        assertEquals("open_music_app", Actions.actionFor(c, "NAVI"))
        rule.waitForIdle()
        assert(rule.onAllNodesWithText("Open music app").fetchSemanticsNodes().isNotEmpty()) { "row shows the new action" }
    }
}

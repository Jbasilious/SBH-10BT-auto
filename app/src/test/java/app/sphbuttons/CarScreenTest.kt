package app.sphbuttons

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import app.sphbuttons.ui.AppState
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders of the car screen with sample data. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37])
class CarScreenRenderTest {
    @get:Rule
    val rule = createAndroidComposeRule<CarActivity>()

    @Before
    fun data() {
        AppState.tickerEnabled = false
        val app = RuntimeEnvironment.getApplication()
        TestData.apps(app)
        Actions.prefs(app).edit().putString("home_address", "12 Elm St").apply()
        TestData.music(app, true)
        TestData.navigation()
        TestData.messages(app)
        AppState.bump()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = File(System.getProperty("shots.dir", "build/shots")).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun panels(suffix: String) {
        for (p in listOf(CarActivity.HOME, CarActivity.MEDIA, CarActivity.MESSAGES, CarActivity.PHONE, CarActivity.APPS)) {
            rule.runOnUiThread { rule.activity.show(p) }
            shot("car2_${p}_$suffix")
        }
        rule.runOnUiThread { rule.activity.confirmReply(Conversations.recent()[0], "Great, I'll grab us coffee on the way") }
        shot("car2_reply_$suffix")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun portrait() = panels("port")

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun landscape() = panels("land")
}

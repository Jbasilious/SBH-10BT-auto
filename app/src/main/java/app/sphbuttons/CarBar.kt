@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.sphbuttons

import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.sphbuttons.ui.CarTheme
import app.sphbuttons.ui.observeApp

/**
 * Optional (off by default: the stereo's own buttons do most of this).
 * A Material 3 Expressive floating toolbar that stays on the edge of the screen over other apps
 * (Maps, Spotify...) while car mode is on: car screen, navigation, play/pause, phone, messages, and
 * the assistant as its floating action button. Uses the "display over other apps" permission.
 */
object CarBar {
    /** How long the bar stays open after it was last used, before it folds into a tab. */
    const val FOLD_AFTER_MS = 5000L

    @JvmStatic
    fun onLeft(c: Context): Boolean = Actions.prefs(c).getString("car_bar_side", "right") == "left"

    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null
    private var app: Context? = null

    @JvmStatic
    fun wanted(c: Context): Boolean = CarMode.active && !CarActivity.visible &&
        Actions.prefs(c).getBoolean("car_bar", false) && Settings.canDrawOverlays(c)

    @JvmStatic
    fun showing(): Boolean = view != null

    /** The bar's view while shown (for tests). */
    @JvmStatic
    fun view(): View? = view

    /** For tests: drop the bar without touching the window manager. */
    @JvmStatic
    fun reset() {
        owner?.destroy()
        owner = null
        view = null
    }

    /** Shows or hides the bar to match car mode; call on the main thread. */
    @JvmStatic
    fun update(c: Context?) {
        if (c == null) return
        val ctx = c.applicationContext
        app = ctx
        val want = wanted(ctx)
        if (want && view == null) show(ctx) else if (!want && view != null) hide(ctx)
    }

    private fun show(c: Context) {
        val o = OverlayOwner().also { it.start() }
        val v = ComposeView(c).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setViewTreeViewModelStoreOwner(o)
            setContent {
                CarTheme(Actions.prefs(c).getBoolean("wallpaper_colors", true)) { CarBarContent(c) }
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        val left = onLeft(c)
        lp.gravity = (if (left) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
        try {
            c.getSystemService(WindowManager::class.java).addView(v, lp)
            view = v
            owner = o
        } catch (e: RuntimeException) {
            AppLog.add("Car bar could not be shown: ${e.message}")
            o.destroy()
        }
    }

    private fun hide(c: Context) {
        val v = view
        view = null
        try {
            if (v != null) c.getSystemService(WindowManager::class.java).removeView(v)
        } catch (ignored: RuntimeException) {
        }
        owner?.destroy()
        owner = null
    }
}

/** The bar itself (also rendered on its own in tests). Folds into a small tab after a few seconds. */
@Composable
fun CarBarContent(c: Context, startFolded: Boolean = false) {
    observeApp()
    val playing = MediaBridge.now().playing
    val unread = Conversations.unreadCount()
    val fold = Actions.prefs(c).getBoolean("car_bar_fold", true)
    var expanded by remember { mutableStateOf(!startFolded) }
    var touched by remember { mutableLongStateOf(0L) }
    if (fold && expanded) {
        LaunchedEffect(touched) {
            delay(CarBar.FOLD_AFTER_MS)
            expanded = false
        }
    }
    if (fold && !expanded) {
        FoldedTab(c, unread) { expanded = true; touched = System.nanoTime() }
        return
    }
    // Any button press keeps the bar open a while longer.
    val use: (() -> Unit) -> () -> Unit = { action -> { touched = System.nanoTime(); action() } }
    VerticalFloatingToolbar(
        expanded = true,
        floatingActionButton = {
            FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = use { Voice.assistant(c) }) {
                Icon(painterResource(R.drawable.ic_mic), contentDescription = "Voice assistant")
            }
        },
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        modifier = Modifier.padding(10.dp),
    ) {
        BarButton(R.drawable.ic_home, "Car screen", use { CarActivity.open(c, CarActivity.HOME) })
        BarButton(R.drawable.ic_navigation, "Navigation", use { Actions.perform(c, "open_nav_app") })
        BarButton(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow, if (playing) "Pause" else "Play", use { Actions.perform(c, "play_pause") })
        BarButton(R.drawable.ic_phone, "Phone", use { CarActivity.open(c, CarActivity.PHONE) })
        IconButton(onClick = use { CarActivity.open(c, CarActivity.MESSAGES) }, modifier = Modifier.size(56.dp)) {
            if (unread > 0) {
                BadgedBox(badge = { Badge { Text(if (unread > 9) "9+" else unread.toString()) } }) {
                    Icon(painterResource(R.drawable.ic_chat), contentDescription = "Messages")
                }
            } else {
                Icon(painterResource(R.drawable.ic_chat), contentDescription = "Messages")
            }
        }
        if (fold) BarButton(if (CarBar.onLeft(c)) R.drawable.ic_chevron_left else R.drawable.ic_chevron_right, "Fold the car bar") { expanded = false }
    }
}

/** The folded bar: a slim tab on the screen edge (with the unread count) that opens it again. */
@Composable
private fun FoldedTab(c: Context, unread: Int, open: () -> Unit) {
    val left = CarBar.onLeft(c)
    val shape = if (left) RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp) else RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
    Surface(
        onClick = open,
        shape = shape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shadowElevation = 6.dp,
        modifier = Modifier.semantics { contentDescription = "Open the car bar" },
    ) {
        Column(Modifier.width(28.dp).height(88.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(painterResource(if (left) R.drawable.ic_chevron_right else R.drawable.ic_chevron_left), contentDescription = null, modifier = Modifier.size(22.dp))
            if (unread > 0) Badge { Text(if (unread > 9) "9+" else unread.toString()) }
        }
    }
}

@Composable
private fun BarButton(icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(56.dp)) {
        Icon(painterResource(icon), contentDescription = label)
    }
}

/** Lifecycle for a Compose view living in an overlay window rather than an activity. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    fun start() {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        if (registry.currentState != Lifecycle.State.INITIALIZED) registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

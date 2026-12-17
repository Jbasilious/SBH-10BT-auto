package app.sphbuttons.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.sphbuttons.Actions
import kotlinx.coroutines.delay

/**
 * Bridge from the app's live state (stereo, music, messages, log), which lives in plain Java
 * objects, to Compose: every change bumps [version], and screens that read it recompose.
 */
object AppState {
    val version = mutableIntStateOf(0)

    /** Periodic refresh (clock, track position). Tests turn it off so Compose can go idle. */
    @JvmField
    @Volatile
    var tickerEnabled = true

    @JvmStatic
    fun bump() {
        version.intValue++
    }
}

/** Read inside a composable to recompose whenever the app's state changes. */
@Composable
fun observeApp(): Int = AppState.version.intValue

/** The current time, refreshed every [periodMs] while the ticker is enabled. */
@Composable
fun rememberTicker(periodMs: Long = 1000): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) {
        while (AppState.tickerEnabled) {
            delay(periodMs)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** A boolean setting that reads and writes the app's preferences. */
@Composable
fun rememberPrefBoolean(key: String, default: Boolean): MutableState<Boolean> {
    val c = LocalContext.current
    return remember(key) { PrefState(c, key, Actions.prefs(c).getBoolean(key, default)) { ctx, k, v -> Actions.prefs(ctx).edit().putBoolean(k, v).apply() } }
}

/** A text setting that reads and writes the app's preferences. */
@Composable
fun rememberPrefString(key: String, default: String): MutableState<String> {
    val c = LocalContext.current
    return remember(key) { PrefState(c, key, Actions.prefs(c).getString(key, default) ?: default) { ctx, k, v -> Actions.prefs(ctx).edit().putString(k, v).apply() } }
}

private class PrefState<T>(
    private val context: Context,
    private val key: String,
    initial: T,
    private val save: (Context, String, T) -> Unit,
) : MutableState<T> {
    private val state = mutableStateOf(initial)
    override var value: T
        get() = state.value
        set(v) {
            state.value = v
            save(context, key, v)
        }

    override fun component1(): T = value
    override fun component2(): (T) -> Unit = { value = it }
}

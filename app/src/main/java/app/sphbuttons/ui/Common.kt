package app.sphbuttons.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap

/** What the stereo's knob has highlighted on the car screen (for the log and tests). */
object Knob {
    @JvmField
    @Volatile
    var focusedLabel: String? = null
}

/**
 * A white ring while the stereo's knob has this element highlighted.
 * Put it first in the modifier chain of a clickable element.
 */
fun Modifier.knobFocus(label: String, shape: Shape = CircleShape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    this
        .onFocusChanged {
            focused = it.isFocused || it.hasFocus
            if (focused) Knob.focusedLabel = label
        }
        .then(if (focused) Modifier.border(4.dp, Color.White, shape) else Modifier)
}

private val iconCache = HashMap<String, ImageBitmap?>()

/** An installed app's icon, or null if it has none or isn't installed. */
fun appIcon(c: Context, pkg: String): ImageBitmap? = synchronized(iconCache) {
    iconCache.getOrPut(pkg) {
        try {
            val d = c.packageManager.getApplicationIcon(pkg)
            if (d.intrinsicWidth <= 0 || d.intrinsicHeight <= 0) null else d.toBitmap(96, 96).asImageBitmap()
        } catch (e: Exception) {
            null
        }
    }
}

fun appLabel(c: Context, pkg: String): String = try {
    c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (e: Exception) {
    pkg
}

/** App icon, or a letter avatar when the icon is missing. */
@Composable
fun AppIcon(c: Context, pkg: String, size: Dp) {
    val bmp = appIcon(c, pkg)
    if (bmp != null) {
        Image(bmp, contentDescription = null, modifier = Modifier.size(size).clip(CircleShape))
    } else {
        LetterAvatar(appLabel(c, pkg), size)
    }
}

/** A circle with a name's first letter, in a color picked from the name. */
@Composable
fun LetterAvatar(name: String, size: Dp) {
    val n = name.trim()
    val letter = if (n.isEmpty()) "?" else n.substring(0, n.offsetByCodePoints(0, 1)).uppercase()
    val colors = listOf(0xFF5C6BC0, 0xFF26A69A, 0xFFEF6C00, 0xFF8E24AA, 0xFF43A047, 0xFF1E88E5, 0xFFD81B60)
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(colors[Math.floorMod(n.hashCode(), colors.size)])),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Medium)
    }
}

/** A small heading above a group of settings or a car-screen card. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = modifier)
}

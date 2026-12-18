@file:OptIn(ExperimentalLayoutApi::class)

package app.sphbuttons

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sphbuttons.crp.AudioState
import app.sphbuttons.crp.CrpSession
import app.sphbuttons.crp.TunerState
import app.sphbuttons.ui.knobFocus
import app.sphbuttons.ui.observeApp
import kotlin.math.roundToInt

/*
 * The stereo's own controls, decoded from Smart Sync: source, volume, radio and sound settings.
 * Used on the car screen's Stereo panel and in Settings > Stereo sound. Every change goes to the
 * stereo through Hub.send; the stereo's notifications then update what's shown.
 */

private fun stereo(): CrpSession? = Hub.session?.takeIf { it.isStarted }

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
}

/** The stereo's sources as chips (radio, Bluetooth audio, App...). */
@Composable
fun SourceChips() {
    observeApp()
    val s = stereo() ?: return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        s.supportedSources().filter { it !in listOf(8, 13, 14, 15, 16) }.forEach { code ->
            FilterChip(
                selected = s.currentSource() == code,
                onClick = { Hub.send("Source switch") { it.switchSource(code) } },
                label = { Text(CrpSession.sourceName(code)) },
                modifier = Modifier.knobFocus(CrpSession.sourceName(code), RoundedCornerShape(8.dp)),
            )
        }
    }
}

/** Volume down / up, mute, and the level when the stereo reports it (protocol 4.1). */
@Composable
fun VolumeControls() {
    observeApp()
    val s = stereo() ?: return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalIconButton(onClick = { Hub.send("Volume") { it.control(TunerState.VOLUME_DOWN) } },
            modifier = Modifier.knobFocus("Volume down").size(56.dp)) { Text("\u2212", style = MaterialTheme.typography.headlineSmall) }
        Text(if (s.volume() >= 0) "Volume ${s.volume()}" else "Volume", style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.width(110.dp))
        FilledTonalIconButton(onClick = { Hub.send("Volume") { it.control(TunerState.VOLUME_UP) } },
            modifier = Modifier.knobFocus("Volume up").size(56.dp)) { Text("+", style = MaterialTheme.typography.headlineSmall) }
        FilledTonalButton(onClick = { Hub.send("Mute") { it.control(TunerState.MUTE) } }, modifier = Modifier.knobFocus("Mute")) { Text("Mute") }
    }
}

/** Radio: frequency, station, and the stereo's tuning keys. */
@Composable
fun RadioControls() {
    observeApp()
    val s = stereo() ?: return
    if (s.currentSource() != CrpSession.SOURCE_RADIO) {
        if (CrpSession.SOURCE_RADIO in s.supportedSources() || s.supportedSources().isEmpty()) {
            FilledTonalButton(onClick = { Hub.send("Source switch") { it.switchSource(CrpSession.SOURCE_RADIO) } },
                modifier = Modifier.knobFocus("Listen to the radio")) {
                Icon(painterResource(R.drawable.ic_radio), contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Listen to the radio", modifier = Modifier.padding(start = 8.dp))
            }
        }
        return
    }
    val t = s.tuner
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(if (t.known()) t.frequencyText() else "Radio", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
            Text(TunerState.bandName(t.band), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 12.dp, bottom = 6.dp))
            if (t.signal >= 0 && t.maxSignal > 0) {
                Text("Signal ${t.signal} of ${t.maxSignal}", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp, bottom = 8.dp))
            }
        }
        if (t.station.isNotEmpty()) Text(t.station, style = MaterialTheme.typography.headlineSmall)
        val text = listOf(t.title, t.artist).filter { it.isNotEmpty() }.joinToString(" \u2013 ")
        if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (t.pty.isNotEmpty()) Text(t.pty, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Key("Tune \u2212", TunerState.MANUAL_DOWN, Modifier.weight(1f))
            Key("Seek", TunerState.SEEK_UP, Modifier.weight(1f))
            Key("Tune +", TunerState.MANUAL_UP, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Key("Preset \u2212", TunerState.PRESET_DOWN, Modifier.weight(1f))
            Key("Band", TunerState.BAND, Modifier.weight(1f))
            Key("Preset +", TunerState.PRESET_UP, Modifier.weight(1f))
        }
        if (t.presetKeys) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (n in 1..6) {
                    FilledTonalButton(onClick = { Hub.send("Preset $n") { it.control(TunerState.presetKey(n)) } },
                        modifier = Modifier.knobFocus("Preset $n").weight(1f)) { Text("$n") }
                }
            }
        }
    }
}

/** One of the stereo's keys, sent as a device control command. */
@Composable
private fun Key(label: String, code: Int, modifier: Modifier = Modifier) {
    FilledTonalButton(onClick = { Hub.send(label) { it.control(code) } }, modifier = modifier.knobFocus(label).height(56.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

/** Equalizer, fader and balance, subwoofer, bass boost, loudness and sound retriever: what this stereo has. */
@Composable
fun SoundControls() {
    observeApp()
    val s = stereo()
    if (s == null) {
        Note("Connect to the stereo to change its sound.")
        return
    }
    val a = s.audio
    if (!a.anySupported()) {
        Note("This stereo didn't list any sound settings the phone can change. Share the log from Troubleshooting so this can be looked at.")
        return
    }
    if (!a.usable()) {
        Note("The stereo isn't taking sound changes right now (it may be off, or showing a menu).")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (a.eqUsable()) {
            Heading("Equalizer")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                a.presets().forEach { eq ->
                    FilterChip(selected = a.eqType == eq, onClick = { Hub.send("Equalizer") { it.setEqualizer(eq) } },
                        label = { Text(AudioState.eqName(eq)) }, modifier = Modifier.knobFocus(AudioState.eqName(eq), RoundedCornerShape(8.dp)))
                }
            }
            val bands = a.eqBands
            if (AudioState.isCustom(a.eqType) && bands != null) CustomEq(a.eqType, bands, a.eqMin, a.eqMax)
            else if (AudioState.isCustom(a.eqType)) Note("Band levels show once the stereo reports them.")
            else if (bands != null) GraphicEq(bands, a.eqMin, a.eqMax, editable = false, height = 120.dp) // the preset's shape
        }
        if (a.faderOpen() || a.balanceOpen()) {
            // shown even before the stereo reports the levels (centre until then), as the stereo lists them
            val fader = if (a.fader == Int.MIN_VALUE) 0 else a.fader
            val balance = if (a.balance == Int.MIN_VALUE) 0 else a.balance
            Heading("Fader and balance")
            if (a.faderOpen()) LevelSlider("Rear \u2194 front", fader, a.faderMin, a.faderMax) { v -> Hub.send("Fader") { it.setFaderBalance(v, balance) } }
            if (a.balanceOpen()) LevelSlider("Left \u2194 right", balance, a.balanceMin, a.balanceMax) { v -> Hub.send("Balance") { it.setFaderBalance(fader, v) } }
        }
        if (a.bassBoostOpen() && a.bassBoost >= 0) {
            LevelSlider("Bass boost", a.bassBoost, a.bassMin, a.bassMax) { v -> Hub.send("Bass boost") { it.setBassBoost(v) } }
        }
        if (a.loudnessOpen() && a.loudness >= 0) {
            Heading("Loudness")
            Choice(listOf("Off", "Low", "Mid", "High"), a.loudness) { v -> Hub.send("Loudness") { it.setLoudness(v) } }
        }
        if (a.soundRetrieverOpen() && a.soundRetriever >= 0) {
            Heading("Sound retriever")
            Choice(listOf("Off", "Mode 1", "Mode 2"), a.soundRetriever) { v -> Hub.send("Sound retriever") { it.setSoundRetriever(v) } }
        }
        if (a.subwooferOpen() && a.subwoofer >= 0) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Subwoofer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(checked = a.subwoofer == 1, onCheckedChange = { on -> Hub.send("Subwoofer") { it.setSubwoofer(on) } },
                    modifier = Modifier.knobFocus("Subwoofer"))
            }
        }
    }
}

@Composable
private fun CustomEq(eq: Int, bands: IntArray, min: Int, max: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("Drag a band up or down", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        TextButton(onClick = { Hub.send("Custom equalizer") { it.setCustomEqualizer(eq, IntArray(13)) } },
            modifier = Modifier.knobFocus("Reset bands")) { Text("Reset bands") }
    }
    GraphicEq(bands, min, max, editable = true) { next -> Hub.send("Custom equalizer") { it.setCustomEqualizer(eq, next) } }
}

/**
 * A graphic equalizer: 13 vertical bands over a dB grid, the curve through them with the area to 0 dB
 * shaded. Drag anywhere in a band's column to move it (snaps to the stereo's steps); the new curve is
 * sent when the finger lifts. Read-only for the built-in presets.
 */
@Composable
fun GraphicEq(bands: IntArray, min: Int, max: Int, editable: Boolean, height: androidx.compose.ui.unit.Dp = 220.dp, send: (IntArray) -> Unit = {}) {
    if (max <= min || bands.size != 13) return
    val key = bands.joinToString(",")
    val values = remember(key) { androidx.compose.runtime.mutableStateListOf(*bands.toTypedArray()) }
    var active by remember { mutableStateOf(-1) }
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val grid = MaterialTheme.colorScheme.outlineVariant
    val knobInner = MaterialTheme.colorScheme.onPrimary
    val label = MaterialTheme.typography.labelSmall
    Column(Modifier.fillMaxWidth()) {
        // values above each band
        Row(Modifier.fillMaxWidth().padding(start = 28.dp)) {
            values.forEachIndexed { i, v ->
                Text(signed(v), style = label, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = if (i == active) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (i == active) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
            }
        }
        Row(Modifier.fillMaxWidth().height(height)) {
            // dB scale
            Column(Modifier.width(28.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Text(signed(max), style = label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("0", style = label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(signed(min), style = label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.foundation.Canvas(
                Modifier.weight(1f).fillMaxHeight()
                    .semantics { contentDescription = "Equalizer bands: " + values.mapIndexed { i, v -> "${AudioState.BANDS[i]} ${signed(v)}" }.joinToString() }
                    .then(if (!editable) Modifier else Modifier.pointerInput(key) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val band = ((down.position.x / size.width) * 13).toInt().coerceIn(0, 12)
                            active = band
                            fun set(y: Float) {
                                val pad = 14.dp.toPx()
                                val f = ((y - pad) / (size.height - 2 * pad)).coerceIn(0f, 1f)
                                values[band] = (max - f * (max - min)).roundToInt().coerceIn(min, max)
                            }
                            set(down.position.y)
                            down.consume()
                            do {
                                val ev = awaitPointerEvent()
                                ev.changes.forEach { if (it.pressed) { set(it.position.y); it.consume() } }
                            } while (ev.changes.any { it.pressed })
                            active = -1
                            send(values.toIntArray())
                        }
                    }),
            ) {
                val pad = 14.dp.toPx()
                val h = size.height - 2 * pad
                val col = size.width / 13
                fun y(v: Int) = pad + (max - v).toFloat() / (max - min) * h
                val zero = y(0.coerceIn(min, max))
                // grid: top, 0 dB, bottom
                listOf(y(max), zero, y(min)).forEachIndexed { i, gy ->
                    drawLine(grid, androidx.compose.ui.geometry.Offset(0f, gy), androidx.compose.ui.geometry.Offset(size.width, gy),
                        strokeWidth = if (i == 1) 2.dp.toPx() else 1.dp.toPx(),
                        pathEffect = if (i == 1) null else androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
                }
                // band tracks
                for (i in 0 until 13) {
                    val x = col * (i + 0.5f)
                    drawLine(track, androidx.compose.ui.geometry.Offset(x, pad), androidx.compose.ui.geometry.Offset(x, pad + h),
                        strokeWidth = 6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
                // smooth curve through the band points, and the area between it and 0 dB
                val pts = values.mapIndexed { i, v -> androidx.compose.ui.geometry.Offset(col * (i + 0.5f), y(v)) }
                val curve = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, pts[0].y)
                    lineTo(pts[0].x, pts[0].y)
                    for (i in 1 until pts.size) {
                        val p0 = pts[i - 1]
                        val p1 = pts[i]
                        val mid = (p0.x + p1.x) / 2
                        cubicTo(mid, p0.y, mid, p1.y, p1.x, p1.y)
                    }
                    lineTo(size.width, pts.last().y)
                }
                val area = androidx.compose.ui.graphics.Path().apply {
                    addPath(curve)
                    lineTo(size.width, zero)
                    lineTo(0f, zero)
                    close()
                }
                drawPath(area, androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(primary.copy(alpha = 0.35f), primary.copy(alpha = 0.05f)), startY = pad, endY = pad + h))
                drawPath(curve, primary, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round))
                // handles
                pts.forEachIndexed { i, p ->
                    val r = if (i == active) 12.dp.toPx() else if (editable) 9.dp.toPx() else 5.dp.toPx()
                    drawCircle(primary, r, p)
                    if (editable) drawCircle(knobInner, r * 0.4f, p)
                }
            }
        }
        // band frequencies below
        Row(Modifier.fillMaxWidth().padding(start = 28.dp, top = 4.dp)) {
            AudioState.BANDS.forEach { b ->
                Text(b, style = label, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
        }
        Text("Hz", style = label, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.End).padding(top = 2.dp))
    }
}

private fun signed(v: Int) = if (v > 0) "+$v" else "$v"

/** A slider over whole steps that sends its value when released. */
@Composable
private fun LevelSlider(label: String, value: Int, min: Int, max: Int, compactLabel: Boolean = false, send: (Int) -> Unit) {
    if (max <= min) return
    var dragging by remember(value) { mutableStateOf(value.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = if (compactLabel) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
            fontWeight = if (compactLabel) FontWeight.Normal else FontWeight.SemiBold,
            modifier = Modifier.width(if (compactLabel) 64.dp else 110.dp))
        Slider(
            value = dragging,
            onValueChange = { dragging = it },
            onValueChangeFinished = { send(dragging.roundToInt()) },
            valueRange = min.toFloat()..max.toFloat(),
            steps = (max - min - 1).coerceAtLeast(0),
            modifier = Modifier.weight(1f).knobFocus(label),
        )
        Text(dragging.roundToInt().let { if (it > 0 && min < 0) "+$it" else "$it" }, style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.width(40.dp).padding(start = 8.dp))
    }
}

@Composable
private fun Choice(options: List<String>, selected: Int, pick: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, label ->
            SegmentedButton(
                selected = selected == i,
                onClick = { pick(i) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                modifier = Modifier.knobFocus(label),
            ) { Text(label) }
        }
    }
}

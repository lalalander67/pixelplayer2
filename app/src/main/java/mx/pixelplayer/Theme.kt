package mx.pixelplayer

import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

val PixelFont = FontFamily(Font(R.font.vt323))

class PixelTheme(private val sp: SharedPreferences) {
    private val defaults = mapOf(
        "label" to 0xFFFF3B30.toInt(),   // etiquetas: tipo de archivo, carpetas
        "text" to 0xFFFFFFFF.toInt(),    // texto normal
        "accent" to 0xFFFFD60A.toInt(),  // barras de progreso, cursor
        "frame" to 0xFFFFFFFF.toInt(),   // marcos
        "bg" to 0xFF000000.toInt(),      // fondo
        "player" to 0xFFFFFFFF.toInt()   // letras del reproductor
    )
    private val state = mutableStateMapOf<String, Int>().apply {
        defaults.forEach { (k, v) -> put(k, sp.getInt("c_$k", v)) }
    }

    operator fun get(k: String): Color = Color(state[k] ?: defaults.getValue(k))
    fun set(k: String, argb: Int) {
        state[k] = argb
        sp.edit().putInt("c_$k", argb).apply()
    }

    fun reset() {
        defaults.forEach { (k, v) -> set(k, v) }
    }

    val label: Color get() = get("label")
    val text: Color get() = get("text")
    val accent: Color get() = get("accent")
    val frame: Color get() = get("frame")
    val bg: Color get() = get("bg")
    val player: Color get() = get("player")
}

val LocalTheme = staticCompositionLocalOf<PixelTheme> { error("sin tema") }

fun Color.dim(f: Float): Color = Color(red * f, green * f, blue * f, alpha)

// ---------- texto ----------
@Composable
fun PText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color? = null,
    size: TextUnit = 22.sp,
    maxLines: Int = Int.MAX_VALUE
) {
    val th = LocalTheme.current
    BasicText(
        text,
        modifier = modifier,
        style = TextStyle(color = color ?: th.text, fontFamily = PixelFont, fontSize = size),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

/** "TIPO: titulo": etiqueta en color de etiquetas, resto en color de texto. */
@Composable
fun LabelLine(
    label: String,
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 22.sp,
    maxLines: Int = Int.MAX_VALUE
) {
    val th = LocalTheme.current
    val s = buildAnnotatedString {
        withStyle(SpanStyle(color = th.label)) { append("$label: ") }
        withStyle(SpanStyle(color = th.text)) { append(text) }
    }
    BasicText(
        s,
        modifier = modifier,
        style = TextStyle(fontFamily = PixelFont, fontSize = size),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

// ---------- iconos pixelados ----------
object Pat {
    val play = listOf("10000000", "11000000", "11100000", "11110000", "11110000", "11100000", "11000000", "10000000")
    val pause = List(8) { "01100110" }
    val next = listOf("10000010", "11000010", "11100010", "11110010", "11110010", "11100010", "11000010", "10000010")
    val prev = next.map { it.reversed() }
    val back = listOf("00010000", "00110000", "01110000", "11111111", "11111111", "01110000", "00110000", "00010000")
    val close = listOf("11000011", "11100111", "01111110", "00111100", "00111100", "01111110", "11100111", "11000011")
}

@Composable
fun PixelIcon(p: List<String>, color: Color, iconSize: Dp = 24.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(iconSize)) {
        val n = p.size
        val cell = this.size.width / n
        p.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch ->
                if (ch == '1') drawRect(color, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}

// ---------- ventanas y botones estilo Win98 ----------
@Composable
fun PixelWindow(
    title: String,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    fill: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val th = LocalTheme.current
    Column(modifier.background(th.bg).border(2.dp, th.frame).padding(3.dp)) {
        Row(
            Modifier.fillMaxWidth().background(th.frame).padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PText(title.uppercase(), Modifier.weight(1f), th.bg, maxLines = 1)
            if (onClose != null) {
                Box(Modifier.border(2.dp, th.bg).clickable(onClick = onClose).padding(4.dp)) {
                    PixelIcon(Pat.close, th.bg, 14.dp)
                }
            }
        }
        Column((if (fill) Modifier.weight(1f) else Modifier).padding(8.dp), content = content)
    }
}

@Composable
fun PixelButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, active: Boolean = false) {
    val th = LocalTheme.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val inv = pressed || active
    Box(
        modifier
            .background(if (inv) th.frame else th.bg)
            .border(2.dp, th.frame)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        PText(text, color = if (inv) th.bg else th.text)
    }
}

@Composable
fun PInput(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val th = LocalTheme.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth().border(2.dp, th.frame).padding(8.dp),
        singleLine = true,
        textStyle = TextStyle(color = th.text, fontFamily = PixelFont, fontSize = 22.sp),
        cursorBrush = SolidColor(th.accent)
    )
}

@Composable
fun PixelSeekBar(fraction: Float, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    val th = LocalTheme.current
    val seek by rememberUpdatedState(onSeek)
    val accent = th.accent
    val frame = th.frame
    Canvas(
        modifier
            .fillMaxWidth()
            .height(22.dp)
            .border(2.dp, frame)
            .padding(3.dp)
            .pointerInput(Unit) { detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ -> seek((change.position.x / size.width).coerceIn(0f, 1f)) }
            }
    ) {
        val block = 8.dp.toPx()
        val gap = 3.dp.toPx()
        val n = (this.size.width / (block + gap)).toInt().coerceAtLeast(1)
        val filled = (fraction.coerceIn(0f, 1f) * n).toInt()
        for (i in 0 until n) {
            drawRect(
                if (i < filled) accent else frame.copy(alpha = 0.25f),
                Offset(i * (block + gap), 0f),
                Size(block, this.size.height)
            )
        }
    }
}

class MenuEntry(val text: String, val action: () -> Unit)

@Composable
fun DotsMenu(entries: List<MenuEntry>) {
    val th = LocalTheme.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.clickable { expanded = true }.padding(8.dp)) {
            val c = th.text
            Canvas(Modifier.size(width = 6.dp, height = 22.dp)) {
                val s = this.size.width
                for (i in 0..2) drawRect(c, Offset(0f, i * s * 2.4f), Size(s, s))
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(th.bg).border(2.dp, th.frame)
        ) {
            entries.forEach { e ->
                DropdownMenuItem(text = { PText(e.text) }, onClick = { expanded = false; e.action() })
            }
        }
    }
}

// ---------- dialogos ----------
@Composable
fun PDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PixelWindow(title, Modifier.padding(16.dp).fillMaxWidth(), onClose = onDismiss, fill = false) {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) { content() }
        }
    }
}

private fun toHex(c: Color) = "%02X%02X%02X".format((c.red * 255).roundToInt(), (c.green * 255).roundToInt(), (c.blue * 255).roundToInt())

@Composable
fun ColorPickerDialog(title: String, initial: Color, onDismiss: () -> Unit, onPick: (Color) -> Unit) {
    val th = LocalTheme.current
    var r by remember { mutableFloatStateOf(initial.red) }
    var g by remember { mutableFloatStateOf(initial.green) }
    var b by remember { mutableFloatStateOf(initial.blue) }
    var hex by remember { mutableStateOf(toHex(initial)) }
    val cur = Color(r, g, b)
    val sliderColors = SliderDefaults.colors(
        thumbColor = th.accent,
        activeTrackColor = th.accent,
        inactiveTrackColor = th.frame.copy(alpha = 0.3f)
    )
    PDialog(title, onDismiss) {
        Box(Modifier.fillMaxWidth().height(44.dp).background(cur).border(2.dp, th.frame))
        Spacer(Modifier.height(8.dp))
        PText("R", color = th.label)
        Slider(r, { r = it; hex = toHex(Color(r, g, b)) }, colors = sliderColors)
        PText("G", color = th.label)
        Slider(g, { g = it; hex = toHex(Color(r, g, b)) }, colors = sliderColors)
        PText("B", color = th.label)
        Slider(b, { b = it; hex = toHex(Color(r, g, b)) }, colors = sliderColors)
        PText("HEX (RRGGBB)", color = th.label)
        PInput(hex, { v ->
            hex = v.uppercase().filter { it.isDigit() || it in 'A'..'F' }.take(6)
            if (hex.length == 6) {
                val n = hex.toInt(16)
                r = ((n shr 16) and 255) / 255f
                g = ((n shr 8) and 255) / 255f
                b = (n and 255) / 255f
            }
        })
        Spacer(Modifier.height(8.dp))
        val presets = listOf(0xFFFFFF, 0x000000, 0xFF3B30, 0xFF9500, 0xFFD60A, 0x39FF14, 0x00E5FF, 0x3B82F6, 0xBF5AF2, 0x808080)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            presets.forEach { p ->
                Box(
                    Modifier.size(26.dp).background(Color(0xFF000000.toInt() or p)).border(1.dp, th.frame).clickable {
                        r = ((p shr 16) and 255) / 255f
                        g = ((p shr 8) and 255) / 255f
                        b = (p and 255) / 255f
                        hex = toHex(Color(r, g, b))
                    }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton("ACEPTAR", { onPick(cur) })
            PixelButton("CANCELAR", onDismiss)
        }
    }
}

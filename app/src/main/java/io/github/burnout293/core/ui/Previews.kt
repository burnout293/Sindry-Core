package io.github.burnout293.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.R
import io.github.burnout293.core.data.LookStyle
import io.github.burnout293.core.data.Member

// Drawn for the eye only: the screen reader gets the names of the choices.

private const val WIDE = 120f
private const val HIGH = 216f

/** The first page of Core in one of its looks, as small as a stamp. */
@Composable
fun LookPreview(style: LookStyle, color: Int?, modifier: Modifier = Modifier) {
    val look = Look.of(style, color, true)
    Canvas(modifier.fillMaxWidth().aspectRatio(WIDE / HIGH).clip(RoundedCornerShape(12.dp)).border(1.dp, LocalLook.current.rule, RoundedCornerShape(12.dp))) {
        scale(size.width / WIDE, Offset.Zero) {
            if (style == LookStyle.GLASS) wallpaper()
            drawRect(if (style == LookStyle.GLASS) look.veil else look.page, size = Size(WIDE, HIGH))
            bar(9f, 16f, 58f, 8f, Color.White)
            bar(9f, 32f, 74f, 17f, look.accent, 5f)
            Member.entries.forEachIndexed { i, _ ->
                val y = 60f + i * 30f
                bar(9f, y - 4f, 102f, 1f, look.rule, 0f)
                drawCircle(look.card, 9f, Offset(18f, y + 11f))
                drawCircle(if (style == LookStyle.INK) look.accent else Color.White, 3.5f, Offset(18f, y + 11f))
                bar(33f, y + 5f, 46f - i % 2 * 9f, 5f, Color.White)
                bar(33f, y + 14f, 30f + i % 3 * 6f, 4f, look.dim)
                if (i < Member.entries.size - 1) drawCircle(look.card, 8f, Offset(102f, y + 11f))
            }
        }
    }
}

private fun DrawScope.bar(x: Float, y: Float, wide: Float, high: Float, color: Color, round: Float = 2.5f) = drawRoundRect(color, Offset(x, y), Size(wide, high), CornerRadius(round))

/** Stands for any wallpaper. Blurred, it would only be a stain: its shapes are kept. */
private fun DrawScope.wallpaper() {
    drawRect(Color(0xFF22365A), size = Size(WIDE, HIGH))
    fun wave(color: Long, from: Float, up: Float, down: Float, to: Float) = drawPath(
        Path().apply {
            moveTo(0f, HIGH * from)
            cubicTo(WIDE * .19f, HIGH * up, WIDE * .35f, HIGH * down, WIDE * .55f, HIGH * (from - .02f))
            cubicTo(WIDE * .7f, HIGH * up, WIDE * .86f, HIGH * up, WIDE, HIGH * to)
            lineTo(WIDE, HIGH)
            lineTo(0f, HIGH)
            close()
        },
        Color(color),
    )
    wave(0xFF4A50A8, .40f, .28f, .46f, .31f)
    wave(0xFF2B8794, .56f, .44f, .64f, .51f)
    wave(0xFF173A47, .72f, .61f, .80f, .68f)
}

/** The panel of Android, with the tile of Core among those of the phone. */
@Composable
fun PanelPreview(detail: String, on: Boolean) = Column(
    Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Color(0xFF0B0F17), RoundedCornerShape(18.dp)).padding(14.dp).clearAndSetSemantics {},
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(R.drawable.g_wifi, "Wi-Fi", null, false, Modifier.weight(1f))
        Tile(R.drawable.g_bluetooth, "Bluetooth", null, false, Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(R.drawable.g_refresh_cw, "MàJ Sindry", detail, on, Modifier.weight(1f))
        Tile(R.drawable.g_lightbulb, "Lampe torche", null, false, Modifier.weight(1f))
    }
}

@Composable
private fun Tile(@DrawableRes glyph: Int, name: String, detail: String?, on: Boolean, modifier: Modifier) {
    val look = LocalLook.current
    val ink = if (on) look.onAccent else if (detail != null) Color.White else Color(0xFF8D98A8)
    Row(
        modifier.heightIn(min = 58.dp).background(if (on) look.accent else Color(0xFF232A36), RoundedCornerShape(29.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Glyph(glyph, null, size = 20.dp, tint = ink)
        Column {
            Text(name, style = if (detail != null) Type.small.copy(fontWeight = Type.label.fontWeight) else Type.small, color = ink)
            if (detail != null) Text(detail, style = Type.caption, color = ink)
        }
    }
}

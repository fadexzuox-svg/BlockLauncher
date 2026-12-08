package com.example.blocklauncher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp

private val HEART = listOf(".###.###.", "#RWR#RRR#", "#RWRRRRR#", "#RRRRRRR#", ".#RRRRR#.", "..#RRR#..", "...#R#...", "....#....")
private val MEAT = listOf("....####.", "...#MMMM#", "..#MMhMM#", "..#MMMMM#", "...#MMM#.", "..#B#M#..", ".#BB.##..", "#BB#.....", ".##......")
private val HEART_PAL = mapOf('#' to Color(0xFF000000), 'R' to Color(0xFFFF1313), 'W' to Color(0xFFFFB0B0))
private val MEAT_PAL = mapOf('#' to Color(0xFF3B1F0A), 'M' to Color(0xFFC2692B), 'h' to Color(0xFFE8A15C), 'B' to Color(0xFFF2F2F2))
private val EMPTY = Color(0xFF3A3A3A)

private fun DrawScope.sprite(g: List<String>, pal: Map<Char, Color>, x: Float, y: Float, c: Float, fill: Float, rev: Boolean) {
    g.forEachIndexed { r, row ->
        row.forEachIndexed { col, ch ->
            if (ch == '.') return@forEachIndexed
            val on = if (!rev) col < fill * 9f else col >= 9f - fill * 9f
            val color = if (ch == '#' || on) pal[ch] ?: Color.Black else EMPTY
            drawRect(color, Offset(x + col * c, y + r * c), Size(c + 0.6f, c + 0.6f))
        }
    }
}

/** Corazones = bateria, drumsticks = almacenamiento libre, barra XP + numero = barras de wifi. */
@Composable
fun StatusBars(s: Stats, w: Dp) {
    val d = LocalDensity.current
    val c = with(d) { w.toPx() } / 182f
    Box(Modifier.size(w, with(d) { (16 * c).toDp() })) {
        Canvas(Modifier.fillMaxSize()) {
            val hv = Math.round(s.battery / 10f * 2) / 2f
            val fv = Math.round(s.freeFrac * 10f * 2) / 2f
            for (i in 0 until 10) {
                sprite(HEART, HEART_PAL, i * 8 * c, 0f, c, (hv - i).coerceIn(0f, 1f), false)
                sprite(MEAT, MEAT_PAL, 173 * c - i * 8 * c, 0f, c, (fv - i).coerceIn(0f, 1f), true)
            }
            drawRect(Color.Black, Offset(0f, 11 * c), Size(182 * c, 5 * c))
            drawRect(Color(0xFF555555), Offset(c, 12 * c), Size(180 * c, 3 * c))
            drawRect(Color(0xFF80FF20), Offset(c, 12 * c), Size(180 * c * s.wifi / 4f, 3 * c))
        }
        Text(
            s.wifi.toString(), Modifier.align(Alignment.TopCenter),
            color = Color(0xFF80FF20), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            fontSize = with(d) { (9 * c).toSp() },
            style = TextStyle(shadow = Shadow(Color.Black, Offset(3f, 3f), 0f))
        )
    }
}

/** Cofre (shulker=false) o shulker box (true). lift 0..1 = apertura de la tapa. */
@Composable
fun Block3D(size: Dp, shulker: Boolean, lift: Float, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / 118f
        fun P(x: Number, y: Number) = Offset((x.toFloat() + 9f) * k, (y.toFloat() + 20f) * k)
        fun poly(col: Color, a: Offset, b: Offset, c: Offset, d: Offset) {
            val path = Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close() }
            drawPath(path, col); drawPath(path, Color(0xFF1A1020), style = Stroke(1.6f * k))
        }
        val top = if (shulker) Color(0xFFA070A8) else Color(0xFFB98A3A)
        val lc = if (shulker) Color(0xFF8A5A92) else Color(0xFF9C6F26)
        val rc = if (shulker) Color(0xFF6E4376) else Color(0xFF7A5219)
        val ls = if (shulker) lift * 24f else lift * 12f
        val lf = lift * 24f
        val lb = if (shulker) lift * 24f else 0f
        poly(lc, P(10, 50), P(50, 70), P(50, 95), P(10, 75))
        poly(rc, P(50, 70), P(90, 50), P(90, 75), P(50, 95))
        if (lift > 0f) poly(Color(0xFF1B0E22), P(50, 30), P(90, 50), P(50, 70), P(10, 50))
        poly(lc, P(10, 30 - ls), P(50, 50 - lf), P(50, 70 - lf), P(10, 50 - ls))
        poly(rc, P(50, 50 - lf), P(90, 30 - ls), P(90, 50 - ls), P(50, 70 - lf))
        poly(top, P(50, 10 - lb), P(90, 30 - ls), P(50, 50 - lf), P(10, 30 - ls))
        if (!shulker && lift < 1f) poly(Color(0xFFBDBDBD).copy(alpha = 1f - lift), P(37, 56), P(43, 59), P(43, 66), P(37, 63))
    }
}

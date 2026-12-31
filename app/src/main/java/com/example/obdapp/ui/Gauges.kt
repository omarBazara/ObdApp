package com.example.obdapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.obdapp.model.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

val Accent = Color(0xFF00E5FF)
val Muted = Color(0xFF9AA0C0)
val CardBack = Color(0xFF1A1D33)
val ScreenBack = Color(0xFF101223)

fun shortValue(v: Double): String = String.format(Locale.US, if (abs(v) < 20 && v % 1.0 != 0.0) "%.1f" else "%.0f", v)

private const val START = 135f
private const val SWEEP = 270f

private fun fraction(v: Double, range: Pair<Double, Double>) =
    ((v - range.first) / (range.second - range.first)).coerceIn(0.0, 1.0).toFloat()

private fun DrawScope.onCircle(radius: Float, angle: Float): Offset {
    val a = Math.toRadians(angle.toDouble())
    return Offset(center.x + radius * cos(a).toFloat(), center.y + radius * sin(a).toFloat())
}

private fun DrawScope.arc(radius: Float, start: Float, sweep: Float, width: Float, color: Color) = drawArc(
    color, start, sweep, false, Offset(center.x - radius, center.y - radius),
    Size(radius * 2, radius * 2), style = Stroke(width)
)

private fun DrawScope.needle(radius: Float, angle: Float, width: Float) {
    drawLine(Color.White, center, onCircle(radius, angle), width, StrokeCap.Round)
    drawCircle(Color.White, width * 1.4f, center)
}

private fun DrawScope.label(measurer: TextMeasurer, text: String, at: Offset) {
    val layout = measurer.measure(text, TextStyle(color = Muted, fontSize = 11.sp))
    drawText(layout, topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
}

/** العداد الكبير بأسلوب فحص السرعة */
@Composable
fun BigGauge(pid: String, value: Double?, modifier: Modifier = Modifier) {
    val spec = ObdCatalog.specs[pid]
    val range = gaugeRange(pid)
    val measurer = rememberTextMeasurer()
    Box(modifier.aspectRatio(1.15f)) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val r = size.minDimension / 2 - 10.dp.toPx()
            val w = 18.dp.toPx()
            val f = value?.let { fraction(it, range) } ?: 0f
            arc(r, START, SWEEP, w, Color(0xFF242842))
            drawArc(
                Brush.horizontalGradient(listOf(Accent, Color(0xFF7C4DFF))), START, SWEEP * f, false,
                Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = Stroke(w)
            )
            for (i in 0..6) label(
                measurer, shortValue(range.first + (range.second - range.first) * i / 6),
                onCircle(r - 28.dp.toPx(), START + SWEEP * i / 6)
            )
            needle(r - 46.dp.toPx(), START + SWEEP * f, 5.dp.toPx())
        }
        Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value?.let { shortValue(it) } ?: "--", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Text("${spec?.nameAr ?: ""}  ${spec?.unit ?: ""}", color = Muted, fontSize = 13.sp)
        }
    }
}

/** عداد بإبرة، ألوانه من حدود الوضع السليم */
@Composable
fun NeedleGauge(pid: String, value: Double?, running: Boolean, modifier: Modifier = Modifier) {
    val spec = ObdCatalog.specs[pid] ?: return
    val range = gaugeRange(pid)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2 - 2.dp.toPx()
                drawCircle(Color(0xFF2B2F33), r)
                drawCircle(Color(0xFF07090A), r - 6.dp.toPx())
                val steps = 90
                for (i in 0 until steps) {
                    val v = range.first + (range.second - range.first) * (i + 0.5) / steps
                    val level = ObdCatalog.evaluateLevel(pid, v, true)
                    if (level == AlertLevel.NEUTRAL || level == AlertLevel.NORMAL_COOL) continue
                    arc(r - 11.dp.toPx(), START + SWEEP * i / steps, SWEEP / steps + 0.5f, 5.dp.toPx(), alertColor(level))
                }
                for (i in 0..15) {
                    val a = START + SWEEP * i / 15
                    drawLine(Color(0xFFDDDDDD), onCircle(r - 16.dp.toPx(), a), onCircle(r - 21.dp.toPx(), a), 1.dp.toPx())
                }
                if (value != null) needle(r - 18.dp.toPx(), START + SWEEP * fraction(value, range), 3.dp.toPx())
            }
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    value?.let { shortValue(it) } ?: "--", fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    color = value?.let { alertColor(ObdCatalog.evaluateLevel(pid, it, running)) } ?: Color.Gray
                )
                Text(spec.unit, color = Muted, fontSize = 10.sp)
            }
        }
        Text(spec.nameAr, color = Color(0xFFCCCCCC), fontSize = 12.sp)
    }
}

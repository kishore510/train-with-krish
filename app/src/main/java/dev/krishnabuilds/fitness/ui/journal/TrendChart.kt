package dev.krishnabuilds.fitness.ui.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class ChartPoint(val day: LocalDate, val value: Double)

/**
 * A single-measure line over time, drawn in code. One y-axis only; a second measure
 * gets its own chart. Optional [scatter] shows raw readings behind the line (weight
 * readings under the smoothed trend). Tap or drag to read a point: the crosshair
 * snaps to the nearest [line] point and [describe] gives its label.
 */
@Composable
fun TrendChart(
    line: List<ChartPoint>,
    from: LocalDate,
    to: LocalDate,
    color: Color,
    format: (Double) -> String,
    describe: (Int) -> String,
    summary: String,
    modifier: Modifier = Modifier,
    scatter: List<ChartPoint> = emptyList(),
    /** Fixed y-range (1–5 scales); null fits the data with some headroom. */
    yRange: ClosedFloatingPointRange<Double>? = null,
    showMarkers: Boolean = true,
    height: Dp = 160.dp,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val tipStyle = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.inverseOnSurface)
    val tipFill = MaterialTheme.colorScheme.inverseSurface
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surface
    var selected by remember(line) { mutableStateOf<Int?>(null) }
    val days = (to.toEpochDay() - from.toEpochDay()).coerceAtLeast(1)
    val ticks = remember(line, scatter, yRange) { ticksFor(line + scatter, yRange) }
    val dateFmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = summary }
            .pointerInput(line) {
                fun pick(x: Float) {
                    if (line.isEmpty()) return
                    val left = AXIS_GUTTER.toPx()
                    val w = size.width - left
                    val day = from.toEpochDay() + ((x - left) / w * days).toLong()
                    selected = line.indices.minByOrNull { abs(line[it].day.toEpochDay() - day) }
                }
                detectTapGestures { pick(it.x) }
            }
            .pointerInput(line) {
                detectDragGestures(onDragEnd = {}, onDragStart = { }) { change, _ ->
                    val left = AXIS_GUTTER.toPx()
                    val day = from.toEpochDay() + ((change.position.x - left) / (size.width - left) * days).toLong()
                    selected = line.indices.minByOrNull { abs(line[it].day.toEpochDay() - day) }
                }
            },
    ) {
        val left = AXIS_GUTTER.toPx()
        val bottom = size.height - X_LABEL_SPACE.toPx()
        val top = TOP_SPACE.toPx()
        val lo = ticks.first()
        val hi = ticks.last()
        fun x(d: LocalDate) = left + (d.toEpochDay() - from.toEpochDay()).toFloat() / days * (size.width - left - 6.dp.toPx())
        fun y(v: Double) = (bottom - (v - lo) / (hi - lo) * (bottom - top)).toFloat()

        // Recessive grid and y labels.
        ticks.forEach { t ->
            drawLine(grid, Offset(left, y(t)), Offset(size.width, y(t)), strokeWidth = 1.dp.toPx())
            val layout = measurer.measure(format(t), labelStyle)
            drawText(layout, topLeft = Offset(left - layout.size.width - 6.dp.toPx(), y(t) - layout.size.height / 2f))
        }
        listOf(from to 0f, to to 1f).forEach { (d, align) ->
            val layout = measurer.measure(d.format(dateFmt), labelStyle)
            val lx = if (align == 0f) left else size.width - layout.size.width
            drawText(layout, topLeft = Offset(lx, bottom + 4.dp.toPx()))
        }

        // Raw readings: small muted dots behind the line.
        scatter.forEach { p -> drawCircle(color.copy(alpha = 0.35f), radius = 3.dp.toPx(), center = Offset(x(p.day), y(p.value))) }

        if (line.size >= 2) {
            val path = Path().apply {
                line.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.day), y(p.value)) else lineTo(x(p.day), y(p.value)) }
            }
            drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (showMarkers || line.size == 1) {
            line.forEach { p -> marker(Offset(x(p.day), y(p.value)), color, surface) }
        }

        selected?.let { i ->
            val p = line.getOrNull(i) ?: return@let
            val cx = x(p.day)
            drawLine(grid.copy(alpha = 1f), Offset(cx, top), Offset(cx, bottom), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            marker(Offset(cx, y(p.value)), color, surface, big = true)
            tooltip(measurer, describe(i), tipStyle, tipFill, cx, top)
        }
    }
}

private val AXIS_GUTTER = 40.dp
private val X_LABEL_SPACE = 20.dp
private val TOP_SPACE = 30.dp

private fun DrawScope.marker(c: Offset, color: Color, ring: Color, big: Boolean = false) {
    val r = (if (big) 6.dp else 4.dp).toPx()
    drawCircle(ring, radius = r + 2.dp.toPx(), center = c)
    drawCircle(color, radius = r, center = c)
}

private fun DrawScope.tooltip(measurer: TextMeasurer, text: String, style: TextStyle, fill: Color, cx: Float, top: Float) {
    val layout = measurer.measure(text, style)
    val pad = 8.dp.toPx()
    val w = layout.size.width + pad * 2
    val h = layout.size.height + pad
    val left = (cx - w / 2).coerceIn(0f, max(0f, size.width - w))
    val y = (top - h - 2.dp.toPx()).coerceAtLeast(0f)
    drawRoundRect(fill, topLeft = Offset(left, y), size = Size(w, h), cornerRadius = CornerRadius(8.dp.toPx()))
    drawText(layout, topLeft = Offset(left + pad, y + pad / 2))
}

/** Three to five evenly spaced, round tick values that cover the data. */
internal fun ticksFor(points: List<ChartPoint>, fixed: ClosedFloatingPointRange<Double>?): List<Double> {
    if (fixed != null) {
        val step = niceStep((fixed.endInclusive - fixed.start) / 4)
        return generateSequence(fixed.start) { it + step }.takeWhile { it <= fixed.endInclusive + 1e-9 }.toList()
    }
    if (points.isEmpty()) return listOf(0.0, 1.0)
    var lo = points.minOf { it.value }
    var hi = points.maxOf { it.value }
    if (hi - lo < 1.0) { lo -= 0.5; hi += 0.5 }
    val step = niceStep((hi - lo) / 3)
    val start = floor(lo / step) * step
    val end = ceil(hi / step) * step
    return generateSequence(start) { it + step }.takeWhile { it <= end + 1e-9 }.toList()
}

private fun niceStep(raw: Double): Double {
    val candidates = listOf(0.25, 0.5, 1.0, 2.0, 2.5, 5.0, 10.0, 20.0, 25.0, 50.0)
    return candidates.firstOrNull { it >= raw } ?: (ceil(raw / 50) * 50)
}

/** The number to show on an axis: whole numbers without a decimal point. */
internal fun axisNumber(v: Double): String = if (abs(v - Math.round(v)) < 1e-6) "%d".format(Math.round(v)) else "%.1f".format(min(v, 9999.0))

/** An axis number as a change: "+2", "−1.5", "0". */
internal fun signedAxis(v: Double): String = when {
    abs(v) < 1e-6 -> "0"
    v > 0 -> "+" + axisNumber(v)
    else -> "−" + axisNumber(-v)
}

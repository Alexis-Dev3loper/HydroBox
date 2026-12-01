package com.hydrobox.app.ui.navigation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hydrobox.app.api.ApiSensorRange
import com.hydrobox.app.ui.model.TimedReading
import com.hydrobox.app.ui.model.sensorDisplayPrecision
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Composable
internal fun HistoryTrendChart(points: List<TimedReading>, sensorKey: String, optimum: ApiSensorRange?) {
    val colors = MaterialTheme.colorScheme
    val first = points.first().capturedAt
    val last = points.last().capturedAt
    val timeSpan = Duration.between(first, last)
    val elapsedMillis = timeSpan.toMillis()
    val low = points.minOf(TimedReading::value)
    val high = points.maxOf(TimedReading::value)
    val precision = sensorDisplayPrecision(sensorKey)
    val resolution = Math.pow(10.0, -precision.toDouble())
    val margin = max(max((high - low) * .16, abs(high) * .005), resolution * 2)
    val lower = low - margin
    val upper = high + margin
    val zone = ZoneId.systemDefault()
    val oneDay = first.atZone(zone).toLocalDate() == last.atZone(zone).toLocalDate()
    val formatter = DateTimeFormatter.ofPattern(if (oneDay) "HH:mm" else "d MMM", Locale("es", "MX")).withZone(zone)
    val startLabel = formatter.format(first)
    val endLabel = formatter.format(last)
    val middleLabel = formatter.format(first.plus(timeSpan.dividedBy(2)))
    val labelStyle = MaterialTheme.typography.labelSmall
    val fontScale = LocalDensity.current.fontScale
    val plotHeight = 156.dp

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.height(plotHeight),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            for (value in listOf(upper, (lower + upper) / 2, lower)) {
                Text(String.format(Locale.getDefault(), "%.${precision}f", value), style = labelStyle, color = colors.onSurfaceVariant)
            }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val showMiddle = maxWidth / fontScale >= 220.dp && middleLabel != startLabel && middleLabel != endLabel
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(
                    Modifier.fillMaxWidth().height(plotHeight).semantics {
                        contentDescription = "Gráfica de tendencia de ${points.size} lecturas"
                    }
                ) {
                    val left = 4.dp.toPx()
                    val right = size.width - left
                    val top = 7.dp.toPx()
                    val bottom = size.height - top
                    fun y(value: Double): Float = bottom - ((value - lower) / (upper - lower)).toFloat() * (bottom - top)

                    if (optimum != null && optimum.maxValue > lower && optimum.minValue < upper) {
                        val bandTop = y(min(upper, optimum.maxValue))
                        val bandBottom = y(max(lower, optimum.minValue))
                        drawRect(colors.primary.copy(alpha = .08f), Offset(left, bandTop), Size(right - left, bandBottom - bandTop))
                    }
                    for (gridY in listOf(top, (top + bottom) / 2, bottom)) {
                        drawLine(colors.outlineVariant, Offset(left, gridY), Offset(right, gridY), strokeWidth = 1.dp.toPx())
                    }

                    val coordinates = points.map { point ->
                        val fraction = if (elapsedMillis == 0L) .5f
                        else (Duration.between(first, point.capturedAt).toMillis().toDouble() / elapsedMillis).toFloat()
                        Offset(left + (right - left) * fraction, y(point.value))
                    }
                    val path = Path().apply {
                        moveTo(coordinates.first().x, coordinates.first().y)
                        for (point in coordinates.drop(1)) lineTo(point.x, point.y)
                    }
                    drawPath(path, colors.primary, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(colors.primary, 3.5.dp.toPx(), coordinates.last())
                }
                Row(Modifier.fillMaxWidth()) {
                    if (startLabel == endLabel) {
                        Text(startLabel, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = labelStyle, color = colors.onSurfaceVariant)
                    } else {
                        Text(startLabel, Modifier.weight(1f), style = labelStyle, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (showMiddle) {
                            Text(middleLabel, Modifier.weight(1f), textAlign = TextAlign.Center, style = labelStyle, color = colors.onSurfaceVariant, maxLines = 1)
                        }
                        Text(endLabel, Modifier.weight(1f), textAlign = TextAlign.End, style = labelStyle, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

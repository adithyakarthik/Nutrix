package com.nutrix.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.nutrix.app.data.repository.DayProgress
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max

/**
 * Seven filled bars against a target line. A day with nothing logged draws as a hollow outline
 * rather than a zero-height bar, so "I forgot to log" reads differently from "I ate nothing".
 */
@Composable
fun WeeklyCalorieTrend(
    days: List<DayProgress>,
    calorieTarget: Double?,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val scaleTop = max(
        calorieTarget?.times(1.15) ?: 0.0,
        (days.maxOfOrNull { it.caloriesConsumed } ?: 0.0) * 1.1,
    ).coerceAtLeast(500.0)

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val targetLineColor = MaterialTheme.colorScheme.outline

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(96.dp)) {
            val barCount = days.size.coerceAtLeast(1)
            val gap = 8.dp.toPx()
            val barWidth = (size.width - gap * (barCount - 1)) / barCount

            if (calorieTarget != null && calorieTarget > 0) {
                val targetY = size.height - (calorieTarget / scaleTop * size.height).toFloat()
                drawLine(
                    color = targetLineColor,
                    start = Offset(0f, targetY),
                    end = Offset(size.width, targetY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                        floatArrayOf(6.dp.toPx(), 5.dp.toPx()),
                    ),
                )
            }

            days.forEachIndexed { index, day ->
                val x = index * (barWidth + gap)
                val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                if (!day.hasActivity) {
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(x, size.height - 10.dp.toPx()),
                        size = Size(barWidth, 10.dp.toPx()),
                        cornerRadius = radius,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                } else {
                    val barHeight = (day.caloriesConsumed / scaleTop * size.height).toFloat()
                        .coerceIn(6.dp.toPx(), size.height)
                    drawRoundRect(
                        color = color.copy(alpha = if (day.metGoal) 1f else 0.55f),
                        topLeft = Offset(x, size.height - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = radius,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEach { day ->
                Text(
                    day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(1),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

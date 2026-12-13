package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.BudgetEvaluation
import com.example.core.CategoryBreakdown
import com.example.core.DailySpendPoint
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.ChartPalette
import com.example.ui.theme.MonoFontFamily
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.max

fun formatCurrency(amount: Double): String =
    NumberFormat.getCurrencyInstance(Locale.US).format(amount)

@Composable
fun CashFlowTrendChart(
    points: List<DailySpendPoint>,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val spendColor = MaterialTheme.colorScheme.tertiary
    val incomeColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val maxVal = max(
        1.0,
        points.maxOfOrNull { max(it.spentAmount, it.incomeAmount) } ?: 1.0
    )

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.cashflowTrendTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LegendDot(color = incomeColor, label = strings.legendIn)
                LegendDot(color = spendColor, label = strings.legendOut)
            }
        }
        Spacer(modifier = Modifier.height(14.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            if (points.isEmpty()) return@Canvas
            val w = size.width
            val h = size.height
            val padTop = 10.dp.toPx()
            val padBottom = 8.dp.toPx()
            val chartH = h - padTop - padBottom

            // Subtle horizontal dashed gridlines
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            for (i in 0..3) {
                val y = padTop + (chartH / 3f) * i
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashEffect
                )
            }

            val groupWidth = w / points.size.toFloat()
            val barWidth = (groupWidth * 0.28f).coerceIn(6.dp.toPx(), 16.dp.toPx())
            val gap = 4.dp.toPx()

            val spendLinePath = Path()
            points.forEachIndexed { idx, pt ->
                val centerX = idx * groupWidth + groupWidth / 2f
                val incomeH = ((pt.incomeAmount / maxVal) * chartH).toFloat().coerceAtLeast(if (pt.incomeAmount > 0) 4.dp.toPx() else 0f)
                val spendH = ((pt.spentAmount / maxVal) * chartH).toFloat().coerceAtLeast(if (pt.spentAmount > 0) 4.dp.toPx() else 0f)

                if (incomeH > 0f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(incomeColor, incomeColor.copy(alpha = 0.35f))
                        ),
                        topLeft = Offset(centerX - barWidth - gap / 2f, padTop + chartH - incomeH),
                        size = Size(barWidth, incomeH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }
                if (spendH > 0f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(spendColor, spendColor.copy(alpha = 0.35f))
                        ),
                        topLeft = Offset(centerX + gap / 2f, padTop + chartH - spendH),
                        size = Size(barWidth, spendH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }

                val spendY = padTop + chartH - spendH
                if (idx == 0) spendLinePath.moveTo(centerX, spendY)
                else spendLinePath.lineTo(centerX, spendY)
            }

            drawPath(
                path = spendLinePath,
                color = spendColor.copy(alpha = 0.85f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
            points.forEachIndexed { idx, pt ->
                val centerX = idx * groupWidth + groupWidth / 2f
                val spendH = ((pt.spentAmount / maxVal) * chartH).toFloat()
                val spendY = padTop + chartH - spendH
                drawCircle(
                    color = spendColor,
                    radius = 3.5.dp.toPx(),
                    center = Offset(centerX, spendY)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            points.forEach { pt ->
                Text(
                    text = pt.dayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun CategoryDonutChart(
    breakdown: List<CategoryBreakdown>,
    totalSpent: Double,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = modifier) {
        Text(
            text = strings.spendingBreakdownTitle,
            style = MaterialTheme.typography.titleMedium,
            color = onSurface
        )
        Spacer(modifier = Modifier.height(14.dp))

        if (breakdown.isEmpty() || totalSpent <= 0.0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = strings.noExpensesMonth,
                    style = MaterialTheme.typography.bodyMedium,
                    color = onSurfaceVariant
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier.size(136.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(132.dp)) {
                        val strokeW = 16.dp.toPx()
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokeW)
                        )
                        var startAngle = -90f
                        breakdown.take(6).forEachIndexed { index, item ->
                            val sweep = (item.percentage * 360f).coerceAtLeast(4f)
                            val gapAngle = if (breakdown.size > 1) 4f else 0f
                            val color = ChartPalette[index % ChartPalette.size]
                            drawArc(
                                color = color,
                                startAngle = startAngle,
                                sweepAngle = (sweep - gapAngle).coerceAtLeast(2f),
                                useCenter = false,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                            startAngle += sweep
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = strings.spentCaps,
                            style = MaterialTheme.typography.labelSmall,
                            color = onSurfaceVariant
                        )
                        Text(
                            text = formatCurrency(totalSpent),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = onSurface,
                            maxLines = 1
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    breakdown.take(5).forEachIndexed { index, item ->
                        val dotColor = ChartPalette[index % ChartPalette.size]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = strings.localizeCategory(item.category),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${(item.percentage * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BudgetProgressBar(
    evaluation: BudgetEvaluation,
    modifier: Modifier = Modifier
) {
    val targetFraction = (evaluation.utilizationPct / 100f).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 550),
        label = "budget_progress"
    )
    val barColor = when {
        evaluation.isExceeded -> MaterialTheme.colorScheme.error
        evaluation.isApproaching -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val thresholdMark = (evaluation.budget.alertThresholdPct / 100f).coerceIn(0.05f, 0.98f)
    val markerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(999.dp))
    ) {
        drawRoundRect(
            color = trackColor,
            size = size,
            cornerRadius = CornerRadius(999f, 999f)
        )
        if (animatedFraction > 0f) {
            drawRoundRect(
                color = barColor,
                size = Size(size.width * animatedFraction, size.height),
                cornerRadius = CornerRadius(999f, 999f)
            )
        }
        val markerX = size.width * thresholdMark
        drawLine(
            color = markerColor,
            start = Offset(markerX, 0f),
            end = Offset(markerX, size.height),
            strokeWidth = 2.dp.toPx()
        )
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

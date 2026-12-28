package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bluetooth.DeviceCategory
import com.example.data.BatteryReadingEntity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.batteryStatusColor
import java.text.DateFormat
import java.util.Date

fun iconForCategory(categoryKey: String): ImageVector {
    return when (DeviceCategory.fromKey(categoryKey)) {
        DeviceCategory.PHONE -> Icons.Rounded.Smartphone
        DeviceCategory.HEADPHONES -> Icons.Rounded.Headphones
        DeviceCategory.EARBUDS -> Icons.Rounded.Headset
        DeviceCategory.CHARGING_CASE -> Icons.Rounded.BatteryChargingFull
        DeviceCategory.WATCH -> Icons.Rounded.Watch
        DeviceCategory.SPEAKER -> Icons.Rounded.Speaker
        DeviceCategory.KEYBOARD -> Icons.Rounded.Keyboard
        DeviceCategory.MOUSE -> Icons.Rounded.Mouse
        DeviceCategory.CONTROLLER -> Icons.Rounded.SportsEsports
        DeviceCategory.GENERIC -> Icons.Rounded.Bluetooth
    }
}

fun formatRelativeTime(timestamp: Long): String {
    if (timestamp <= 0L) return "—"
    val diffSec = ((System.currentTimeMillis() - timestamp) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86400L -> "${diffSec / 3600L}h ago"
        else -> DateFormat.getDateInstance(DateFormat.SHORT).format(Date(timestamp))
    }
}

@Composable
fun StatusPulseDot(
    color: Color,
    isPulsing: Boolean,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by if (isPulsing) {
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulse_alpha",
        )
    } else {
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1000)),
            label = "static_alpha",
        )
    }

    Box(
        modifier = modifier
            .size(size)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun BatteryRingGauge(
    level: Int?,
    threshold: Int,
    modifier: Modifier = Modifier,
    size: Dp = 112.dp,
    strokeWidth: Dp = 10.dp,
    label: String? = null,
) {
    val effectiveLevel = level?.coerceIn(0, 100) ?: 0
    val animatedProgress by animateFloatAsState(
        targetValue = if (level != null && level >= 0) effectiveLevel / 100f else 0f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "ring_progress",
    )
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val activeColor = batteryStatusColor(level ?: -1, threshold)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(inset, inset)

            // Background track ring
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // Active level arc
            if (animatedProgress > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(activeColor.copy(alpha = 0.75f), activeColor),
                    ),
                    startAngle = 135f,
                    sweepAngle = 270f * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = if (level != null && level >= 0) "$effectiveLevel%" else "—",
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (size >= 140.dp) 34.sp else 22.sp,
                color = if (level != null && level >= 0) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (label != null) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun MiniSparkline(
    readings: List<BatteryReadingEntity>,
    threshold: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
    Canvas(modifier = modifier) {
        if (readings.size < 2) {
            // Draw faint baseline if only 0-1 readings exist
            drawLine(
                color = accentColor.copy(alpha = 0.25f),
                start = Offset(0f, size.height * 0.5f),
                end = Offset(size.width, size.height * 0.5f),
                strokeWidth = 2f,
            )
            return@Canvas
        }

        val thresholdY = size.height * (1f - (threshold.coerceIn(0, 100) / 100f))
        drawLine(
            color = gridColor,
            start = Offset(0f, thresholdY),
            end = Offset(size.width, thresholdY),
            strokeWidth = 1.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )

        val stepX = size.width / (readings.size - 1).coerceAtLeast(1)
        val path = Path()
        readings.forEachIndexed { index, reading ->
            val x = index * stepX
            val y = size.height * (1f - (reading.level.coerceIn(0, 100) / 100f))
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        drawPath(
            path = path,
            color = accentColor,
            style = Stroke(width = 3f, cap = StrokeCap.Round),
        )
    }
}

@Composable
fun DrainHistoryChart(
    readings: List<BatteryReadingEntity>,
    threshold: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val thresholdColor = MaterialTheme.colorScheme.error.copy(alpha = 0.75f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Subtle horizontal gridlines at 25, 50, 75, 100
        listOf(0.25f, 0.5f, 0.75f, 1f).forEach { fraction ->
            val y = h * (1f - fraction)
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.5f,
            )
        }

        // Threshold dashed line
        val thresholdY = h * (1f - threshold.coerceIn(0, 100) / 100f)
        drawLine(
            color = thresholdColor,
            start = Offset(0f, thresholdY),
            end = Offset(w, thresholdY),
            strokeWidth = 2.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
        )

        if (readings.isEmpty()) return@Canvas

        val linePath = Path()
        val fillPath = Path()
        val count = readings.size
        val stepX = if (count > 1) w / (count - 1) else 0f

        readings.forEachIndexed { idx, reading ->
            val x = if (count > 1) idx * stepX else w / 2f
            val y = h * (1f - reading.level.coerceIn(0, 100) / 100f)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            if (idx == count - 1) {
                fillPath.lineTo(x, h)
                fillPath.close()
            }
        }

        if (count > 1) {
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(accentColor.copy(alpha = 0.28f), Color.Transparent),
                ),
            )
            drawPath(
                path = linePath,
                color = accentColor,
                style = Stroke(width = 5f, cap = StrokeCap.Round),
            )
        }

        // Draw point markers for recent nodes
        readings.forEachIndexed { idx, reading ->
            if (count <= 14 || idx == 0 || idx == count - 1) {
                val x = if (count > 1) idx * stepX else w / 2f
                val y = h * (1f - reading.level.coerceIn(0, 100) / 100f)
                drawCircle(
                    color = accentColor,
                    radius = if (idx == count - 1) 7f else 4f,
                    center = Offset(x, y),
                )
            }
        }
    }
}

@Composable
fun DeviceIconBadge(
    categoryKey: String,
    accentColor: Color,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(accentColor.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = iconForCategory(categoryKey),
            contentDescription = DeviceCategory.fromKey(categoryKey).label,
            tint = accentColor,
            modifier = Modifier.size(22.dp),
        )
    }
}

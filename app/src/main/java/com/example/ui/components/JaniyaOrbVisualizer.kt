package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.OrbPhase
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun JaniyaOrbVisualizer(
    phase: OrbPhase,
    rmsLevel: Float,
    statusText: String,
    orbSize: Dp = 148.dp,
    onOrbClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb_motion")
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (phase) {
                    OrbPhase.THINKING -> 2600
                    OrbPhase.LISTENING -> 4200
                    OrbPhase.SPEAKING -> 3400
                    OrbPhase.IDLE -> 9500
                },
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_rotation",
    )

    val breathe by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orb_breathe",
    )

    val animatedRms by animateFloatAsState(
        targetValue = rmsLevel,
        animationSpec = spring(stiffness = 400f),
        label = "rms_spring",
    )

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surface = MaterialTheme.colorScheme.surface

    val activeAccent = when (phase) {
        OrbPhase.IDLE -> primary
        OrbPhase.LISTENING -> tertiary
        OrbPhase.THINKING -> secondary
        OrbPhase.SPEAKING -> primary
    }

    val cdText = when (phase) {
        OrbPhase.IDLE -> "Janiya AI orb, tap to start voice input"
        OrbPhase.LISTENING -> "Listening, tap to stop"
        OrbPhase.THINKING -> "Processing request, tap to cancel"
        OrbPhase.SPEAKING -> "Speaking, tap to interrupt"
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(orbSize)
                .clip(CircleShape)
                .clickable(onClick = onOrbClick)
                .testTag("janiya_orb_button")
                .semantics { contentDescription = cdText },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension / 2f
                val pulseBoost = if (phase == OrbPhase.LISTENING) animatedRms * 0.14f else 0f
                val outerRadius = maxR * (0.86f + pulseBoost) * breathe.coerceAtMost(1.04f)

                // Soft radial halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            activeAccent.copy(alpha = 0.28f),
                            secondary.copy(alpha = 0.08f),
                            surface.copy(alpha = 0f),
                        ),
                        center = center,
                        radius = maxR,
                    ),
                    radius = maxR,
                    center = center,
                )

                // Rotating telemetry arcs
                rotate(degrees = rotationAngle, pivot = center) {
                    val arcSize = Size(outerRadius * 2f, outerRadius * 2f)
                    val topLeft = Offset(center.x - outerRadius, center.y - outerRadius)
                    drawArc(
                        color = activeAccent.copy(alpha = 0.85f),
                        startAngle = 0f,
                        sweepAngle = 95f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = secondary.copy(alpha = 0.7f),
                        startAngle = 180f,
                        sweepAngle = 110f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                // Counter-rotating inner orbital ring
                rotate(degrees = -rotationAngle * 1.4f, pivot = center) {
                    val innerR = maxR * 0.66f
                    val arcSize = Size(innerR * 2f, innerR * 2f)
                    val topLeft = Offset(center.x - innerR, center.y - innerR)
                    drawArc(
                        color = primary.copy(alpha = 0.55f),
                        startAngle = 40f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                    )

                    // Orbiting node dot
                    val rad = Math.toRadians(40.0)
                    val dotX = center.x + (innerR * cos(rad)).toFloat()
                    val dotY = center.y + (innerR * sin(rad)).toFloat()
                    drawCircle(
                        color = activeAccent,
                        radius = 4.dp.toPx(),
                        center = Offset(dotX, dotY),
                    )
                }
            }

            // Central clickable core button
            Box(
                modifier = Modifier
                    .size(orbSize * 0.44f)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                activeAccent.copy(alpha = 0.25f),
                                surface.copy(alpha = 0.94f),
                            )
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when (phase) {
                        OrbPhase.IDLE -> Icons.Filled.Mic
                        OrbPhase.LISTENING -> Icons.Filled.GraphicEq
                        OrbPhase.THINKING -> Icons.Filled.Psychology
                        OrbPhase.SPEAKING -> Icons.Filled.Stop
                    },
                    contentDescription = null,
                    tint = activeAccent,
                    modifier = Modifier.size(28.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelMedium,
            color = activeAccent,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.MagentaGlow
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RoyalViolet
import com.example.ui.viewmodel.OrbState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun NanailaOrb(
    orbState: OrbState,
    modifier: Modifier = Modifier,
    size: Dp = 160.dp,
    voiceRmsLevel: Float = 0f
) {
    val infiniteTransition = rememberInfiniteTransition(label = "nanaila_orb_anim")

    val rotationSpeedMs = when (orbState) {
        OrbState.THINKING -> 2400
        OrbState.STREAMING -> 3000
        OrbState.LISTENING -> 3400
        OrbState.SPEAKING -> 3800
        OrbState.ERROR -> 9000
        OrbState.IDLE -> 8500
    }

    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = rotationSpeedMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_rotation"
    )

    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (orbState == OrbState.IDLE) 2800 else 1100,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    val primaryColor by animateColorAsState(
        targetValue = when (orbState) {
            OrbState.IDLE -> NeonPurple
            OrbState.LISTENING -> ElectricBlue
            OrbState.THINKING -> MagentaGlow
            OrbState.STREAMING -> ElectricBlue
            OrbState.SPEAKING -> CyanPulse
            OrbState.ERROR -> ErrorCrimson
        },
        animationSpec = tween(450),
        label = "orb_primary"
    )

    val secondaryColor by animateColorAsState(
        targetValue = when (orbState) {
            OrbState.IDLE -> ElectricBlue
            OrbState.LISTENING -> CyanPulse
            OrbState.THINKING -> RoyalViolet
            OrbState.STREAMING -> NeonPurple
            OrbState.SPEAKING -> NeonPurple
            OrbState.ERROR -> RoyalViolet
        },
        animationSpec = tween(450),
        label = "orb_secondary"
    )

    val smoothedRms by animateFloatAsState(
        targetValue = if (orbState == OrbState.LISTENING) voiceRmsLevel.coerceIn(0f, 1f) else 0f,
        animationSpec = spring(stiffness = 280f),
        label = "orb_rms"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val minDim = this.size.minDimension
            val baseRadius = minDim * 0.29f
            val energyBoost = when (orbState) {
                OrbState.LISTENING -> smoothedRms * 0.16f + pulse * 0.04f
                OrbState.SPEAKING -> pulse * 0.12f
                OrbState.THINKING, OrbState.STREAMING -> pulse * 0.09f
                else -> pulse * 0.05f
            }
            val coreRadius = baseRadius * (1f + energyBoost)

            // 1. Atmospheric outer radial aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.34f + pulse * 0.12f),
                        secondaryColor.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.50f
                ),
                radius = minDim * 0.50f,
                center = center
            )

            // 2. Concentric subtle energy ripples when active
            if (orbState == OrbState.LISTENING || orbState == OrbState.SPEAKING || orbState == OrbState.STREAMING) {
                val rippleAlpha = (0.45f - pulse * 0.30f).coerceIn(0.05f, 0.45f)
                drawCircle(
                    color = secondaryColor.copy(alpha = rippleAlpha),
                    radius = coreRadius * (1.28f + pulse * 0.32f + smoothedRms * 0.25f),
                    center = center,
                    style = Stroke(width = (minDim * 0.012f).coerceAtLeast(1.5f))
                )
            }

            // 3. Outer tilted orbital ring 1
            rotate(degrees = phase, pivot = center) {
                val ringRadius = coreRadius * 1.32f
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            primaryColor.copy(alpha = 0.85f),
                            secondaryColor.copy(alpha = 0.95f),
                            Color.Transparent
                        ),
                        center = center
                    ),
                    startAngle = 15f,
                    sweepAngle = 210f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                    size = androidx.compose.ui.geometry.Size(ringRadius * 2f, ringRadius * 2f),
                    style = Stroke(
                        width = (minDim * 0.024f).coerceAtLeast(2f),
                        cap = StrokeCap.Round
                    )
                )
            }

            // 4. Counter-rotating inner orbital ring 2
            rotate(degrees = -phase * 1.35f + 60f, pivot = center) {
                val ringRadius = coreRadius * 1.15f
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            secondaryColor.copy(alpha = 0.9f),
                            MagentaGlow.copy(alpha = 0.7f),
                            Color.Transparent
                        ),
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = 165f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                    size = androidx.compose.ui.geometry.Size(ringRadius * 2f, ringRadius * 2f),
                    style = Stroke(
                        width = (minDim * 0.018f).coerceAtLeast(1.5f),
                        cap = StrokeCap.Round
                    )
                )
            }

            // 5. Luminous plasma sphere core
            val radAngle = phase * (PI.toFloat() / 180f)
            val highlightOffset = Offset(
                x = center.x + cos(radAngle) * coreRadius * 0.28f,
                y = center.y + sin(radAngle) * coreRadius * 0.28f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        secondaryColor.copy(alpha = 0.92f),
                        primaryColor.copy(alpha = 0.88f),
                        RoyalViolet.copy(alpha = 0.72f)
                    ),
                    center = highlightOffset,
                    radius = coreRadius * 1.3f
                ),
                radius = coreRadius,
                center = center
            )

            // 6. Harmonic waveform ribbon inside the core
            val wavePath = Path()
            val wavePoints = 36
            val waveAmplitude = when (orbState) {
                OrbState.LISTENING -> coreRadius * (0.22f + smoothedRms * 0.25f)
                OrbState.SPEAKING -> coreRadius * (0.18f + pulse * 0.14f)
                OrbState.THINKING, OrbState.STREAMING -> coreRadius * 0.16f
                else -> coreRadius * 0.07f
            }
            val startX = center.x - coreRadius * 0.72f
            val endX = center.x + coreRadius * 0.72f
            val spanX = endX - startX

            for (i in 0..wavePoints) {
                val t = i.toFloat() / wavePoints
                val x = startX + spanX * t
                val envelope = sin(t * PI.toFloat())
                val freq = if (orbState == OrbState.IDLE) 2.5f else 4.5f
                val y = center.y + sin(t * PI.toFloat() * freq + radAngle * 2f) * waveAmplitude * envelope
                if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
            }
            drawPath(
                path = wavePath,
                color = Color.White.copy(alpha = 0.78f),
                style = Stroke(
                    width = (minDim * 0.018f).coerceAtLeast(1.5f),
                    cap = StrokeCap.Round
                )
            )

            // 7. Orbiting telemetry nodes
            for (i in 0 until 3) {
                val angle = radAngle + i * (2f * PI.toFloat() / 3f)
                val orbitR = coreRadius * 1.42f
                val dotCenter = Offset(
                    x = center.x + cos(angle) * orbitR,
                    y = center.y + sin(angle) * orbitR
                )
                drawCircle(
                    color = if (i % 2 == 0) secondaryColor else primaryColor,
                    radius = (minDim * 0.022f).coerceAtLeast(2.2f),
                    center = dotCenter
                )
            }
        }
    }
}

package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RoyalViolet

@Composable
fun NanailaLogoMark(
    modifier: Modifier = Modifier,
    iconSize: Dp = 30.dp,
    showWordmark: Boolean = true
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Canvas(modifier = Modifier.size(iconSize)) {
            val w = size.width
            val h = size.height
            val strokeW = (w * 0.105f).coerceAtLeast(2.2f)

            val gradient = Brush.linearGradient(
                colors = listOf(NeonPurple, ElectricBlue),
                start = Offset(0f, h),
                end = Offset(w, 0f)
            )

            // Outer futuristic hexagonal-arc halo
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(RoyalViolet.copy(alpha = 0.55f), ElectricBlue.copy(alpha = 0.55f))
                ),
                radius = w * 0.46f,
                center = Offset(w / 2f, h / 2f),
                style = Stroke(width = (w * 0.055f).coerceAtLeast(1.2f))
            )

            // Stylized geometric 'N' neural ribbon
            val nPath = Path().apply {
                moveTo(w * 0.30f, h * 0.72f)
                lineTo(w * 0.30f, h * 0.28f)
                lineTo(w * 0.70f, h * 0.72f)
                lineTo(w * 0.70f, h * 0.28f)
            }
            drawPath(
                path = nPath,
                brush = gradient,
                style = Stroke(
                    width = strokeW,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Glowing apex spark node
            drawCircle(
                color = ElectricBlue,
                radius = (w * 0.065f).coerceAtLeast(1.8f),
                center = Offset(w * 0.70f, h * 0.28f)
            )
            drawCircle(
                color = NeonPurple,
                radius = (w * 0.065f).coerceAtLeast(1.8f),
                center = Offset(w * 0.30f, h * 0.72f)
            )
        }

        if (showWordmark) {
            Text(
                text = "NANAILA",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.6.sp
                ),
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

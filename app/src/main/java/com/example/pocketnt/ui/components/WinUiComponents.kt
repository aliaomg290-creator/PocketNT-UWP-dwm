package com.example.pocketnt.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.pocketnt.ui.theme.LocalPocketNtColors

/**
 * Layered Windows 11 Mica-style backdrop with soft ambient Bloom glow.
 */
@Composable
fun WinUiMicaBackground(
    modifier: Modifier = Modifier,
    bloomIntensity: Float = 1f,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalPocketNtColors.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(colors.backdropTop, colors.backdropBottom),
                    start = Offset.Zero,
                    end = Offset(800f, 1600f)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topGlow = if (colors.isDark) {
                Color(0xFF0078D4).copy(alpha = 0.24f * bloomIntensity)
            } else {
                Color(0xFF0078D4).copy(alpha = 0.12f * bloomIntensity)
            }
            val sideGlow = if (colors.isDark) {
                Color(0xFF60CDFF).copy(alpha = 0.12f * bloomIntensity)
            } else {
                Color(0xFF3AA0F3).copy(alpha = 0.09f * bloomIntensity)
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(topGlow, Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.08f),
                    radius = maxOf(size.width, size.height) * 0.65f
                ),
                center = Offset(size.width * 0.85f, size.height * 0.08f),
                radius = maxOf(size.width, size.height) * 0.65f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(sideGlow, Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.88f),
                    radius = maxOf(size.width, size.height) * 0.55f
                ),
                center = Offset(size.width * 0.12f, size.height * 0.88f),
                radius = maxOf(size.width, size.height) * 0.55f
            )
        }
        content()
    }
}

/**
 * Fluent 2 layered surface card with subtle 1dp hairline border.
 */
@Composable
fun WinUiCard(
    modifier: Modifier = Modifier,
    warning: Boolean = false,
    elevated: Boolean = false,
    cornerRadius: Dp = 10.dp,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalPocketNtColors.current
    val fillColor = when {
        warning -> colors.warning.copy(alpha = if (colors.isDark) 0.14f else 0.09f)
        elevated -> colors.cardElevated
        else -> colors.card
    }
    val strokeColor = when {
        warning -> colors.warning.copy(alpha = 0.35f)
        else -> colors.cardBorder
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        color = fillColor,
        border = BorderStroke(1.dp, strokeColor)
    ) {
        Column(modifier = Modifier.padding(padding), content = content)
    }
}

/**
 * WinUI 3 primary accent button (6dp radius, crisp elevation feel, >=48dp touch height).
 */
@Composable
fun WinUiPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val colors = LocalPocketNtColors.current
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent,
            contentColor = colors.onAccent,
            disabledContainerColor = colors.subtleFill,
            disabledContentColor = colors.faint
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 48.dp),
        content = content
    )
}

/**
 * WinUI 3 standard secondary button with hairline border (>=48dp touch height).
 */
@Composable
fun WinUiSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val colors = LocalPocketNtColors.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = colors.button,
            contentColor = colors.ink
        ),
        border = BorderStroke(1.dp, colors.cardBorder),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 48.dp),
        content = content
    )
}

/**
 * Fluent status badge with colored dot indicator.
 */
@Composable
fun WinUiStatusPill(
    label: String,
    dotColor: Color,
    containerColor: Color = LocalPocketNtColors.current.subtleFill,
    textColor: Color = LocalPocketNtColors.current.ink,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = BorderStroke(1.dp, LocalPocketNtColors.current.cardBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = textColor
            )
        }
    }
}

/**
 * Animated Windows 11 OOBE step pills.
 */
@Composable
fun WinUiStepIndicator(
    totalSteps: Int,
    currentStep: Int,
    modifier: Modifier = Modifier
) {
    val colors = LocalPocketNtColors.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(totalSteps) { index ->
            val active = index == currentStep
            val done = index < currentStep
            val width by animateDpAsState(
                targetValue = if (active) 24.dp else 8.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "step_width"
            )
            val tint by animateColorAsState(
                targetValue = when {
                    active -> colors.accent
                    done -> colors.accent.copy(alpha = 0.55f)
                    else -> colors.cardBorder
                },
                label = "step_color"
            )
            Box(
                modifier = Modifier
                    .width(width)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
        }
    }
}

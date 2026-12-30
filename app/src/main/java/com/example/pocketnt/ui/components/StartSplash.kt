package com.example.pocketnt.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.example.pocketnt.ui.theme.StartNavyDeep
import com.example.pocketnt.ui.theme.StartNavyTop
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

private const val MIDDLE = 200f
private const val FLOOR = 349f
private const val WINDOW_Y = 238f
private const val PANE_W = 52f
private const val PANE_H = 44f
private const val GAP = 6f
private const val WHOLE = 2.7f
private const val WAVE = 2.93f

private data class PaneSpec(val sx: Float, val sy: Float, val arrive: Float, val rot: Float)
private val PANES = listOf(
    PaneSpec(-1f, -1f, 1.15f, -80f),
    PaneSpec(1f, -1f, 1.4f, 70f),
    PaneSpec(-1f, 1f, 1.65f, 60f),
    PaneSpec(1f, 1f, 1.9f, -70f)
)
private val LOOKS = listOf(
    Triple(0.7f, -7f, -6f),
    Triple(1.0f, 7f, -6f),
    Triple(1.25f, -7f, 5f),
    Triple(1.5f, 7f, 5f),
    Triple(1.95f, 0f, 8f),
    Triple(2.75f, 0f, 0f)
)

@Composable
fun StartSplash(onDismiss: () -> Unit) {
    var elapsed by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            elapsed = (now - startNanos) / 1_000_000_000f
            if (elapsed > 3.2f) {
                onDismiss()
                break
            }
        }
    }

    val greenBrush = remember {
        Brush.verticalGradient(listOf(Color(0xFF5DF0A0), Color(0xFF2FC774)))
    }
    val paneBrushes = remember {
        listOf(
            Brush.linearGradient(listOf(Color(0xFF6FDCFF), Color(0xFF35B1FB))),
            Brush.linearGradient(listOf(Color(0xFF3BB6FD), Color(0xFF1A8CF3))),
            Brush.linearGradient(listOf(Color(0xFF3BB6FD), Color(0xFF1A8CF3))),
            Brush.linearGradient(listOf(Color(0xFF1F93F6), Color(0xFF0A5FD6)))
        )
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss
            )
    ) {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(StartNavyTop, StartNavyDeep),
                start = Offset.Zero,
                end = Offset(size.width * 0.6f, size.height)
            )
        )

        val unit = minOf(size.height * 0.35f, size.width * 0.5f) / 270f
        val logicalW = size.width / unit
        val logicalH = size.height / unit
        val t = elapsed

        translate(left = size.width / 2f, top = size.height / 2f) {
            scale(scaleX = unit, scaleY = unit, pivot = Offset.Zero) {
                translate(left = -MIDDLE, top = -217f) {
                    val up = part(t, 0f, 0.55f) - 1f
                    val below = (logicalH / 2f + 160f) * -(2.7f * up * up * up + 1.7f * up * up)
                    var pushX = 0f
                    var pushY = 0f
                    var squeeze = 0f
                    for (p in PANES) {
                        val d = t - p.arrive
                        if (d <= 0f) continue
                        val k = (exp(-9f * d) * cos(20f * d))
                        pushX -= p.sx * 5f * k
                        pushY -= p.sy * 3f * k
                        squeeze += 0.02f * k
                    }
                    translate(left = pushX, top = below + pushY) {
                        scale(scaleX = 1f + squeeze, scaleY = 1f - squeeze, pivot = Offset(MIDDLE, FLOOR)) {
                            // Antennae
                            drawLine(Color(0xFF5DF0A0), Offset(163f, 110f), Offset(149f, 85f), 7f, StrokeCap.Round)
                            drawLine(Color(0xFF5DF0A0), Offset(237f, 110f), Offset(251f, 85f), 7f, StrokeCap.Round)

                            // Head dome
                            val skull = Path().apply {
                                arcTo(Rect(130f, 98f, 270f, 238f), 180f, 180f, false)
                                close()
                            }
                            drawPath(skull, greenBrush)

                            // Torso
                            val body = Path().apply {
                                addRoundRect(
                                    androidx.compose.ui.geometry.RoundRect(
                                        left = 130f, top = 176f, right = 270f, bottom = 300f,
                                        topLeftCornerRadius = CornerRadius.Zero,
                                        topRightCornerRadius = CornerRadius.Zero,
                                        bottomRightCornerRadius = CornerRadius(22f),
                                        bottomLeftCornerRadius = CornerRadius(22f)
                                    )
                                )
                            }
                            drawPath(body, greenBrush)

                            // Legs
                            drawRoundRect(greenBrush, Offset(155f, 307f), Size(28f, 42f), CornerRadius(11f))
                            drawRoundRect(greenBrush, Offset(217f, 307f), Size(28f, 42f), CornerRadius(11f))

                            // Arms
                            val open = soft(t, 0.65f, 0.9f)
                            val out = 16f * (open - soft(t, 2f, 2.3f))
                            val wave = soft(t, WAVE, 3.25f) * (1f - soft(t, 4.15f, 4.5f))
                            val hand = 150f * wave + sin((t - 3.25f) * 14f) * 14f * wave * part(t, 3.25f, 3.35f)
                            rotate(out, Offset(113f, 190f)) {
                                drawRoundRect(greenBrush, Offset(100.5f, 177f), Size(25f, 86f), CornerRadius(12.5f))
                            }
                            rotate(-out - hand, Offset(287f, 190f)) {
                                drawRoundRect(greenBrush, Offset(274.5f, 177f), Size(25f, 86f), CornerRadius(12.5f))
                            }

                            // Eyes
                            var lookX = 0f
                            var lookY = 0f
                            for ((at, lx, ly) in LOOKS) {
                                val k = soft(t, at, at + 0.16f)
                                lookX += (lx - lookX) * k
                                lookY += (ly - lookY) * k
                            }
                            val eyeR = if (t in 2.68f..2.78f) 1f else 7.5f
                            drawOval(Color.White, Offset(164.5f + lookX, 134f + lookY - eyeR), Size(15f, eyeR * 2f))
                            drawOval(Color.White, Offset(220.5f + lookX, 134f + lookY - eyeR), Size(15f, eyeR * 2f))

                            // Window cutout
                            val hole = soft(t, 0.62f, 0.9f)
                            val hw = (PANE_W + GAP * 1.5f) * hole
                            val hh = (PANE_H + GAP * 1.5f) * hole
                            drawRoundRect(
                                Color(0xFF08225F),
                                Offset(MIDDLE - hw, WINDOW_Y - hh),
                                Size(hw * 2f, hh * 2f),
                                CornerRadius(13f * hole)
                            )

                            // Flying panes
                            val panesClip = Path()
                            PANES.forEachIndexed { idx, p ->
                                val hx = MIDDLE + p.sx * (PANE_W + GAP) / 2f
                                val hy = WINDOW_Y + p.sy * (PANE_H + GAP) / 2f
                                panesClip.addRoundRect(
                                    androidx.compose.ui.geometry.RoundRect(
                                        hx - PANE_W / 2f, hy - PANE_H / 2f,
                                        hx + PANE_W / 2f, hy + PANE_H / 2f,
                                        CornerRadius(8f)
                                    )
                                )
                                val k = soft(t, p.arrive - 0.5f, p.arrive)
                                val d = t - p.arrive
                                if (k <= 0f) return@forEachIndexed
                                val s = if (d > 0f) 1f + 0.13f * exp(-9f * d) * cos(20f * d)
                                else 1.35f + (1f - 1.35f) * k
                                val cx = mix(MIDDLE + p.sx * (logicalW / 2f + 50f), hx, k)
                                val cy = mix(WINDOW_Y + p.sy * logicalH * 0.4f, hy, k) -
                                    if (d < 0f) 40f * sin(PI.toFloat() * k) else 0f
                                translate(cx, cy) {
                                    rotate(mix(p.rot, 0f, k), Offset.Zero) {
                                        scale(s, s, Offset.Zero) {
                                            drawRoundRect(
                                                brush = paneBrushes[idx],
                                                topLeft = Offset(-PANE_W / 2f, -PANE_H / 2f),
                                                size = Size(PANE_W, PANE_H),
                                                cornerRadius = CornerRadius(8f)
                                            )
                                        }
                                    }
                                }
                            }

                            // Light sheen
                            val shine = part(t, 2.1f, WHOLE)
                            if (shine > 0f && shine < 1f) {
                                clipPath(panesClip) {
                                    val sx = mix(90f, 310f, shine)
                                    val lightPath = Path().apply {
                                        moveTo(sx, 170f)
                                        lineTo(sx + 34f, 170f)
                                        lineTo(sx - 6f, 310f)
                                        lineTo(sx - 40f, 310f)
                                        close()
                                    }
                                    drawPath(lightPath, Color(0x99FFFFFF))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun part(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun soft(t: Float, a: Float, b: Float): Float {
    val x = part(t, a, b)
    return x * x * (3f - 2f * x)
}
private fun mix(a: Float, b: Float, k: Float): Float = a + (b - a) * k

package io.krillion.client

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

val OceanSurface = Color(0xFF0E4A6E)
val OceanMid = Color(0xFF08243F)
val OceanDeep = Color(0xFF030712)
val KrillPink = Color(0xFFFF9DB0)
val KrillCyan = Color(0xFF4DE3FF)
val KrillGold = Color(0xFFFFD166)

/** Full-screen ocean behind the krill. Looks lighter near the surface and darker as depth grows. */
@Composable
fun OceanBackground(
    depthFraction: Float,
    modifier: Modifier = Modifier,
    burst: Float = 0f,
    burstCenter: Offset = Offset(0.5f, 0.5f),
    sinking: Boolean = false
) {
    val transition = rememberInfiniteTransition(label = "ocean")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val snow = remember {
        val r = Random(7)
        List(46) {
            Triple(r.nextFloat(), r.nextFloat(), 0.5f + r.nextFloat() * 1.6f)
        }
    }
    val burstBubbles = remember {
        val r = Random(21)
        List(18) {
            Triple(r.nextFloat(), 0.35f + r.nextFloat() * 0.65f, 0.3f + r.nextFloat() * 0.9f)
        }
    }

    Canvas(modifier) {
        val f = depthFraction.coerceIn(0f, 1f)
        val top = lerp(OceanSurface, Color(0xFF071B2E), f)
        val mid = lerp(OceanMid, Color(0xFF04101D), f)
        val bottom = lerp(Color(0xFF05192B), OceanDeep, f)
        drawRect(Brush.verticalGradient(listOf(top, mid, bottom)))

        // Light rays from the surface, fading out with depth.
        val rayAlpha = (0.22f * (1f - f)).coerceAtLeast(0f)
        if (rayAlpha > 0.01f) {
            val rayCount = 5
            for (i in 0 until rayCount) {
                val x = size.width * (0.12f + i * 0.19f) + sin((phase + i * 0.23f) * 2f * PI.toFloat()) * size.width * 0.02f
                val path = Path().apply {
                    moveTo(x, 0f)
                    lineTo(x + size.width * 0.07f, 0f)
                    lineTo(x + size.width * 0.22f, size.height * 0.72f)
                    lineTo(x + size.width * 0.02f, size.height * 0.72f)
                    close()
                }
                drawPath(path, Brush.verticalGradient(listOf(Color(0xFFBFF3FF).copy(alpha = rayAlpha), Color.Transparent)))
            }
        }

        // Zone lines, like the depth labels on krillion.io.
        val zones = listOf(0.16f, 0.34f, 0.52f, 0.72f, 0.90f)
        zones.forEach { z ->
            val y = size.height * z
            drawLine(
                color = Color.White.copy(alpha = 0.07f),
                start = Offset(size.width * 0.06f, y),
                end = Offset(size.width * 0.94f, y),
                strokeWidth = 1.5f
            )
        }

        // Marine snow drifting upward.
        snow.forEach { (rx, ry, speed) ->
            val y = ((ry - phase * 0.35f * speed) % 1f + 1f) % 1f
            val x = rx * size.width + sin((phase + rx) * 2f * PI.toFloat()) * 8f
            drawCircle(
                color = Color.White.copy(alpha = 0.13f + 0.10f * speed),
                radius = 1.1f + speed * 1.2f,
                center = Offset(x, y * size.height)
            )
        }

        // Bubble burst around the krill when it starts to sink.
        if (burst in 0.001f..0.999f) {
            val cx = burstCenter.x * size.width
            val cy = burstCenter.y * size.height
            val ease = 1f - (1f - burst) * (1f - burst)
            burstBubbles.forEach { (rx, ry, sizeFactor) ->
                val dx = (rx - 0.5f) * size.width * 0.55f
                val dy = -(ry * size.height * 0.16f) * ease - 18f
                val alpha = (1f - burst) * 0.85f
                drawCircle(
                    color = KrillCyan.copy(alpha = alpha * 0.55f),
                    radius = 3f + sizeFactor * 5.5f,
                    center = Offset(cx + dx, cy + dy)
                )
                drawCircle(
                    color = Color.White.copy(alpha = alpha * 0.8f),
                    radius = (3f + sizeFactor * 5.5f) * 0.45f,
                    center = Offset(cx + dx - 1.5f, cy + dy - 1.5f)
                )
            }
            if (sinking) {
                val ringRadius = size.width * (0.12f + 0.22f * ease)
                drawCircle(
                    color = KrillCyan.copy(alpha = (1f - burst) * 0.5f),
                    radius = ringRadius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3f)
                )
            }
        }
    }
}

/** The krill. Used in the header, on the results card and in the ocean on the Dive tab. */
@Composable
fun KrillGlyph(
    modifier: Modifier = Modifier,
    tiltDeg: Float = 0f,
    wiggle: Float = 0f,
    bodyColor: Color = KrillPink,
    glow: Boolean = true
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        rotate(degrees = tiltDeg, pivot = Offset(w * 0.5f, h * 0.5f)) {
            val cx = w * 0.50f + wiggle * w * 0.02f
            val cy = h * 0.50f
            val len = w * 0.66f
            val th = h * 0.40f
            if (glow) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0x55FF8FA3), Color(0x00FF8FA3)),
                        center = Offset(cx, cy),
                        radius = w * 0.46f
                    ),
                    radius = w * 0.46f,
                    center = Offset(cx, cy)
                )
            }
            val tail = Path().apply {
                moveTo(cx - len * 0.42f, cy)
                lineTo(cx - len * 0.72f, cy - th * 0.55f + wiggle * th * 0.12f)
                lineTo(cx - len * 0.62f, cy)
                lineTo(cx - len * 0.72f, cy + th * 0.55f + wiggle * th * 0.12f)
                close()
            }
            drawPath(tail, Color(0xFFFF7E9A))

            for (i in 0..4) {
                val x = cx + len * (0.24f - i * 0.13f)
                drawLine(
                    color = Color(0xFFFFA7B8),
                    start = Offset(x, cy + th * 0.28f),
                    end = Offset(x - len * 0.04f, cy + th * 0.62f),
                    strokeWidth = w * 0.014f,
                    cap = StrokeCap.Round
                )
            }

            val body = Path().apply {
                moveTo(cx + len * 0.48f, cy)
                cubicTo(cx + len * 0.30f, cy - th * 0.62f, cx - len * 0.10f, cy - th * 0.44f, cx - len * 0.44f, cy - th * 0.08f)
                lineTo(cx - len * 0.44f, cy + th * 0.08f)
                cubicTo(cx - len * 0.10f, cy + th * 0.44f, cx + len * 0.30f, cy + th * 0.62f, cx + len * 0.48f, cy)
                close()
            }
            drawPath(
                path = body,
                brush = Brush.linearGradient(
                    listOf(Color(0xFFFFC9BB), bodyColor),
                    start = Offset(cx + len * 0.46f, cy),
                    end = Offset(cx - len * 0.46f, cy)
                )
            )

            for (i in 1..4) {
                val x = cx + len * (0.32f - i * 0.16f)
                drawLine(
                    color = Color(0x55FFFFFF),
                    start = Offset(x, cy - th * 0.26f),
                    end = Offset(x, cy + th * 0.26f),
                    strokeWidth = w * 0.012f,
                    cap = StrokeCap.Round
                )
            }

            drawCircle(Color.White, radius = th * 0.14f, center = Offset(cx + len * 0.33f, cy - th * 0.11f))
            drawCircle(Color(0xFF071A2F), radius = th * 0.075f, center = Offset(cx + len * 0.345f, cy - th * 0.11f))

            val ant = Stroke(width = w * 0.014f, cap = StrokeCap.Round)
            drawPath(
                path = Path().apply {
                    moveTo(cx + len * 0.46f, cy - th * 0.10f)
                    quadraticBezierTo(cx + len * 0.62f, cy - th * 0.48f, cx + len * 0.78f, cy - th * 0.34f)
                },
                color = Color(0xFFFFB3C1),
                style = ant
            )
            drawPath(
                path = Path().apply {
                    moveTo(cx + len * 0.46f, cy - th * 0.02f)
                    quadraticBezierTo(cx + len * 0.62f, cy + th * 0.06f, cx + len * 0.76f, cy - th * 0.10f)
                },
                color = Color(0xFFFFB3C1),
                style = ant
            )
        }
    }
}

/** Small bubble with the krill inside. Shown above the krill when a score lands. */
@Composable
fun KrillBubble(modifier: Modifier = Modifier, fill: Float = 1f) {
    Canvas(modifier) {
        val r = size.minDimension * 0.5f
        val c = Offset(size.width * 0.5f, size.height * 0.5f)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0x55BFF3FF), Color(0x22FFFFFF), Color(0x114DE3FF)),
                center = c,
                radius = r
            ),
            radius = r * fill,
            center = c
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.55f * fill),
            radius = r * fill,
            center = c,
            style = Stroke(width = size.minDimension * 0.02f)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.65f * fill),
            radius = r * 0.16f,
            center = Offset(c.x - r * 0.42f, c.y - r * 0.46f)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.35f * fill),
            radius = r * 0.08f,
            center = Offset(c.x + r * 0.36f, c.y + r * 0.42f)
        )
    }
}

/** Tiny vector icons for the bottom bar. */
object AppIcons {
    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            addPath(addPathNodes(path), fill = SolidColor(Color.Black))
        }.build()

    val Dive: ImageVector by lazy {
        icon("Dive", "M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z")
    }
    val Archive: ImageVector by lazy {
        icon(
            "Archive",
            "M9 11H7v2h2v-2zm4 0h-2v2h2v-2zm4 0h-2v2h2v-2zm2-7h-1V2h-2v2H8V2H6v2H5c-1.11 0-1.99.9-1.99 2L3 20a2 2 0 0 0 2 2h14c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zm0 16H5V9h14v11z"
        )
    }
    val Settings: ImageVector by lazy {
        icon(
            "Settings",
            "M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z"
        )
    }
}

/** Shared helper: a looping sway value for the krill. */
@Composable
fun rememberWiggle(periodMs: Int = 1800): Float {
    val transition = rememberInfiniteTransition(label = "wiggle")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 2f * PI.toFloat(),
        animationSpec = infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart),
        label = "wigglePhase"
    )
    return sin(phase)
}

@Composable
fun KrillMark(modifier: Modifier = Modifier) {
    KrillGlyph(modifier = modifier.size(44.dp))
}

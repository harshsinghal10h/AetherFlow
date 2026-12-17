@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.*

private val categories =
    listOf(
            "calendar|agenda|planner",
            "camera|capture",
            "clock|alarm|timer",
            "mail|inbox|outlook",
            "maps|navigation|location",
            "music|spotify|audio|player",
            "notes|keep|memo",
            "photos|gallery|albums",
            "settings|preferences",
            "messages|chat|telegram|whatsapp",
            "phone|dialer|call",
            "browser|chrome|firefox|web",
            "video|youtube|movies",
            "files|storage|folder",
            "contacts|people",
        )
        .map { Regex(it) }

@Composable
fun Symbol(e: Entry, side: Int, ink: Color) {
    val code =
        remember(e.id) {
            categories.indexOfFirst { it.containsMatchIn((e.name + " " + e.pkg).lowercase()) }
        }
    if (code < 0) {
        Type(e.name.take(2).uppercase(), (side * .37f).roundToInt(), ink, weight = FontWeight.Bold)
        return
    }
    Canvas(Modifier.fillMaxSize(.64f)) {
        val line = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun segment(x: Float, y: Float, a: Float, b: Float) {
            drawLine(ink, Offset(x, y), Offset(a, b), 1.7f, StrokeCap.Round)
        }
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float = 3f) {
            drawRoundRect(ink, Offset(x, y), Size(w, h), CornerRadius(r), style = line)
        }
        fun ring(x: Float, y: Float, r: Float) {
            drawCircle(ink, r, Offset(x, y), style = line)
        }
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            when (code) {
                0 -> {
                    box(3f, 4.5f, 18f, 17f)
                    segment(7f, 2f, 7f, 7f)
                    segment(17f, 2f, 17f, 7f)
                    segment(3f, 10f, 21f, 10f)
                    for (i in 0..2) for (j in 0..1) drawCircle(
                        ink,
                        .92f,
                        Offset(7.5f + i * 4.5f, 14f + j * 3.6f),
                    )
                }
                1 -> {
                    box(2f, 6f, 20f, 15f)
                    ring(12f, 13.5f, 4f)
                    segment(8f, 6f, 10f, 3f)
                    segment(10f, 3f, 14f, 3f)
                    segment(14f, 3f, 16f, 6f)
                }
                2 -> {
                    ring(12f, 12f, 9.5f)
                    segment(12f, 6f, 12f, 12f)
                    segment(12f, 12f, 16f, 14f)
                }
                3 -> {
                    box(2f, 4.5f, 20f, 15f)
                    segment(3f, 7f, 12f, 13.5f)
                    segment(12f, 13.5f, 21f, 7f)
                }
                4 -> {
                    drawPath(
                        Path().apply {
                            moveTo(12f, 22f)
                            cubicTo(-13f, -4f, 37f, -4f, 12f, 22f)
                            close()
                        },
                        ink,
                        style = line,
                    )
                    ring(12f, 10f, 2.7f)
                }
                5 -> {
                    drawCircle(ink, 3.3f, Offset(6f, 18f))
                    drawCircle(ink, 3.3f, Offset(17f, 15.5f))
                    segment(8.5f, 18f, 8.5f, 5f)
                    segment(8.5f, 5f, 19.5f, 2.5f)
                    segment(19.5f, 2.5f, 19.5f, 15.5f)
                    segment(8.5f, 9f, 19.5f, 6.5f)
                }
                6 -> {
                    box(4f, 2.5f, 16f, 19f)
                    repeat(3) {
                        segment(8f, 7.5f + 4 * it, if (it == 2) 13f else 16f, 7.5f + 4 * it)
                    }
                }
                7 -> {
                    box(2f, 3f, 20f, 18f)
                    ring(8f, 9f, 1.8f)
                    segment(3f, 18f, 10f, 12f)
                    segment(10f, 12f, 13f, 15f)
                    segment(13f, 15f, 17f, 11f)
                    segment(17f, 11f, 22f, 16f)
                }
                8 -> {
                    ring(12f, 12f, 7.5f)
                    ring(12f, 12f, 3f)
                    repeat(8) { rotate(it * 45f, Offset(12f, 12f)) { segment(12f, 2f, 12f, 4f) } }
                }
                9 -> {
                    box(2f, 3f, 20f, 15f, 6f)
                    segment(6f, 18f, 5f, 22f)
                    segment(5f, 22f, 11f, 18f)
                    repeat(3) { drawCircle(ink, 1f, Offset(8f + it * 4, 10.5f)) }
                }
                10 -> {
                    drawPath(
                        Path().apply {
                            moveTo(5f, 2f)
                            lineTo(9f, 7f)
                            lineTo(7f, 10f)
                            quadraticTo(9f, 15f, 14f, 17f)
                            lineTo(17f, 15f)
                            lineTo(22f, 19f)
                            cubicTo(17f, 30f, -6f, 7f, 5f, 2f)
                            close()
                        },
                        ink,
                        style = line,
                    )
                }
                11 -> {
                    ring(12f, 12f, 10f)
                    drawOval(ink, Offset(7f, 2f), Size(10f, 20f), style = line)
                    segment(2f, 12f, 22f, 12f)
                }
                12 -> {
                    box(2f, 5f, 20f, 14f, 5f)
                    drawPath(
                        Path().apply {
                            moveTo(10f, 8f)
                            lineTo(16f, 12f)
                            lineTo(10f, 16f)
                            close()
                        },
                        ink,
                    )
                }
                13 -> {
                    box(2f, 6f, 20f, 14f)
                    segment(3f, 6f, 3f, 3f)
                    segment(3f, 3f, 9f, 3f)
                    segment(9f, 3f, 12f, 6f)
                }
                14 -> {
                    ring(12f, 7f, 4f)
                    drawArc(ink, 180f, 180f, false, Offset(3f, 14f), Size(18f, 14f), style = line)
                }
            }
        }
    }
}

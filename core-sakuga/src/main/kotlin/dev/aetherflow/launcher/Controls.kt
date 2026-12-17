@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import android.view.HapticFeedbackConstants
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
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

val LocalMotion = compositionLocalOf { 2 }

@Composable
fun Modifier.kinetic(action: () -> Unit, hold: (() -> Unit)? = null): Modifier {
    val view = LocalView.current
    val level = LocalMotion.current
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val scale =
        animateFloatAsState(
            if (down && level > 0) .945f else 1f,
            if (down) tween(45) else spring(.67f, 660f),
            label = "contact",
        )
    return graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .combinedClickable(
            source,
            null,
            onLongClick = hold,
            onClick = {
                if (level > 1) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                action()
            },
        )
}

@Composable
fun SakugaVfxCanvas(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val level = LocalMotion.current
    val accent = LocalInk.current.accent
    var point by remember { mutableStateOf(Offset.Zero) }
    var fire by remember { mutableIntStateOf(0) }
    val time = remember { Animatable(1f) }
    LaunchedEffect(fire) {
        if (fire > 0 && level >= 2) {
            time.snapTo(0f)
            time.animateTo(1f, tween(350, easing = LinearEasing))
        }
    }
    Box(
        modifier.pointerInput(level) {
            if (level >= 2)
                awaitEachGesture {
                    val first = awaitFirstDown(false, PointerEventPass.Initial)
                    var change = first
                    while (change.pressed) {
                        change =
                            awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull {
                                it.id == first.id
                            } ?: break
                    }
                    if (
                        (change.position - first.position).getDistance() <
                            viewConfiguration.touchSlop
                    ) {
                        point = change.position
                        fire++
                    }
                }
        }
    ) {
        content()
        Canvas(Modifier.matchParentSize()) {
            val t = time.value
            if (t >= 1f || level < 2) return@Canvas
            val k = if (level == 3) 1f else .58f
            val u = 1 - (1 - t).pow(3)
            val r = k * 64.dp.toPx() * u
            drawCircle(accent.copy(.55f * (1 - t)), r, point, style = Stroke(1.4.dp.toPx()))
            if (t in 0.16f..0.23f) drawCircle(Color.White.copy(.2f), r, point)
            repeat(if (level == 3) 10 else 5) { i ->
                val a = i * 2.39996f
                val v = Offset(cos(a), sin(a))
                val head =
                    point + v * (r * (1.05f + i % 3 * .14f)) + Offset(0f, 10.dp.toPx() * t * t)
                drawLine(
                    accent.copy((1 - t) * .95f),
                    head - v * (k * 14.dp.toPx() * (1 - t)),
                    head,
                    2.dp.toPx(),
                    StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
fun Action(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val ink = LocalInk.current
    Box(
        modifier
            .heightIn(min = 46.dp)
            .clip(CircleShape)
            .background(if (primary) ink.accent else ink.text.copy(.085f))
            .kinetic(onClick)
            .padding(horizontal = 17.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Type(text, 15, if (primary) ink.base else ink.text, weight = FontWeight.SemiBold)
    }
}

@Composable
fun Tool(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    action: () -> Unit,
) {
    Box(
        modifier.size(48.dp).clip(CircleShape).kinetic(action),
        contentAlignment = Alignment.Center,
    ) {
        Mark(icon, description)
    }
}

@Composable
fun Section(label: String) {
    Type(
        label,
        14,
        LocalInk.current.accent,
        Modifier.padding(top = 22.dp, bottom = 8.dp),
        FontWeight.SemiBold,
    )
}

@Composable
fun Option(name: String, detail: String = "", click: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).kinetic(click).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Type(name, 17, lines = 2)
            if (detail.isNotBlank()) Type(detail, 14, LocalInk.current.muted, lines = 4)
        }
        Mark(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, 20, LocalInk.current.muted)
    }
}

@Composable
fun SwitchRow(name: String, checked: Boolean, toggle: (Boolean) -> Unit) {
    val ink = LocalInk.current
    val x = animateDpAsState(if (checked) 22.dp else 3.dp, spring(.68f, 620f), label = "switch")
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 54.dp)
            .semantics {
                role = Role.Switch
                stateDescription = if (checked) "On" else "Off"
            }
            .kinetic({ toggle(checked.not()) }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Type(name, 16, modifier = Modifier.weight(1f), lines = 3)
        Box(
            Modifier.size(48.dp, 29.dp)
                .background(if (checked) ink.accent else ink.text.copy(.24f), CircleShape)
        ) {
            Box(
                Modifier.offset { x.value.let { IntOffset(it.roundToPx(), 3.dp.roundToPx()) } }
                    .size(23.dp)
                    .background(if (checked) ink.base else ink.text, CircleShape)
            )
        }
    }
}

@Composable
fun Tabs(choices: List<String>, selected: String, onSelect: (String) -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        choices.forEach { s ->
            val color by
                animateColorAsState(
                    if (s == selected) ink.text else ink.text.copy(.08f),
                    label = "segment",
                )
            Box(
                Modifier.heightIn(min = 42.dp)
                    .background(color, CircleShape)
                    .clip(CircleShape)
                    .kinetic({ onSelect(s) })
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Type(s, 15, if (s == selected) ink.base else ink.text)
            }
        }
    }
}

@Composable
fun Track(fraction: Float, modifier: Modifier = Modifier, changed: (Float) -> Unit) {
    val ink = LocalInk.current
    val callback by rememberUpdatedState(changed)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress {
                    callback(it)
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    var c = awaitFirstDown()
                    do {
                        c.consume()
                        callback((c.position.x / size.width).coerceIn(0f, 1f))
                        c = awaitPointerEvent().changes.first()
                    } while (c.pressed)
                }
            }
    ) {
        val start = Offset(7.dp.toPx(), center.y)
        val end = Offset(size.width - start.x, center.y)
        val dot = start + (end - start) * fraction.coerceIn(0f, 1f)
        drawLine(ink.text.copy(.18f), start, end, 4.dp.toPx(), StrokeCap.Round)
        drawLine(ink.accent, start, dot, 4.dp.toPx(), StrokeCap.Round)
        drawCircle(ink.accent, 7.dp.toPx(), dot)
    }
}

@Composable
fun Sheet(title: String, content: @Composable ColumnScope.() -> Unit) {
    val h = LocalHub.current
    Glass(Modifier.fillMaxSize(), 30, true) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Row(
                Modifier.fillMaxWidth().height(66.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tool(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back") { h.back() }
                Type(title, 24, modifier = Modifier.weight(1f), weight = FontWeight.SemiBold)
                Tool(Icons.Default.Close, "Home") { h.go("Home") }
            }
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 32.dp),
                content = content,
            )
        }
    }
}

@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import android.os.BatteryManager
import android.text.format.DateFormat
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import dev.aetherflow.bridge.AetherWire
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun ClockHeader(compact: Boolean = false) {
    val h = LocalHub.current
    val p = h.prefs
    val ink = LocalInk.current
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60000L - System.currentTimeMillis() % 60000)
            now = LocalDateTime.now()
        }
    }
    val time =
        now.format(
            DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm")
        )
    val battery =
        remember(now) {
            context
                .getSystemService(BatteryManager::class.java)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }
    val style = p.str("clock", "Editorial")
    Column {
        Row(
            Modifier.kinetic({ h.action("Calendar") }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Type(
                now.format(DateTimeFormatter.ofPattern("EEEE, MMM d")),
                16,
                weight = FontWeight.Medium,
            )
            if (battery in 0..100) Type("   ·   $battery%", 15, ink.muted)
        }
        if (style == "Analog") {
            Canvas(Modifier.size(108.dp).padding(vertical = 6.dp).kinetic({ h.action("Alarm") })) {
                val r = size.minDimension / 2
                drawCircle(ink.text.copy(.12f), r)
                repeat(12) { i ->
                    rotate(i * 30f) {
                        drawLine(
                            ink.text,
                            center - Offset(0f, r * .88f),
                            center - Offset(0f, r * .79f),
                            2.dp.toPx(),
                            StrokeCap.Round,
                        )
                    }
                }
                rotate(now.hour * 30f + now.minute * .5f) {
                    drawLine(
                        ink.text,
                        center,
                        center - Offset(0f, r * .47f),
                        4.dp.toPx(),
                        StrokeCap.Round,
                    )
                }
                rotate(now.minute * 6f) {
                    drawLine(
                        ink.accent,
                        center,
                        center - Offset(0f, r * .68f),
                        2.dp.toPx(),
                        StrokeCap.Round,
                    )
                }
                drawCircle(ink.text, 3.dp.toPx())
            }
        } else {
            val shown =
                when (style) {
                    "Stacked" -> time.replace(":", "\n")
                    "Spaced" -> time.replace(":", " · ")
                    "Hours" -> now.format(DateTimeFormatter.ofPattern("HH'h' mm"))
                    else -> time
                }
            Type(
                shown,
                if (compact) 50
                else if (style in listOf("Stacked", "Spaced", "Hours")) 56
                else p.num("clockSize", 80, 46..108),
                if (style == "Accent") ink.accent else ink.text,
                Modifier.then(
                        if (style == "Pill")
                            Modifier.background(ink.base.copy(.45f), CircleShape)
                                .padding(horizontal = 18.dp)
                        else Modifier
                    )
                    .kinetic({ h.action("Alarm") }),
                if (style in listOf("Bold", "Stacked")) FontWeight.Bold else FontWeight.Normal,
                when (style) {
                    "Editorial" -> DesignTokens.serif
                    "Custom" -> LocalTypeface.current ?: DesignTokens.sans
                    "Mono" -> DesignTokens.mono
                    else -> DesignTokens.sans
                },
                2,
            )
        }
        if (h.weather.isNotBlank())
            Type(h.weather, 16, ink.text, Modifier.kinetic({ h.go("Weather") }))
        if (h.agenda.isNotEmpty() && !h.focus)
            Type(
                h.agenda,
                16,
                ink.text,
                Modifier.padding(top = 4.dp).kinetic({ h.action("Calendar") }),
            )
    }
}

@Composable
fun FlowHome(
    stack: @Composable () -> Unit,
    notification: @Composable (Entry) -> Unit,
    folder: @Composable (String) -> Unit,
) {
    val h = LocalHub.current
    val p = h.prefs
    val all = h.resolve(p.list("favorites"))
    val groups = p.list("groups")
    val wide = p.wide
    val rail = p.str("rail", "Right")
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = if (rail in listOf("Left", "Both")) 44.dp else 26.dp,
                end = if (rail in listOf("Right", "Both")) 42.dp else 26.dp,
                top = p.num("offset", 46, 4..180).dp,
                bottom = 76.dp,
            ),
    ) {
        item {
            ClockHeader()
            Spacer(Modifier.height(32.dp))
            if (p.list("widgets").any { p.str("host.$it", "Stack") == "Stack" }) {
                stack()
                Spacer(Modifier.height(16.dp))
            }
            if (p.yes("player", true)) Player()
            if (h.digestDue && !h.focus)
                Option("Notification summary", "Ready to review") { h.go("Summary") }
            if (p.yes("suggestions") && !h.focus) {
                val rec = h.ranked(if (wide) 6 else 4, all.map { it.id })
                if (rec.isNotEmpty()) {
                    Section("Suggested")
                    AppRows(rec, if (wide) 6 else 4)
                }
            }
        }
        items(groups, key = { "group:" + it }) { folder(it) }
        items(all.chunked(if (wide) 2 else 1), key = { it.first().id }) { row ->
            Row {
                row.forEach { e ->
                    Column(Modifier.weight(1f)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f)) { AppLine(e) }
                            if (p.yes("handles") || h.dragFavorites)
                                MoveHandle("favorites", e.id, if (wide) 2 else 1)
                        }
                        if (
                            !h.focus &&
                                p.yes("previews") &&
                                e.id !in p.list("digest") &&
                                e.id !in p.list("private")
                        )
                            notification(e)
                    }
                }
                if (wide && row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item {
            if (all.isEmpty() && h.loaded)
                Option("Choose favorites", "Pin apps to your home screen") { h.go("Favorites") }
            if (h.focus) Action("End focus") { h.action("Focus") }
        }
    }
}

@Composable
fun EdgeRail(left: Boolean, modifier: Modifier = Modifier) {
    val h = LocalHub.current
    val p = h.prefs
    val letters =
        "★#ABCDEFGHIJKLMNOPQRSTUVWXYZ" +
            (if (h.profiles.any { !it.privateSpace } || h.apps.any { it.work }) "▣" else "") +
            (if (h.hidden.isNotEmpty()) "◆" else "")
    val railMode = p.str("railMode", "Always")
    var idle by remember { mutableStateOf(false) }
    val ink = LocalInk.current
    val view = LocalView.current
    var at by remember { mutableFloatStateOf(-1f) }
    var choice by remember { mutableIntStateOf(-1) }
    var last by remember { mutableIntStateOf(-1) }
    val picked = at.roundToInt().coerceIn(0, letters.lastIndex)
    val group = letters[picked]
    val list =
        if (group == '◆') emptyList()
        else if (group == '▣') h.visible.filter { it.work }
        else if (picked == 0) h.resolve(p.list("favorites"))
        else
            h.visible
                .filter {
                    val first = h.label(it).firstOrNull()?.uppercaseChar()
                    if (group == '#') first == null || first !in 'A'..'Z' else first == group
                }
                .sortedBy { h.label(it).lowercase() }
    var start by remember { mutableIntStateOf(0) }
    var insidePanel by remember { mutableStateOf(false) }
    val results by rememberUpdatedState(list)
    LaunchedEffect(insidePanel, choice, group, list.size) {
        if (insidePanel && choice in listOf(0, 3) && list.size > 4) {
            delay(440)
            val delta = if (choice == 0) -1 else 1
            while (isActive && start + delta in 0..list.size - 4) {
                start += delta
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                delay(280)
            }
        }
    }
    var waves by remember { mutableStateOf(emptyList<Float>()) }
    LaunchedEffect(at >= 0, railMode) {
        idle = false
        if (at < 0 && railMode == "Auto") {
            delay(2200)
            idle = true
        }
    }
    val opacity by
        animateFloatAsState(
            if (at >= 0) 1f else if (railMode == "Hidden") 0f else if (idle) .16f else 1f,
            tween(250),
            label = "rail",
        )
    val quantized = (at * 5).roundToInt()
    LaunchedEffect(quantized, letters) {
        waves =
            if (quantized < 0) emptyList()
            else
                withContext(Dispatchers.Default) {
                    val array =
                        AetherWire.call(
                            "wave",
                            JSONObject().put("at", quantized / 5.0).put("length", letters.length),
                        ) as JSONArray
                    List(array.length()) { array.getDouble(it).toFloat() }
                }
    }
    val edge = if (left) Alignment.CenterStart else Alignment.CenterEnd
    BoxWithConstraints(modifier) {
        val step = maxHeight / letters.length
        val up = at >= 0
        val top = (step * picked - 104.dp).coerceIn(0.dp, (maxHeight - 240.dp).coerceAtLeast(0.dp))
        val topPx by rememberUpdatedState(with(LocalDensity.current) { top.toPx() })
        if (up) {
            Glass(
                Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd)
                    .padding(horizontal = 54.dp)
                    .offset(y = top)
                    .width(235.dp),
                24,
                true,
            ) {
                Column(Modifier.padding(horizontal = 12.dp)) {
                    Type(
                        when (group) {
                            '▣' -> "Work"
                            '◆' -> "Hidden"
                            else ->
                                if (list.size > 4)
                                    "$group  ·  " +
                                        (start + 1) +
                                        "–" +
                                        minOf(start + 4, list.size) +
                                        " / " +
                                        list.size
                                else group.toString()
                        },
                        26,
                        ink.accent,
                        Modifier.height(40.dp),
                    )
                    if (list.isEmpty())
                        Type(
                            if (group == '◆') "Release to unlock" else "No apps",
                            15,
                            ink.muted,
                            Modifier.height(44.dp),
                        )
                    list.drop(start).take(4).forEachIndexed { i, e ->
                        Row(
                            Modifier.fillMaxWidth()
                                .height(48.dp)
                                .background(
                                    if (choice == i) ink.accent.copy(.22f) else Color.Transparent,
                                    RoundedCornerShape(12.dp),
                                )
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppGlyph(e, 30, false)
                            Spacer(Modifier.width(10.dp))
                            Type(h.label(e), 16)
                        }
                    }
                }
            }
        }
        Column(
            Modifier.align(edge)
                .width(32.dp)
                .fillMaxHeight()
                .semantics {
                    contentDescription = "Alphabet. Tap for apps"
                    onClick {
                        h.go("Apps")
                        true
                    }
                }
                .graphicsLayer { alpha = opacity }
                .pointerInput(left, letters) {
                    awaitEachGesture {
                        val first = awaitFirstDown(false, PointerEventPass.Initial)
                        var c = first
                        var fixed: Boolean
                        try {
                            do {
                                c.consume()
                                val inside =
                                    (if (left) c.position.x - size.width else -c.position.x) >
                                        15.dp.toPx()
                                if (!inside || at < 0) {
                                    at =
                                        (c.position.y / size.height * letters.length - .5f)
                                            .coerceIn(0f, letters.lastIndex.toFloat())
                                    val next = at.roundToInt()
                                    if (next != last) {
                                        start = 0
                                        last = next
                                        view.performHapticFeedback(
                                            android.view.HapticFeedbackConstants.CLOCK_TICK
                                        )
                                    }
                                }
                                choice =
                                    if (inside)
                                        floor((c.position.y - topPx - 40.dp.toPx()) / 48.dp.toPx())
                                            .toInt()
                                    else -1
                                insidePanel = inside
                                fixed = inside
                                c = awaitPointerEvent(PointerEventPass.Initial).changes.first()
                            } while (c.pressed)
                            val selected =
                                if (choice in 0..3) results.getOrNull(start + choice) else null
                            if (fixed && selected != null) h.launch(selected)
                            else if (last == 0) h.go("Home")
                            else if (letters.getOrNull(last) == '◆') h.action("Hidden apps")
                            else if (letters.getOrNull(last) == '▣') {
                                h.drawerTab = "Work"
                                h.go("Apps")
                            } else {
                                h.drawerTab = "All"
                                h.jump = letters[last.coerceIn(1, letters.lastIndex)].toString()
                                h.go("Apps")
                            }
                        } finally {
                            start = 0
                            insidePanel = false
                            at = -1f
                            last = -1
                            choice = -1
                        }
                    }
                }
        ) {
            letters.forEachIndexed { i, ch ->
                val k = if (up) waves.getOrNull(i) ?: 0f else 0f
                Box(
                    Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                        translationX = (if (left) 1 else -1) * 22.dp.toPx() * k
                        scaleX = 1 + k * .5f
                        scaleY = scaleX
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Type(
                        ch.toString(),
                        11,
                        if (up && i == picked) ink.accent else ink.text.copy(.84f),
                        weight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

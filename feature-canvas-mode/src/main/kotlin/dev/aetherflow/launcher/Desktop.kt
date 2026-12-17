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
import androidx.compose.material.icons.Icons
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
import kotlin.math.*
import kotlinx.coroutines.*

val transitions =
    listOf(
        "Simple",
        "Cube",
        "Inside cube",
        "Cards",
        "Wipe",
        "Throw",
        "Accordion",
        "Tablet",
        "Revolve",
        "Flip",
        "Zoom",
        "Glass pane",
        "Liquid warp",
        "Kinetic",
    )

private fun GraphicsLayerScope.transition(name: String, d: Float) {
    val k = abs(d).coerceIn(0f, 1f)
    cameraDistance = 14 * density
    when (name) {
        "Cube",
        "Inside cube" -> {
            transformOrigin = TransformOrigin(if (d > 0) 0f else 1f, .5f)
            rotationY = d * (if (name == "Cube") -82 else 82)
        }
        "Cards" -> {
            translationX = if (d > 0) -size.width * d * .9f else 0f
            scaleX = 1 - k * .16f
            scaleY = scaleX
            alpha = 1 - k * .6f
        }
        "Wipe" -> {
            translationX = if (d > 0) -size.width * d else 0f
            alpha = 1 - k
        }
        "Throw" -> {
            rotationZ = d * 32
            translationY = -k * size.height * .15f
        }
        "Accordion" -> {
            transformOrigin = TransformOrigin(if (d > 0) 0f else 1f, .5f)
            scaleX = 1 - k
        }
        "Tablet" -> {
            rotationY = -d * 48f
            scaleY = 1 - k * .12f
        }
        "Revolve" -> {
            transformOrigin = TransformOrigin(.5f, 1.5f)
            rotationZ = d * 35f
            translationX = -size.width * d * .6f
        }
        "Flip" -> {
            rotationY = d * 180
            translationX = -size.width * d
            alpha = if (k > .5f) 0f else 1f
        }
        "Zoom" -> {
            scaleX = 1 - k * .48f
            scaleY = scaleX
        }
        "Glass pane" -> {
            rotationX = d * 24
            alpha = 1 - k
            scaleY = 1 + k * .15f
        }
        "Liquid warp" -> {
            scaleY = 1 - .18f * sin(k * PI.toFloat())
            scaleX = 1 + .24f * sin(k * PI.toFloat())
            rotationY = d * 30
        }
        "Kinetic" -> {
            scaleX = 1 + .21f * sin(k * PI.toFloat())
            rotationZ = d * 5
            translationY = sin(k * PI.toFloat()) * 32.dp.toPx()
        }
    }
}

@Composable
fun Workspace(
    flow: @Composable () -> Unit,
    stack: @Composable () -> Unit,
    rail: @Composable () -> Unit,
) {
    val h = LocalHub.current
    val p = h.prefs
    val mode = h.mode
    val count = if (mode == "Flow") 1 else p.num("pages", 3, (if (mode == "Hybrid") 2 else 1)..15)
    val loop = p.yes("loop") && count > 1
    val start = if (loop) count * 100 else 0
    val pager =
        key(mode, count, loop) {
            rememberPagerState(initialPage = start + h.page.coerceIn(0, count - 1)) {
                if (loop) count * 201 else count
            }
        }
    val ink = LocalInk.current
    val fx = if (LocalMotion.current == 0) "Simple" else p.str("transition", "Simple")
    val scope = rememberCoroutineScope()
    LaunchedEffect(h.page, pager) {
        if (pager.currentPage % count != h.page && h.page in 0 until count)
            pager.scrollToPage(start + h.page)
    }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { h.page = it % count } }
    val isFlow = mode == "Flow" || mode == "Hybrid" && pager.currentPage % count == 0
    val dock = p.yes("dockOn", true) && (!isFlow || mode == "Hybrid" && p.yes("hybridDock"))
    val overlay = dock && p.yes("dockOverlay")
    val bar = p.str("bar", "Above dock")
    LaunchedEffect(pager, count) {
        snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }
            .collect {
                h.pageProgress =
                    if (count == 1) 0f else (((it + count) % count) / (count - 1)).coerceIn(0f, 1f)
            }
    }
    Column(Modifier.fillMaxSize()) {
        if (bar == "Top") HomeTools(true, false)
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = count > 1) {
            index ->
            val page = index % count
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    transition(fx, (index - pager.currentPage) - pager.currentPageOffsetFraction)
                }
            ) {
                if (mode == "Flow" || mode == "Hybrid" && page == 0) flow()
                else Desktop(page, stack)
            }
        }
        if (count > 1 && p.yes("indicator", true)) {
            Row(
                Modifier.fillMaxWidth().height(32.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val kind = p.str("indicatorStyle", "Pill")
                val tint = paletteColor(p.str("indicatorColor"), ink)
                if (kind == "Progress") {
                    Box(
                        Modifier.fillMaxWidth(.35f)
                            .height(4.dp)
                            .background(ink.text.copy(.2f), CircleShape)
                    ) {
                        Box(
                            Modifier.fillMaxWidth((pager.currentPage % count + 1f) / count)
                                .fillMaxHeight()
                                .background(tint, CircleShape)
                        )
                    }
                } else
                    repeat(count) { i ->
                        val selected = pager.currentPage % count == i
                        Box(
                            Modifier.padding(horizontal = 3.dp)
                                .height(5.dp)
                                .width(
                                    if (kind == "Line") 16.dp
                                    else if (selected && kind == "Pill") 18.dp else 5.dp
                                )
                                .background(
                                    if (selected) tint else ink.text.copy(.35f),
                                    CircleShape,
                                )
                                .clickable {
                                    scope.launch {
                                        pager.animateScrollToPage(
                                            pager.currentPage - pager.currentPage % count + i
                                        )
                                    }
                                }
                        )
                    }
            }
        }
        if (bar == "Above dock" && dock && !overlay) HomeTools()
        if (dock && !overlay) Dock()
        val displayBar =
            bar == "Bottom" ||
                (bar == "Above dock" && (!dock || overlay)) ||
                (bar == "Inside dock" && !dock)
        if (displayBar || (bar in listOf("None", "Top") && p.yes("orb", true)))
            HomeTools(displayBar, true)
    }
    if (overlay) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            if (h.dockRevealed) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(.16f)).clickable {
                        h.dockRevealed = false
                    }
                )
                Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) { Dock() }
            } else
                Box(
                    Modifier.fillMaxWidth().height(22.dp).boundSwipe(
                        "Dock overlay",
                        "None",
                        "None",
                    ) {
                        h.action(it)
                    },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier.padding(bottom = 3.dp)
                            .size(52.dp, 4.dp)
                            .background(ink.text.copy(.5f), CircleShape)
                    )
                }
        }
    }
    if (isFlow || p.yes("gridRail")) rail()
}

@Composable
private fun Desktop(page: Int, stack: @Composable () -> Unit) {
    val h = LocalHub.current
    val p = h.prefs
    val cols = p.num("cols", 5, 3..12)
    val rows = p.num("rows", 6, 4..12)
    val entries = h.resolve(p.list("desk")).filter { h.position(it.id)?.page == page }
    val locked = p.yes("locked")
    val ink = LocalInk.current
    var active by remember { mutableStateOf("") }
    val activeWidgets =
        p.list("widgets").filter {
            p.str("host.$it") == "Desktop" &&
                "widget:$it" in p.list("desk") &&
                h.position("widget:$it")?.page == page
        }
    Column(
        Modifier.fillMaxSize()
            .padding(
                horizontal = p.num("padding", 12, 0..40).dp,
                vertical = p.num("paddingY", 12, 0..40).dp,
            )
    ) {
        if (page == 0 && p.list("widgets").any { p.str("host.$it", "Stack") == "Stack" }) stack()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth / cols
            val ht = maxHeight / rows
            val density = LocalDensity.current
            val dx = with(density) { w.toPx() / 2 }
            val dy = with(density) { ht.toPx() / 2 }
            activeWidgets.forEach { id ->
                key(id) {
                    val token = "widget:$id"
                    val pos = h.position(token) ?: Position(page, 0, 0, 6, 4)
                    val sx = pos.w.coerceIn(1, cols * 2)
                    val sy = pos.h.coerceIn(1, rows * 2)
                    val left = pos.x.coerceAtMost(cols * 2 - sx)
                    val top = pos.y.coerceAtMost(rows * 2 - sy)
                    var drag by remember { mutableStateOf(Offset.Zero) }
                    var resize by remember { mutableStateOf(Offset.Zero) }
                    val editing = active == token
                    Box(
                        Modifier.offset {
                                IntOffset(
                                    (left * dx + drag.x).roundToInt(),
                                    (top * dy + drag.y).roundToInt(),
                                )
                            }
                            .size(
                                with(density) {
                                    (sx * dx + resize.x).coerceIn(dx, cols * 2 * dx).toDp()
                                },
                                with(density) {
                                    (sy * dy + resize.y).coerceIn(dy, rows * 2 * dy).toDp()
                                },
                            )
                            .zIndex(if (editing) 5f else if (p.yes("front.$id")) 1f else -1f)
                            .then(
                                if (editing)
                                    Modifier.border(2.dp, ink.accent, RoundedCornerShape(14.dp))
                                else Modifier
                            )
                    ) {
                        LocalWidget.current(id, Modifier.fillMaxSize())
                        if (!locked) {
                            for (resizing in listOf(false, true)) Box(
                                Modifier.align(
                                        if (resizing) Alignment.BottomEnd else Alignment.TopStart
                                    )
                                    .size(30.dp)
                                    .background(ink.base.copy(.7f), CircleShape)
                                    .pointerInput(pos, dx, dy) {
                                        detectDragGestures(
                                            onDragStart = { active = token },
                                            onDragCancel = {
                                                drag = Offset.Zero
                                                resize = Offset.Zero
                                                active = ""
                                            },
                                            onDragEnd = {
                                                h.place(
                                                    token,
                                                    Position(
                                                        page,
                                                        left + (drag.x / dx).roundToInt(),
                                                        top + (drag.y / dy).roundToInt(),
                                                        (sx + (resize.x / dx).roundToInt())
                                                            .coerceIn(2, cols * 2),
                                                        (sy + (resize.y / dy).roundToInt())
                                                            .coerceIn(2, rows * 2),
                                                    ),
                                                )
                                                drag = Offset.Zero
                                                resize = Offset.Zero
                                                active = ""
                                            },
                                        ) { c, d ->
                                            c.consume()
                                            if (resizing) resize += d else drag += d
                                        }
                                    }
                                    .clickable { h.go("Widgets") },
                                contentAlignment = Alignment.Center,
                            ) {
                                Type(if (resizing) "↘" else "✥", 16)
                            }
                        }
                    }
                }
            }
            if (entries.isEmpty() && activeWidgets.isEmpty())
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Action("Add apps") { h.go("Apps") }
                    Type(
                        "Hold an app to place it here",
                        14,
                        ink.muted,
                        Modifier.padding(top = 8.dp),
                    )
                }
            if (active != "")
                Canvas(Modifier.fillMaxSize()) {
                    repeat(cols + 1) {
                        drawLine(
                            ink.accent.copy(.24f),
                            Offset(it * dx * 2, 0f),
                            Offset(it * dx * 2, size.height),
                        )
                    }
                    repeat(rows + 1) {
                        drawLine(
                            ink.accent.copy(.24f),
                            Offset(0f, it * dy * 2),
                            Offset(size.width, it * dy * 2),
                        )
                    }
                }
            entries.forEach { e ->
                key(e.id) {
                    val cell = h.position(e.id) ?: Position(page, 0, 0)
                    var drag by remember { mutableStateOf(Offset.Zero) }
                    val x = cell.x.coerceAtMost(cols * 2 - 2)
                    val y = cell.y.coerceAtMost(rows * 2 - 2)
                    AppTile(
                        e,
                        Modifier.offset {
                                IntOffset(
                                    (x * dx + drag.x).roundToInt(),
                                    (y * dy + drag.y).roundToInt(),
                                )
                            }
                            .size(w, ht)
                            .zIndex(if (active == e.id) 2f else 0f)
                            .graphicsLayer {
                                scaleX = if (active == e.id) 1.14f else 1f
                                scaleY = scaleX
                            }
                            .iconSwipes(e)
                            .pointerInput(cell, locked, cols, rows, dx, dy) {
                                if (!locked)
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { active = e.id },
                                        onDragCancel = {
                                            drag = Offset.Zero
                                            active = ""
                                        },
                                        onDragEnd = {
                                            if (drag.getDistance() < viewConfiguration.touchSlop)
                                                h.edit(e)
                                            else
                                                drop(
                                                    h,
                                                    entries,
                                                    e.id,
                                                    Position(
                                                        page,
                                                        (x + drag.x / dx).roundToInt(),
                                                        (y + drag.y / dy).roundToInt(),
                                                    ),
                                                )
                                            active = ""
                                            drag = Offset.Zero
                                        },
                                    ) { c, d ->
                                        c.consume()
                                        drag += d
                                    }
                            }
                            .clickable { h.launch(e) },
                        p.yes("gridLabels", true),
                        false,
                    )
                }
            }
        }
    }
}

@Composable
private fun Dock() {
    val h = LocalHub.current
    val p = h.prefs
    val entries = h.resolve(p.list("dock"))
    val capacity = p.num("capacity", 5, 1..12)
    val pages = p.num("dockPages", 1, 1..5)
    val loop = pages > 1 && p.yes("dockLoop")
    val pager =
        key(pages, loop) {
            rememberPagerState(initialPage = if (loop) pages * 100 else 0) {
                if (loop) pages * 201 else pages
            }
        }
    val style = p.str("dockStyle", "Pill")
    val radius =
        when (style) {
            "Bar" -> 0
            "Rectangle" -> 18
            "Arc" -> 48
            else -> 36
        }
    val ink = LocalInk.current
    val widget = p.list("widgets").firstOrNull { p.str("host.$it") == "Dock" }
    Glass(
        Modifier.padding(
                horizontal = if (style == "Bar") 0.dp else p.num("dockMargin", 18, 0..44).dp
            )
            .fillMaxWidth(),
        radius,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(
                    paletteColor(p.str("dockColor"), ink).copy(p.num("dockAlpha", 0) * .01f)
                )
                .padding(vertical = p.num("dockY", 4, 0..20).dp)
        ) {
            if (p.str("bar") == "Inside dock") HomeTools()
            if (widget != null) LocalWidget.current(widget, Modifier.fillMaxWidth().height(68.dp))
            HorizontalPager(
                pager,
                Modifier.fillMaxWidth().height(p.num("dockHeight", 68, 52..112).dp),
            ) { i ->
                val row = entries.drop(i % pages * capacity).take(capacity)
                Row(
                    Modifier.fillMaxSize().padding(horizontal = p.num("dockX", 8, 0..32).dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (row.isEmpty()) Action("Edit dock") { h.go("Dock") }
                    row.forEachIndexed { index, e ->
                        AppTile(
                            e,
                            Modifier.weight(1f)
                                .fillMaxHeight()
                                .offset(
                                    y =
                                        if (style == "Arc")
                                            (abs(index - (row.size - 1) / 2f) * 3).dp
                                        else 0.dp
                                ),
                            p.yes("dockLabels"),
                        )
                    }
                }
            }
            if (pages > 1)
                Row(Modifier.align(Alignment.CenterHorizontally)) {
                    repeat(pages) { i ->
                        Box(
                            Modifier.padding(2.dp)
                                .size(4.dp)
                                .background(
                                    if (pager.currentPage % pages == i) ink.accent
                                    else ink.muted.copy(.4f),
                                    CircleShape,
                                )
                        )
                    }
                }
        }
    }
}

private fun drop(h: Hub, entries: List<Entry>, id: String, pos: Position) {
    val target = entries.find { it.id != id && h.position(it.id) == pos }
    if (h.prefs.yes("dropGroup") && target != null && h.prefs.groupDrop(id, target.id) != null)
        return
    h.place(id, pos)
}

@Composable
private fun HomeTools(showBar: Boolean = true, showOrb: Boolean = true) {
    val h = LocalHub.current
    val p = h.prefs
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        @Composable
        fun orb() {
            if (showOrb && p.yes("orb", true)) QuickOrb()
        }
        val left = p.str("orbSide") == "Left"
        if (left) orb()
        val shape =
            when (p.str("barStyle")) {
                "Round" -> 16
                "Square" -> 8
                else -> 28
            }
        if (showBar)
            Glass(Modifier.weight(1f).height(56.dp), shape) {
                Row(
                    Modifier.fillMaxSize()
                        .background(
                            paletteColor(p.str("barColor"), ink).copy(p.num("barAlpha", 0) * .01f)
                        )
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Tool(Icons.Default.Menu, "All apps") { h.action(p.str("barLeft", "Apps")) }
                    Row(
                        Modifier.weight(1f).fillMaxHeight().kinetic({ h.go("Search") }),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Mark(Icons.Default.Search, null, 20)
                        Spacer(Modifier.width(6.dp))
                        Type("Search", 16, ink.muted)
                    }
                    Tool(Icons.Default.Settings, "Launcher settings") {
                        h.action(p.str("barRight", "Settings"))
                    }
                }
            }
        else Spacer(Modifier.weight(1f))
        if (!left) orb()
    }
}

@Composable
private fun QuickOrb() {
    val h = LocalHub.current
    val p = h.prefs
    val ink = LocalInk.current
    run {
        Glass(Modifier.size(56.dp), 28) {
            Box(
                Modifier.fillMaxSize()
                    .semantics { contentDescription = "Quick action" }
                    .kinetic(
                        { h.action(p.str("tap", "Quick layout")) },
                        { h.action(p.str("orbHold", "Theme Studio")) },
                    )
                    .boundSwipe(
                        p.str("orbUp", "Apps"),
                        "None",
                        p.str("orbRight", "Cards"),
                        p.str("orbLeft", "Search"),
                    ) {
                        h.action(it)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(24.dp)) {
                    repeat(3) { i ->
                        val y = size.height * (.25f + .25f * i)
                        drawLine(
                            ink.accent,
                            Offset(size.width * (if (i == 1) .04f else .22f), y),
                            Offset(size.width * (if (i == 1) .78f else .96f), y),
                            2.6.dp.toPx(),
                            StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.*
import kotlinx.coroutines.*

// Sample a bounded grid and prefer opaque, chromatic pixels over white icon backgrounds.
fun iconPalette(bitmap: android.graphics.Bitmap?, fallback: Color): Color {
    if (
        bitmap == null ||
            bitmap.isRecycled ||
            bitmap.config == android.graphics.Bitmap.Config.HARDWARE
    )
        return fallback
    var weight = 0f
    var red = 0f
    var green = 0f
    var blue = 0f
    for (y in 0..7) for (x in 0..7) {
        val color =
            Color(
                bitmap.getPixel((2 * x + 1) * bitmap.width / 16, (2 * y + 1) * bitmap.height / 16)
            )
        if (color.alpha < .55f) continue
        val intensity =
            maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue)
        val w = color.alpha * (.02f + intensity * intensity)
        weight += w
        red += color.red * w
        green += color.green * w
        blue += color.blue * w
    }
    if (weight == 0f) return fallback
    return Color(
        (red / weight).coerceIn(0f, 1f),
        (green / weight).coerceIn(0f, 1f),
        (blue / weight).coerceIn(0f, 1f),
    )
}

@Composable
fun AppGlyph(e: Entry, size: Int = 44, showBadge: Boolean = true) {
    val h = LocalHub.current
    val p = h.prefs
    val ink = LocalInk.current
    if (e.id.startsWith("folder:")) {
        FolderIcon(e.name, size)
        return
    }
    val shape =
        when (p.str("shape." + e.id, p.str("shape", "Round"))) {
            "Pebble" -> RoundedCornerShape(50, 32, 48, 26)
            "Superellipse" -> RoundedCornerShape(p.num("curvature", 36, 10..50))
            "Flower" ->
                object : Shape {
                    override fun createOutline(
                        size: Size,
                        layoutDirection: LayoutDirection,
                        density: Density,
                    ): Outline {
                        val path = Path()
                        for (i in 0..96) {
                            val t = i * PI.toFloat() / 48
                            val r = (.46f + .04f * cos(t * 8)) * size.minDimension
                            val x = size.width / 2 + cos(t) * r
                            val y = size.height / 2 + sin(t) * r
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        path.close()
                        return Outline.Generic(path)
                    }
                }
            "Circle" -> CircleShape
            "Drop" -> RoundedCornerShape(50, 50, 8, 50)
            "Square" -> RoundedCornerShape(10)
            "Original" -> RectangleShape
            else -> RoundedCornerShape(29)
        }
    val style = p.str("icons." + e.id, p.str("icons", "Original"))
    val img = e.icon
    Box(Modifier.size(size.dp).semantics { contentDescription = h.label(e) }) {
        Box(
            Modifier.fillMaxSize()
                .clip(shape)
                .then(
                    if (style == "Original") Modifier
                    else
                        Modifier.background(
                                if (style == "Adaptive") ink.accent
                                else if (style == "Watercolor") ink.accent.copy(.34f)
                                else if (style == "Sticker") Color.White
                                else if (style == "Outline") Color.Transparent
                                else if (style == "Paper") ink.text
                                else if (style == "Glass") ink.base.copy(.42f)
                                else ink.text.copy(.12f)
                            )
                            .border(1.dp, ink.text.copy(.24f), shape)
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (style == "Dots") {
                Canvas(Modifier.fillMaxSize(.65f)) {
                    repeat(9) { i ->
                        drawCircle(
                            ink.text,
                            this.size.width *
                                (if (e.pkg.hashCode() shr i and 1 == 1) .125f else .045f),
                            Offset(
                                (i % 3 + .5f) * this.size.width / 3,
                                (i / 3 + .5f) * this.size.height / 3,
                            ),
                        )
                    }
                }
            } else if (style in listOf("Glass", "Paper", "Outline", "Watercolor", "Adaptive"))
                Symbol(e, size, if (style in listOf("Paper", "Adaptive")) ink.base else ink.text)
            else if (style == "Letters" || img == null)
                Type(
                    h.label(e).take(1).uppercase(),
                    (size * .50f).toInt(),
                    if (style == "Paper") ink.base else ink.text,
                    family = DesignTokens.serif,
                )
            else
                Image(
                    img.asImageBitmap(),
                    null,
                    Modifier.fillMaxSize(if (style == "Original") 1f else .78f),
                    colorFilter =
                        if (style == "Mono")
                            ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                        else null,
                )
        }
        val notices = if (showBadge) h.fromApp(e) else emptyList()
        val badge = p.str("badges", "Count")
        if (notices.isNotEmpty() && badge != "Off") {
            val corner =
                when (p.str("badgeCorner")) {
                    "Top left" -> Alignment.TopStart
                    "Bottom left" -> Alignment.BottomStart
                    "Bottom right" -> Alignment.BottomEnd
                    else -> Alignment.TopEnd
                }
            val fill =
                if (p.str("badgeColor") == "Icon")
                    remember(img, ink.accent) { iconPalette(img, ink.accent) }
                else paletteColor(p.str("badgeColor"), ink)
            val px = p.num("badgeSize", 16, 10..26)
            val context = LocalContext.current
            val first = notices.first()
            var avatar by remember(first, badge) { mutableStateOf<ImageBitmap?>(null) }
            LaunchedEffect(first, badge) {
                if (badge == "Avatar")
                    avatar =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                    val drawable =
                                        first.notification.getLargeIcon()?.loadDrawable(context)
                                            ?: return@runCatching null
                                    val b =
                                        android.graphics.Bitmap.createBitmap(
                                            72,
                                            72,
                                            android.graphics.Bitmap.Config.ARGB_8888,
                                        )
                                    drawable.setBounds(0, 0, 72, 72)
                                    drawable.draw(android.graphics.Canvas(b))
                                    b.asImageBitmap()
                                }
                                .getOrNull()
                        }
            }
            val border = p.num("badgeBorder", 1, 0..4)
            val side = if (badge == "Dot") px * 0.62f else px.toFloat()
            Box(
                Modifier.align(corner)
                    .clip(CircleShape)
                    .background(fill.copy(if (p.yes("badgeGlass")) .75f else 1f))
                    .then(
                        if (border > 0) Modifier.border(border.dp, ink.base, CircleShape)
                        else Modifier
                    )
                    .sizeIn(minWidth = side.dp, minHeight = side.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (badge == "Avatar" && avatar != null) Image(avatar!!, null, Modifier.size(px.dp))
                else if (badge != "Dot")
                    Type(
                        if (notices.size > 99) "99+" else notices.size.toString(),
                        (px * .68f).roundToInt(),
                        if (fill.luminance() > .179f) Color.Black else Color.White,
                        Modifier.padding(horizontal = 4.dp),
                        FontWeight.Bold,
                    )
            }
        }
    }
}

fun paletteColor(key: String, ink: Ink): Color =
    when (key) {
        "White" -> Color.White
        "Black" -> Color.Black
        "Coral" -> Color(0xffff896f)
        "Blue" -> Color(0xff85caff)
        "Gold" -> Color(0xfff5cf78)
        "Text" -> ink.text
        else -> ink.accent
    }

@Composable
fun Modifier.boundSwipe(
    up: String,
    down: String,
    right: String,
    left: String = "None",
    invoke: (String) -> Unit,
): Modifier {
    val action by rememberUpdatedState(invoke)
    return pointerInput(up, down, left, right) {
        awaitEachGesture {
            val start = awaitFirstDown(false)
            var chosen: String? = null
            var distance = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val c = event.changes.firstOrNull { it.id == start.id } ?: break
                if (
                    event.changes.size != 1 ||
                        c.isConsumed ||
                        c.uptimeMillis - start.uptimeMillis > 650
                )
                    break
                val d = c.position - start.position
                if (chosen == null && d.getDistance() > viewConfiguration.touchSlop) {
                    chosen =
                        if (abs(d.y) > abs(d.x)) {
                            if (d.y > 0) down else up
                        } else if (d.x > 0) right else left
                    if (chosen == "None") break
                }
                if (chosen != null) {
                    c.consume()
                    distance = max(abs(d.x), abs(d.y))
                    if (!c.pressed && distance > 34.dp.toPx()) action(chosen)
                }
                if (!c.pressed) break
            }
        }
    }
}

@Composable
fun Modifier.iconSwipes(e: Entry): Modifier {
    val h = LocalHub.current
    val p = h.prefs
    val folder = e.id.startsWith("folder:")
    return boundSwipe(
        p.str("swipeUp." + e.id, if (folder) "Open folder" else "None"),
        p.str("swipeDown." + e.id, "None"),
        p.str("right." + e.id, if (folder) "Open folder" else "Shortcuts"),
    ) { name ->
        h.selected = e
        when (name) {
            "Shortcuts" -> h.go("Shortcuts")
            "Open folder" -> h.openGroup(e.name)
            "First app" ->
                h.resolve(p.list("members." + e.name)).firstOrNull()?.let { h.launch(it) }
            else -> h.action(name)
        }
    }
}

@Composable
fun Modifier.itemActions(e: Entry): Modifier {
    val h = LocalHub.current
    return iconSwipes(e).kinetic({ h.launch(e) }, { h.edit(e) })
}

@Composable
fun FolderIcon(name: String, size: Int) {
    val h = LocalHub.current
    val p = h.prefs
    val ink = LocalInk.current
    val style = p.str("preview.$name", p.str("preview", "Grid"))
    val bg = p.str("folderShape", "Round")
    val shape =
        when (bg) {
            "Circle" -> CircleShape
            "Square" -> RoundedCornerShape(12)
            "Platform" -> RoundedCornerShape(38, 38, 12, 12)
            else -> RoundedCornerShape(28)
        }
    val members =
        h.resolve(p.list("members.$name").filterNot { it.startsWith("folder:") })
            .take(
                when (style) {
                    "Nine" -> 9
                    "Cover" -> 1
                    "Line",
                    "Fan",
                    "Stack" -> 3
                    "Ring",
                    "Radial" -> 6
                    else -> 4
                }
            )
    Box(
        Modifier.size(size.dp)
            .background(
                if (bg == "Clear") Color.Transparent
                else
                    paletteColor(p.str("folderColor", "Text"), ink)
                        .copy(p.num("folderAlpha", 15) * .01f),
                shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val letter = p.str("coverText.$name")
        val id = "folder:$name"
        val uri = p.str("photoIcon.$id")
        val context = LocalContext.current
        val crop =
            IconCrop(
                p.num("cropX.$id", 50),
                p.num("cropY.$id", 50),
                p.num("cropZoom.$id", 100, 100..250),
            )
        var image by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(uri, crop) {
            if (uri.isNotBlank()) {
                delay(100)
                image =
                    withContext(Dispatchers.IO) {
                        readIconPhoto(context, uri, crop)?.asImageBitmap()
                    }
            }
        }
        if (image != null) Image(image!!, null, Modifier.fillMaxSize().clip(shape))
        else if (letter.isNotBlank())
            Type(letter, (size * .50f).roundToInt(), weight = FontWeight.Bold)
        else if (members.isEmpty()) Type(name.take(1), 18)
        else
            members.forEachIndexed { i, e ->
                val t = i * 2f * PI.toFloat() / members.size - PI.toFloat() / 2
                val (x, y, s) =
                    when (style) {
                        "Cover" -> Triple(0f, 0f, .84f)
                        "Fan" -> Triple((i - 1) * .2f, if (i == 1) -.07f else .07f, .45f)
                        "Stack" -> Triple((i - 1) * .11f, (i - 1) * .11f, .56f)
                        "Line" -> Triple((i - 1) * .30f, 0f, .28f)
                        "Nine" -> Triple((i % 3 - 1) * .28f, (i / 3 - 1) * .28f, .24f)
                        "Ring",
                        "Radial" -> Triple(cos(t) * .31f, sin(t) * .31f, .26f)
                        else -> Triple((i % 2 - .5f) * .40f, (i / 2 - .5f) * .40f, .36f)
                    }
                Box(
                    Modifier.offset((x * size).dp, (y * size).dp)
                        .rotate(
                            when (style) {
                                "Fan" -> (i - 1) * 24f
                                "Radial" -> i * 60f
                                else -> 0f
                            }
                        )
                ) {
                    AppGlyph(e, max(6, (size * s).roundToInt()), false)
                }
            }
    }
}

val LocalWidget = staticCompositionLocalOf<@Composable (String, Modifier) -> Unit> { { _, _ -> } }
val LocalTypeface = staticCompositionLocalOf<FontFamily?> { null }

@Composable
fun AppLine(e: Entry, modifier: Modifier = Modifier) {
    val h = LocalHub.current
    val p = h.prefs
    Row(
        modifier.fillMaxWidth().heightIn(min = 58.dp).itemActions(e).padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement =
            when (p.str("alignment")) {
                "Center" -> Arrangement.Center
                "Right" -> Arrangement.End
                else -> Arrangement.Start
            },
    ) {
        AppGlyph(e, p.num("icon", 42, 28..66))
        if (p.yes("labels", true)) {
            Spacer(Modifier.width(16.dp))
            Type(h.label(e), p.num("text", 20, 14..28), weight = FontWeight.Medium)
        }
    }
}

@Composable
fun AppTile(
    e: Entry,
    modifier: Modifier = Modifier,
    labels: Boolean = true,
    interactive: Boolean = true,
) {
    val h = LocalHub.current
    BoxWithConstraints(
        modifier.then(if (interactive) Modifier.itemActions(e) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val p = h.prefs
        val area =
            when (h.route) {
                "Apps" -> "drawer"
                "Folder" -> "folder"
                else -> if (interactive && h.route == "Home") "dock" else "grid"
            }
        val lines = if (p.yes("labelLines") && maxHeight >= 76.dp) 2 else 1
        val show = labels && maxHeight >= 52.dp && maxWidth >= 40.dp
        val side =
            minOf(
                    p.num(area + "Icon", p.num("icon", 44, 28..66), 20..96),
                    maxWidth.value.toInt() - 4,
                    maxHeight.value.toInt() -
                        (if (show) (p.num("labelSize", 12, 9..18) * 1.36f * lines).toInt() + 6
                        else 4),
                )
                .coerceAtLeast(12)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppGlyph(e, side)
            if (show)
                Type(
                    h.label(e),
                    p.num("labelSize", 12, 9..18),
                    color = paletteColor(p.str("labelColor", "Text"), LocalInk.current),
                    weight = if (p.yes("labelWeight")) FontWeight.Bold else FontWeight.Normal,
                    lines = lines,
                    shadow =
                        if (p.yes("labelShadow")) Shadow(Color.Black, Offset(1f, 2f), 4f) else null,
                    family =
                        when (p.str("fontFamily")) {
                            "Serif" -> DesignTokens.serif
                            "Mono" -> DesignTokens.mono
                            "Custom" -> LocalTypeface.current ?: DesignTokens.sans
                            else -> DesignTokens.sans
                        },
                    modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
                    align = TextAlign.Center,
                )
        }
    }
}

@Composable
fun AppRows(entries: List<Entry>, cols: Int = 4) {
    entries.chunked(cols).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { AppTile(it, Modifier.weight(1f).height(84.dp)) }
            if (row.size < cols) Spacer(Modifier.weight((cols - row.size).toFloat()))
        }
    }
}

@Composable
fun Binding(title: String, key: String, default: String = "None") {
    val h = LocalHub.current
    val value = h.prefs.str(key, default)
    val caption =
        when {
            value.startsWith("app:") ->
                h.resolve(listOf(value.drop(4))).firstOrNull()?.let { h.label(it) }
                    ?: "Unavailable app"
            value.startsWith("group:") -> value.drop(6)
            value.startsWith("page:") -> "Page " + value.drop(5)
            value.startsWith("dial:") -> "Dial number"
            value.startsWith("sms:") -> "Message"
            else -> value
        }
    Option(title, caption) { h.chooseAction(key) }
}

@Composable
fun MoveHandle(bucket: String, id: String, cols: Int = 1) {
    val p = LocalHub.current.prefs
    var shift by remember(id) { mutableStateOf(Offset.Zero) }
    val ink = LocalInk.current
    val width = LocalConfiguration.current.screenWidthDp
    Box(
        Modifier.size(40.dp, 54.dp)
            .zIndex(if (shift != Offset.Zero) 10f else 0f)
            .offset { IntOffset(shift.x.roundToInt(), shift.y.roundToInt()) }
            .semantics { contentDescription = "Drag to reorder" }
            .pointerInput(id, bucket, cols, width) {
                detectDragGestures(
                    onDragCancel = { shift = Offset.Zero },
                    onDragEnd = {
                        val row = (shift.y / 58.dp.toPx()).roundToInt()
                        val col =
                            if (cols == 1) 0 else (shift.x / (width.dp.toPx() / cols)).roundToInt()
                        p.move(bucket, id, row * cols + col)
                        shift = Offset.Zero
                    },
                ) { c, delta ->
                    c.consume()
                    shift += delta
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (shift != Offset.Zero)
            AppGlyph(LocalHub.current.resolve(listOf(id)).firstOrNull() ?: return@Box, 38, false)
        else
            Canvas(Modifier.size(20.dp)) {
                repeat(3) { r ->
                    repeat(2) { c ->
                        drawCircle(
                            ink.muted,
                            1.45.dp.toPx(),
                            Offset(size.width * (.35f + c * .30f), size.height * (.2f + r * .3f)),
                        )
                    }
                }
            }
    }
}

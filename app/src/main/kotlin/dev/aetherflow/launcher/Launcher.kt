@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.PowerManager
import androidx.activity.compose.BackHandler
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.window.layout.*
import dev.aetherflow.bridge.AetherWire
import kotlin.math.*
import kotlinx.coroutines.*

@Composable
fun Launcher(h: AndroidHub, widgets: WidgetHostManager) {
    val ctx = widgets.activity
    val p = h.prefs
    val view = LocalView.current
    val power = remember { ctx.getSystemService(PowerManager::class.java) }
    var saver by remember { mutableStateOf(power.isPowerSaveMode) }
    var hot by remember {
        mutableStateOf(power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE)
    }
    DisposableEffect(power) {
        val heat =
            PowerManager.OnThermalStatusChangedListener {
                hot = it >= PowerManager.THERMAL_STATUS_MODERATE
            }
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    saver = power.isPowerSaveMode
                }
            }
        power.addThermalStatusListener(heat)
        androidx.core.content.ContextCompat.registerReceiver(
            ctx,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            power.removeThermalStatusListener(heat)
            ctx.unregisterReceiver(receiver)
        }
    }
    val width = LocalConfiguration.current.screenWidthDp
    var hinge by remember { mutableStateOf<FoldingFeature?>(null) }
    LaunchedEffect(ctx) {
        WindowInfoTracker.getOrCreate(ctx).windowLayoutInfo(ctx).collect { info ->
            hinge = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
        }
    }
    LaunchedEffect(width, hinge) {
        val wide = width >= 600 || hinge?.state == FoldingFeature.State.FLAT
        if (p.wide != wide) {
            p.wide = wide
            h.page = h.defaultPage()
            if (h.loaded) h.reload()
        }
    }
    val style = p.num("style", 0, 0..4)
    val uri = p.str("photo")
    var picture by remember { mutableStateOf<Pair<ImageBitmap, Boolean>?>(null) }
    LaunchedEffect(style, uri) {
        picture =
            withContext(Dispatchers.Default) {
                val image =
                    if (style == 4)
                        runCatching {
                                ImageDecoder.decodeBitmap(
                                    ImageDecoder.createSource(ctx.contentResolver, Uri.parse(uri))
                                ) { decoder, info, _ ->
                                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                                    decoder.setTargetSampleSize(
                                        max(1, max(info.size.width, info.size.height) / 1800)
                                    )
                                }
                            }
                            .getOrNull()
                    else null
                val bmp = image ?: Landscape.paint(if (style == 4) 0 else style)
                val avg = android.graphics.Bitmap.createScaledBitmap(bmp, 1, 1, true).getPixel(0, 0)
                bmp.asImageBitmap() to AetherWire.palette(avg).getBoolean("light")
            }
    }
    var hour by remember { mutableIntStateOf(java.time.LocalTime.now().hour) }
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(60000)
            hour = java.time.LocalTime.now().hour
        }
    }
    val orientation = p.str("orientation", "Auto")
    LaunchedEffect(orientation) {
        ctx.requestedOrientation =
            when (orientation) {
                "Portrait" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                "Locked portrait" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                "Landscape" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
    }
    val fontUri = p.str("fontUri")
    var customFont by remember(fontUri) { mutableStateOf<FontFamily?>(null) }
    LaunchedEffect(fontUri) {
        customFont =
            if (fontUri.isEmpty()) null
            else
                withContext(Dispatchers.IO) {
                    runCatching {
                            ctx.contentResolver.openFileDescriptor(Uri.parse(fontUri), "r")?.use {
                                FontFamily(
                                    requireNotNull(
                                        android.graphics.Typeface.Builder(it.fileDescriptor).build()
                                    )
                                )
                            }
                        }
                        .getOrNull()
                }
    }
    val light =
        when (p.str("ink", "Dark")) {
            "Scheduled" ->
                !withinHours(hour, p.num("nightStart", 20, 0..23), p.num("nightEnd", 7, 0..23))
            "Light" -> true
            "System" -> !isSystemInDarkTheme()
            "Adaptive" -> picture?.second == true
            else -> false
        }
    val black = p.str("ink") == "Black"
    val baseInk =
        Ink(
            light,
            if (light) Color(0xff0b625c)
            else if (style == 2) Color(0xffffcca3) else Color(0xffa2f2dc),
        )
    val ink =
        if (p.str("accent", "Auto") == "Auto") baseInk
        else baseInk.copy(accent = paletteColor(p.str("accent"), baseInk))
    val level =
        if (!ValueAnimator.areAnimatorsEnabled()) 0
        else min(if (saver || hot) 1 else 3, p.num("motion", 2, 0..3))
    val hide = p.yes("hideStatus")
    LaunchedEffect(light, hide) {
        WindowCompat.getInsetsController(ctx.window, view).apply {
            isAppearanceLightNavigationBars = light
            isAppearanceLightStatusBars = light
            if (hide) hide(WindowInsetsCompat.Type.statusBars())
            else show(WindowInsetsCompat.Type.statusBars())
        }
    }
    BackHandler(true) {
        if (h.dockRevealed) h.dockRevealed = false
        else if (h.route == "Home") h.go("Home") else h.back()
    }
    var screen by remember { mutableStateOf(IntSize.Zero) }
    val o =
        Optics(
            if (black) null else picture?.first,
            screen,
            p.num("glass", 0, 0..4),
            p.num("blur", 14, 0..36),
            p.num("bend", 7, 0..18),
            p.num("fringe", 2, 0..10),
            p.num("glint", 24, 0..64),
            saver || hot || black,
            if (h.mode == "Flow") 0f
            else
                when (p.str("scrollWall")) {
                    "On" -> (.5f - h.pageProgress) * screen.width * .12f
                    "Reverse" -> (h.pageProgress - .5f) * screen.width * .12f
                    "Parallax" -> (.5f - h.pageProgress) * screen.width * .26f
                    else -> 0f
                },
        )
    val dim = p.num("dim", 26, 0..80) * .01f
    CompositionLocalProvider(
        LocalHub provides h,
        LocalWidget provides { token, modifier -> widgets.Live(token, modifier) },
        LocalTypeface provides customFont,
        LocalInk provides ink,
        LocalOptics provides o,
        LocalMotion provides level,
    ) {
        Box(
            Modifier.fillMaxSize()
                .onSizeChanged { screen = it }
                .background(if (black) Color.Black else ink.base)
        ) {
            if (!black)
                Canvas(Modifier.matchParentSize()) {
                    wallpaper(o)
                    drawRect(
                        Brush.verticalGradient(
                            if (light)
                                listOf(ink.base.copy(max(.58f, dim)), ink.base.copy(max(.64f, dim)))
                            else
                                listOf(
                                    Color.Black.copy(dim * .6f),
                                    Color.Black.copy(dim + .04f),
                                    Color.Black.copy(dim + .17f),
                                    Color.Black.copy(dim),
                                )
                        )
                    )
                    if (p.yes("vignette"))
                        drawRect(
                            Brush.radialGradient(
                                listOf(Color.Transparent, Color.Black.copy(.42f)),
                                radius = size.maxDimension * .64f,
                            )
                        )
                    if (!light)
                        drawRect(
                            Brush.horizontalGradient(listOf(ink.base.copy(.36f), Color.Transparent))
                        )
                }
            SakugaVfxCanvas(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
            ) {
                @Composable
                fun Rail() {
                    val side = p.str("rail", "Right")
                    if (side in listOf("Left", "Both"))
                        EdgeRail(true, Modifier.fillMaxSize().padding(top = 84.dp, bottom = 84.dp))
                    if (side in listOf("Right", "Both"))
                        EdgeRail(false, Modifier.fillMaxSize().padding(top = 84.dp, bottom = 84.dp))
                }
                if (h.loaded) {
                    if (h.route == "Home") {
                        Box(Modifier.fillMaxSize().homeGestures(h)) {
                            // A mode change replaces the pager, dock and list as a unit.
                            key(p.wide, h.mode) {
                                Workspace(
                                    flow = {
                                        FlowHome(
                                            { widgets.Stack() },
                                            { Preview(it) },
                                            { FolderRow(it) },
                                        )
                                    },
                                    stack = { widgets.Stack() },
                                    rail = { Rail() },
                                )
                            }
                        }
                        if (h.pull > 0f)
                            Box(
                                Modifier.fillMaxSize()
                                    .graphicsLayer { translationY = size.height * (1f - h.pull) }
                                    .padding(8.dp)
                            ) {
                                Glass(Modifier.fillMaxSize(), 30, true) {
                                    Column(Modifier.padding(20.dp)) {
                                        Type("Apps", 28, weight = FontWeight.SemiBold)
                                        AppRows(h.visible.take(12), 4)
                                    }
                                }
                            }
                    } else {
                        Box(Modifier.fillMaxSize().padding(8.dp)) {
                            key(h.route) { Overlay(h, widgets) { Rail() } }
                        }
                    }
                } else
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Type("AetherFlow", 36, family = DesignTokens.serif)
                    }
                if (p.yes("fps")) FrameMeter()
            }
        }
    }
}

@Composable
private fun Overlay(h: AndroidHub, widgets: WidgetHostManager, rail: @Composable () -> Unit) {
    val p = h.prefs
    val motion = LocalMotion.current
    val entrance = remember {
        androidx.compose.animation.core.Animatable(if (motion > 0) .95f else 1f)
    }
    LaunchedEffect(Unit) { entrance.animateTo(1f, spring(.72f, 630f)) }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            scaleX = entrance.value
            scaleY = scaleX
        }
    ) {
        when (val route = h.route) {
            "Assign action" -> Assignment()
            "Recents" ->
                Sheet("Recent launches") {
                    val apps =
                        h.visible
                            .filter { p.str("last." + it.id).isNotBlank() }
                            .sortedByDescending { p.str("last." + it.id).toLongOrNull() ?: 0L }
                    if (apps.isEmpty()) Type("No recent launches yet")
                    apps.take(24).forEach { AppLine(it) }
                }
            "Notifications" -> Wellbeing()
            "Focus members" -> Picker("focus." + h.controlId, h.controlId)
            "Icon library" -> IconShelf()
            "News" -> News()
            "Apps" -> Drawer(rail)
            "Choose widget" -> widgets.Providers()
            "Edit app",
            "Shortcuts" -> EditApp()
            "Search" -> Search()
            "Folder" -> Folder()
            "Groups" -> Groups()
            "Favorites" -> Picker("favorites", route)
            "Dock" -> Picker("dock", route)
            "Group members" -> Picker("members." + h.group, h.group)
            "Distracting apps" -> Picker("distract", route)
            "Digest apps" -> Picker("digest", route)
            "Summary",
            "Wellbeing",
            "Pause" -> Wellbeing()
            "Hidden apps" ->
                Sheet(route) {
                    if (h.unlocked) {
                        val hidden = h.apps.filter { it.id in h.hidden }
                        if (hidden.isEmpty()) Type("No hidden apps")
                        hidden.forEach { e ->
                            Option(h.label(e), "Show in Apps") { p.toggle("hidden", e.id) }
                        }
                    }
                }
            "Cards" -> Cards({ ClockHeader(true) }, { Player() })
            "Arcade" -> Arcade()
            else -> Settings(transitions) { widgets.remove(it) }
        }
    }
}

private fun Modifier.homeGestures(h: Hub) =
    pointerInput(h) {
            detectTapGestures(
                onLongPress = { h.go("Quick layout") },
                onDoubleTap = { h.action(h.prefs.str("double", "Quick layout")) },
            )
        }
        .pointerInput(h) {
            var previous = 0L
            var last = Offset.Zero
            awaitEachGesture {
                val start = awaitFirstDown(false, PointerEventPass.Initial)
                val twice =
                    start.uptimeMillis - previous in
                        40L..viewConfiguration.doubleTapTimeoutMillis &&
                        (start.position - last).getDistance() < 48.dp.toPx()
                var pan = Offset.Zero
                var turn = 0f
                var scale = 1f
                var multi = false
                var offset = Offset.Zero
                var used = false
                var time = 0L
                val edge = start.position.x !in 32.dp.toPx()..(size.width - 32.dp.toPx())
                do {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == start.id } ?: ev.changes.first()
                    time = c.uptimeMillis - start.uptimeMillis
                    if (ev.changes.size >= 2) {
                        multi = true
                        turn += ev.calculateRotation()
                        scale *= ev.calculateZoom()
                        pan += ev.calculatePan()
                        if (
                            abs(turn) > 10 ||
                                abs(scale - 1) > .1f ||
                                pan.getDistance() > viewConfiguration.touchSlop
                        )
                            ev.changes.forEach { it.consume() }
                    }
                    if (!multi) offset = c.position - start.position
                    if (!multi && twice && abs(offset.y) > 24.dp.toPx()) c.consume()
                    val final = awaitPointerEvent(PointerEventPass.Final)
                    if (
                        c.pressed &&
                            offset.getDistance() > viewConfiguration.touchSlop &&
                            final.changes.any { it.isConsumed }
                    )
                        used = true
                    if (
                        !used &&
                            !multi &&
                            !edge &&
                            !twice &&
                            offset.y < -24.dp.toPx() &&
                            abs(offset.x) < abs(offset.y) * .6f &&
                            h.prefs.str("up", "Apps") == "Apps"
                    )
                        h.pull = (-offset.y / size.height).coerceIn(0f, 1f)
                } while (ev.changes.any { it.pressed })
                val pull = h.pull
                h.pull = 0f
                val p = h.prefs
                if (h.route == "Home" && time < 1000) {
                    val target =
                        when {
                            multi && abs(turn) > 30 ->
                                if (turn > 0) p.str("rotateCW", "Theme Studio")
                                else p.str("rotateCCW", "Quick layout")
                            multi && scale < .72f -> p.str("pinchIn", "Quick layout")
                            multi && scale > 1.34f -> p.str("pinchOut", "Apps")
                            multi && abs(pan.y) > 52.dp.toPx() ->
                                if (pan.y < 0) p.str("twoUp", "Settings")
                                else p.str("twoDown", "Summary")
                            multi || edge -> "None"
                            twice && abs(offset.y) > 54.dp.toPx() ->
                                if (offset.y < 0) p.str("doubleUp", "Apps")
                                else p.str("doubleDown", "Cards")
                            used -> "None"
                            (abs(offset.y) > 82.dp.toPx() || pull > .25f) &&
                                abs(offset.y) > abs(offset.x) * 1.4f ->
                                if (offset.y < 0) p.str("up", "Apps") else p.str("down", "Search")
                            offset.x > 104.dp.toPx() &&
                                abs(offset.y) < 46.dp.toPx() &&
                                h.page == 0 -> p.str("leftFeed", "Cards")
                            else -> "None"
                        }
                    if (target != "None") h.action(target)
                }
                previous =
                    if (!multi && offset.getDistance() < viewConfiguration.touchSlop && time < 260)
                        start.uptimeMillis + time
                    else 0
                last = start.position
            }
        }

@Composable
private fun FrameMeter() {
    var label by remember { mutableStateOf("Measuring…") }
    LaunchedEffect(Unit) {
        var start = withFrameNanos { it }
        var frames = 0
        while (isActive) {
            val now = withFrameNanos { it }
            frames++
            if (now - start >= 500000000L) {
                val ms = (now - start) / 1e6 / frames
                label =
                    java.lang.String.format(
                        java.util.Locale.US,
                        "%.0f fps   %.1f ms",
                        1000 / ms,
                        ms,
                    )
                start = now
                frames = 0
            }
        }
    }
    Type(
        label,
        12,
        Color.White,
        Modifier.background(Color.Black.copy(.8f), CircleShape).padding(10.dp),
        family = DesignTokens.mono,
    )
}

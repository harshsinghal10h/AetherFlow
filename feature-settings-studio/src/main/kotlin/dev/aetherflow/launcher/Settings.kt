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

@Composable
fun SettingSlider(label: String, key: String, default: Int, range: IntRange) {
    val p = LocalHub.current.prefs
    val value = p.num(key, default, range)
    Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Type(label, 16, modifier = Modifier.weight(1f))
        Type(value.toString(), 15, LocalInk.current.accent, family = DesignTokens.mono)
    }
    Track((value - range.first).toFloat() / (range.last - range.first)) {
        p.set(key, range.first + (it * (range.last - range.first)).roundToInt())
    }
}

@Composable
private fun Choose(
    label: String,
    key: String,
    choices: String,
    default: String = choices.substringBefore("|"),
) {
    val p = LocalHub.current.prefs
    Section(label)
    Tabs(choices.split("|"), p.str(key, default)) { p.set(key, it) }
}

@Composable
private fun Flip(label: String, key: String, default: Boolean = false) {
    val p = LocalHub.current.prefs
    SwitchRow(label, p.yes(key, default)) { p.set(key, it) }
}

@Composable
private fun Mini() {
    val h = LocalHub.current
    val p = h.prefs
    val o = LocalOptics.current
    val items = h.resolve(p.list("favorites")).take(3)
    val ink = LocalInk.current
    Box(
        Modifier.padding(vertical = 8.dp)
            .fillMaxWidth()
            .height(170.dp)
            .clip(RoundedCornerShape(22.dp))
            .kinetic({ h.go("Home") })
    ) {
        o.image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.fillMaxSize().background(ink.base.copy(p.num("dim", 26, 0..80) * .01f)))
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            val now =
                android.text.format.DateFormat.getTimeFormat(LocalContext.current)
                    .format(java.util.Date())
            Type(
                now,
                42,
                family =
                    when (p.str("clock", "Editorial")) {
                        "Mono" -> DesignTokens.mono
                        "Editorial" -> DesignTokens.serif
                        else -> DesignTokens.sans
                    },
            )
            if (h.route == "Desktop") {
                val c = p.num("cols", 5, 3..12)
                val r = p.num("rows", 6, 4..12)
                Canvas(Modifier.fillMaxWidth().height(96.dp)) {
                    for (x in 0 until c) for (y in 0 until r) drawCircle(
                        ink.text.copy(.82f),
                        2.dp.toPx(),
                        Offset((x + .5f) * size.width / c, (y + .5f) * size.height / r),
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
                Glass(Modifier.height(60.dp).fillMaxWidth(), 25) {
                    Row(
                        Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items.forEach { AppGlyph(it, p.num("icon", 42, 28..52), false) }
                        Mark(Icons.Default.Search, "Search")
                    }
                }
            }
        }
    }
}

@Composable
fun Settings(transitions: List<String>, removeWidget: (String) -> Unit) {
    val h = LocalHub.current
    val p = h.prefs
    val route = h.route
    val ink = LocalInk.current
    var password by remember { mutableStateOf("") }
    var city by remember { mutableStateOf(p.str("city")) }
    val modes = listOf("Flow", "Canvas", "Hybrid")
    Sheet(route) {
        if (route in listOf("Settings", "Quick layout")) {
            Section(if (p.wide) "Wide screen" else "Home layout")
            Tabs(modes, h.mode) { h.action(it) }
        }
        if (route in listOf("Desktop", "Theme Studio", "Glass", "Quick layout")) Mini()
        when (route) {
            "Quick layout" -> {
                Option("Widgets") { h.go("Widgets") }
                Option("Add page") { h.action("Add page") }
                Option(if (h.dragFavorites) "Finish reordering" else "Reorder favorites") {
                    h.dragFavorites = !h.dragFavorites
                    h.go("Home")
                }
                Option("Today", "Calendar, notes and notifications") { h.go("Cards") }
                Option("Favorites") { h.go("Favorites") }
                Option("Theme Studio") { h.go("Theme Studio") }
                Option("Settings") { h.go("Settings") }
            }
            "Settings" -> {
                Option("Set default launcher") { h.action("Default launcher") }
                Section("Home")
                listOf(
                        "Favorites",
                        "Desktop",
                        "Search bar",
                        "Badges",
                        "Appearance",
                        "Drawer",
                        "Feed",
                        "Groups",
                        "Widgets",
                        "Theme Studio",
                        "Gestures",
                    )
                    .forEach { Option(it) { h.go(it) } }
                Section("Personal")
                listOf("Weather", "Wellbeing", "Permissions", "Hidden apps").forEach {
                    Option(it) { h.action(it) }
                }
                Section("System")
                listOf("Backup", "Labs", "Android settings").forEach { Option(it) { h.action(it) } }
            }
            "Desktop" -> {
                SettingSlider("Columns", "cols", 5, 3..12)
                SettingSlider("Rows", "rows", 6, 4..12)
                SettingSlider("Pages", "pages", 3, 1..15)
                if (p.num("pages", 3) > 1) {
                    Section("Home page")
                    Tabs(
                        (1..p.num("pages", 3, 1..15)).map { it.toString() },
                        (p.num("default", 0) + 1).toString(),
                    ) {
                        p.set("default", it.toInt() - 1)
                    }
                }
                SettingSlider("Side padding", "padding", 12, 0..40)
                SettingSlider("Vertical padding", "paddingY", 12, 0..40)
                SettingSlider("Desktop icons", "gridIcon", 44, 20..96)
                Option("Search bar") { h.go("Search bar") }
                Flip("Add new apps", "autoAdd")
                Flip("Drop icons to create folders", "dropGroup")
                Choose("Wallpaper scrolling", "scrollWall", "Off|On|Reverse|Parallax")
                Choose("Page markers", "indicatorStyle", "Pill|Dots|Line|Progress")
                Choose("Marker color", "indicatorColor", "Accent|White|Black|Coral|Blue|Gold")
                Choose("Page effect", "transition", transitions.joinToString("|"))
                Flip("Loop pages", "loop")
                Flip("Page indicator", "indicator", true)
                Flip("Half-cell positioning", "half", true)
                Flip("Allow overlap", "overlap")
                Flip("Show names", "gridLabels", true)
                Flip("Lock desktop", "locked")
                Flip("Alphabet on grid", "gridRail")
                Section("Dock")
                Flip("Show dock", "dockOn", true)
                Flip("Show on Hybrid’s first page", "hybridDock")
                Flip("Dock labels", "dockLabels")
                SettingSlider("Dock pages", "dockPages", 1, 1..5)
                SettingSlider("Icons per page", "capacity", 5, 1..12)
                Flip("Loop dock pages", "dockLoop")
                Flip("Reveal dock from bottom edge", "dockOverlay")
                Choose("Background", "dockStyle", "Pill|Bar|Rectangle|Arc")
                Choose("Color", "dockColor", "Accent|White|Black|Coral|Blue|Gold")
                SettingSlider("Opacity", "dockAlpha", 0, 0..100)
                SettingSlider("Dock icons", "dockIcon", 44, 20..86)
                SettingSlider("Dock height", "dockHeight", 68, 52..112)
                SettingSlider("Side margins", "dockMargin", 18, 0..44)
                SettingSlider("Side padding", "dockX", 8, 0..32)
                SettingSlider("Vertical padding", "dockY", 4, 0..20)
                Option("Choose dock apps") { h.go("Dock") }
            }
            "Drawer" -> {
                Choose("Layout", "drawer", "Wave|Grid|Pages|List")
                SettingSlider("Columns", "drawerCols", 4, 3..12)
                SettingSlider("Rows per page", "drawerRows", 5, 3..12)
                Flip("Frequent row in scrolling views", "frequent", true)
                SettingSlider("Icon size", "drawerIcon", 44, 20..86)
                SettingSlider("Side padding", "drawerPadding", 16, 0..36)
                Flip("Keep grouped apps in All", "keepMain", true)
                Flip("Folders in All", "drawerFolders")
                Flip("Use right swipe for tabs instead of shortcuts", "tabRight")
                Flip("Tabs at bottom", "bottomTabs")
                Flip("Search at bottom", "bottomSearch")
                Flip("Open keyboard", "drawerKeyboard")
                Flip("Remember scroll position", "drawerMemory")
                Flip("Floating card", "drawerCard")
                Flip("Alphabet in every layout", "drawerRail")
                if (!p.yes("drawerRail") && p.str("drawer", "Wave") in listOf("List", "Grid"))
                    Flip("Fast scrollbar with letter preview", "drawerThumb")
                Choose("Background", "drawerBg", "Glass|Frost|AMOLED|Custom")
                if (p.str("drawerBg") == "Custom") {
                    Choose("Tint", "drawerColor", "Accent|Black|White|Coral|Blue|Gold")
                    SettingSlider("Opacity", "drawerAlpha", 30, 0..100)
                }
                Choose("Search engine", "engine", "!ddg|!g|!yt|!w|!gh")
                Option("Groups and tabs") { h.go("Groups") }
                Option("Hidden apps") { h.action("Hidden apps") }
            }
            "Theme Studio" -> {
                Section("Wallpaper")
                val styles = listOf("Dusk", "Tide", "Clay", "Dawn", "Photo")
                Tabs(styles, styles[p.num("style", 0, 0..4)]) {
                    if (it == "Photo") h.document("Photo", "")
                    else p.set("style", styles.indexOf(it))
                }
                Choose("Appearance", "ink", "Dark|Light|Black|System|Adaptive|Scheduled")
                if (p.str("ink") == "Scheduled") {
                    SettingSlider("Night begins", "nightStart", 20, 0..23)
                    SettingSlider("Day begins", "nightEnd", 7, 0..23)
                }
                Flip("Darken edges", "vignette")
                Choose("Accent", "accent", "Auto|Blue|Coral|Gold")
                Option("Saved themes") { h.go("Saved themes") }
                Option("Fonts and display") { h.go("Appearance") }
                SettingSlider("Tint", "dim", 26, 0..80)
                Option("Liquid Glass") { h.go("Glass") }
                Choose(
                    "Clock",
                    "clock",
                    "Editorial|Sans|Bold|Mono|Stacked|Analog|Accent|Pill|Spaced|Hours|Custom",
                )
                SettingSlider("Clock size", "clockSize", 80, 46..108)
                Choose(
                    "Icons",
                    "icons",
                    "Original|Glass|Mono|Letters|Paper|Outline|Adaptive|Watercolor|Sticker|Dots",
                )
                Choose(
                    "Shape",
                    "shape",
                    "Round|Circle|Square|Drop|Original|Superellipse|Flower|Pebble",
                )
                if (p.str("shape") == "Superellipse")
                    SettingSlider("Corner rounding", "curvature", 36, 10..50)
                if (h.packs.isNotEmpty()) {
                    Section("Icon pack")
                    Option("System icons") {
                        p.set("pack", "")
                        h.action("Reload")
                    }
                    h.packs.forEach { (id, name) ->
                        Option(name, if (p.str("pack") == id) "Applied" else "") {
                            p.set("pack", id)
                            h.action("Reload")
                        }
                    }
                }
                SettingSlider("Icon size", "icon", 42, 28..66)
                Option("Badges") { h.go("Badges") }
                Flip("Suggested apps", "suggestions")
                Flip("Drag handles", "handles")
                Choose("Alphabet visibility", "railMode", "Always|Auto|Hidden")
                Section("Flow")
                Flip("Show app names", "labels", true)
                SettingSlider("Name size", "text", 20, 14..28)
                SettingSlider("Top spacing", "offset", 46, 4..180)
                Choose("Alignment", "alignment", "Left|Center|Right")
                Choose("Alphabet edge", "rail", "Right|Left|Both|Off")
                Section("Motion")
                val levels = listOf("Reduced", "Zen", "Balanced", "Full")
                Tabs(levels, levels[p.num("motion", 2, 0..3)]) {
                    p.set("motion", levels.indexOf(it))
                }
                Section("Theme files")
                Option("Save theme", "Photo files stay on this device.") {
                    h.document("Save theme", "")
                }
                Option("Load theme") { h.document("Load theme", "") }
            }
            "Glass" -> {
                val presets = listOf("Crystal", "Frost", "Smoke", "Prism", "Eco")
                Tabs(presets, presets[p.num("glass", 0, 0..4)]) {
                    val i = presets.indexOf(it)
                    p.set("glass", i)
                    p.set("blur", listOf(14, 28, 18, 12, 0)[i])
                    p.set("fringe", if (i == 3) 8 else 2)
                }
                if (
                    !LocalOptics.current.saver &&
                        p.num("glass", 0) != 4 &&
                        android.os.Build.VERSION.SDK_INT >= 31
                ) {
                    SettingSlider("Blur", "blur", 14, 0..36)
                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                        SettingSlider("Refraction", "bend", 7, 0..18)
                        SettingSlider("Color separation", "fringe", 2, 0..10)
                        SettingSlider("Rim light", "glint", 24, 0..64)
                    }
                } else Type("Low-power glass uses a stronger tint.", 15, lines = 3)
            }
            "Widgets" -> {
                Flip("Show media player", "player", true)
                Option("Media access", "Enable notification access to control active sessions.") {
                    h.action("Notification access")
                }
                SwitchRow("Calendar agenda", p.yes("agenda")) {
                    if (it) h.action("Calendar access")
                    else {
                        p.set("agenda", false)
                        h.action("Refresh")
                    }
                }
                Section("Widget stack")
                val ids = p.list("widgets")
                ids.forEachIndexed { i, id ->
                    Option(
                        "Widget " + (i + 1) + " · " + p.str("host.$id", "Stack"),
                        p.str("provider.$id").substringBefore("/"),
                    ) {
                        h.controlId = id
                        h.go("Widget placement")
                    }
                }
                if (ids.size < 8) Option("Add widget") { h.action("Add widget") }
                SettingSlider("Stack height", "widgetHeight", 164, 80..340)
                Flip("Rotate the stack", "rotateStack")
                if (p.yes("rotateStack"))
                    SettingSlider("Seconds between widgets", "rotateSeconds", 30, 10..120)
                Flip("Widget padding", "widgetPadding", true)
            }
            "Weather" -> {
                Type(
                    "Open-Meteo receives the city you enter. Clear the city to stop forecasts.",
                    15,
                    ink.muted,
                    lines = 4,
                )
                Field(city, "City", Modifier.padding(vertical = 12.dp)) { city = it }
                Flip("Fahrenheit", "fahrenheit")
                Action("Update forecast") {
                    p.set("city", city.trim())
                    h.action("Refresh")
                }
                if (h.forecast.isNotBlank()) {
                    Section(h.weather.ifBlank { "Weather" })
                    Type(h.forecast, 16, lines = 24, family = DesignTokens.mono)
                }
            }
            "Permissions" -> {
                Option(
                    "Notification access",
                    "For media playback, replies and app badges. Notifications stay on this device.",
                ) {
                    h.action("Notification access")
                }
                SwitchRow("Search contacts on this device", p.yes("contacts")) {
                    if (it) h.action("Contacts access") else p.set("contacts", false)
                }
                Type(
                    "Names and phone numbers are read only when you search. They stay on this device.",
                    15,
                    ink.muted,
                    lines = 4,
                )
                Flip("Show notification text on Flow", "previews")
                Option("Usage access", "For daily reminders and screen time.") {
                    h.action("Usage access")
                }
                Option("Widgets and calendar") { h.go("Widgets") }
                Option(
                    "Screen lock",
                    "Optional for locking the screen. AetherFlow cannot read your screen.",
                ) {
                    h.action("Accessibility")
                }
            }
            "Gestures" -> {
                Flip("Quick action button", "orb", true)
                Choose("Button location", "orbSide", "Right|Left")
                Section("Quick action")
                Binding("Tap", "tap", "Quick layout")
                Binding("Long press", "orbHold", "Theme Studio")
                Binding("Swipe up", "orbUp", "Apps")
                Binding("Swipe left", "orbLeft", "Search")
                Binding("Swipe right", "orbRight", "Cards")
                Section("Home")
                Binding("Home button", "homeTap", "Home")
                Binding("Swipe up", "up", "Apps")
                Binding("Pull down", "down", "Search")
                Binding("Double tap", "double", "Quick layout")
                Binding("Double tap and swipe up", "doubleUp", "Apps")
                Binding("Double tap and swipe down", "doubleDown", "Cards")
                Type(
                    "Flashlight asks for camera access when used. Do not disturb needs Android policy access. Quick settings opens Android’s network controls. Recent launches and notifications are shown in AetherFlow.",
                    14,
                    ink.muted,
                    lines = 8,
                )
                Section("Two fingers")
                Binding("Swipe up", "twoUp", "Settings")
                Binding("Swipe down", "twoDown", "Summary")
                Binding("Pinch in", "pinchIn", "Quick layout")
                Binding("Pinch out", "pinchOut", "Apps")
                Binding("Rotate clockwise", "rotateCW", "Theme Studio")
                Binding("Rotate counterclockwise", "rotateCCW", "Quick layout")
                Option(
                    "Accessibility controls",
                    "Only used to lock your screen. AetherFlow cannot read your screen.",
                ) {
                    h.action("Accessibility")
                }
            }
            "Folder options" -> {
                val name = h.group
                val id = "folder:$name"
                Section(name)
                Choose(
                    "Preview",
                    "preview.$name",
                    "Grid|Nine|Stack|Fan|Line|Ring|Radial|Cover",
                    p.str("preview", "Grid"),
                )
                Section("Custom cover")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FolderIcon(name, 54)
                    Spacer(Modifier.width(12.dp))
                    Field(p.str("coverText.$name"), "Emoji or initials", Modifier.weight(1f)) {
                        p.set(
                            "coverText.$name",
                            it.substring(
                                0,
                                it.offsetByCodePoints(0, minOf(8, it.codePointCount(0, it.length))),
                            ),
                        )
                    }
                }
                Option("Choose cover photo", "A photo takes priority over initials and previews.") {
                    h.document("Icon:" + id, "")
                }
                if (p.str("photoIcon.$id").isNotBlank()) {
                    CropEditor(id)
                    Option("Remove cover photo") { p.set("photoIcon.$id", "") }
                }
                Binding("Swipe up", "swipeUp.$id", "Open folder")
                Binding("Swipe down", "swipeDown.$id")
                Binding("Swipe right", "right.$id", "Open folder")
                Section("Contact number")
                Field(p.str("phone.$name"), "Dial or message") {
                    p.set("phone.$name", it.filter { c -> c.isDigit() || c == '+' }.take(24))
                }
                SwitchRow("Show in dock", id in p.list("dock")) { p.toggle("dock", id) }
                Section("Place on desktop")
                Tabs(
                    (1..p.num("pages", 3, 1..15)).map { it.toString() },
                    if (id in p.list("desk")) ((h.position(id)?.page ?: 0) + 1).toString() else "",
                ) {
                    h.place(id, Position(it.toInt() - 1, 0, 0))
                }
                if (id in p.list("desk") && !p.yes("locked"))
                    Option("Remove from desktop") { p.toggle("desk", id) }
                Option("Add a widget", "Choose a widget, then set its location to this folder.") {
                    h.go("Widgets")
                }
            }
            "Folder style" -> {
                Choose("Preview", "preview", "Grid|Nine|Stack|Fan|Line|Ring|Radial|Cover")
                Choose("Background", "folderShape", "Round|Square|Circle|Platform|Clear")
                Choose("Color", "folderColor", "Text|Accent|Gold|Blue|Coral")
                SettingSlider("Opacity", "folderAlpha", 15, 0..100)
                SettingSlider("Columns", "folderCols", 3, 2..6)
                SettingSlider("Rows per page", "folderRows", 3, 1..6)
                SettingSlider("Icon size", "folderIcon", 44, 20..80)
                Flip("Close on launch", "autoClose", true)
                Flip("Create folders by dropping icons", "dropGroup")
            }
            "Feed" -> {
                Choose("Swipe right from Home", "leftFeed", "Cards|News|None")
                Option("RSS and Atom") { h.go("News") }
                Flip("Date and weather", "cardHeader", true)
                Flip("Player", "cardPlayer", true)
                Flip("Frequent apps", "cardFrequent", true)
                Flip("Screen time", "cardUsage", true)
                Flip("Quick note", "cardNote", true)
                Section("Recent files")
                Type(
                    "Select a folder for each card. Some phones require a subfolder of Downloads. Only your selected folders are read.",
                    15,
                    ink.muted,
                    lines = 5,
                )
                listOf("Screenshots", "Downloads").forEach { label ->
                    val key = "tree." + label
                    Option(label, "Choose folder") { h.document(key, "") }
                    if (p.str(key).isNotBlank())
                        Option("Disconnect " + label) { h.action("forget:" + key) }
                }
            }
            "Search bar" -> {
                Choose("Placement", "bar", "Above dock|Top|Bottom|Inside dock|None")
                Choose("Shape", "barStyle", "Pill|Round|Square")
                Choose("Tint", "barColor", "Accent|Black|White|Blue|Coral|Gold")
                SettingSlider("Opacity", "barAlpha", 0, 0..100)
                Binding("Left button", "barLeft", "Apps")
                Binding("Right button", "barRight", "Settings")
            }
            "Saved themes" -> {
                var n by remember { mutableStateOf("") }
                Field(n, "Theme name") { n = it.take(28) }
                Action("Save current theme") {
                    if (n.isNotBlank()) {
                        p.saveTheme(n.trim())
                        n = ""
                    } else h.message("Name this theme first.")
                }
                p.list("themes").forEach { title ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Option(title, "Apply") {
                                p.useTheme(title)
                                h.action("Reload")
                                h.back()
                            }
                        }
                        Action("Delete") {
                            p.toggle("themes", title)
                            p.set("theme.$title", "")
                        }
                    }
                }
            }
            "Badges" -> {
                Choose("Type", "badges", "Count|Dot|Avatar|Off")
                Choose("Position", "badgeCorner", "Top right|Top left|Bottom right|Bottom left")
                Choose("Color", "badgeColor", "Accent|Icon|White|Black|Coral|Blue|Gold")
                SettingSlider("Size", "badgeSize", 16, 10..26)
                SettingSlider("Border", "badgeBorder", 1, 0..4)
                Flip("Translucent fill", "badgeGlass")
                Flip("Inline previews", "previews")
                Flip("Hide silent notifications", "hideSilent")
                Flip("Hide ongoing notifications", "hideOngoing", true)
                Option("Notification access") { h.action("Notification access") }
            }
            "Appearance" -> {
                Choose("Label font", "fontFamily", "Sans|Serif|Mono|Custom")
                Option("Import font", "Choose a TTF or OTF file for Custom.") {
                    h.document("Font", "")
                }
                Flip("Bold labels", "labelWeight")
                Flip("Two lines", "labelLines")
                Flip("Text shadow", "labelShadow")
                Choose("Label color", "labelColor", "Text|Accent|White|Black|Blue|Gold|Coral")
                SettingSlider("Label size", "labelSize", 12, 9..18)
                Choose("Orientation", "orientation", "Auto|Portrait|Locked portrait|Landscape")
                Choose("App animation", "launchFx", "System|Zoom|Slide|Reveal")
                Flip("Hide status bar", "hideStatus")
            }
            "Widget placement" -> {
                val id = h.controlId
                val key = "widget:$id"
                val host = p.str("host.$id", "Stack")
                val targets =
                    listOf("Stack", "Desktop", "Dock") + p.list("groups").map { "Folder:" + it }
                Section("Show in")
                Type(
                    "On the desktop, drag the top left handle to move and the bottom right handle to resize.",
                    15,
                    ink.muted,
                    lines = 4,
                )
                targets.forEach { target ->
                    Option(
                        target.replace("Folder:", "Folder · "),
                        if (target == host) "Selected" else "",
                    ) {
                        if (p.yes("locked") && (target == "Desktop" || host == "Desktop"))
                            h.message("Unlock the desktop first.")
                        else if (target == "Desktop") h.place(key, Position(h.page, 0, 0, 6, 4))
                        else {
                            if (target == "Dock")
                                p.list("widgets")
                                    .filter { p.str("host.$it") == "Dock" }
                                    .forEach { p.set("host.$it", "Stack") }
                            if (key in p.list("desk")) p.toggle("desk", key)
                            p.set("host.$id", target)
                        }
                    }
                }
                if (host == "Desktop") {
                    Flip("Bring to front", "front.$id")
                    Section("Move to page")
                    val current = h.position(key) ?: Position(0, 0, 0, 6, 4)
                    Tabs(
                        (1..p.num("pages", 3, 1..15)).map { it.toString() },
                        (current.page + 1).toString(),
                    ) {
                        h.place(key, current.copy(page = it.toInt() - 1))
                    }
                }
                Option("Move earlier in stack") { p.move("widgets", id, -1) }
                Option("Move later in stack") { p.move("widgets", id, 1) }
                Option("Remove widget") {
                    removeWidget(id)
                    h.back()
                }
            }
            "Backup" -> {
                Section("On this device")
                SwitchRow("Daily snapshots", p.yes("dailyBackup")) { h.action("Daily backups") }
                Option("Save snapshot", "Keep the latest five in private device storage.") {
                    h.action("Snapshot")
                }
                var confirm by remember { mutableStateOf("") }
                h.snapshots.forEach { file ->
                    val stamp =
                        java.text.DateFormat.getDateTimeInstance()
                            .format(java.util.Date(file.substringBefore(".").toLong()))
                    Option(
                        stamp,
                        if (file == confirm) "Tap again to replace the current layout"
                        else "Restore",
                    ) {
                        if (file == confirm) h.action("restore:" + file) else confirm = file
                    }
                }
                Section("Portable backup")
                Type(
                    "Save layout, groups, settings and notes. Enter a password for encryption. Leave it empty to save a plain backup. Live widget IDs, permissions, app usage, font files and photos stay on this device.",
                    16,
                    ink.muted,
                    lines = 10,
                )
                Field(password, "Optional password", Modifier.padding(vertical = 12.dp), true) {
                    password = it
                }
                Action("Save backup", primary = true) {
                    h.document("Backup", password)
                    password = ""
                }
                Option("Restore backup", "Replaces the current layout after validation.") {
                    h.document("Restore", password)
                    password = ""
                }
                Option(
                    "Import Nova backup",
                    "Merge recognized apps, dock positions and grid dimensions. Support varies by archive version.",
                ) {
                    h.document("Import Nova", "")
                }
            }
            "Labs" -> {
                Option(
                    "Export diagnostics",
                    "Android version, display size, app count and rendering tier. No app names or notes.",
                ) {
                    h.document("Diagnostics", "")
                }
                Flip("Frame rate display", "fps")
                Flip("Hide status bar", "hideStatus")
                Option("Rebuild app index") {
                    h.action("Reload")
                    h.message("Refreshing apps")
                }
                Option("Liquid Glass") { h.go("Glass") }
                Option("Catch the light") { h.go("Arcade") }
            }
        }
    }
}

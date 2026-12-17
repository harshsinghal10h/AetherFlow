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
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.focusRequester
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
fun Drawer(rail: @Composable () -> Unit) {
    val h = LocalHub.current
    val p = h.prefs
    var tab by remember { mutableStateOf(h.drawerTab) }
    LaunchedEffect(h.drawerTab) {
        if (h.drawerTab != "All") {
            tab = h.drawerTab
            h.drawerTab = "All"
        }
    }
    var q by remember { mutableStateOf("") }
    val keyboard = p.yes("drawerKeyboard")
    val request = remember { androidx.compose.ui.focus.FocusRequester() }
    val bottomTabs = p.yes("bottomTabs")
    val bottomSearch = p.yes("bottomSearch")
    val moved =
        if (p.yes("keepMain", true)) emptySet()
        else p.list("groups").flatMap { p.list("members." + it) }.toSet()
    val tabs =
        listOf("All") +
            h.profiles.map { if (it.privateSpace) "Private" else "Work" }.distinct() +
            p.list("groups")
    val all =
        when (tab) {
                "All" ->
                    h.visible.filter { it.id !in moved } +
                        if (p.yes("drawerFolders")) h.folders() else emptyList()
                "Work" -> h.visible.filter { it.work }
                "Private" -> h.privateApps
                else -> h.resolve(p.list("members." + tab))
            }
            .filter { h.label(it).contains(q, true) }
            .sortedBy { h.label(it).lowercase() }
    val style = p.str("drawer", "Wave")
    val cols = p.num("drawerCols", 4, 3..12)
    val rows = p.num("drawerRows", 5, 3..12)
    val memory = p.yes("drawerMemory") && tab != "Private"
    val list =
        key(tab) { rememberLazyListState(if (memory) p.num("scroll.$tab", 0, 0..9999) else 0) }
    DisposableEffect(list, tab, q) {
        val rememberTab = tab
        val save = memory && q.isEmpty()
        onDispose { if (save) p.set("scroll.$rememberTab", list.firstVisibleItemIndex) }
    }
    val frequent = h.ranked(cols, moved.toList())
    var jump by remember { mutableStateOf(h.jump) }
    LaunchedEffect(h.jump) {
        if (h.jump != "") {
            jump = h.jump
            h.jump = ""
            tab = "All"
        }
    }
    val flags = jump != ""
    val count = if (style in listOf("List", "Wave") || flags) 1 else cols
    val frequentShown =
        q.isEmpty() && p.yes("frequent", true) && frequent.isNotEmpty() && tab == "All"
    LaunchedEffect(jump, all, tab) {
        if (jump.isNotBlank()) {
            val where =
                all.indexOfFirst { e ->
                    val first = h.label(e).firstOrNull()?.uppercaseChar()
                    if (jump == "#") first == null || first !in 'A'..'Z'
                    else first?.toString() == jump
                }
            if (where >= 0) list.scrollToItem(where / count + if (frequentShown) 1 else 0)
            else h.message("No apps under $jump")
        } else if (!memory || q.isNotEmpty()) list.scrollToItem(0)
    }
    val margin = if (p.yes("drawerCard")) 12.dp else 0.dp
    val ink = LocalInk.current
    val color =
        when (p.str("drawerBg")) {
            "AMOLED" -> Color.Black
            "Frost" -> ink.base.copy(.5f)
            "Custom" ->
                paletteColor(p.str("drawerColor"), ink).copy(p.num("drawerAlpha", 30) * .01f)
            else -> Color.Transparent
        }
    val keyboardOn = keyboard && tab != "Private"
    LaunchedEffect(keyboardOn) { if (keyboardOn) request.requestFocus() }
    fun choose(new: String) {
        tab = new
        jump = ""
        q = ""
    }
    @Composable
    fun bar() {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Tool(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back") { h.back() }
            if (tab != "Private")
                Field(q, "Filter apps", Modifier.weight(1f).focusRequester(request)) {
                    q = it
                    jump = ""
                }
            else Type("Private", 22, modifier = Modifier.weight(1f))
            Tool(Icons.Default.Add, "Manage groups") { h.go("Groups") }
            Tool(Icons.Default.Search, "Search") { h.go("Search") }
        }
    }
    @Composable
    fun groupTabs() {
        if (tabs.size > 1) Tabs(tabs, tab) { choose(it) }
    }
    val swipe =
        if (style == "Pages" || tabs.size == 1) Modifier
        else
            Modifier.boundSwipe("None", "None", if (p.yes("tabRight")) "Prev" else "None", "Next") {
                val i = tabs.indexOf(tab) + (if (it == "Next") 1 else -1)
                tabs.getOrNull(i)?.let(::choose)
            }
    Glass(Modifier.fillMaxSize().padding(margin), 30, true) {
        Column(
            Modifier.fillMaxSize()
                .background(color)
                .then(swipe)
                .padding(horizontal = p.num("drawerPadding", 16, 0..36).dp, vertical = 12.dp)
        ) {
            if (!bottomSearch) bar()
            if (!bottomTabs) groupTabs()
            if (tab == "Work" || tab == "Private") {
                h.profiles
                    .filter { it.privateSpace == (tab == "Private") }
                    .forEach { profile ->
                        Option(
                            if (profile.privateSpace) {
                                if (profile.paused) "Unlock private space" else "Lock private space"
                            } else if (profile.paused) "Resume work apps" else "Pause work apps"
                        ) {
                            h.setPaused(profile, !profile.paused)
                        }
                    }
            }
            if (tab == "Private") {
                LazyColumn(Modifier.weight(1f)) {
                    items(all, key = { it.id }) { e ->
                        Row(
                            Modifier.fillMaxWidth().height(58.dp).kinetic({ h.launch(e) }),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppGlyph(e, 40, false)
                            Type(e.name, 18, modifier = Modifier.padding(start = 16.dp))
                        }
                    }
                }
            } else if (style == "Pages" && !flags) {
                val pager = rememberPagerState {
                    max(1, (all.size + cols * rows - 1) / (cols * rows))
                }
                HorizontalPager(pager, Modifier.weight(1f)) { i ->
                    Column(Modifier.fillMaxSize()) {
                        val page = all.drop(i * cols * rows).take(cols * rows)
                        repeat(rows) { r ->
                            Row(Modifier.weight(1f)) {
                                repeat(cols) { col ->
                                    val e = page.getOrNull(r * cols + col)
                                    if (e == null) Spacer(Modifier.weight(1f))
                                    else AppTile(e, Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                        }
                    }
                }
                Type(
                    "Page " + (pager.currentPage + 1) + " of " + pager.pageCount,
                    14,
                    LocalInk.current.muted,
                )
            } else {
                val thumb =
                    p.yes("drawerThumb") &&
                        !p.yes("drawerRail") &&
                        !flags &&
                        style in listOf("Grid", "List") &&
                        all.isNotEmpty()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        Modifier.fillMaxSize()
                            .padding(end = if (thumb) 24.dp else 0.dp)
                            .padding(horizontal = if (style == "Wave" || flags) 22.dp else 0.dp),
                        state = list,
                    ) {
                        if (frequentShown)
                            item {
                                Section("Frequent")
                                AppRows(frequent, cols)
                                Section("All apps")
                            }
                        items(all.chunked(count), key = { it.first().id }) { row ->
                            if (count == 1) AppLine(row.first()) else AppRows(row, cols)
                        }
                        if (all.isEmpty())
                            item { Type("No apps here yet", 16, LocalInk.current.muted) }
                    }
                    if (thumb) {
                        val letters =
                            all.chunked(count).map { row ->
                                val c = h.label(row.first()).firstOrNull()?.uppercaseChar()
                                if (c == null || !c.isLetter()) "#" else c.toString()
                            }
                        FastScroll(
                            list,
                            (if (frequentShown) listOf("★") else emptyList()) + letters,
                            Modifier.align(Alignment.CenterEnd),
                        )
                    }
                }
            }
            if (bottomTabs) groupTabs()
            if (bottomSearch) bar()
            if (tab !in listOf("All", "Work", "Private"))
                Action("Edit group") {
                    h.group = tab
                    h.go("Group members")
                }
        }
        if (tab != "Private" && (style == "Wave" || flags || p.yes("drawerRail"))) rail()
    }
}

@Composable
private fun FastScroll(state: LazyListState, labels: List<String>, modifier: Modifier) {
    val ink = LocalInk.current
    val scope = rememberCoroutineScope()
    var touch by remember(labels) { mutableFloatStateOf(-1f) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun jump(f: Float) {
        val index = (f.coerceIn(0f, 1f) * labels.lastIndex).roundToInt()
        job?.cancel()
        job = scope.launch { state.scrollToItem(index) }
    }
    Box(
        modifier
            .fillMaxHeight()
            .width(32.dp)
            .semantics {
                contentDescription = "Fast scroll"
                progressBarRangeInfo =
                    ProgressBarRangeInfo(
                        (state.firstVisibleItemIndex.toFloat() / max(1, labels.lastIndex)).coerceIn(
                            0f,
                            1f,
                        ),
                        0f..1f,
                    )
                setProgress {
                    jump(it)
                    true
                }
            }
            .pointerInput(labels, state) {
                awaitEachGesture {
                    var point = awaitFirstDown()
                    try {
                        do {
                            point.consume()
                            touch =
                                (point.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            jump(touch)
                            point = awaitPointerEvent().changes.first()
                        } while (point.pressed)
                    } finally {
                        touch = -1f
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val f =
                when {
                    touch >= 0f -> touch
                    !state.canScrollForward && state.canScrollBackward -> 1f
                    else -> state.firstVisibleItemIndex.toFloat() / max(1, labels.lastIndex)
                }.coerceIn(0f, 1f)
            val x = center.x
            val half = min(18.dp.toPx(), center.y)
            val y = half + f * (size.height - half * 2)
            drawLine(
                ink.text.copy(.2f),
                androidx.compose.ui.geometry.Offset(x, 0f),
                androidx.compose.ui.geometry.Offset(x, size.height),
                2.dp.toPx(),
                StrokeCap.Round,
            )
            drawLine(
                ink.accent,
                androidx.compose.ui.geometry.Offset(x, y - half),
                androidx.compose.ui.geometry.Offset(x, y + half),
                if (touch >= 0f) 9.dp.toPx() else 5.dp.toPx(),
                StrokeCap.Round,
            )
        }
        if (touch >= 0f) {
            val n = (touch * labels.lastIndex).roundToInt().coerceIn(labels.indices)
            Box(
                Modifier.offset(x = (-54).dp).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.requiredSize(48.dp)
                        .graphicsLayer {
                            val height = state.layoutInfo.viewportSize.height
                            translationY = (touch - .5f) * max(0f, height - size.height)
                        }
                        .background(ink.accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Type(
                        labels[n],
                        22,
                        if (ink.accent.luminance() > .179f) Color.Black else Color.White,
                    )
                }
            }
        }
    }
}

@Composable
fun FolderRow(name: String) {
    val h = LocalHub.current
    val p = h.prefs
    val folder = h.folders().firstOrNull { it.name == name } ?: return
    Row(
        Modifier.fillMaxWidth()
            .height(58.dp)
            .iconSwipes(folder)
            .kinetic({ h.launch(folder) }, { h.openGroup(name) }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FolderIcon(name, 42)
        Spacer(Modifier.width(16.dp))
        Type(name, 20, modifier = Modifier.weight(1f))
        Mark(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, 18)
    }
}

@Composable
fun Folder() {
    val h = LocalHub.current
    val name = h.group
    val p = h.prefs
    val members = h.resolve(p.list("members." + name))
    val layout = p.str("folder", "Window")
    Box(
        Modifier.fillMaxSize().clickable { h.back() },
        contentAlignment = if (layout == "List") Alignment.BottomCenter else Alignment.Center,
    ) {
        Glass(
            if (layout == "Immersive") Modifier.fillMaxSize()
            else Modifier.padding(16.dp).fillMaxWidth().heightIn(max = 540.dp),
            28,
            true,
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .clickable(enabled = false) {}
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Type(name, 26, modifier = Modifier.weight(1f))
                    Tool(Icons.Default.Edit, "Edit group") { h.go("Group members") }
                    Tool(Icons.Default.Close, "Close") { h.back() }
                }
                val cols = p.num("folderCols", 3, 2..6)
                val rows = p.num("folderRows", 3, 1..6)
                val chunk = rows * cols
                val pages = members.chunked(chunk)
                if (layout == "List") members.forEach { AppLine(it) }
                else if (pages.size > 1) {
                    val pager = rememberPagerState { pages.size }
                    HorizontalPager(pager, Modifier.fillMaxWidth().height((rows * 84).dp)) { i ->
                        Column(Modifier.fillMaxSize()) { AppRows(pages[i], cols) }
                    }
                    Type(
                        "Page " + (pager.currentPage + 1) + " of " + pages.size,
                        14,
                        LocalInk.current.muted,
                    )
                } else AppRows(members, cols)
                p.list("widgets")
                    .filter { p.str("host.$it") == "Folder:" + name }
                    .forEach { id ->
                        LocalWidget.current(
                            id,
                            Modifier.fillMaxWidth().height(p.num("widgetHeight", 164, 80..340).dp),
                        )
                    }
                val phone = p.str("phone.$name")
                if (phone.isNotBlank()) {
                    Row {
                        Action("Call") { h.action("dial:" + phone) }
                        Spacer(Modifier.width(8.dp))
                        Action("Message") { h.action("sms:" + phone) }
                    }
                }
                if (members.isEmpty()) Action("Choose apps") { h.go("Group members") }
            }
        }
    }
}

@Composable
fun Groups() {
    val h = LocalHub.current
    val p = h.prefs
    var name by remember { mutableStateOf("") }
    Sheet("Groups") {
        Type(
            "Each group appears on Flow and as a tab in Apps.",
            15,
            LocalInk.current.muted,
            lines = 3,
        )
        Spacer(Modifier.height(12.dp))
        Field(name, "Group name") { name = it.take(30) }
        Spacer(Modifier.height(8.dp))
        Action("Create group", primary = true) {
            val n = name.trim()
            if (n.isEmpty() || n in listOf("All", "Work", "Private") + p.list("groups"))
                h.message("Choose a new group name.")
            else {
                p.toggle("groups", n)
                h.group = n
                h.go("Group members")
            }
        }
        Option(
            "Group by category",
            "Create missing groups from Android app categories. Your existing groups stay unchanged.",
        ) {
            h.action("Categorize")
        }
        Option("Customize folders") { h.go("Folder style") }
        Section("Folder style")
        Tabs(listOf("Window", "Immersive", "List"), p.str("folder", "Window")) {
            p.set("folder", it)
        }
        p.list("groups").forEach { n ->
            Option(n, "Edit members") {
                h.group = n
                h.go("Group members")
            }
        }
    }
}

@Composable
fun Picker(bucket: String, title: String) {
    val h = LocalHub.current
    val p = h.prefs
    val ids = p.list(bucket)
    val mixed = bucket == "dock" || bucket.startsWith("members.")
    val entries =
        h.visible +
            (if (mixed) h.resolve(h.shortcuts.map { it.id }) else emptyList()) +
            if (bucket == "dock") h.folders() else emptyList()
    var q by remember { mutableStateOf("") }
    Glass(Modifier.fillMaxSize(), 30, true) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tool(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back") { h.back() }
                Type(title, 23, modifier = Modifier.weight(1f))
                Action("Done") { h.back() }
            }
            if (bucket.startsWith("members.")) {
                SwitchRow("Tap to launch first app", p.yes("cover." + title)) {
                    p.set("cover." + title, it)
                }
                Option("Folder options", "Preview, gestures, desktop and contact") {
                    h.go("Folder options")
                }
                Action("Delete group") {
                    p.save("dock", p.list("dock") - ("folder:" + title))
                    p.save("desk", p.list("desk") - ("folder:" + title))
                    p.set("phone." + title, "")
                    p.set("photoIcon.folder:$title", "")
                    p.set("coverText.$title", "")
                    p.list("widgets")
                        .filter { p.str("host.$it") == "Folder:" + title }
                        .forEach { p.set("host.$it", "Stack") }
                    p.toggle("groups", title)
                    p.save(bucket, emptyList())
                    p.set("cover." + title, false)
                    h.go("Home")
                }
            }
            Field(q, "Filter apps", Modifier.padding(vertical = 8.dp)) { q = it }
            val pool =
                (h.resolve(ids) + entries)
                    .distinctBy { it.id }
                    .filter { h.label(it).contains(q, true) }
            LazyColumn {
                items(pool, key = { it.id }) { e ->
                    val i = ids.indexOf(e.id)
                    Row(
                        Modifier.fillMaxWidth().height(58.dp).kinetic({ p.toggle(bucket, e.id) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppGlyph(e, 36, false)
                        Type(h.label(e), 17, modifier = Modifier.weight(1f).padding(start = 12.dp))
                        if (i >= 0 && bucket !in listOf("distract", "digest")) {
                            MoveHandle(bucket, e.id)
                            if (i > 0)
                                Tool(Icons.Default.KeyboardArrowUp, "Move earlier") {
                                    p.save(
                                        bucket,
                                        ids.toMutableList().apply { add(i - 1, removeAt(i)) },
                                    )
                                }
                            if (i < ids.lastIndex)
                                Tool(Icons.Default.KeyboardArrowDown, "Move later") {
                                    p.save(
                                        bucket,
                                        ids.toMutableList().apply { add(i + 1, removeAt(i)) },
                                    )
                                }
                        }
                        if (i >= 0)
                            Mark(Icons.Default.Check, "Selected", 22, LocalInk.current.accent)
                        else Mark(Icons.Default.Add, "Add", 20)
                    }
                }
            }
        }
    }
}

@Composable
fun EditApp() {
    val h = LocalHub.current
    val p = h.prefs
    val e = h.selected ?: return
    val contextForEdit = LocalContext.current
    val pop = h.route == "Shortcuts"
    Sheet(if (pop) h.label(e) else "Edit app") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppGlyph(e, 52)
            Type(e.name, 20, modifier = Modifier.padding(start = 14.dp))
        }
        val shortcuts = h.shortcuts.filter { it.pkg == e.pkg && it.user == e.user }
        if (!pop) {
            Section("Display name")
            Field(h.label(e), e.name) {
                p.set("label." + e.id, it.take(44))
                h.action("Reindex")
            }
            Section("Icon")
            Tabs(
                listOf(
                    "Original",
                    "Glass",
                    "Mono",
                    "Letters",
                    "Paper",
                    "Outline",
                    "Adaptive",
                    "Watercolor",
                    "Sticker",
                    "Dots",
                ),
                p.str("icons." + e.id, p.str("icons", "Original")),
            ) {
                p.set("icons." + e.id, it)
            }
            Tabs(
                listOf(
                    "Original",
                    "Circle",
                    "Round",
                    "Drop",
                    "Square",
                    "Superellipse",
                    "Flower",
                    "Pebble",
                ),
                p.str("shape." + e.id, p.str("shape", "Round")),
            ) {
                p.set("shape." + e.id, it)
            }
            Section("Gestures")
            Binding("Swipe right", "right." + e.id, "Shortcuts")
            Binding("Swipe up", "swipeUp." + e.id)
            Binding("Swipe down", "swipeDown." + e.id)
            if (!e.work && h.packs.isNotEmpty()) Option("Icon library") { h.go("Icon library") }
            if (p.str("customPack." + e.id).isNotBlank())
                Option("Reset pack override") {
                    p.set("customPack." + e.id, "")
                    p.set("customResource." + e.id, "")
                    h.action("Reload")
                }
            if (!e.work) Option("Choose photo icon") { h.document("Icon:" + e.id, "") }
            if (p.str("photoIcon." + e.id).isNotBlank()) {
                CropEditor(e.id)
                Option("Reset photo icon") {
                    p.set("photoIcon." + e.id, "")
                    h.action("Reload")
                }
            }
            SwitchRow("Require device unlock", e.id in p.list("appLock")) {
                if (!it) h.action("Remove lock")
                else if (
                    contextForEdit
                        .getSystemService(android.app.KeyguardManager::class.java)
                        .isDeviceSecure
                )
                    p.toggle("appLock", e.id)
                else h.message("Set up a device screen lock first.")
            }
            Section("Placement")
            SwitchRow("Favorite", e.id in p.list("favorites")) { p.toggle("favorites", e.id) }
            SwitchRow("Dock", e.id in p.list("dock")) { p.toggle("dock", e.id) }
            val placed = e.id in p.list("desk")
            if (placed)
                Option("Remove from desktop") {
                    if (!p.yes("locked")) p.toggle("desk", e.id) else h.message("Desktop locked")
                }
            Section(if (placed) "Move to page" else "Add to desktop page")
            val pages = (1..p.num("pages", 3, 1..15)).map { it.toString() }
            Tabs(pages, if (placed) ((h.position(e.id)?.page ?: 0) + 1).toString() else "") {
                h.place(e.id, Position(it.toInt() - 1, 0, 0))
            }
            p.list("groups").forEach { g ->
                SwitchRow(g, e.id in p.list("members." + g)) { p.toggle("members." + g, e.id) }
            }
            SwitchRow("Hide notification text", e.id in p.list("private")) {
                p.toggle("private", e.id)
            }
            if (
                e.shortcut == null &&
                    e.id !in p.list("private") &&
                    e.id !in p.list("appLock") &&
                    !h.focus
            ) {
                val active =
                    h.notices
                        .filter { it.user == e.user && it.packageName == e.pkg }
                        .distinctBy { it.channelKey() }
                if (active.isNotEmpty()) {
                    Section("Show active channels in AetherFlow")
                    active.forEach { n ->
                        val key = n.channelKey()
                        val name =
                            h.channels[n.key]?.label.orEmpty().ifBlank { n.notification.channelId }
                        SwitchRow(name, !p.yes(key)) { show -> p.set(key, !show) }
                    }
                }
            }
            if (e.shortcut == null)
                Option("Hide app", "Use /hidden to show it again. Set a screen lock first.") {
                    if (
                        androidx.core.content.ContextCompat.getSystemService(
                                contextForEdit,
                                android.app.KeyguardManager::class.java,
                            )
                            ?.isDeviceSecure == true
                    ) {
                        p.toggle("hidden", e.id)
                        h.go("Home")
                    } else h.message("Set a screen lock first.")
                }
        }
        if (shortcuts.isNotEmpty()) {
            Section("Shortcuts")
            shortcuts.forEach { AppLine(it) }
        }
        if (pop)
            p.list("groups")
                .filter { e.id in p.list("members." + it) }
                .forEach { g -> Option(g) { h.openGroup(g) } }
        if (pop) Option("Edit app") { h.go("Edit app") }
        if (!e.work && e.shortcut == null && !pop)
            Option("Open alongside", "Requires split screen and a compatible device.") {
                h.action("Adjacent")
            }
        Option("App info") { h.action("App info") }
        if (!e.work && !pop) Option("Uninstall") { h.action("Uninstall") }
    }
}

@Composable
fun Assignment() {
    val h = LocalHub.current
    val p = h.prefs
    var q by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("Actions") }
    val folder = h.binding.contains(".folder:")
    val options =
        listOf(
            "None",
            "Home",
            "Apps",
            "Search",
            "Quick layout",
            "Cards",
            "Quick note",
            "Focus",
            "Theme Studio",
            "Summary",
            "Assistant",
            "Voice",
            "Camera",
            "Flashlight",
            "Switch mode",
            "Settings",
            "Lock screen",
            "Notifications",
            "Quick settings",
            "Recents",
            "Dock overlay",
            "Widgets",
            "Weather",
            "Calendar",
            "Alarm",
            "Audio output",
            "Wi-Fi",
            "Bluetooth",
            "Do not disturb",
            "Hidden apps",
            "Snapshot",
        )
    val icon = h.binding.startsWith("swipe") || h.binding.startsWith("right.")
    val all =
        if (!icon) options
        else if (folder) listOf("Open folder", "First app") + options
        else listOf("Shortcuts") + options
    fun assign(value: String) {
        p.set(h.binding, value)
        h.back()
    }
    Glass(Modifier.fillMaxSize(), 30, true) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tool(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back") { h.back() }
                Type("Assign action", 24)
            }
            Tabs(
                listOf(
                    "Actions",
                    "Apps",
                    "Shortcuts",
                    "Folders",
                    "Pages",
                    "Phone",
                    "Activities",
                    "Tasker",
                ),
                source,
            ) {
                source = it
                q = ""
            }
            Field(
                q,
                if (source == "Phone") "Phone number"
                else if (source == "Tasker") "Task name" else "Filter",
                Modifier.padding(vertical = 8.dp),
            ) {
                q = it
            }
            LazyColumn(Modifier.weight(1f)) {
                when (source) {
                    "Tasker" ->
                        item {
                            Type(
                                "Run a named task in Tasker. Enable external access there first. Task bindings stay on this device.",
                                15,
                                lines = 4,
                            )
                            if (q.isNotBlank())
                                Option("Assign task", q) { assign("tasker:" + q.trim().take(90)) }
                        }
                    "Activities" -> {
                        val choices =
                            h.visible
                                .filter {
                                    !it.work &&
                                        (h.label(it).contains(q, true) || it.pkg.contains(q, true))
                                }
                                .distinctBy { it.pkg }
                        items(choices, key = { it.id }) { e ->
                            var expanded by remember { mutableStateOf(false) }
                            var names by remember { mutableStateOf<List<String>?>(null) }
                            val ctx = LocalContext.current
                            Option(h.label(e), e.pkg) { expanded = !expanded }
                            if (expanded) {
                                LaunchedEffect(e.id) {
                                    names =
                                        withContext(Dispatchers.IO) {
                                            runCatching {
                                                    ctx.packageManager
                                                        .getPackageInfo(
                                                            e.pkg,
                                                            android.content.pm.PackageManager
                                                                .GET_ACTIVITIES,
                                                        )
                                                        .activities
                                                        .orEmpty()
                                                        .filter {
                                                            it.enabled &&
                                                                it.exported &&
                                                                it.permission.isNullOrBlank()
                                                        }
                                                        .map { it.name }
                                                        .distinct()
                                                        .sorted()
                                                }
                                                .getOrDefault(emptyList())
                                        }
                                }
                                if (names?.isEmpty() == true) Type("No public activities", 14)
                                names.orEmpty().forEach { className ->
                                    Option(className.substringAfterLast('.'), className) {
                                        assign("activity:" + e.pkg + "/" + className)
                                    }
                                }
                            }
                        }
                    }
                    "Actions" -> {
                        items(all.filter { it.contains(q, true) }) { item ->
                            Option(item) { assign(item) }
                        }
                        items(p.list("profiles").filter { it.contains(q, true) }) { n ->
                            Option("Focus · $n") { assign("profile:$n") }
                        }
                    }
                    "Folders" ->
                        items(p.list("groups").filter { it.contains(q, true) }) { n ->
                            Option(n) { assign("group:$n") }
                        }
                    "Pages" ->
                        items(p.num("pages", 3, 1..15)) { i ->
                            Option("Page " + (i + 1)) { assign("page:" + (i + 1)) }
                        }
                    "Phone" ->
                        item {
                            if (q.count { it.isDigit() } >= 3) {
                                Option("Dial number") { assign("dial:" + q) }
                                Option("Write a message") { assign("sms:" + q) }
                            } else
                                Type("Enter a number to choose a call or message.", 15, lines = 3)
                        }
                    else -> {
                        val choices =
                            (if (source == "Apps") h.visible
                                else h.resolve(h.shortcuts.map { it.id }))
                                .filter {
                                    h.label(it).contains(q, true) || it.pkg.contains(q, true)
                                }
                        if (choices.isEmpty())
                            item {
                                Type(
                                    if (source == "Shortcuts")
                                        "No shortcuts available. Set AetherFlow as the default launcher to see supported shortcuts."
                                    else "No results",
                                    16,
                                    lines = 4,
                                )
                            }
                        items(choices, key = { it.id }) { e ->
                            Option(h.label(e), e.pkg) { assign("app:" + e.id) }
                        }
                    }
                }
            }
        }
    }
}

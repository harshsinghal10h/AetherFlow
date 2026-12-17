@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.focus.FocusRequester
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
import dev.aetherflow.bridge.AetherWire
import kotlin.math.*
import kotlinx.coroutines.*
import org.json.JSONArray

private val commands =
    mapOf(
        "/fps" to "Frame rate",
        "/theme" to "Theme Studio",
        "/glass" to "Glass",
        "/focus" to "Focus",
        "/widgets" to "Widgets",
        "/backup" to "Snapshot",
        "/reload" to "Reload",
        "/hidden" to "Hidden apps",
        "/arcade" to "Arcade",
        "/settings" to "Settings",
        "/flow" to "Flow",
        "/canvas" to "Canvas",
        "/hybrid" to "Hybrid",
    )
private val settings =
    mapOf(
        "Wi-Fi" to "wifi internet",
        "Bluetooth" to "headphones",
        "Android settings" to "system",
        "Desktop" to "dock grid columns rows pages wallpaper scrolling effect",
        "Appearance" to "fonts labels portrait landscape orientation",
        "Feed" to "rss news downloads screenshots",
        "Badges" to "notifications counters",
        "Search bar" to "placement voice",
        "Folder style" to "preview ring",
        "Theme Studio" to "clock icons wallpaper color motion",
        "Glass" to "liquid glass blur",
        "Gestures" to "swipe tap",
        "Wellbeing" to "usage focus",
        "Backup" to "restore nova",
        "Apps" to "drawer",
        "Weather" to "forecast",
        "Widgets" to "stack",
        "Groups" to "folders",
    )
private val engines =
    mapOf(
        "!g" to "https://www.google.com/search?q=",
        "!yt" to "https://www.youtube.com/results?search_query=",
        "!ddg" to "https://duckduckgo.com/?q=",
        "!ps" to "https://play.google.com/store/search?c=apps&q=",
        "!gh" to "https://github.com/search?q=",
        "!w" to "https://en.wikipedia.org/wiki/Special:Search?search=",
    )

private fun JSONArray.strings() = List(length()) { getString(it) }

@Composable
fun Search() {
    val h = LocalHub.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val focus = remember { FocusRequester() }
    val entries = h.entries
    val hidden = h.hidden
    val skipped =
        h.apps.filter { it.id in hidden || it.id in h.blocked }.map { it.user to it.pkg }.toSet()
    val lookup = entries.filter { (it.user to it.pkg) !in skipped }.associateBy { it.id }
    var ids by remember { mutableStateOf<List<String>>(emptyList()) }
    var result by remember { mutableStateOf<List<String>>(emptyList()) }
    var cmds by remember { mutableStateOf<List<String>>(emptyList()) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(q, h.apps, h.shortcuts) {
        val response: Triple<List<String>, List<String>, List<String>> =
            withContext(Dispatchers.Default) {
                if (q.startsWith("/"))
                    Triple(
                        emptyList(),
                        emptyList(),
                        (AetherWire.call("slash", q) as JSONArray).strings(),
                    )
                else
                    Triple(
                        AetherWire.search(q).strings(),
                        if (q.isBlank()) emptyList()
                        else (AetherWire.call("micro", q) as? JSONArray)?.strings().orEmpty(),
                        emptyList(),
                    )
            }
        ids = response.first
        result = response.second
        cmds = response.third
        list.scrollToItem(0)
    }
    fun open(uri: String, action: String = Intent.ACTION_VIEW) {
        runCatching { context.startActivity(Intent(action, Uri.parse(uri))) }
            .onFailure { h.message("No app can open this link.") }
    }
    fun copy(s: String) {
        clipboard.setText(AnnotatedString(s))
        h.message("Copied")
    }
    val ink = LocalInk.current
    Glass(Modifier.fillMaxSize(), 30, true) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Tool(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back") { h.back() }
                Field(query, "Apps, shortcuts, math", Modifier.weight(1f).focusRequester(focus)) {
                    query = it
                }
                if (query.isNotEmpty()) Tool(Icons.Default.Close, "Clear") { query = "" }
            }
            LazyColumn(Modifier.weight(1f), list) {
                if (q.isBlank())
                    item {
                        Section("Quick actions")
                        Tabs(listOf("Cards", "Theme Studio", "Widgets", "Settings"), "") {
                            h.go(it)
                        }
                        Section("Apps")
                    }
                if (result.size == 2)
                    item {
                        val (kind, s) = result
                        val encoded = Uri.encode(s)
                        Section("Quick result")
                        when (kind) {
                            "copy" -> {
                                val value =
                                    if (s.endsWith(" c") || s.endsWith(" f")) {
                                        val number = s.substringBefore(" ").toDoubleOrNull()
                                        if (number == null) s
                                        else
                                            String.format(
                                                java.util.Locale.ROOT,
                                                "%.2f °%s",
                                                number,
                                                s.last().uppercaseChar(),
                                            )
                                    } else s
                                Option(value, "Copy result") { copy(value) }
                            }
                            "phone" ->
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Action("Call") { open("tel:$encoded", Intent.ACTION_DIAL) }
                                    Action("SMS") { open("smsto:$encoded", Intent.ACTION_SENDTO) }
                                    Action("WhatsApp") {
                                        open("https://wa.me/" + s.filter { it.isDigit() })
                                    }
                                    Action("Copy") { copy(s) }
                                }
                            "url" ->
                                Option("Open $s") {
                                    open(if (s.contains("://")) s else "https://$s")
                                }
                            "email" ->
                                Option("Email $s") { open("mailto:$encoded", Intent.ACTION_SENDTO) }
                            "map" -> Option("Find on map") { open("geo:0,0?q=$encoded") }
                            "flight" ->
                                Option("Flight status · $s") {
                                    open("https://www.google.com/search?q=flight+$encoded")
                                }
                            "parcel" ->
                                Option("Track package") {
                                    open("https://www.google.com/search?q=track+$encoded")
                                }
                            "eth" ->
                                Option("View on Etherscan") {
                                    open("https://etherscan.io/address/$s")
                                }
                            "btc" ->
                                Option("View on Blockstream") {
                                    open("https://blockstream.info/address/$s")
                                }
                            "sol" ->
                                Option("View on Solana Explorer") {
                                    open("https://explorer.solana.com/address/$s")
                                }
                        }
                    }
                if (q.startsWith("/focus ", true))
                    items(
                        h.prefs.list("profiles").filter {
                            it.startsWith(q.substringAfter(" "), true)
                        }
                    ) { profile ->
                        Option("/focus $profile", "Activate profile") {
                            h.action("profile:" + profile)
                        }
                    }
                items(cmds) { cmd ->
                    val name = commands[cmd] ?: return@items
                    Option(cmd, name) {
                        h.action(name)
                        if (cmd == "/fps" || cmd == "/reload" || cmd == "/backup") h.go("Home")
                    }
                }
                if (q.isNotBlank() && !q.startsWith("/")) {
                    items(
                        settings
                            .filter { (name, keys) -> (name + " " + keys).contains(q, true) }
                            .keys
                            .toList()
                    ) { name ->
                        Option(name) { h.action(name) }
                    }
                }
                if (q.isNotBlank() && !q.startsWith("/")) item { ContactMatches(q) }
                items(
                    ids.mapNotNull { lookup[it] }.take(if (q.isEmpty()) 8 else 40),
                    key = { it.id },
                ) { e ->
                    AppLine(e)
                }
                if (q.isNotBlank() && !q.startsWith("/"))
                    item {
                        val bang = q.substringBefore(" ")
                        val root =
                            engines[bang]
                                ?: engines[h.prefs.str("engine", "!ddg")]
                                ?: engines.getValue("!ddg")
                        val term = if (bang in engines) q.substringAfter(" ", "") else q
                        Option(if (bang in engines) "Search $bang" else "Search the web", term) {
                            open(root + Uri.encode(term))
                        }
                        Option("Search Play Store") {
                            open(engines.getValue("!ps") + Uri.encode(term))
                        }
                    }
                if (q.isEmpty())
                    item { Option("Commands", "Type / for launcher actions") { query = "/" } }
            }
        }
    }
}

@Composable
fun Cards(today: @Composable () -> Unit, player: @Composable () -> Unit) {
    val h = LocalHub.current
    val p = h.prefs
    Sheet("Today") {
        if (p.yes("cardHeader", true)) today()
        Spacer(Modifier.height(18.dp))
        if (p.yes("cardPlayer", true)) player()
        val frequent =
            h.visible
                .filter { p.num("count." + it.id, 0) > 0 }
                .sortedByDescending { p.num("count." + it.id, 0, 0..1000000) }
                .take(4)
        if (frequent.isNotEmpty() && p.yes("cardFrequent", true)) {
            Section("Frequent")
            AppRows(frequent)
        }
        if (p.yes("cardNote", true)) {
            Section("Quick note")
            Field(p.str("note"), "Write a note") { p.set("note", it) }
        }
        RecentFiles()
        if (p.yes("cardUsage", true) && h.usage.isNotEmpty()) {
            val minutes =
                h.visible.filter { !it.work }.distinctBy { it.pkg }.sumOf { h.usage[it.pkg] ?: 0 }
            Section("Screen time")
            Type(
                (minutes / 60).toString() + " h  " + minutes % 60 + " min",
                26,
                family = DesignTokens.serif,
            )
        }
        Option("News") { h.go("News") }
        Option("Customize cards") { h.go("Feed") }
        Option("Notification summary") { h.go("Summary") }
        Option("Screen time") { h.go("Wellbeing") }
        Option("Calculator and search") { h.go("Search") }
    }
}

@Composable
fun Arcade() {
    val h = LocalHub.current
    val ink = LocalInk.current
    var hits by remember { mutableIntStateOf(0) }
    var time by remember { mutableIntStateOf(0) }
    LaunchedEffect(time) {
        if (time > 0) {
            delay(1000)
            time--
        }
    }
    Glass(Modifier.fillMaxSize(), 28, true) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tool(Icons.Default.Close, "Back") { h.back() }
                Type("Catch the light", 24)
            }
            Type("Hits  $hits     ·     $time s", 18, ink.accent)
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (time == 0)
                    Action("Play for 20 seconds") {
                        hits = 0
                        time = 20
                    }
                else
                    Box(
                        Modifier.align(Alignment.TopStart)
                            .offset {
                                IntOffset(
                                    ((maxWidth - 60.dp) * ((hits * 37 + 16) % 100 / 100f))
                                        .roundToPx(),
                                    ((maxHeight - 60.dp) * ((hits * 47 + 29) % 100 / 100f))
                                        .roundToPx(),
                                )
                            }
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(ink.accent)
                            .kinetic({ hits++ })
                    )
            }
        }
    }
}

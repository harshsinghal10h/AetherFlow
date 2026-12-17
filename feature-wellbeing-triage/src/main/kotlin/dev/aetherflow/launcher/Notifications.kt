@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import android.app.Notification
import android.service.notification.StatusBarNotification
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
fun Preview(e: Entry) {
    val h = LocalHub.current
    val item = h.fromApp(e).firstOrNull() ?: return
    Notice(item)
}

@Composable
private fun Notice(n: StatusBarNotification) {
    val h = LocalHub.current
    val ink = LocalInk.current
    val ctx = LocalContext.current
    if (h.focus || ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked)
        return
    val notification = n.notification
    val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
    val title =
        notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: n.packageName
    var expanded by remember(n.key) { mutableStateOf(false) }
    var response by remember(n.key) { mutableStateOf("") }
    var drift by remember { mutableFloatStateOf(0f) }
    Column(
        Modifier.padding(vertical = 4.dp)
            .fillMaxWidth()
            .offset { IntOffset(drift.roundToInt(), 0) }
            .clip(RoundedCornerShape(18.dp))
            .background(ink.base.copy(.72f))
            .pointerInput(n.key) {
                detectHorizontalDragGestures(
                    onDragCancel = { drift = 0f },
                    onDragEnd = {
                        if (drift < -72.dp.toPx()) h.dismiss(n)
                        if (drift > 48.dp.toPx()) expanded = true
                        drift = 0f
                    },
                ) { c, d ->
                    c.consume()
                    drift += d
                }
            }
            .padding(12.dp)
    ) {
        var avatar by remember(n.key, n.postTime) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(n.key, n.postTime) {
            avatar =
                withContext(Dispatchers.IO) {
                    runCatching {
                            val icon =
                                notification.getLargeIcon()?.loadDrawable(ctx)
                                    ?: return@runCatching null
                            val bitmap =
                                android.graphics.Bitmap.createBitmap(
                                    80,
                                    80,
                                    android.graphics.Bitmap.Config.ARGB_8888,
                                )
                            icon.setBounds(0, 0, 80, 80)
                            icon.draw(android.graphics.Canvas(bitmap))
                            bitmap.asImageBitmap()
                        }
                        .getOrNull()
                }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            avatar?.let {
                Image(it, null, Modifier.padding(end = 10.dp).size(36.dp).clip(CircleShape))
            }
            Column(Modifier.weight(1f).kinetic({ expanded = !expanded })) {
                Type(title, 15, weight = FontWeight.SemiBold)
                if (text.isNotBlank()) Type(text, 14, ink.muted, lines = if (expanded) 8 else 1)
            }
        }
        if (expanded) {
            val actions = notification.actions.orEmpty().filter { it.actionIntent != null }
            if (actions.any { it.remoteInputs?.any { r -> r.allowFreeFormInput } == true })
                Field(response, "Reply") { response = it }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                actions.forEach { action ->
                    Action(action.title.toString()) {
                        h.reply(n, action, response)
                        response = ""
                    }
                }
                if (notification.contentIntent != null)
                    Action("Open") { runCatching { notification.contentIntent.send() } }
                Action("Dismiss") { h.dismiss(n) }
            }
        }
    }
}

@Composable
fun Wellbeing() {
    val h = LocalHub.current
    val p = h.prefs
    val key = h.route
    Sheet(key) {
        when (key) {
            "Summary",
            "Notifications" -> {
                val chosen =
                    h.visible.filter {
                        (key == "Notifications" || it.id in p.list("digest")) &&
                            it.id !in p.list("private") &&
                            it.id !in p.list("appLock")
                    }
                val items =
                    h.notices.filter { n ->
                        (!p.yes("hideOngoing", true) || !n.isOngoing) &&
                            chosen.any { it.pkg == n.packageName && it.user == n.user }
                    }
                if (items.isEmpty())
                    Type("No notifications from your selected apps.", 16, lines = 2)
                if (h.focus) Type("End focus to see notification content.", 16, lines = 2)
                else
                    items
                        .groupBy { it.user to it.packageName }
                        .forEach { (source, group) ->
                            Section(
                                (chosen
                                    .firstOrNull {
                                        it.user == source.first && it.pkg == source.second
                                    }
                                    ?.let { h.label(it) } ?: source.second) + " · " + group.size
                            )
                            group.forEach { Notice(it) }
                        }
                Option("Choose apps") { h.go("Digest apps") }
                Option("Notification access") { h.action("Notification access") }
            }
            "Pause" -> {
                val e = h.selected ?: return@Sheet
                Type("Take a breath", 32, family = DesignTokens.serif)
                Type(
                    "You’ve spent " +
                        h.breakMinutes +
                        " minutes in " +
                        h.label(e) +
                        (if (p.yes("sessionLimit")) " this session." else " today."),
                    18,
                    lines = 4,
                )
                Spacer(Modifier.height(24.dp))
                Action("Take a five-minute break", primary = true) { h.action("Five minutes") }
                Option("Return home") { h.go("Home") }
                Option("Turn on focus") { h.action("Focus") }
                Option("Continue") { h.action("Continue") }
            }
            else -> {
                SwitchRow("Focus mode", h.focus) { h.action("Focus") }
                Option(
                    "Distracting apps",
                    "Focus hides these apps in AetherFlow. You’ll see a reminder before opening them after your daily limit.",
                ) {
                    h.go("Distracting apps")
                }
                SwitchRow("Count recent sessions", p.yes("sessionLimit")) {
                    p.set("sessionLimit", it)
                    h.action("Refresh")
                }
                Type(
                    "Five minutes away starts a new session. Reminders appear when opening an app from AetherFlow.",
                    14,
                    LocalInk.current.muted,
                    lines = 4,
                )
                Section(if (p.yes("sessionLimit")) "Session reminder" else "Daily reminder")
                Tabs(listOf("10", "15", "20", "30", "45", "60"), p.str("limit", "15")) {
                    p.set("limit", it)
                }
                Type("Minutes per app", 14, LocalInk.current.muted)
                Option("Usage access", "Allow Android usage statistics to enable reminders.") {
                    h.action("Usage access")
                }
                Option(
                    "Notification summary",
                    "Collect selected apps here instead of showing inline previews.",
                ) {
                    h.go("Summary")
                }
                Section("Summary on Home")
                Type(
                    "Review active notifications on the first visit after each selected hour. Android notifications stay unchanged.",
                    14,
                    LocalInk.current.muted,
                    lines = 5,
                )
                listOf("9", "13", "18", "21").forEach { hour ->
                    SwitchRow(hour.padStart(2, '0') + ":00", hour in p.list("digestHours")) {
                        p.toggle("digestHours", hour)
                        h.action("Refresh")
                    }
                }
                Section("Focus profiles")
                var profile by remember { mutableStateOf("") }
                Field(profile, "Profile name") { profile = it.take(24) }
                Action("Choose apps to pause") {
                    if (profile.isNotBlank()) {
                        val name = profile.trim()
                        p.save("profiles", p.list("profiles") + name)
                        h.controlId = name
                        h.go("Focus members")
                    }
                }
                p.list("profiles").forEach { n ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Option(n, "Start focus") { h.action("profile:" + n) }
                        }
                        Action("Edit") {
                            h.controlId = n
                            h.go("Focus members")
                        }
                        Action("Delete") {
                            p.toggle("profiles", n)
                            p.save("focus." + n, emptyList())
                            if (h.focusName == n) h.action("Focus")
                        }
                    }
                }
                val recent =
                    h.visible
                        .filter { (h.usage[it.pkg] ?: 0) > 0 && !it.work }
                        .sortedByDescending { h.usage[it.pkg] }
                        .distinctBy { it.pkg }
                if (recent.isNotEmpty()) Section("Today")
                recent.take(10).forEach { e ->
                    Option(h.label(e), h.usage[e.pkg].toString() + " min") { h.launch(e) }
                }
            }
        }
    }
}

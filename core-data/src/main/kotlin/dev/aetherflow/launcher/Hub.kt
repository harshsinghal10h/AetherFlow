package dev.aetherflow.launcher

import android.app.Notification
import android.app.NotificationManager
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.media.session.MediaController
import android.os.UserHandle
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class Entry(
    val id: String,
    val name: String,
    val pkg: String,
    val user: UserHandle,
    val icon: Bitmap?,
    val work: Boolean = false,
    val shortcut: ShortcutInfo? = null,
)

@Immutable data class Profile(val user: UserHandle, val privateSpace: Boolean, val paused: Boolean)

@Immutable
data class Position(val page: Int, val x: Int, val y: Int, val w: Int = 2, val h: Int = 2) {
    override fun toString() = listOf(page, x, y, w, h).joinToString(",")

    companion object {
        fun read(value: String): Position? {
            val n = value.split(",").mapNotNull { it.toIntOrNull() }
            if (
                n.size != 5 ||
                    n[0] !in 0..14 ||
                    n.drop(1).any { it !in 0..24 } ||
                    n[3] < 1 ||
                    n[4] < 1
            )
                return null
            return Position(n[0], n[1], n[2], n[3], n[4])
        }
    }
}

@Stable
class Layout(private val persist: (Map<String, String>) -> Unit) {
    private val values = mutableStateMapOf<String, String>()
    var wide by mutableStateOf(false)

    private fun key(name: String) =
        if (
            wide &&
                (name in
                    listOf(
                        "mode",
                        "cols",
                        "rows",
                        "pages",
                        "default",
                        "favorites",
                        "desk",
                        "dock",
                    ) || name.startsWith("host.") || name.startsWith("cell."))
        )
            "wide.$name"
        else name

    fun str(name: String, default: String = "") = values[key(name)] ?: default

    fun num(name: String, default: Int, range: IntRange = 0..100) =
        (str(name).toIntOrNull() ?: default).coerceIn(range)

    fun yes(name: String, default: Boolean = false) = str(name, default.toString()) == "true"

    fun set(name: String, value: Any) {
        values[key(name)] = value.toString()
        persist(values.toMap())
    }

    fun list(name: String): List<String> =
        runCatching {
                val a = JSONArray(str(name, "[]"))
                List(a.length()) { a.getString(it) }.distinct()
            }
            .getOrDefault(emptyList())

    fun save(name: String, ids: List<String>) = set(name, JSONArray(ids.distinct()))

    fun toggle(name: String, id: String) {
        val old = list(name)
        save(name, if (id in old) old - id else old + id)
    }

    fun load(input: Map<String, String>, save: Boolean = false) {
        Snapshot.withMutableSnapshot {
            values.clear()
            values.putAll(input)
        }
        if (save) persist(values.toMap())
    }

    fun move(bucket: String, id: String, delta: Int) {
        val ids = list(bucket).toMutableList()
        val at = ids.indexOf(id)
        if (at < 0) return
        val to = (at + delta).coerceIn(0, ids.lastIndex)
        if (at != to) {
            ids.add(to, ids.removeAt(at))
            save(bucket, ids)
        }
    }

    fun snapshot() = values.toMap()

    fun restore(data: String) {
        val obj = JSONObject(data)
        require(obj.optInt("schema") == 1)
        val raw = obj.getJSONObject("values")
        val entries = raw.keys().asSequence().associateWith { raw.getString(it) }
        require(entries.size <= 20000)
        load(entries, true)
    }

    fun export() = JSONObject().put("schema", 1).put("values", JSONObject(snapshot())).toString()
}

@Immutable data class NoticeChannel(val importance: Int, val label: String)

fun StatusBarNotification.channelKey() =
    "channel.${user.hashCode()}.${packageName.length}.$packageName.${notification.channelId}"

@Stable
abstract class Hub(val prefs: Layout) {
    var apps by mutableStateOf<List<Entry>>(emptyList())
    var profiles by mutableStateOf<List<Profile>>(emptyList())
    var privateApps by mutableStateOf<List<Entry>>(emptyList())
    var shortcuts by mutableStateOf<List<Entry>>(emptyList())
    var channels by mutableStateOf<Map<String, NoticeChannel>>(emptyMap())
    var notices by mutableStateOf<List<StatusBarNotification>>(emptyList())
    var controller by mutableStateOf<MediaController?>(null)
    var mediaRevision by mutableIntStateOf(0)
    var agenda by mutableStateOf("")
    var forecast by mutableStateOf("")
    var weather by mutableStateOf("")
    var usage by mutableStateOf<Map<String, Int>>(emptyMap())
    var packs by mutableStateOf<Map<String, String>>(emptyMap())
    var route by mutableStateOf("Home")
    var selected by mutableStateOf<Entry?>(null)
    var group by mutableStateOf("")
    var focus by mutableStateOf(false)
    var jump by mutableStateOf("")
    var page by mutableIntStateOf(0)
    var dockRevealed by mutableStateOf(false)
    var pull by mutableFloatStateOf(0f)
    var pageProgress by mutableFloatStateOf(0f)
    var drawerTab by mutableStateOf("All")
    var binding by mutableStateOf("")
    var breakMinutes by mutableIntStateOf(0)
    var digestDue by mutableStateOf(false)
    var snapshots by mutableStateOf<List<String>>(emptyList())
    var focusName by mutableStateOf("")
    var controlId by mutableStateOf("")
    var dragFavorites by mutableStateOf(false)
    var loaded by mutableStateOf(false)
    var unlocked by mutableStateOf(false)
    var mode: String
        get() = prefs.str("mode", if (prefs.wide) "Canvas" else "Flow")
        set(value) {
            prefs.set("mode", value)
            page = 0
        }

    val entries
        get() = apps + shortcuts

    val blocked
        get() =
            if (!focus) emptyList()
            else prefs.list(if (focusName.isEmpty()) "distract" else "focus.$focusName")

    val visible
        get(): List<Entry> {
            val excluded = hidden.toSet() + blocked
            return apps.filter { it.id !in excluded }
        }

    val hidden
        get() = prefs.list("hidden")

    fun label(e: Entry) = prefs.str("label." + e.id, e.name)

    fun ranked(
        limit: Int,
        excluding: List<String> = emptyList(),
        now: Long = System.currentTimeMillis(),
    ): List<Entry> =
        visible
            .filter { it.id !in excluding && prefs.num("count." + it.id, 0, 0..1000000) > 0 }
            .sortedByDescending {
                val age =
                    (now - (prefs.str("last." + it.id).toLongOrNull() ?: 0L)).coerceAtLeast(0) /
                        86400000.0
                kotlin.math.ln(1.0 + prefs.num("count." + it.id, 0, 0..1000000)) / (1.0 + age / 7.0)
            }
            .take(limit)

    fun folders() =
        prefs.list("groups").map {
            Entry("folder:" + it, it, "", android.os.Process.myUserHandle(), null)
        }

    fun resolve(ids: List<String>): List<Entry> {
        val lookup =
            (entries + if (ids.any { it.startsWith("folder:") }) folders() else emptyList())
                .associateBy { it.id }
        val hiddenIds = hidden
        return ids.mapNotNull { lookup[it] }
            .filter {
                it.id !in hiddenIds &&
                    it.id.substringBefore("|") !in hiddenIds &&
                    it.id.substringBefore("|") !in blocked
            }
    }

    fun position(id: String) = Position.read(prefs.str("cell." + id))

    fun edit(e: Entry) {
        if (e.id.startsWith("folder:")) {
            group = e.name
            go("Group members")
            return
        }
        selected = e
        go("Edit app")
    }

    fun openGroup(g: String) {
        group = g
        go("Folder")
    }

    abstract fun go(screen: String)

    abstract fun back()

    abstract fun launch(e: Entry)

    abstract fun setPaused(profile: Profile, paused: Boolean)

    abstract fun action(name: String)

    abstract fun message(s: String)

    abstract fun place(id: String, p: Position)

    abstract fun reply(n: StatusBarNotification, a: Notification.Action, text: String)

    abstract fun dismiss(n: StatusBarNotification)

    abstract fun document(action: String, password: String)
}

val LocalHub = staticCompositionLocalOf<Hub> { error("Missing launcher host") }

val themeFields =
    "clock clockSize shape icons icon labels text alignment style ink glass blur bend glint fringe motion dim pack rail railMode offset badges badgeColor badgeSize badgeCorner badgeBorder badgeGlass scrollWall vignette labelWeight labelSize labelColor labelLines labelShadow fontFamily dockStyle barStyle barColor accent nightStart nightEnd curvature"
        .split(" ")
        .toSet()

fun Layout.saveTheme(name: String) {
    require(name.isNotBlank())
    set(
        "theme.$name",
        JSONObject(snapshot().filterKeys { it in themeFields || it == "photo" || it == "fontUri" }),
    )
    save("themes", list("themes") + name)
}

fun Layout.useTheme(name: String) {
    val obj = JSONObject(str("theme.$name"))
    val allowed = themeFields + setOf("photo", "fontUri")
    load(
        snapshot().filterKeys { it !in allowed } +
            allowed.filter { obj.has(it) }.associateWith { obj.getString(it) },
        true,
    )
}

fun withinHours(hour: Int, start: Int, end: Int) =
    if (start < end) hour in start until end else hour >= start || hour < end

fun Layout.groupDrop(id: String, target: String): String? {
    val desk = list("desk")
    if (yes("locked") || id == target || id !in desk || target !in desk || id.startsWith("folder:"))
        return null
    if (target.startsWith("folder:")) {
        val n = target.drop(7)
        save("members.$n", list("members.$n") + id)
        save("desk", desk - id)
        return n
    }
    val n = generateSequence(1) { it + 1 }.map { "Folder $it" }.first { it !in list("groups") }
    val cell = str("cell." + target)
    if (cell.isBlank()) return null
    save("groups", list("groups") + n)
    save("members.$n", listOf(target, id))
    set("cell.folder:$n", cell)
    save("desk", desk - target - id + "folder:$n")
    return n
}

fun Hub.acceptsNotice(n: StatusBarNotification): Boolean {
    if (prefs.yes("hideOngoing", true) && n.isOngoing) return false
    if (prefs.yes(n.channelKey())) return false
    val importance = channels[n.key]?.importance ?: NotificationManager.IMPORTANCE_UNSPECIFIED
    if (prefs.yes("hideSilent") && importance in 0 until NotificationManager.IMPORTANCE_DEFAULT)
        return false
    return true
}

fun Hub.fromApp(e: Entry): List<StatusBarNotification> {
    if (
        focus ||
            e.id in hidden ||
            e.id in prefs.list("private") ||
            e.id in prefs.list("digest") ||
            e.id in prefs.list("appLock")
    )
        return emptyList()
    return notices.filter { it.packageName == e.pkg && it.user == e.user && acceptsNotice(it) }
}

fun Hub.chooseAction(key: String) {
    binding = key
    go("Assign action")
}

package dev.aetherflow.launcher

import android.content.*
import android.content.pm.*
import android.graphics.Bitmap
import android.os.*
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import dev.aetherflow.bridge.AetherWire
import org.json.JSONArray

class AppRepository(
    private val context: Context,
    private val update: () -> Unit,
    private val added: (String) -> Unit,
) : LauncherApps.Callback() {
    val service = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val pm = context.packageManager
    private val cache =
        object : LruCache<String, Bitmap>(20 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }

    fun clear() {
        cache.evictAll()
    }

    override fun onPackageAdded(pkg: String, user: UserHandle) {
        if (user == android.os.Process.myUserHandle()) added(pkg)
        update()
    }

    override fun onPackageRemoved(pkg: String, user: UserHandle) = update()

    override fun onPackageChanged(pkg: String, user: UserHandle) {
        clear()
        update()
    }

    override fun onPackagesAvailable(
        pkgs: Array<out String>,
        user: UserHandle,
        replacing: Boolean,
    ) = update()

    override fun onPackagesUnavailable(
        pkgs: Array<out String>,
        user: UserHandle,
        replacing: Boolean,
    ) = update()

    override fun onShortcutsChanged(
        pkg: String,
        list: MutableList<ShortcutInfo>,
        user: UserHandle,
    ) = update()

    data class Scan(
        val apps: List<Entry>,
        val shortcuts: List<Entry>,
        val packs: Map<String, String>,
        val profiles: List<Profile>,
        val privateApps: List<Entry>,
    )

    @Suppress("DEPRECATION", "DiscouragedApi", "QueryPermissionsNeeded")
    fun scan(pack: String, prefs: Map<String, String>): Scan {
        val packs =
            listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME")
                .flatMap { pm.queryIntentActivities(Intent(it), 0) }
                .associate { it.activityInfo.packageName to it.loadLabel(pm).toString() }
        val chosen =
            if (pack in packs)
                runCatching { Pack(pm.getResourcesForApplication(pack), pack) }.getOrNull()
            else null
        val alternate = mutableMapOf<String, android.content.res.Resources>()
        val list = mutableListOf<Entry>()
        val shortcuts = mutableListOf<Entry>()
        val profiles = mutableListOf<Profile>()
        val privateApps = mutableListOf<Entry>()
        for (user in service.profiles) {
            val work = user != android.os.Process.myUserHandle()
            val serial = users.getSerialNumberForUser(user)
            val isPrivate =
                if (work && Build.VERSION.SDK_INT >= 35) {
                    val type =
                        runCatching { service.getLauncherUserInfo(user)?.userType }.getOrNull()
                            ?: continue
                    type == UserManager.USER_TYPE_PROFILE_PRIVATE
                } else false
            if (work) {
                val paused = runCatching { users.isQuietModeEnabled(user) }.getOrDefault(true)
                profiles += Profile(user, isPrivate, paused)
                if (paused) continue
            }
            val available =
                runCatching { service.getActivityList(null, user) }.getOrNull() ?: continue
            for (info in available) {
                val component = info.componentName
                if (component.packageName == context.packageName) continue
                val id = "$serial:" + component.flattenToString()
                val custom = prefs["photoIcon.$id"]?.takeIf { !work && it.startsWith("content://") }
                val specific = prefs["customPack.$id"]?.takeIf { it in packs && !work }
                val name = prefs["customResource.$id"]
                val key = pack + id + custom + specific + name
                val icon =
                    cache.get(key)
                        ?: runCatching {
                                if (custom != null) {
                                    val override =
                                        runCatching {
                                                android.graphics.ImageDecoder.decodeBitmap(
                                                    android.graphics.ImageDecoder.createSource(
                                                        context.contentResolver,
                                                        android.net.Uri.parse(custom),
                                                    )
                                                ) { decoder, info, _ ->
                                                    decoder.allocator =
                                                        android.graphics.ImageDecoder
                                                            .ALLOCATOR_SOFTWARE
                                                    val w = info.size.width
                                                    val h = info.size.height
                                                    require(
                                                        w > 0 &&
                                                            h > 0 &&
                                                            maxOf(w, h).toLong() <=
                                                                minOf(w, h) * 16L
                                                    )
                                                    val ratio = 108f / minOf(w, h)
                                                    val a = maxOf(108, (w * ratio).toInt())
                                                    val b = maxOf(108, (h * ratio).toInt())
                                                    decoder.setTargetSize(a, b)
                                                    decoder.crop =
                                                        android.graphics.Rect(
                                                            (a - 108) / 2,
                                                            (b - 108) / 2,
                                                            (a - 108) / 2 + 108,
                                                            (b - 108) / 2 + 108,
                                                        )
                                                }
                                            }
                                            .getOrNull()
                                    if (override != null) {
                                        cache.put(key, override)
                                        return@runCatching override
                                    }
                                }
                                val replacement =
                                    if (
                                        specific != null &&
                                            !name.isNullOrBlank() &&
                                            !name.contains(':') &&
                                            !name.contains('/')
                                    )
                                        runCatching {
                                                val res =
                                                    alternate.getOrPut(specific) {
                                                        pm.getResourcesForApplication(specific)
                                                    }
                                                res.getDrawable(
                                                        res.getIdentifier(
                                                            name,
                                                            "drawable",
                                                            specific,
                                                        ),
                                                        null,
                                                    )
                                                    .toBitmap(108, 108)
                                            }
                                            .getOrNull()
                                    else null
                                val original = { info.getBadgedIcon(0).toBitmap(108, 108) }
                                (replacement
                                        ?: if (chosen != null && !work)
                                            chosen.apply(component.flattenToString(), original)
                                        else original())
                                    .also { cache.put(key, it) }
                            }
                            .getOrNull()
                val destination = if (isPrivate) privateApps else list
                destination +=
                    Entry(
                        id,
                        runCatching { info.label.toString() }.getOrDefault(component.packageName),
                        component.packageName,
                        user,
                        icon,
                        work,
                    )
            }
            runCatching {
                if (!isPrivate && service.hasShortcutHostPermission()) {
                    val q =
                        LauncherApps.ShortcutQuery()
                            .setQueryFlags(
                                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                            )
                    service
                        .getShortcuts(q, user)
                        .orEmpty()
                        .filter { it.isEnabled }
                        .forEach { sc ->
                            val parent =
                                list.firstOrNull { it.pkg == sc.`package` && it.user == user }
                                    ?: return@forEach
                            shortcuts +=
                                parent.copy(
                                    id = parent.id + "|" + sc.id,
                                    name = sc.shortLabel?.toString() ?: sc.id,
                                    shortcut = sc,
                                )
                        }
                }
            }
        }
        return Scan(
            list.distinctBy { it.id }.sortedBy { it.name.lowercase() },
            shortcuts.distinctBy { it.id },
            packs,
            profiles,
            privateApps.sortedBy { it.name.lowercase() },
        )
    }
}

fun makeIndex(all: List<Entry>, data: Map<String, String>) {
    val now = System.currentTimeMillis()
    val rows = JSONArray()
    all.forEach { e ->
        val count = data["count." + e.id]?.toIntOrNull() ?: 0
        val age = (now - (data["last." + e.id]?.toLongOrNull() ?: 0)) / 3600000.0
        rows.put(
            JSONArray()
                .put(e.id)
                .put(data["label." + e.id] ?: e.name)
                .put(e.name + " " + e.pkg)
                .put(count)
                .put(age)
        )
    }
    AetherWire.call("index", rows)
}

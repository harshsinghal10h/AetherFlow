package dev.aetherflow.launcher

import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import dev.aetherflow.bridge.AetherWire
import kotlinx.coroutines.*
import org.json.JSONObject

val themeKeys = themeFields

class Files(private val ctx: LauncherActivity, private val hub: Hub) {
    private var task = ""
    private var password = ""
    private val picker =
        ctx.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri = result.data?.data
            val pwd = password
            password = ""
            if (uri != null && result.resultCode == android.app.Activity.RESULT_OK)
                transfer(uri, task, pwd)
        }

    fun choose(name: String, key: String) {
        task = name
        password = key
        val saving = name in listOf("Backup", "Save theme", "Diagnostics")
        if (name.startsWith("tree.")) {
            runCatching {
                    picker.launch(
                        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                            .addFlags(
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                            )
                    )
                }
                .onFailure { hub.message("No folder picker available.") }
            return
        }
        val intent =
            Intent(if (saving) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT)
                .apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type =
                        if (name == "Photo" || name.startsWith("Icon:")) "image/*"
                        else if (saving) "application/octet-stream" else "*/*"
                    if (saving)
                        putExtra(
                            Intent.EXTRA_TITLE,
                            if (name == "Diagnostics") "AetherFlow-diagnostics.json"
                            else if (name == "Backup") "AetherFlow.aetherbak"
                            else "AetherFlow.aethertheme",
                        )
                }
        runCatching { picker.launch(intent) }
            .onFailure {
                password = ""
                hub.message("No document picker available.")
            }
    }

    private fun transfer(uri: Uri, task: String, pwd: String) =
        ctx.lifecycleScope.launch {
            val p = hub.prefs
            val data = p.snapshot()
            val apps = hub.apps
            try {
                require(task.isNotBlank())
                val result =
                    withContext(Dispatchers.IO) {
                        val cr = ctx.contentResolver
                        fun write(bytes: ByteArray) {
                            requireNotNull(cr.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        }
                        fun read(): ByteArray =
                            requireNotNull(cr.openInputStream(uri)).use { input ->
                                val out = java.io.ByteArrayOutputStream()
                                val buf = ByteArray(8192)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    require(out.size() + n <= 16 * 1024 * 1024)
                                    out.write(buf, 0, n)
                                }
                                out.toByteArray()
                            }
                        require(uri.scheme == "content")
                        if (task.startsWith("tree.")) {
                            cr.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                            return@withContext data + (task to uri.toString())
                        }
                        when (if (task.startsWith("Icon:")) "Icon" else task) {
                            "Diagnostics" -> {
                                val metrics = ctx.resources.displayMetrics
                                val diag =
                                    JSONObject()
                                        .put("sdk", android.os.Build.VERSION.SDK_INT)
                                        .put("width", metrics.widthPixels)
                                        .put("height", metrics.heightPixels)
                                        .put("appCount", apps.size)
                                        .put(
                                            "motion",
                                            data["motion"]?.toIntOrNull()?.coerceIn(0, 3) ?: 2,
                                        )
                                write(diag.toString(2).toByteArray())
                                null
                            }
                            "Font",
                            "Icon" -> {
                                if (task == "Font")
                                    requireNotNull(cr.openFileDescriptor(uri, "r")).use {
                                        requireNotNull(
                                            android.graphics.Typeface.Builder(it.fileDescriptor)
                                                .build()
                                        )
                                    }
                                cr.takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                )
                                if (task == "Font")
                                    data +
                                        mapOf(
                                            "fontUri" to uri.toString(),
                                            "clock" to "Custom",
                                            "fontFamily" to "Custom",
                                        )
                                else
                                    data +
                                        mapOf(
                                            "photoIcon." + task.drop(5) to uri.toString(),
                                            "icons." + task.drop(5) to "Original",
                                            "cropX." + task.drop(5) to "50",
                                            "cropY." + task.drop(5) to "50",
                                            "cropZoom." + task.drop(5) to "100",
                                        )
                            }
                            "Photo" -> {
                                cr.takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                )
                                data + mapOf("photo" to uri.toString(), "style" to "4")
                            }
                            "Backup" -> {
                                val portable =
                                    data.filterKeys {
                                        it !in
                                            setOf(
                                                "photo",
                                                "fontUri",
                                                "feedUrl",
                                                "dailyBackup",
                                                "contacts",
                                                "themes",
                                            ) &&
                                            !it.startsWith("tree.") &&
                                            !it.startsWith("photoIcon.") &&
                                            !it.startsWith("theme.") &&
                                            it != "widgets" &&
                                            !it.startsWith("last.") &&
                                            !it.startsWith("count.")
                                    }
                                val json =
                                    JSONObject()
                                        .put("schema", 1)
                                        .put(
                                            "values",
                                            JSONObject(
                                                portable.filterValues {
                                                    !it.startsWith("tasker:") &&
                                                        !it.startsWith("activity:")
                                                }
                                            ),
                                        )
                                val blob =
                                    AetherWire.call(
                                        "seal",
                                        JSONObject()
                                            .put("data", json.toString())
                                            .put("password", pwd),
                                    ) as String
                                write(blob.toByteArray())
                                null
                            }
                            "Restore" -> {
                                val plain =
                                    AetherWire.call(
                                        "open",
                                        JSONObject()
                                            .put("data", String(read()))
                                            .put("password", pwd),
                                    ) as String
                                val test = Layout {}
                                test.restore(plain)
                                val clean =
                                    test
                                        .snapshot()
                                        .filterValues {
                                            !it.startsWith("tasker:") && !it.startsWith("activity:")
                                        }
                                        .filterKeys {
                                            it !in
                                                setOf(
                                                    "photo",
                                                    "fontUri",
                                                    "feedUrl",
                                                    "dailyBackup",
                                                    "contacts",
                                                    "themes",
                                                ) &&
                                                !it.startsWith("tree.") &&
                                                !it.startsWith("photoIcon.") &&
                                                !it.startsWith("theme.") &&
                                                it != "widgets" &&
                                                it != "agenda" &&
                                                it != "city" &&
                                                it != "previews" &&
                                                !it.startsWith("host.") &&
                                                !it.startsWith("wide.host.") &&
                                                !it.startsWith("provider.")
                                        }
                                clean +
                                    data.filterKeys {
                                        it in
                                            listOf(
                                                "widgets",
                                                "agenda",
                                                "city",
                                                "previews",
                                                "photo",
                                                "fontUri",
                                                "contacts",
                                                "feedUrl",
                                                "dailyBackup",
                                                "themes",
                                                "appLock",
                                            ) ||
                                            it.startsWith("tree.") ||
                                            it.startsWith("photoIcon.") ||
                                            it.startsWith("theme.") ||
                                            it.startsWith("host.") ||
                                            it.startsWith("wide.host.") ||
                                            it.startsWith("provider.")
                                    }
                            }
                            "Save theme" -> {
                                write(
                                    JSONObject(data.filterKeys { it in themeKeys })
                                        .toString()
                                        .toByteArray()
                                )
                                null
                            }
                            "Load theme" -> {
                                val o = JSONObject(String(read()))
                                data +
                                    themeKeys.filter { o.has(it) }.associateWith { o.getString(it) }
                            }
                            "Import Nova" -> {
                                val opts =
                                    JSONObject()
                                        .put("data", Base64.encodeToString(read(), Base64.NO_WRAP))
                                        .put("dir", ctx.cacheDir.absolutePath)
                                val obj = AetherWire.call("nova", opts) as JSONObject
                                mergeNova(data, apps, obj)
                            }
                            else -> error("Unknown format")
                        }
                    }
                if (result != null) {
                    p.load(result, true)
                    hub.action("Reload")
                }
                hub.message(if (result == null) "Saved" else "Layout updated")
            } catch (e: Exception) {
                hub.message(
                    if (e is dev.aetherflow.bridge.AetherError) e.message.orEmpty()
                    else "Could not read or save this file. Check its format and size."
                )
            }
        }
}

internal fun mergeNova(
    data: Map<String, String>,
    apps: List<Entry>,
    obj: JSONObject,
): Map<String, String> {
    val imported = Layout {}
    imported.load(data)
    val rows = obj.optInt("rows", imported.num("rows", 6)).coerceIn(4, 12)
    val cols = obj.optInt("cols", imported.num("cols", 5)).coerceIn(3, 12)
    imported.set("rows", rows)
    imported.set("cols", cols)
    fun find(raw: String): Entry? {
        val id = android.content.ComponentName.unflattenFromString(raw)?.flattenToString()
        return apps.firstOrNull {
            !it.work && (if (id != null) it.id.substringAfter(":") == id else it.pkg == raw)
        }
    }
    val folders = mutableMapOf<Int, String>()
    fun put(id: String, record: org.json.JSONArray) {
        val parent = record.getInt(4)
        val page = record.getInt(1).coerceIn(0, 14)
        val bucket =
            when (parent) {
                -101 -> "dock"
                -100 -> "desk"
                else -> folders[parent]?.let { "members." + it } ?: return
            }
        imported.save(bucket, imported.list(bucket) + id)
        if (bucket == "desk") {
            imported.set(
                "cell." + id,
                Position(
                    page,
                    record.getInt(2).coerceIn(0, cols - 1) * 2,
                    record.getInt(3).coerceIn(0, rows - 1) * 2,
                ),
            )
            imported.set("pages", maxOf(imported.num("pages", 3), page + 1))
        }
    }
    val groups = obj.optJSONObject("folders") ?: JSONObject()
    groups.keys().forEach { key ->
        val record = groups.getJSONArray(key)
        val name = record.optString(0).trim().ifEmpty { "Folder" }
        val used = imported.list("groups") + listOf("All", "Work", "Private")
        val unique =
            generateSequence(1) { it + 1 }
                .map { if (it == 1) name else "$name $it" }
                .first { it !in used }
        imported.save("groups", imported.list("groups") + unique)
        folders[key.toInt()] = unique
        put("folder:" + unique, record)
    }
    val items = obj.getJSONArray("items")
    for (i in 0 until items.length()) {
        val record = items.getJSONArray(i)
        find(record.getString(0))?.let { put(it.id, record) }
    }
    val hidden = obj.optJSONArray("hidden")
    if (hidden != null)
        imported.save(
            "hidden",
            imported.list("hidden") +
                (0 until hidden.length()).mapNotNull { find(hidden.getString(it))?.id },
        )
    return imported.snapshot()
}

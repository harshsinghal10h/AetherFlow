@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import android.content.ComponentName
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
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
import androidx.core.graphics.drawable.toBitmap
import androidx.window.layout.*
import kotlin.math.*
import kotlinx.coroutines.*
import org.xmlpull.v1.XmlPullParser

/**
 * Icon pack metadata stays in memory for a single scan. Rasterization only happens for visible
 * choices or installed components.
 */
internal class IconSet {
    val mapping = mutableMapOf<String, String>()
    val names = linkedSetOf<String>()
    val backs = mutableListOf<String>()
    var mask: String? = null
    var overlay: String? = null
    var scale = 1f

    fun parse(xml: XmlPullParser) {
        while (xml.next() != XmlPullParser.END_DOCUMENT && names.size < 30000) {
            if (xml.eventType != XmlPullParser.START_TAG) continue
            fun attr(k: String) = xml.getAttributeValue(null, k)
            when (xml.name) {
                "item" -> {
                    val name = attr("drawable") ?: continue
                    if (name.isBlank()) continue
                    names.add(name)
                    val component =
                        attr("component")?.removePrefix("ComponentInfo{")?.removeSuffix("}")
                            ?: continue
                    val full =
                        ComponentName.unflattenFromString(component)?.flattenToString() ?: component
                    mapping[full] = name
                }
                "scale" ->
                    scale =
                        attr("factor")
                            ?.toFloatOrNull()
                            ?.takeIf { it.isFinite() }
                            ?.coerceIn(.2f, 1.5f) ?: 1f
                "iconback" ->
                    for (i in 0 until xml.attributeCount) if (
                        xml.getAttributeName(i).startsWith("img")
                    )
                        backs += xml.getAttributeValue(i)
                "iconmask" -> mask = attr("img1")
                "iconupon" -> overlay = attr("img1")
            }
        }
    }
}

@Suppress("DiscouragedApi")
internal class Pack(val res: Resources, val packageName: String, library: Boolean = false) {
    val set = IconSet()

    init {
        for (resource in if (library) listOf("drawable", "appfilter") else listOf("appfilter")) {
            runCatching {
                val rid = res.getIdentifier(resource, "xml", packageName)
                if (rid != 0) res.getXml(rid).use { set.parse(it) }
                else
                    res.assets.open("$resource.xml").use { input ->
                        val xml = android.util.Xml.newPullParser()
                        xml.setInput(input, null)
                        set.parse(xml)
                    }
            }
        }
    }

    fun item(name: String?): Bitmap? {
        if (name.isNullOrBlank() || name.contains(':') || name.contains('/')) return null
        return runCatching {
                val resource = res.getIdentifier(name, "drawable", packageName)
                if (resource == 0) null else res.getDrawable(resource, null).toBitmap(108, 108)
            }
            .getOrNull()
    }

    fun apply(component: String, original: () -> Bitmap): Bitmap {
        item(set.mapping[component])?.let {
            return it
        }
        val base = original()
        if (set.backs.isEmpty() && set.mask == null && set.overlay == null && set.scale == 1f)
            return base
        val out = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        if (set.backs.isNotEmpty())
            item(set.backs[Math.floorMod(component.hashCode(), set.backs.size)])?.let {
                canvas.drawBitmap(it, 0f, 0f, null)
            }
        val save = canvas.saveLayer(0f, 0f, 108f, 108f, null)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val inset = 54f * (1f - set.scale)
        canvas.drawBitmap(
            base,
            null,
            android.graphics.RectF(inset, inset, 108 - inset, 108 - inset),
            paint,
        )
        item(set.mask)?.let {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            canvas.drawBitmap(it, 0f, 0f, paint)
        }
        canvas.restoreToCount(save)
        item(set.overlay)?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        return out
    }
}

@Composable
fun IconShelf() {
    val ctx = LocalContext.current
    val h = LocalHub.current
    val p = h.prefs
    val e = h.selected ?: return
    var selected by remember { mutableStateOf(h.packs.keys.firstOrNull().orEmpty()) }
    var pack by remember(selected) { mutableStateOf<Pack?>(null) }
    var filter by remember { mutableStateOf("") }
    LaunchedEffect(selected) {
        pack =
            withContext(Dispatchers.IO) {
                runCatching {
                        Pack(
                            ctx.packageManager.getResourcesForApplication(selected),
                            selected,
                            true,
                        )
                    }
                    .getOrNull()
            }
    }
    Glass(Modifier.fillMaxSize(), 30, true) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Option("Back to " + h.label(e)) { h.back() }
            Tabs(h.packs.values.toList(), h.packs[selected].orEmpty()) { choice ->
                selected = h.packs.entries.first { it.value == choice }.key
            }
            Field(filter, "Filter icons") { filter = it }
            val rows =
                remember(pack, filter) {
                    pack?.set?.names.orEmpty().filter { it.contains(filter, true) }.chunked(4)
                }
            LazyColumn(Modifier.weight(1f)) {
                items(rows) { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { name ->
                            key(selected, name) {
                                var bitmap by remember { mutableStateOf<Bitmap?>(null) }
                                LaunchedEffect(pack) {
                                    bitmap = withContext(Dispatchers.IO) { pack?.item(name) }
                                }
                                Column(
                                    Modifier.weight(1f)
                                        .padding(6.dp)
                                        .kinetic({
                                            if (bitmap != null) {
                                                p.set("customPack." + e.id, selected)
                                                p.set("customResource." + e.id, name)
                                                p.set("photoIcon." + e.id, "")
                                                p.set("icons." + e.id, "Original")
                                                h.action("Reload")
                                                h.back()
                                            }
                                        }),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(Modifier.size(50.dp)) {
                                        bitmap?.let {
                                            Image(it.asImageBitmap(), name, Modifier.fillMaxSize())
                                        }
                                    }
                                    Type(name, 11)
                                }
                            }
                        }
                        if (row.size < 4) Spacer(Modifier.weight(4f - row.size))
                    }
                }
                if (rows.isEmpty()) item { Type("No matching icon names", 16) }
            }
        }
    }
}

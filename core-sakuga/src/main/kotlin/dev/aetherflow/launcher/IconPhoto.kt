package dev.aetherflow.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Immutable
data class IconCrop(val x: Int = 50, val y: Int = 50, val zoom: Int = 100) {
    companion object {
        fun from(map: Map<String, String>, id: String) =
            IconCrop(
                map["cropX.$id"]?.toIntOrNull() ?: 50,
                map["cropY.$id"]?.toIntOrNull() ?: 50,
                map["cropZoom.$id"]?.toIntOrNull() ?: 100,
            )
    }

    fun bounds(w: Int, h: Int): Triple<Int, Int, Rect> {
        require(w > 0 && h > 0 && maxOf(w, h).toLong() <= minOf(w, h) * 16L)
        val ratio = 108f * zoom.coerceIn(100, 250) / 100f / minOf(w, h)
        val a = maxOf(108, (w * ratio).roundToInt())
        val b = maxOf(108, (h * ratio).roundToInt())
        val left = (a - 108) * x.coerceIn(0, 100) / 100
        val top = (b - 108) * y.coerceIn(0, 100) / 100
        return Triple(a, b, Rect(left, top, left + 108, top + 108))
    }
}

fun readIconPhoto(context: Context, uri: String, crop: IconCrop): Bitmap? =
    runCatching {
            require(uri.startsWith("content://"))
            ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))
            ) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val (w, h, rect) = crop.bounds(info.size.width, info.size.height)
                decoder.setTargetSize(w, h)
                decoder.crop = rect
            }
        }
        .getOrNull()

@Composable
fun CropEditor(id: String) {
    val hub = LocalHub.current
    val p = hub.prefs
    for ((key, label) in
        listOf(
            "cropX" to "Horizontal position",
            "cropY" to "Vertical position",
            "cropZoom" to "Zoom",
        )) {
        val path = "$key.$id"
        val zoom = key == "cropZoom"
        val min = if (zoom) 100 else 0
        val span = if (zoom) 150 else 100
        val n = p.num(path, if (zoom) 100 else 50, min..min + span)
        Type("$label  $n%", 15, modifier = Modifier.padding(top = 8.dp))
        Track((n - min).toFloat() / span) { p.set(path, min + (it * span).roundToInt()) }
    }
    Action("Apply crop") { hub.action("Reload") }
}

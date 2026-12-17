package dev.aetherflow.launcher

import android.graphics.*
import kotlin.math.*
import kotlin.random.Random

// Deterministic layers of ridgelines and broken light on water. Render once per palette.
object Landscape {
    private val colors =
        listOf(
            listOf("091726", "28435a", "dd8665", "ffda94", "374753", "0a232b", "04151f"),
            listOf("071726", "135165", "7abbb0", "e6ffd7", "1d5054", "092636", "06131d"),
            listOf("191421", "583841", "ce7057", "ffebb0", "64343a", "2a1826", "170e18"),
            listOf("cbdcde", "eedaca", "ffc48e", "fff3cc", "7fa4a2", "42696e", "233846"),
        )

    fun paint(style: Int): Bitmap {
        val c = colors[style.coerceIn(0, 3)].map { Color.parseColor("#" + it) }
        val random = Random(721)
        val bmp = Bitmap.createBitmap(900, 1800, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val canvas = Canvas(bmp)
        p.shader =
            LinearGradient(
                0f,
                0f,
                0f,
                870f,
                intArrayOf(c[0], c[1], c[2], c[3]),
                floatArrayOf(0f, .45f, .86f, 1f),
                Shader.TileMode.CLAMP,
            )
        canvas.drawPaint(p)
        p.shader = null
        repeat(195) {
            p.color = Color.argb(random.nextInt(30, 150), 255, 255, 242)
            canvas.drawCircle(
                random.nextFloat() * 900,
                random.nextFloat() * 500,
                random.nextFloat() * 1.5f,
                p,
            )
        }
        val sun = PointF(643f, 586f)
        p.shader =
            RadialGradient(
                sun.x,
                sun.y,
                370f,
                (c[3] and 0xffffff) or 0x73000000,
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        canvas.drawPaint(p)
        p.shader = null
        p.color = c[3]
        canvas.drawCircle(sun.x, sun.y, 91f, p)
        fun mix(a: Int, b: Int, t: Float) = androidx.core.graphics.ColorUtils.blendARGB(a, b, t)
        for (layer in 0..6) {
            val path = Path().apply { moveTo(0f, 1100f) }
            val phase = random.nextFloat() * 8
            var noise = 0f
            for (i in 0..900) {
                noise = noise * .973f + random.nextFloat() * 3 - 1.5f
                val x = i / 900f
                val y =
                    575 +
                        layer * 74 +
                        sin(phase + 6 * x) * 67 +
                        sin(phase + 13 * x) * 23 +
                        sin(phase + 33 * x) * 9 +
                        noise +
                        sin(x * 96 + phase) * 3 - abs(x - .64f) * 236f
                path.lineTo(i.toFloat(), y)
            }
            path.lineTo(900f, 1150f)
            path.close()
            val top =
                if (layer < 3) mix(c[2], c[4], .29f + layer * .29f)
                else mix(c[4], c[5], (layer - 2) / 4f)
            p.shader =
                LinearGradient(
                    0f,
                    470 + layer * 74f,
                    0f,
                    730 + layer * 74f,
                    top,
                    mix(top, c[2], .25f),
                    Shader.TileMode.CLAMP,
                )
            canvas.drawPath(path, p)
        }
        p.shader =
            LinearGradient(
                0f,
                1010f,
                0f,
                1760f,
                intArrayOf(c[4], c[5], c[6]),
                floatArrayOf(0f, .27f, 1f),
                Shader.TileMode.CLAMP,
            )
        canvas.drawRect(0f, 1010f, 900f, 1800f, p)
        p.shader = null
        repeat(4200) {
            val t = random.nextFloat()
            val y = 1010 + t * 740
            val x =
                if (it % 4 == 0) sun.x + (random.nextFloat() - .5f) * (45 + 260 * t)
                else random.nextFloat() * 900
            val f = exp(-abs(x - sun.x) / (34 + 65 * t)) * (1 - t)
            p.color = if (it % 3 == 0) c[6] else mix(c[1], c[3], f)
            p.alpha = (random.nextInt(15, 56) + 115 * f).toInt()
            p.strokeWidth = random.nextFloat() * (1 + 3 * t)
            canvas.drawLine(x, y, x + random.nextFloat() * (30 + 95 * t), y, p)
        }
        val pixels = IntArray(900 * 1800)
        bmp.getPixels(pixels, 0, 900, 0, 0, 900, 1800)
        for (i in pixels.indices) {
            val a = pixels[i]
            val k = random.nextInt(-5, 6)
            pixels[i] =
                Color.rgb(
                    (Color.red(a) + k).coerceIn(0, 255),
                    (Color.green(a) + k).coerceIn(0, 255),
                    (Color.blue(a) + k).coerceIn(0, 255),
                )
        }
        bmp.setPixels(pixels, 0, 900, 0, 0, 900, 1800)
        return bmp
    }
}

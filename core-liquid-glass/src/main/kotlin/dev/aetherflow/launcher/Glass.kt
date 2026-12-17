@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import android.graphics.RenderEffect as Effect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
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

@Immutable
data class Optics(
    val image: ImageBitmap? = null,
    val view: IntSize = IntSize.Zero,
    val preset: Int = 0,
    val blur: Int = 14,
    val bend: Int = 7,
    val fringe: Int = 2,
    val glint: Int = 24,
    val saver: Boolean = false,
    val shift: Float = 0f,
)

val LocalOptics = staticCompositionLocalOf { Optics() }

fun DrawScope.wallpaper(o: Optics, origin: Offset = Offset.Zero) {
    val img = o.image ?: return
    val w = o.view.width
    val h = o.view.height
    if (w == 0 || h == 0) return
    val scale = max((w + abs(o.shift) * 2) / img.width, h.toFloat() / img.height)
    val dw = (img.width * scale).roundToInt()
    val dh = (img.height * scale).roundToInt()
    drawImage(
        img,
        dstOffset =
            IntOffset(
                ((w - dw) * .5f - origin.x + o.shift).roundToInt(),
                ((h - dh) * .5f - origin.y).roundToInt(),
            ),
        dstSize = IntSize(dw, dh),
    )
}

@androidx.annotation.RequiresApi(31)
private fun surfaceEffect(
    code: String,
    o: Optics,
    size: IntSize,
    r: Float,
    density: Float,
): RenderEffect? {
    val blur =
        if (o.blur > 0)
            Effect.createBlurEffect(o.blur * density, o.blur * density, Shader.TileMode.CLAMP)
        else null
    val lens =
        if (Build.VERSION.SDK_INT >= 33 && code.isNotBlank())
            runCatching {
                    val shader = RuntimeShader(code)
                    shader.setFloatUniform("bounds", size.width.toFloat(), size.height.toFloat())
                    shader.setFloatUniform(
                        "radius",
                        r.coerceAtMost(min(size.width, size.height) * .5f),
                    )
                    shader.setFloatUniform("bevel", 14 * density)
                    shader.setFloatUniform("bend", density * o.bend)
                    shader.setFloatUniform("fringe", o.fringe * .35f * density)
                    shader.setFloatUniform("glint", o.glint * .01f)
                    Effect.createRuntimeShaderEffect(shader, "backdrop")
                }
                .getOrNull()
        else null
    return (if (lens != null && blur != null) Effect.createChainEffect(lens, blur)
        else lens ?: blur)
        ?.asComposeRenderEffect()
}

@Composable
fun Glass(
    modifier: Modifier = Modifier,
    radius: Int = 26,
    dense: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val ink = LocalInk.current
    val o = LocalOptics.current
    val assets = LocalContext.current.assets
    val shape = RoundedCornerShape(radius.dp)
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current.density
    val code =
        remember(assets) {
            if (Build.VERSION.SDK_INT >= 33)
                assets.open("LiquidGlassShader.agsl").bufferedReader().use { it.readText() }
            else ""
        }
    val effect =
        remember(size, o.copy(shift = 0f), radius, density) {
            if (
                size.width > 0 &&
                    size.height > 0 &&
                    !o.saver &&
                    o.preset != 4 &&
                    Build.VERSION.SDK_INT >= 31
            )
                surfaceEffect(code, o, size, radius * density, density)
            else null
        }
    val alpha =
        when {
            dense -> .90f
            o.preset == 2 -> .8f
            o.preset == 1 -> .65f
            effect == null -> .78f
            ink.light -> .63f
            else -> .44f
        }
    Box(
        modifier
            .clip(shape)
            .onGloballyPositioned {
                offset = it.positionInRoot()
                size = it.size
            }
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(.48f), Color.White.copy(.08f), Color.White.copy(.22f))
                ),
                shape,
            )
    ) {
        Canvas(Modifier.matchParentSize().graphicsLayer { renderEffect = effect }) {
            wallpaper(o, offset)
        }
        Box(
            Modifier.matchParentSize()
                .background(ink.base.copy(alpha))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(if (dense) .035f else .13f),
                            Color.Transparent,
                            Color.Black.copy(.04f),
                        )
                    )
                )
        )
        content()
    }
}

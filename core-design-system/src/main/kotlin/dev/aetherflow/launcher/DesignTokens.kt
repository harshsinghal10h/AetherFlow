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
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import dev.aetherflow.coredesignsystem.R
import kotlin.math.*
import kotlinx.coroutines.*

object DesignTokens {
    val space = listOf(4, 8, 12, 16, 24, 32).map { it.dp }

    fun inside(radius: Int, inset: Int) = (radius - inset).coerceAtLeast(4).dp

    val sans = FontFamily(Font(R.font.figtree))
    val serif = FontFamily(Font(R.font.dmserifdisplay))
    val mono = FontFamily(Font(R.font.dmmono))
}

@Immutable
data class Ink(val light: Boolean = false, val accent: Color = Color(0xff96f3dc)) {
    val text = if (light) Color(0xff101922) else Color(0xfffafcfc)
    val base = if (light) Color(0xfff2f6f6) else Color(0xff0c141b)
    val muted = text.copy(alpha = .74f)
}

val LocalInk = staticCompositionLocalOf { Ink() }

@Composable
fun Type(
    text: String,
    size: Int = 16,
    color: Color = LocalInk.current.text,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
    family: FontFamily = DesignTokens.sans,
    lines: Int = 1,
    align: TextAlign = TextAlign.Start,
    shadow: Shadow? = null,
) {
    BasicText(
        text,
        modifier,
        style =
            TextStyle(
                color = color,
                fontSize = size.sp,
                fontWeight = weight,
                shadow = shadow,
                fontFamily = family,
                fontFeatureSettings = "tnum",
                textAlign = align,
                letterSpacing = if (size >= 28) (-.028).em else 0.em,
                lineHeight = (size * if (size >= 28) 1.1 else 1.36).sp,
            ),
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Mark(image: ImageVector, name: String?, size: Int = 22, tint: Color = LocalInk.current.text) {
    Image(image, name, Modifier.size(size.dp), colorFilter = ColorFilter.tint(tint))
}

@Composable
fun Field(
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    edit: (String) -> Unit,
) {
    val ink = LocalInk.current
    BasicTextField(
        value,
        onValueChange = { edit(it.take(512)) },
        modifier,
        singleLine = true,
        textStyle = TextStyle(color = ink.text, fontSize = 17.sp, fontFamily = DesignTokens.sans),
        cursorBrush = SolidColor(ink.accent),
        visualTransformation =
            if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation()
            else androidx.compose.ui.text.input.VisualTransformation.None,
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ink.text.copy(.075f))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Type(hint, 16, ink.muted)
                inner()
            }
        },
    )
}

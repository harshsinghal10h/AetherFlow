@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.SystemClock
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
import dev.aetherflow.bridge.AetherWire
import kotlin.math.*
import kotlinx.coroutines.*

@Composable
fun Player() {
    val h = LocalHub.current
    val c = h.controller ?: return
    val revision = h.mediaRevision
    val state = remember(revision, c) { c.playbackState } ?: return
    if (
        state.state !in
            listOf(
                PlaybackState.STATE_PLAYING,
                PlaybackState.STATE_PAUSED,
                PlaybackState.STATE_BUFFERING,
            )
    )
        return
    val m = remember(revision, c) { c.metadata } ?: return
    val playing = state.state == PlaybackState.STATE_PLAYING
    val art = m.description.iconBitmap ?: m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
    val title = m.description.title?.toString() ?: c.packageName
    val artist = m.description.subtitle?.toString().orEmpty()
    val duration = m.getLong(MediaMetadata.METADATA_KEY_DURATION)
    val tc = c.transportControls
    val ink = LocalInk.current
    var tint by remember(art, ink) { mutableStateOf(ink.accent) }
    LaunchedEffect(art, ink) {
        if (art != null)
            tint =
                withContext(Dispatchers.Default) {
                    runCatching {
                            val px = Bitmap.createScaledBitmap(art, 1, 1, true).getPixel(0, 0)
                            val color = Color(px)
                            val light = AetherWire.palette(px).getBoolean("light")
                            if (light == ink.light) lerp(color, ink.text, .65f) else color
                        }
                        .getOrDefault(ink.accent)
                }
    }
    Glass(Modifier.fillMaxWidth(), 26) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(58.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tint.copy(.18f))
                        .kinetic({ runCatching { c.sessionActivity?.send() } }),
                    contentAlignment = Alignment.Center,
                ) {
                    if (art != null)
                        Image(
                            art.asImageBitmap(),
                            "Album cover",
                            Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    else Mark(Icons.Default.PlayArrow, null, 30, tint)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Type(title, 17, weight = FontWeight.SemiBold)
                    if (artist.isNotEmpty()) Type(artist, 14, ink.muted)
                    Type("Audio output", 12, tint, Modifier.kinetic({ h.action("Audio output") }))
                }
                fun can(flag: Long) = state.actions and flag != 0L
                if (can(PlaybackState.ACTION_SKIP_TO_PREVIOUS))
                    Transport("Previous", -1, false) { tc.skipToPrevious() }
                if (
                    can(PlaybackState.ACTION_PLAY_PAUSE) ||
                        can(if (playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY)
                )
                    Transport(if (playing) "Pause" else "Play", 0, playing) {
                        if (playing) tc.pause() else tc.play()
                    }
                if (can(PlaybackState.ACTION_SKIP_TO_NEXT))
                    Transport("Next", 1, false) { tc.skipToNext() }
            }
            if (duration > 0 && state.actions and PlaybackState.ACTION_SEEK_TO != 0L) {
                var progress by
                    remember(c, revision) {
                        mutableFloatStateOf((state.position.toFloat() / duration).coerceIn(0f, 1f))
                    }
                var scrub by remember { mutableLongStateOf(0) }
                LaunchedEffect(c, revision) {
                    while (playing) {
                        val now = SystemClock.elapsedRealtime()
                        if (now - scrub > 1200 && state.lastPositionUpdateTime > 0)
                            progress =
                                ((state.position +
                                        (now - state.lastPositionUpdateTime) *
                                            state.playbackSpeed) / duration)
                                    .coerceIn(0f, 1f)
                        delay(700)
                    }
                }
                CompositionLocalProvider(LocalInk provides ink.copy(accent = tint)) {
                    Track(progress) {
                        progress = it
                        scrub = SystemClock.elapsedRealtime()
                        tc.seekTo((it * duration).toLong())
                    }
                }
            } else Spacer(Modifier.height(6.dp))
        }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Transport(name: String, direction: Int, playing: Boolean, action: () -> Unit) {
    val ink = LocalInk.current
    Canvas(
        Modifier.size(if (direction == 0) 44.dp else 34.dp)
            .semantics { contentDescription = name }
            .clip(CircleShape)
            .kinetic({ runCatching(action) })
    ) {
        val fg = if (direction == 0) ink.base else ink.text
        if (direction == 0) drawCircle(ink.text)
        val r = if (direction == 0) 9.dp.toPx() else 6.dp.toPx()
        withTransform({ if (direction < 0) scale(-1f, 1f, center) }) {
            if (playing)
                listOf(-.42f, .42f).forEach { x ->
                    drawLine(
                        fg,
                        center + Offset(x * r, -r * .8f),
                        center + Offset(x * r, r * .8f),
                        4.dp.toPx(),
                        StrokeCap.Round,
                    )
                }
            else {
                drawPath(
                    Path().apply {
                        moveTo(center.x - r * .7f, center.y - r)
                        lineTo(center.x + r * .94f, center.y)
                        lineTo(center.x - r * .7f, center.y + r)
                        close()
                    },
                    fg,
                )
                if (direction != 0)
                    drawLine(
                        fg,
                        center + Offset(r, -r),
                        center + Offset(r, r),
                        2.dp.toPx(),
                        StrokeCap.Round,
                    )
            }
        }
    }
}

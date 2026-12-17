@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.aetherflow.launcher

import android.app.Activity
import android.appwidget.*
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.*
import kotlinx.coroutines.*

class SafeWidget(context: Context) : AppWidgetHostView(context) {
    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        runCatching { super.onLayout(changed, left, top, right, bottom) }
            .onFailure { post { updateAppWidget(null) } }
    }

    override fun dispatchDraw(canvas: android.graphics.Canvas) {
        runCatching { super.dispatchDraw(canvas) }
    }
}

class WidgetHostManager(val activity: LauncherActivity, val hub: Hub) {
    val manager = AppWidgetManager.getInstance(activity)
    val host =
        object : AppWidgetHost(activity, 0xAE74) {
            override fun onCreateView(context: Context, id: Int, info: AppWidgetProviderInfo) =
                SafeWidget(context)
        }
    private var pending = -1

    private fun finish(ok: Boolean) {
        if (pending < 0) return
        if (ok && manager.getAppWidgetInfo(pending) != null) {
            hub.prefs.set(
                "provider.$pending",
                manager.getAppWidgetInfo(pending)?.provider?.flattenToString().orEmpty(),
            )
            hub.prefs.set("host.$pending", "Stack")
            hub.prefs.save("widgets", hub.prefs.list("widgets") + pending.toString())
        } else runCatching { host.deleteAppWidgetId(pending) }
        pending = -1
    }

    private val setup =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            finish(it.resultCode == Activity.RESULT_OK)
        }
    private val bind =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode != Activity.RESULT_OK || pending < 0) finish(false) else configure()
        }

    private fun configure() {
        val target = manager.getAppWidgetInfo(pending)?.configure
        if (target == null) finish(true)
        else
            runCatching {
                    setup.launch(
                        Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                            .setComponent(target)
                            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)
                    )
                }
                .onFailure {
                    finish(false)
                    hub.message("This widget could not be configured.")
                }
    }

    fun save(b: Bundle) {
        b.putInt("pendingWidget", pending)
    }

    fun restore(b: Bundle?) {
        pending = b?.getInt("pendingWidget", -1) ?: -1
    }

    fun add() {
        hub.go("Choose widget")
    }

    private fun request(provider: AppWidgetProviderInfo) {
        if (hub.prefs.list("widgets").size >= 8) {
            hub.message("The stack holds eight widgets.")
            return
        }
        runCatching {
                pending = host.allocateAppWidgetId()
                if (manager.bindAppWidgetIdIfAllowed(pending, provider.provider)) configure()
                else
                    bind.launch(
                        Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)
                            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
                    )
                hub.back()
            }
            .onFailure {
                finish(false)
                hub.message("This widget could not be added.")
            }
    }

    @Composable
    fun Providers() {
        var providers by remember {
            mutableStateOf<List<Pair<String, AppWidgetProviderInfo>>?>(null)
        }
        LaunchedEffect(manager) {
            providers =
                withContext(Dispatchers.IO) {
                    runCatching {
                            manager.installedProviders
                                .filter {
                                    it.profile == android.os.Process.myUserHandle() &&
                                        it.widgetCategory and
                                            AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0
                                }
                                .map { it.loadLabel(activity.packageManager).toString() to it }
                                .sortedBy { it.first.lowercase() }
                        }
                        .getOrDefault(emptyList())
                }
        }
        Sheet("Choose widget") {
            if (providers?.isEmpty() == true) Type("No home widgets are available.", 16, lines = 2)
            providers.orEmpty().forEach { (label, provider) ->
                Option(label, provider.provider.packageName) { request(provider) }
            }
        }
    }

    fun remove(id: String) {
        id.toIntOrNull()?.let { runCatching { host.deleteAppWidgetId(it) } }
        val p = hub.prefs
        p.save("widgets", p.list("widgets") - id)
        p.load(
            p.snapshot().filterKeys {
                it !in
                    listOf(
                        "host.$id",
                        "provider.$id",
                        "front.$id",
                        "cell.widget:$id",
                        "wide.cell.widget:$id",
                    )
            },
            true,
        )
        for (bucket in listOf("desk", "wide.desk")) p.save(bucket, p.list(bucket) - "widget:$id")
    }

    @Suppress("DEPRECATION")
    @Composable
    fun Live(token: String, modifier: Modifier) {
        val id = token.toIntOrNull() ?: return
        BoxWithConstraints(
            modifier
                .clip(RoundedCornerShape(18.dp))
                .padding(if (hub.prefs.yes("widgetPadding", true)) 8.dp else 0.dp)
        ) {
            val w = maxWidth.value.toInt().coerceAtLeast(1)
            val height = maxHeight.value.toInt().coerceAtLeast(1)
            key(id) {
                AndroidView(
                    factory = { ctx ->
                        runCatching<View> {
                                host.createView(
                                    ctx,
                                    id,
                                    requireNotNull(manager.getAppWidgetInfo(id)),
                                )
                            }
                            .getOrElse {
                                TextView(ctx).apply { setText(R.string.widget_unavailable) }
                            }
                    },
                    modifier = Modifier.fillMaxSize(),
                    update = { v ->
                        if (v is AppWidgetHostView) {
                            if (!hub.prefs.yes("widgetPadding", true)) v.setPadding(0, 0, 0, 0)
                            runCatching { v.updateAppWidgetSize(null, w, height, w, height) }
                        }
                    },
                )
            }
        }
    }

    @Composable
    fun Stack() {
        val p = hub.prefs
        val ids = p.list("widgets").filter { p.str("host.$it", "Stack") == "Stack" }
        if (ids.isEmpty()) return
        val pager = rememberPagerState { ids.size }
        val height = p.num("widgetHeight", 164, 80..340)
        val seconds = p.num("rotateSeconds", 30, 10..120)
        LaunchedEffect(ids, p.yes("rotateStack"), seconds) {
            if (ids.size > 1 && p.yes("rotateStack"))
                while (isActive) {
                    delay(seconds * 1000L)
                    if (
                        !pager.isScrollInProgress &&
                            activity.lifecycle.currentState.isAtLeast(
                                androidx.lifecycle.Lifecycle.State.RESUMED
                            )
                    )
                        pager.animateScrollToPage((pager.currentPage + 1) % ids.size)
                }
        }
        Glass(
            Modifier.fillMaxWidth().height(height.dp).pointerInput(Unit) {
                detectTapGestures(onLongPress = { hub.go("Widgets") })
            }
        ) {
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { ids[it] }) { i ->
                Live(ids[i], Modifier.fillMaxSize())
            }
            if (ids.size > 1)
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    repeat(ids.size) {
                        Box(
                            Modifier.size(5.dp)
                                .background(
                                    Color.White.copy(if (it == pager.currentPage) 1f else .4f),
                                    CircleShape,
                                )
                        )
                    }
                }
        }
    }
}

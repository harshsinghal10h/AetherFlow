package dev.aetherflow.launcher

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.drawToBitmap
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherTest {
    @get:Rule val ui = createAndroidComposeRule<LauncherActivity>()

    @Test
    fun navigate() {
        val activity = ui.activity
        val h = activity.hub
        ui.waitUntil(30000) { h.loaded }
        ui.runOnIdle {
            val source =
                activity.assets.open("LiquidGlassShader.agsl").bufferedReader().use {
                    it.readText()
                }
            RuntimeShader(source).apply {
                setFloatUniform("bounds", 300f, 160f)
                for (name in listOf("radius", "bevel", "bend", "fringe", "glint")) setFloatUniform(
                    name,
                    1f,
                )
            }
            val names =
                listOf(
                    "Calendar",
                    "Camera",
                    "Clock",
                    "Mail",
                    "Maps",
                    "Music",
                    "Notes",
                    "Photos",
                    "Settings",
                )
            h.apps = names.map { Entry(it, it, it, android.os.Process.myUserHandle(), null) }
            h.prefs.set("icons", "Glass")
            h.prefs.save("favorites", names.take(6))
            h.prefs.save("desk", names)
            h.prefs.save("dock", names.takeLast(4))
            names.forEachIndexed { i, n ->
                h.prefs.set("cell." + n, Position(0, i % 3 * 2, i / 3 * 2 + 2))
            }
            makeIndex(h.apps, h.prefs.snapshot())
        }
        fun capture(name: String) {
            ui.waitForIdle()
            ui.runOnIdle {
                val dir = File("build/screens")
                dir.mkdirs()
                val image = activity.window.decorView.drawToBitmap()
                File(dir, "$name.png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
        ui.onNodeWithText("Calendar").assertIsDisplayed()
        capture("flow")
        ui.onNodeWithText("Search").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("72F to C")
        ui.waitUntil(10000) { ui.onAllNodesWithText("22.22 °C").fetchSemanticsNodes().isNotEmpty() }
        capture("search")
        ui.runOnIdle { h.go("Home") }
        ui.onNodeWithContentDescription("All apps").performClick()
        ui.onNodeWithText("Camera").assertExists()
        capture("drawer")
        ui.runOnIdle { h.action("Canvas") }
        ui.onNodeWithText("Calendar").assertExists()
        capture("canvas")
        ui.onNodeWithContentDescription("Launcher settings").performClick()
        ui.onNodeWithText("Theme Studio").performScrollTo().performClick()
        ui.onNodeWithText("Wallpaper").assertExists()
        capture("theme")
        ui.runOnIdle {
            h.prefs.set("ink", "Light")
            h.prefs.set("style", 3)
            h.go("Home")
        }
        ui.onNodeWithText("Calendar").assertIsDisplayed()
        capture("day")
        ui.runOnIdle {
            h.prefs.set("ink", "Black")
            h.go("Apps")
        }
        ui.onNodeWithText("Camera").assertExists()
        capture("black")
        ui.runOnIdle {
            h.prefs.set("ink", "Dark")
            h.go("Glass")
        }
        ui.onNodeWithText("Prism").performClick()
        ui.runOnIdle { assertEquals(3, h.prefs.num("glass", 0)) }
        ui.runOnIdle { h.action("Hybrid") }
        ui.onNodeWithText("Calendar").assertExists()
        ui.runOnIdle {
            val copy = Layout {}
            copy.restore(h.prefs.export())
            assertEquals("Hybrid", copy.str("mode"))
            assertEquals(6, copy.list("favorites").size)
            copy.wide = true
            assertTrue(copy.list("favorites").isEmpty())
            h.prefs.save("groups", listOf("Essentials", "Travel"))
            h.prefs.save("members.Essentials", h.apps.map { it.id })
            h.prefs.save("members.Travel", listOf("Maps", "Camera"))
            h.prefs.set("folderCols", 2)
            h.prefs.set("folderRows", 2)
            h.prefs.set("preview", "Ring")
            h.prefs.set("shape", "Flower")
            h.prefs.set("icons", "Adaptive")
            h.openGroup("Essentials")
        }
        ui.onNodeWithText("Page 1 of 3").assertExists()
        capture("folder")
        ui.runOnIdle {
            h.prefs.set("keepMain", false)
            h.prefs.set("drawerFolders", true)
            h.prefs.set("bottomTabs", true)
            h.prefs.set("drawer", "Grid")
            h.go("Apps")
        }
        ui.onNodeWithText("Calendar").assertDoesNotExist()
        ui.onNodeWithText("All").assertExists()
        capture("groups")
        ui.runOnIdle {
            h.prefs.set("keepMain", true)
            h.prefs.set("drawerFolders", false)
            h.prefs.set("drawer", "Wave")
        }
        ui.onNode(hasSetTextAction()).performTextInput("Cam")
        ui.onNodeWithText("Camera").assertExists()
        ui.onNodeWithText("Calendar").assertDoesNotExist()
        ui.runOnIdle { h.go("Gestures") }
        ui.onNodeWithText("Pinch in").performScrollTo().performClick()
        ui.onNodeWithText("Search").performClick()
        ui.runOnIdle {
            assertEquals("Search", h.prefs.str("pinchIn"))
            h.prefs.set("dockLoop", true)
            h.prefs.set("dockPages", 2)
            h.prefs.set("bar", "Inside dock")
            h.prefs.set("dockStyle", "Arc")
            h.prefs.set("indicatorStyle", "Progress")
            h.prefs.set("scrollWall", "Parallax")
            h.prefs.set("icons", "Glass")
            h.prefs.set("shape", "Round")
            h.prefs.set("gridIcon", 58)
            h.action("Canvas")
        }
        ui.onNodeWithContentDescription("Launcher settings").assertIsDisplayed()
        capture("dock")
        ui.runOnIdle {
            h.action("Dock overlay")
            assertTrue(h.dockRevealed)
            h.action("page:2")
            assertEquals(1, h.page)
            h.prefs.save("profiles", listOf("Study"))
            h.prefs.save("focus.Study", listOf("Music"))
            h.action("profile:Study")
            assertFalse(h.visible.any { it.id == "Music" })
            h.action("Focus")
            assertTrue(h.visible.any { it.id == "Music" })
            h.go("Saved themes")
        }
        ui.onNode(hasSetTextAction()).performTextInput("Classroom")
        ui.onNodeWithText("Save current theme").performClick()
        ui.onNodeWithText("Classroom").assertExists()
        ui.runOnIdle {
            h.prefs.set("bar", "Above dock")
            h.prefs.set("dockOverlay", false)
            h.action("Flow")
            h.prefs.set("railMode", "Hidden")
            h.prefs.set("handles", true)
        }
        ui.onAllNodesWithContentDescription("Drag to reorder").onFirst().performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(0f, 120f))
            moveBy(androidx.compose.ui.geometry.Offset(0f, 82f))
            up()
        }
        ui.runOnIdle { assertNotEquals("Calendar", h.prefs.list("favorites").first()) }
    }

    @Test
    fun gestureTargetsAndPrivacy() {
        val h = ui.activity.hub
        ui.waitUntil(30000) { h.loaded }
        ui.runOnIdle {
            val user = android.os.Process.myUserHandle()
            h.apps = listOf("Phone", "Settings", "Calendar").map { Entry(it, it, it, user, null) }
            h.shortcuts = listOf(Entry("Settings|network", "Network", "Settings", user, null))
            h.prefs.save("favorites", h.apps.map { it.id })
            h.prefs.save("hidden", listOf("Settings"))
            h.prefs.set("orbLeft", "Gestures")
            h.prefs.set("swipeDown.Phone", "Wellbeing")
            h.prefs.set("right.Calendar", "Groups")
            h.action("Flow")
            assertTrue(h.resolve(listOf("Settings", "Settings|network")).isEmpty())
        }
        ui.onNodeWithText("Settings").assertDoesNotExist()
        ui.onNodeWithText("Calendar").performTouchInput { swipeRight() }
        ui.runOnIdle {
            assertEquals("Groups", h.route)
            h.go("Home")
        }
        ui.onNodeWithText("Phone").performTouchInput {
            swipe(center, center + androidx.compose.ui.geometry.Offset(0f, 260f), 240)
        }
        ui.runOnIdle {
            assertEquals("Wellbeing", h.route)
            h.go("Home")
        }
        ui.onNodeWithContentDescription("Quick action").performTouchInput {
            swipe(center, center - androidx.compose.ui.geometry.Offset(240f, 0f), 240)
        }
        ui.runOnIdle {
            assertEquals("Gestures", h.route)
            h.go("Home")
        }
    }

    @Test
    fun placementUsesSpansAndLayoutLock() {
        val h = ui.activity.hub
        ui.waitUntil(30000) { h.loaded }
        ui.runOnIdle {
            h.prefs.set("cols", 4)
            h.prefs.set("rows", 4)
            h.prefs.save("desk", emptyList())
            h.place("widget:42", Position(0, 0, 0, 6, 4))
            h.place("tile", Position(0, 0, 0))
        }
        ui.waitUntil(30000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            h.position("tile") != null
        }
        ui.runOnIdle {
            val widget = requireNotNull(h.position("widget:42"))
            val tile = requireNotNull(h.position("tile"))
            assertEquals("Desktop", h.prefs.str("host.42"))
            assertEquals(6, widget.w)
            assertEquals(4, widget.h)
            assertTrue(tile.x >= widget.w || tile.y >= widget.h)
            h.prefs.set("locked", true)
            h.place("widget:42", Position(0, 2, 2))
            assertEquals(widget, h.position("widget:42"))
        }
    }

    @Test
    fun fastScrollAndGroupCovers() {
        val h = ui.activity.hub
        ui.waitUntil(30000) { h.loaded }
        ui.runOnIdle {
            val user = android.os.Process.myUserHandle()
            h.apps =
                (1..80).map {
                    val name = "Tool " + it.toString().padStart(2, '0')
                    Entry(name, name, name, user, null)
                }
            h.prefs.set("drawer", "List")
            h.prefs.set("drawerThumb", true)
            h.prefs.set("drawerRail", false)
            h.prefs.save("groups", listOf("Travel"))
            h.prefs.save("members.Travel", listOf(h.apps.first().id))
            h.go("Apps")
        }
        ui.onNodeWithContentDescription("Fast scroll").performTouchInput {
            swipe(topCenter, bottomCenter, 320)
        }
        ui.onNodeWithText("Tool 80").assertIsDisplayed()
        ui.runOnIdle {
            h.group = "Travel"
            h.go("Folder options")
        }
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextInput("TX")
        ui.runOnIdle { assertEquals("TX", h.prefs.str("coverText.Travel")) }
        ui.onNodeWithText("Choose cover photo").assertExists()
    }

    @Suppress("DEPRECATION")
    @Test
    fun noticeRankingAndChannelControls() {
        val h = ui.activity.hub
        ui.waitUntil(30000) { h.loaded }
        ui.runOnIdle {
            val user = android.os.Process.myUserHandle()
            val app = Entry("Mail", "Mail", "org.example.mail", user, null)
            val notification =
                android.app.Notification.Builder(ui.activity, "mail")
                    .setContentTitle("Inbox")
                    .build()
            val n =
                android.service.notification.StatusBarNotification(
                    app.pkg,
                    app.pkg,
                    11,
                    null,
                    10001,
                    1,
                    0,
                    notification,
                    user,
                    123L,
                )
            h.notices = listOf(n)
            h.prefs.set("hideSilent", true)
            h.channels =
                mapOf(
                    n.key to NoticeChannel(android.app.NotificationManager.IMPORTANCE_LOW, "Mail")
                )
            assertTrue(h.fromApp(app).isEmpty())
            h.channels =
                mapOf(
                    n.key to NoticeChannel(android.app.NotificationManager.IMPORTANCE_HIGH, "Mail")
                )
            assertEquals(listOf(n), h.fromApp(app))
            h.prefs.set(n.channelKey(), true)
            assertFalse(h.acceptsNotice(n))
            assertTrue(h.fromApp(app).isEmpty())
            h.prefs.set(n.channelKey(), false)
            h.prefs.save("digest", listOf(app.id))
            assertTrue(h.acceptsNotice(n))
            assertTrue(h.fromApp(app).isEmpty())
        }
    }

    @Test
    fun photosAndBadgeColors() {
        val (w, h, rect) = IconCrop(100, 0, 200).bounds(800, 400)
        assertEquals(432, w)
        assertEquals(216, h)
        assertEquals(android.graphics.Rect(324, 0, 432, 108), rect)
        assertTrue(runCatching { IconCrop().bounds(1024, 2) }.isFailure)
        val b = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        val fallback = androidx.compose.ui.graphics.Color.Blue
        assertEquals(fallback, iconPalette(b, fallback))
        b.eraseColor(android.graphics.Color.RED)
        assertEquals(androidx.compose.ui.graphics.Color.Red, iconPalette(b, fallback))
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h720dp-land-mdpi")
    fun wideLayoutIsIndependent() {
        val activity = ui.activity
        val h = activity.hub
        ui.waitUntil(30000) { h.loaded && h.prefs.wide }
        ui.runOnIdle {
            h.prefs.set("mode", "Hybrid")
            h.prefs.save("favorites", listOf("Calendar", "Camera"))
            assertEquals("Hybrid", h.prefs.snapshot()["wide.mode"])
            assertNotEquals("Hybrid", h.prefs.snapshot()["mode"])
            h.apps =
                listOf("Calendar", "Camera").map {
                    Entry(it, it, it, android.os.Process.myUserHandle(), null)
                }
            h.action("Flow")
        }
        ui.onNodeWithText("Calendar").assertIsDisplayed()
        ui.runOnIdle {
            val dir = File("build/screens")
            dir.mkdirs()
            val image = activity.window.decorView.drawToBitmap()
            File(dir, "wide-flow.png").outputStream().use {
                assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
    }
}

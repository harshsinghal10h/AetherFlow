package dev.aetherflow.launcher

import android.graphics.Bitmap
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
@Config(sdk = [29], qualifiers = "w360dp-h740dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompatibilityTest {
    // API 29 Robolectric does not grant the AndroidX signature permission at install time.
    // Check that the merged manifest requests it before modeling the system grant.
    @get:Rule(order = 0)
    val installPermission =
        object : org.junit.rules.ExternalResource() {
            override fun before() {
                val app = org.robolectric.RuntimeEnvironment.getApplication()
                val permission = app.packageName + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
                val info =
                    app.packageManager.getPackageInfo(
                        app.packageName,
                        android.content.pm.PackageManager.GET_PERMISSIONS,
                    )
                assertTrue(permission in info.requestedPermissions.orEmpty())
                org.robolectric.Shadows.shadowOf(app).grantPermissions(permission)
            }
        }

    @get:Rule(order = 1) val ui = createAndroidComposeRule<LauncherActivity>()

    @Test
    fun android10HomeAndDrawer() {
        val activity = ui.activity
        val h = activity.hub
        ui.waitUntil(30000) { h.loaded }
        ui.runOnIdle {
            assertEquals(29, android.os.Build.VERSION.SDK_INT)
            assertFalse(h.prefs.wide)
            val user = android.os.Process.myUserHandle()
            h.apps =
                listOf("Phone", "Camera", "Messages", "Maps", "Music", "Clock").map {
                    Entry(it, it, it, user, null)
                }
            h.prefs.save("favorites", h.apps.map { it.id })
            h.prefs.set("icons", "Glass")
            h.action("Flow")
        }
        ui.onNodeWithText("Camera").assertIsDisplayed()
        ui.runOnIdle {
            val dir = File("build/screens")
            dir.mkdirs()
            val image = activity.window.decorView.drawToBitmap()
            File(dir, "android10-fallback.png").outputStream().use {
                assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        ui.onNodeWithContentDescription("All apps").performClick()
        ui.onNodeWithText("Clock").assertIsDisplayed()
        ui.runOnIdle { h.action("Canvas") }
        ui.onNodeWithContentDescription("Launcher settings").assertIsDisplayed()
    }
}

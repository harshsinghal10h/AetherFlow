package dev.aetherflow.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.ZonedDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FeatureTest {
    @Test
    fun layoutReorderingAndFolderDrop() {
        val p = Layout {}
        p.save("desk", listOf("a", "b", "c"))
        p.move("desk", "c", -99)
        assertEquals(listOf("c", "a", "b"), p.list("desk"))
        p.set("cell.b", Position(1, 3, 4))
        val folder = p.groupDrop("a", "b")
        assertEquals("Folder 1", folder)
        assertEquals(listOf("b", "a"), p.list("members.$folder"))
        assertEquals("1,3,4,2,2", p.str("cell.folder:$folder"))
        assertEquals(listOf("c", "folder:$folder"), p.list("desk"))
        p.set("locked", true)
        assertNull(p.groupDrop("c", "folder:$folder"))
        p.set("locked", false)
        p.groupDrop("c", "folder:$folder")
        assertEquals(listOf("b", "a", "c"), p.list("members.$folder"))
        p.wide = true
        assertTrue(p.list("desk").isEmpty())
    }

    @Test
    fun themeProfileDoesNotReplaceLayout() {
        val p = Layout {}
        p.set("clock", "Mono")
        p.set("mode", "Flow")
        p.saveTheme("Evening")
        p.set("mode", "Hybrid")
        p.set("clock", "Pill")
        p.set("dim", 45)
        p.useTheme("Evening")
        assertEquals("Mono", p.str("clock"))
        assertEquals("Hybrid", p.str("mode"))
        assertEquals(26, p.num("dim", 26))
        assertTrue(withinHours(0, 20, 7))
        assertFalse(withinHours(7, 20, 7))
        assertFalse(withinHours(18, 7, 18))
        assertTrue(withinHours(8, 7, 18))
    }

    @Test
    fun rollingSnapshotsAreBoundedAndPrivate() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val timestamp = 1700000000000L
        repeat(8) {
            Snapshots.save(
                ctx,
                mapOf("pages" to it.toString(), "count.example" to "800"),
                timestamp + it,
            )
        }
        val list = Snapshots.list(ctx)
        assertEquals(5, list.size)
        assertEquals(mapOf("pages" to "7"), Snapshots.read(ctx, list.first()))
        assertEquals(mapOf("pages" to "3"), Snapshots.read(ctx, list.last()))
        assertTrue(runCatching { Snapshots.read(ctx, "../layout.json") }.isFailure)
    }

    @Test
    fun scheduleRollsOverMidnight() {
        val now = ZonedDateTime.parse("2025-01-12T08:00:00+05:30")
        val hours = listOf("invalid", "9", "13", "18", "21")
        assertEquals(
            now.minusDays(1).withHour(21).toInstant().toEpochMilli(),
            latestDigest(hours, now),
        )
        assertEquals(
            now.withHour(13).toInstant().toEpochMilli(),
            latestDigest(hours, now.withHour(13)),
        )
        assertEquals(0L, latestDigest(emptyList(), now))
    }

    @Test
    fun sessionsExcludeIdleAndResetAtBreak() {
        val t = 1700000000000L
        val usage = SessionHistory()
        usage.event("news", t, true)
        usage.event("news", t + 8 * 60000, false)
        usage.event("news", t + 10 * 60000, true)
        assertEquals(10, usage.minutes(t + 12 * 60000)["news"])
        usage.event("news", t + 12 * 60000, false)
        assertEquals(0, usage.minutes(t + 18 * 60000)["news"])
        usage.event("news", t + 20 * 60000, true)
        assertEquals(1, usage.minutes(t + 21 * 60000)["news"])
    }

    @Test
    fun migrationMapsFoldersAndWorkProfiles() {
        val user = android.os.Process.myUserHandle()
        val apps =
            listOf("a", "b", "c").map { Entry("0:$it/$it.Main", it, it, user, null) } +
                Entry("11:a/a.Main", "Work A", "a", user, null, true)
        val json =
            JSONObject()
                .put("folders", JSONObject().put("71", JSONArray(listOf("Reading", 2, 3, 1, -100))))
                .put("hidden", JSONArray(listOf("c/.Main")))
                .put(
                    "items",
                    JSONArray(
                        listOf(listOf("a/.Main", 0, 0, 0, 71), listOf("b/.Main", 0, 0, 0, -101))
                    ),
                )
        val p = Layout {}
        p.load(mergeNova(emptyMap(), apps, json))
        assertEquals(listOf("0:a/a.Main"), p.list("members.Reading"))
        assertEquals(listOf("0:b/b.Main"), p.list("dock"))
        assertEquals(listOf("0:c/c.Main"), p.list("hidden"))
        assertEquals(Position(2, 6, 2), Position.read(p.str("cell.folder:Reading")))
    }

    @Test
    fun packLayersAndAliases() {
        val parser = android.util.Xml.newPullParser()
        parser.setInput(
            """<resources><item component="ComponentInfo{p/.Demo}" drawable="example"/><iconback img1="tile" img2="tile2"/><iconmask img1="mask"/><iconupon img1="shine"/><scale factor="0.78"/></resources>"""
                .reader()
        )
        val set = IconSet()
        set.parse(parser)
        assertEquals("example", set.mapping["p/p.Demo"])
        assertEquals(listOf("tile", "tile2"), set.backs)
        assertEquals("mask", set.mask)
        assertEquals("shine", set.overlay)
        assertEquals(.78f, set.scale, .001f)
    }

    @Test
    fun feedSafetyAndFormats() {
        val rss =
            "<rss><channel><item><title>Rock &amp; Roll</title><link>https://example.org/read</link></item><item><title>Invalid</title><link>intent://other</link></item></channel></rss>"
        assertEquals(listOf(FeedItem("Rock & Roll", "https://example.org/read")), parseNews(rss))
        val atom =
            """<feed xmlns="http://www.w3.org/2005/Atom"><entry><title>News</title><link rel="alternate" href="https://example.org/1"/></entry></feed>"""
        assertEquals("News", parseNews(atom).single().title)
        assertTrue(runCatching { news("file:///abc") }.isFailure)
    }
}

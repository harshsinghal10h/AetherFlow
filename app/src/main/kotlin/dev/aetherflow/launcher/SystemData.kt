package dev.aetherflow.launcher

import android.Manifest
import android.app.usage.UsageStatsManager
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract.Instances
import android.text.format.DateFormat
import java.net.URL
import java.util.Date
import org.json.JSONObject

fun agenda(ctx: Context): String {
    if (
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) !=
            PackageManager.PERMISSION_GRANTED
    )
        return ""
    val now = System.currentTimeMillis()
    val uri = Instances.CONTENT_URI.buildUpon()
    ContentUris.appendId(uri, now)
    ContentUris.appendId(uri, now + 86400000)
    return ctx.contentResolver
        .query(
            uri.build(),
            arrayOf(Instances.TITLE, Instances.BEGIN, Instances.ALL_DAY),
            "visible = 1",
            null,
            "begin ASC",
        )
        ?.use {
            if (!it.moveToFirst()) ""
            else {
                val time =
                    if (it.getInt(2) == 1) "All day"
                    else DateFormat.getTimeFormat(ctx).format(Date(it.getLong(1)))
                val mins = (it.getLong(1) - now) / 60000L
                time +
                    "   " +
                    it.getString(0).orEmpty() +
                    (if (it.getInt(2) == 0 && mins in 1..120) " · in $mins min" else "")
            }
        }
        .orEmpty()
}

fun screenTime(ctx: Context): Map<String, Int> {
    val midnight =
        java.time.LocalDate.now()
            .atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    return ctx.getSystemService(UsageStatsManager::class.java)
        .queryAndAggregateUsageStats(midnight, System.currentTimeMillis())
        .mapValues { (it.value.totalTimeInForeground / 60000).toInt() }
}

fun weather(city: String, fahrenheit: Boolean): Pair<String, String> {
    fun json(url: String): JSONObject {
        val con =
            URL(url).openConnection().apply {
                connectTimeout = 8000
                readTimeout = 8000
            }
        return con.getInputStream().bufferedReader().use { JSONObject(it.readText()) }
    }
    val loc =
        json("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + Uri.encode(city))
            .getJSONArray("results")
            .getJSONObject(0)
    val base =
        "https://api.open-meteo.com/v1/forecast?timezone=auto&hourly=temperature_2m,precipitation_probability&current=temperature_2m,weather_code&daily=temperature_2m_min,temperature_2m_max&latitude=" +
            loc.getDouble("latitude") +
            "&longitude=" +
            loc.getDouble("longitude")
    val data = json(base + if (fahrenheit) "&temperature_unit=fahrenheit" else "")
    val now = data.getJSONObject("current")
    val desc =
        when (now.getInt("weather_code")) {
            0 -> "Clear"
            1,
            2 -> "Partly cloudy"
            3 -> "Cloudy"
            45,
            48 -> "Fog"
            in 71..77,
            85,
            86 -> "Snow"
            in 95..99 -> "Storms"
            else -> "Rain"
        }
    val daily = data.getJSONObject("daily")
    val rows =
        (0..6).joinToString("\n") { i ->
            val date =
                java.time.LocalDate.parse(daily.getJSONArray("time").getString(i))
                    .format(java.time.format.DateTimeFormatter.ofPattern("EEE d"))
            val low = daily.getJSONArray("temperature_2m_min").getDouble(i).toInt()
            val high = daily.getJSONArray("temperature_2m_max").getDouble(i).toInt()
            "$date       $low°   –   $high°"
        }
    val hourly = data.getJSONObject("hourly")
    val times = hourly.getJSONArray("time")
    val start =
        (0 until times.length()).lastOrNull { times.getString(it) <= now.getString("time") } ?: 0
    val next =
        (start until minOf(start + 6, times.length())).joinToString("\n") { i ->
            val t = times.getString(i).substringAfter("T")
            val temperature = hourly.getJSONArray("temperature_2m").getDouble(i).toInt()
            val rain = hourly.getJSONArray("precipitation_probability").optInt(i, 0)
            "$t     $temperature°    $rain% rain"
        }
    return (now.getDouble("temperature_2m").toInt().toString() + "°  " + desc) to
        (loc.getString("name") + "\n\n" + next + "\n\n" + rows)
}

/** Carry brief activity changes inside the same session, but not the time spent away. */
internal class SessionHistory {
    private val active = mutableMapOf<String, Long>()
    private val elapsed = mutableMapOf<String, Long>()
    private val ended = mutableMapOf<String, Long>()

    fun event(pkg: String, at: Long, resume: Boolean) {
        if (resume) {
            if (at - (ended[pkg] ?: 0L) > 300000L) elapsed[pkg] = 0
            active.putIfAbsent(pkg, at)
        } else {
            val start = active.remove(pkg) ?: return
            elapsed[pkg] = (elapsed[pkg] ?: 0L) + (at - start).coerceAtLeast(0)
            ended[pkg] = at
        }
    }

    fun minutes(now: Long): Map<String, Int> {
        return elapsed.keys.associateWith { pkg ->
            if (pkg !in active && now - (ended[pkg] ?: 0L) > 300000L) 0
            else
                (((elapsed[pkg] ?: 0L) + (now - (active[pkg] ?: now)).coerceAtLeast(0)) / 60000)
                    .toInt()
        }
    }
}

fun sessionMinutes(ctx: Context): Map<String, Int> {
    val now = System.currentTimeMillis()
    val events =
        ctx.getSystemService(UsageStatsManager::class.java).queryEvents(now - 86400000L, now)
    val e = android.app.usage.UsageEvents.Event()
    val history = SessionHistory()
    while (events.hasNextEvent()) {
        events.getNextEvent(e)
        when (e.eventType) {
            android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ->
                history.event(e.packageName, e.timeStamp, true)
            android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED ->
                history.event(e.packageName, e.timeStamp, false)
        }
    }
    return history.minutes(now)
}

fun latestDigest(hours: List<String>, now: java.time.ZonedDateTime): Long {
    return hours
        .mapNotNull { it.toIntOrNull()?.takeIf { hr -> hr in 0..23 } }
        .maxOfOrNull { hour ->
            val t = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
            (if (t.isAfter(now)) t.minusDays(1) else t).toInstant().toEpochMilli()
        } ?: 0L
}

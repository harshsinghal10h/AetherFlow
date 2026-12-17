package dev.aetherflow.launcher

import android.accessibilityservice.AccessibilityService
import android.app.*
import android.app.role.RoleManager
import android.content.*
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.util.AtomicFile
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import dev.aetherflow.bridge.AetherWire
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.*

class LauncherActivity : ComponentActivity() {
    lateinit var hub: AndroidHub
    lateinit var widgets: WidgetHostManager
    lateinit var files: Files
    lateinit var sessions: MediaSessionBridge
    private val contactRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            hub.prefs.set("contacts", ok)
            if (!ok) hub.message("Contact search is off.")
        }

    fun contacts() {
        contactRequest.launch(android.Manifest.permission.READ_CONTACTS)
    }

    private val torchRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            if (allowed) toggleLight()
            else hub.message("Camera access is required to switch the flashlight.")
        }
    private var torch = false

    fun toggleLight() {
        if (
            checkSelfPermission(android.Manifest.permission.CAMERA) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            torchRequest.launch(android.Manifest.permission.CAMERA)
            return
        }
        runCatching {
                val cameras = getSystemService(android.hardware.camera2.CameraManager::class.java)
                val id =
                    cameras.cameraIdList.first {
                        cameras
                            .getCameraCharacteristics(it)
                            .get(
                                android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE
                            ) == true
                    }
                cameras.setTorchMode(id, !torch)
                torch = !torch
            }
            .onFailure { hub.message("Flashlight unavailable.") }
    }

    private val calendarRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            hub.prefs.set("agenda", ok)
            if (ok) hub.refreshContext() else hub.message("Calendar access is off.")
        }

    fun calendar() {
        calendarRequest.launch(android.Manifest.permission.READ_CALENDAR)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hub = AndroidHub(this)
        widgets = WidgetHostManager(this, hub)
        widgets.restore(savedInstanceState)
        files = Files(this, hub)
        sessions = MediaSessionBridge(this, hub)
        hub.initialize()
        setContent { Launcher(hub, widgets) }
    }

    override fun onStart() {
        super.onStart()
        runCatching { widgets.host.startListening() }
        sessions.start()
        if (hub.loaded) {
            hub.reload()
            hub.refreshContext()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        widgets.save(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onStop() {
        hub.unlocked = false
        hub.privateApps = emptyList()
        if (hub.route == "Hidden apps") hub.go("Home")
        sessions.stop()
        runCatching { widgets.host.stopListening() }
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (hub.route == "Home" && hub.page == hub.defaultPage())
            hub.action(hub.prefs.str("homeTap", "Home"))
        else hub.go("Home")
    }

    override fun onDestroy() {
        hub.close()
        super.onDestroy()
    }
}

@Stable
class AndroidHub(
    private val ctx: LauncherActivity,
    private val writes: Channel<Map<String, String>> = Channel(Channel.CONFLATED),
) : Hub(Layout({ writes.trySend(it) })) {
    private val scope = ctx.lifecycleScope
    private val repo =
        AppRepository(
            ctx,
            { reload() },
            { pkg -> if (prefs.yes("autoAdd") && !prefs.yes("locked")) pendingApps.add(pkg) },
        )
    private val stack = mutableListOf<String>()
    private var scanJob: Job? = null
    private var weatherJob: Job? = null
    private val file = AtomicFile(File(ctx.filesDir, "layout.json"))
    private var sessions: Map<String, Int> = emptyMap()
    private var lastWeather = ""
    private var updated = 0L
    private val placements = kotlinx.coroutines.sync.Mutex()
    private val pendingApps = mutableSetOf<String>()
    private var overrideBreak: String? = null

    fun defaultPage() =
        if (mode == "Flow") 0 else prefs.num("default", 0, 0..(prefs.num("pages", 3, 1..15) - 1))

    fun initialize() {
        CoroutineScope(Dispatchers.IO).launch {
            for (snapshot in writes) {
                runCatching {
                        val bytes = JSONObject(snapshot).toString().toByteArray()
                        val out = file.startWrite()
                        try {
                            out.write(bytes)
                            file.finishWrite(out)
                        } catch (t: Exception) {
                            file.failWrite(out)
                            throw t
                        }
                    }
                    .onFailure {
                        withContext(Dispatchers.Main) { message("Could not save layout.") }
                    }
            }
        }
        scope.launch {
            val state =
                withContext(Dispatchers.IO) {
                    runCatching {
                            val obj = JSONObject(String(file.readFully()))
                            obj.keys().asSequence().associateWith { obj.getString(it) }
                        }
                        .getOrDefault(emptyMap())
                }
            prefs.load(state)
            if (prefs.yes("dailyBackup")) runCatching { Snapshots.schedule(ctx, true) }
            refreshSnapshots()
            page = defaultPage()
            repo.service.registerCallback(repo)
            reload()
            refreshContext()
        }
        scope.launch {
            AetherNotificationListener.updates.collect {
                channels = it.channels
                notices = it.items
                checkDigest()
            }
        }
        scope.launch {
            while (isActive) {
                delay(60000)
                checkDigest()
            }
        }
    }

    fun refreshSnapshots() {
        scope.launch { snapshots = withContext(Dispatchers.IO) { Snapshots.list(ctx) } }
    }

    fun snapshot() {
        val data = prefs.snapshot()
        scope.launch {
            val ok =
                withContext(Dispatchers.IO) { runCatching { Snapshots.save(ctx, data) }.isSuccess }
            refreshSnapshots()
            message(if (ok) "Snapshot saved" else "Snapshot failed")
        }
    }

    private fun restoreSnapshot(id: String) {
        scope.launch {
            val result =
                withContext(Dispatchers.IO) { runCatching { Snapshots.read(ctx, id) }.getOrNull() }
            if (result == null) {
                message("Snapshot unreadable.")
                return@launch
            }
            val sameDevice =
                prefs.snapshot().filterKeys {
                    it in
                        setOf(
                            "agenda",
                            "previews",
                            "widgets",
                            "dailyBackup",
                            "contacts",
                            "city",
                            "feedUrl",
                            "appLock",
                            "hidden",
                            "private",
                        )
                }
            val restored =
                result.filterKeys {
                    it !in
                        setOf(
                            "agenda",
                            "previews",
                            "widgets",
                            "dailyBackup",
                            "contacts",
                            "city",
                            "feedUrl",
                            "appLock",
                            "hidden",
                            "private",
                        )
                }
            prefs.load(restored + sameDevice, true)
            go("Home")
            reload()
            refreshContext()
            message("Snapshot restored")
        }
    }

    fun close() {
        runCatching { repo.service.unregisterCallback(repo) }
        writes.close()
    }

    fun reload() {
        scanJob?.cancel()
        scanJob =
            scope.launch {
                val pack = prefs.str("pack")
                val data =
                    withContext(Dispatchers.IO) {
                        runCatching { repo.scan(pack, prefs.snapshot()) }.getOrNull()
                    }
                if (data != null) {
                    apps = data.apps
                    shortcuts = data.shortcuts
                    packs = data.packs
                    profiles = data.profiles
                    privateApps = data.privateApps
                    if (apps.isNotEmpty() && prefs.str("favorites").isEmpty()) {
                        val patterns =
                            listOf(
                                "dialer",
                                "messag",
                                "camera",
                                "chrome",
                                "browser",
                                "mail",
                                "music",
                                "maps",
                                "photos",
                                "settings",
                            )
                        val first =
                            patterns.mapNotNull { q ->
                                apps.find { !it.work && it.pkg.contains(q, true) }
                            }
                        val start = (first + apps.filter { !it.work }).distinctBy { it.id }.take(6)
                        prefs.save("favorites", start.map { it.id })
                        if (prefs.str("dock").isEmpty())
                            prefs.save("dock", start.take(4).map { it.id })
                        if (prefs.str("desk").isEmpty()) {
                            prefs.save("desk", start.map { it.id })
                            start.forEachIndexed { i, e ->
                                prefs.set("cell." + e.id, Position(0, i % 3 * 2, i / 3 * 2 + 4))
                            }
                        }
                    }
                    if (pendingApps.isNotEmpty()) {
                        val newApps =
                            visible.filter {
                                !it.work && it.pkg in pendingApps && it.id !in prefs.list("desk")
                            }
                        pendingApps.clear()
                        newApps.forEach {
                            place(it.id, Position(if (mode == "Hybrid") 1 else defaultPage(), 0, 0))
                        }
                    }
                    index()
                } else message("Could not read installed apps.")
                loaded = true
            }
    }

    private fun index() {
        val snapshot = prefs.snapshot()
        val rows = entries
        scope.launch(Dispatchers.Default) { makeIndex(rows, snapshot) }
    }

    fun checkDigest() {
        val slot = latestDigest(prefs.list("digestHours"), java.time.ZonedDateTime.now())
        val read = prefs.str("digestRead").toLongOrNull() ?: 0L
        val chosen =
            visible.filter {
                it.id in prefs.list("digest") &&
                    it.id !in prefs.list("private") &&
                    it.id !in prefs.list("appLock")
            }
        digestDue =
            !focus &&
                slot > read &&
                notices.any { n ->
                    acceptsNotice(n) &&
                        n.postTime in (read + 1)..slot &&
                        chosen.any { it.pkg == n.packageName && it.user == n.user }
                }
    }

    fun refreshContext() {
        checkDigest()
        if (prefs.yes("sessionLimit"))
            scope.launch {
                sessions =
                    withContext(Dispatchers.IO) {
                        runCatching { sessionMinutes(ctx) }.getOrDefault(emptyMap())
                    }
            }
        val show = prefs.yes("agenda")
        scope.launch {
            val info =
                withContext(Dispatchers.IO) {
                    (if (show) runCatching { agenda(ctx) }.getOrNull() else null) to
                        runCatching { screenTime(ctx) }.getOrNull()
                }
            agenda = info.first.orEmpty()
            usage = info.second.orEmpty()
        }
        val city = prefs.str("city")
        val f = prefs.yes("fahrenheit")
        if (city.isBlank()) {
            weatherJob?.cancel()
            weather = ""
            forecast = ""
            lastWeather = ""
            return
        }
        if (lastWeather == city + f && SystemClock.elapsedRealtime() - updated < 1800000) return
        weatherJob?.cancel()
        weatherJob =
            scope.launch {
                val result =
                    withContext(Dispatchers.IO) { runCatching { weather(city, f) }.getOrNull() }
                weather = result?.first ?: ""
                forecast = result?.second ?: "Check your city name or network connection."
                if (result != null) {
                    lastWeather = city + f
                    updated = SystemClock.elapsedRealtime()
                }
            }
    }

    override fun go(screen: String) {
        dockRevealed = false
        pull = 0f
        if (screen == "Summary") {
            prefs.set("digestRead", System.currentTimeMillis())
            digestDue = false
        }
        if (screen == "Home") {
            stack.clear()
            page = defaultPage()
            unlocked = false
        } else if (route != screen) stack.add(route)
        route = screen
    }

    override fun back() {
        if (route == "Hidden apps") unlocked = false
        route = stack.removeLastOrNull() ?: "Home"
    }

    override fun message(s: String) {
        Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()
    }

    override fun setPaused(profile: Profile, paused: Boolean) {
        if (profile.privateSpace && paused) {
            privateApps = emptyList()
            repo.clear()
        }
        scope.launch {
            val changed =
                withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.getSystemService(UserManager::class.java)
                            .requestQuietModeEnabled(paused, profile.user)
                    }
                }
            if (changed.isFailure)
                message("Set AetherFlow as your default home app to manage profiles.")
            delay(500)
            reload()
        }
    }

    override fun launch(e: Entry) {
        if (e.id.startsWith("folder:")) {
            val first =
                resolve(prefs.list("members." + e.name)).firstOrNull {
                    !it.id.startsWith("folder:")
                }
            if (first != null && prefs.yes("cover." + e.name)) launch(first) else openGroup(e.name)
            return
        }
        if (e.id.substringBefore("|") in blocked) {
            message("This app is paused during focus.")
            return
        }
        if (e.id.substringBefore("|") in prefs.list("appLock") || e.id in prefs.list("appLock")) {
            unlock("Open " + label(e)) { launchChecked(e) }
        } else launchChecked(e)
    }

    private fun launchChecked(e: Entry) {
        val parent = apps.find { it.pkg == e.pkg && it.user == e.user }
        if ((e.id in hidden || parent?.id in hidden) && !unlocked) {
            action("Hidden apps")
            return
        }
        val session = prefs.yes("sessionLimit")
        val mins = if (session) sessions[e.pkg] ?: 0 else usage[e.pkg] ?: 0
        val paused = (prefs.str("pauseUntil").toLongOrNull() ?: 0) > System.currentTimeMillis()
        if (e.id.substringBefore("|") in prefs.list("distract") && overrideBreak != e.id) {
            scope.launch {
                val args =
                    JSONObject().put("minutes", mins).put("limit", prefs.num("limit", 15, 1..240))
                val nudge =
                    withContext(Dispatchers.Default) {
                        (AetherWire.call("triage", args) as JSONObject).getBoolean("break")
                    }
                if (nudge || paused) {
                    breakMinutes = mins
                    selected = e
                    go("Pause")
                } else start(e)
            }
        } else start(e)
    }

    private fun start(e: Entry) {
        overrideBreak = null
        runCatching {
                val options =
                    when (prefs.str("launchFx")) {
                        "Zoom" ->
                            ActivityOptions.makeScaleUpAnimation(
                                    ctx.window.decorView,
                                    ctx.window.decorView.width / 2,
                                    ctx.window.decorView.height / 2,
                                    1,
                                    1,
                                )
                                .toBundle()
                        "Slide" ->
                            ActivityOptions.makeCustomAnimation(
                                    ctx,
                                    android.R.anim.slide_in_left,
                                    android.R.anim.fade_out,
                                )
                                .toBundle()
                        "Reveal" ->
                            ActivityOptions.makeClipRevealAnimation(
                                    ctx.window.decorView,
                                    ctx.window.decorView.width / 2,
                                    ctx.window.decorView.height / 2,
                                    8,
                                    8,
                                )
                                .toBundle()
                        else -> null
                    }
                val shortcut = e.shortcut
                if (shortcut != null) repo.service.startShortcut(shortcut, null, options)
                else
                    repo.service.startMainActivity(
                        requireNotNull(ComponentName.unflattenFromString(e.id.substringAfter(":"))),
                        e.user,
                        null,
                        options,
                    )
                if (e !in privateApps) {
                    prefs.set("count." + e.id, prefs.num("count." + e.id, 0, 0..1000000) + 1)
                    prefs.set("last." + e.id, System.currentTimeMillis())
                }
                if (route != "Folder" || prefs.yes("autoClose", true)) go("Home")
            }
            .onFailure {
                message("This app is unavailable.")
                reload()
            }
    }

    override fun place(id: String, p: Position) {
        if (prefs.yes("locked")) {
            message("Unlock the grid in Desktop settings.")
            return
        }
        val wide = prefs.wide
        scope.launch {
            placements.lock()
            try {
                if (wide != prefs.wide || prefs.yes("locked")) return@launch
                val active = prefs.list("desk")
                val taken = JSONArray()
                active
                    .filter { it != id }
                    .mapNotNull(::position)
                    .filter { it.page == p.page }
                    .forEach { taken.put(JSONArray(listOf(it.x, it.y, it.w, it.h))) }
                val args =
                    JSONObject()
                        .put("w", p.w)
                        .put("h", p.h)
                        .put("x", p.x)
                        .put("y", p.y)
                        .put("cols", prefs.num("cols", 5, 3..12) * 2)
                        .put("rows", prefs.num("rows", 6, 4..12) * 2)
                        .put("half", prefs.yes("half", true))
                        .put("overlap", prefs.yes("overlap"))
                        .put("taken", taken)
                val fit = withContext(Dispatchers.Default) { AetherWire.fit(args) }
                if (fit == null) {
                    message("This page is full.")
                    return@launch
                }
                if (wide != prefs.wide || prefs.yes("locked")) return@launch
                if (id.startsWith("widget:")) prefs.set("host." + id.drop(7), "Desktop")
                prefs.set("cell." + id, p.copy(x = fit.getInt(0), y = fit.getInt(1)))
                prefs.save("desk", active - id + id)
                if (id !in active) message("Added to page " + (p.page + 1))
            } finally {
                placements.unlock()
            }
        }
    }

    override fun document(action: String, password: String) = ctx.files.choose(action, password)

    override fun dismiss(n: StatusBarNotification) {
        runCatching { AetherNotificationListener.service?.cancelNotification(n.key) }
    }

    override fun reply(n: StatusBarNotification, a: Notification.Action, text: String) {
        runCatching {
                val result = Intent()
                val inputs = a.remoteInputs
                val input = inputs?.firstOrNull { it.allowFreeFormInput }
                if (input != null) {
                    require(text.isNotBlank())
                    RemoteInput.addResultsToIntent(
                        inputs,
                        result,
                        Bundle().apply { putCharSequence(input.resultKey, text) },
                    )
                    RemoteInput.setResultsSource(result, RemoteInput.SOURCE_FREE_FORM_INPUT)
                }
                a.actionIntent.send(ctx, 0, result)
                if (input != null) message("Reply sent")
            }
            .onFailure { message("Open the app to complete this action.") }
    }

    @Suppress("DEPRECATION")
    private fun unlock(title: String = "Hidden apps", after: (() -> Unit)? = null) {
        val builder = BiometricPrompt.Builder(ctx).setTitle(title)
        if (Build.VERSION.SDK_INT >= 30)
            builder.setAllowedAuthenticators(
                android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        else builder.setDeviceCredentialAllowed(true)
        builder
            .build()
            .authenticate(
                CancellationSignal(),
                ctx.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult
                    ) {
                        if (after != null) {
                            after()
                            return
                        }
                        unlocked = true
                        go("Hidden apps")
                    }

                    override fun onAuthenticationError(code: Int, errString: CharSequence) {
                        message(errString.toString())
                    }
                },
            )
    }

    private fun openActivity(raw: String, adjacent: Boolean = false) {
        val target = ComponentName.unflattenFromString(raw) ?: return
        val parent = visible.firstOrNull { it.pkg == target.packageName && !it.work }
        if (
            parent == null ||
                apps.any { !it.work && it.pkg == target.packageName && it.id in hidden + blocked }
        ) {
            message("Activity unavailable.")
            return
        }
        val info = ctx.packageManager.getActivityInfo(target, 0)
        require(info.exported && info.enabled && info.permission.isNullOrBlank())
        val intent = Intent(Intent.ACTION_MAIN).setComponent(target)
        if (adjacent)
            intent.addFlags(
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_MULTIPLE_TASK
            )
        val run = {
            runCatching { ctx.startActivity(intent) }.onFailure { message("Activity unavailable.") }
            Unit
        }
        if (apps.any { !it.work && it.pkg == target.packageName && it.id in prefs.list("appLock") })
            unlock("Open " + label(parent), run)
        else run()
    }

    override fun action(name: String) {
        val app = selected
        fun open(intent: Intent) = ctx.startActivity(intent)
        runCatching {
                when (name) {
                    "Categorize" -> {
                        val candidates = visible.filterNot { it.work }
                        scope.launch {
                            val categories =
                                withContext(Dispatchers.IO) {
                                    candidates.groupBy { e ->
                                        val cat =
                                            runCatching {
                                                    ctx.packageManager
                                                        .getApplicationInfo(e.pkg, 0)
                                                        .category
                                                }
                                                .getOrDefault(-1)
                                        android.content.pm.ApplicationInfo.getCategoryTitle(
                                                ctx,
                                                cat,
                                            )
                                            ?.toString()
                                    }
                                }
                            var total = 0
                            categories.forEach { (name, items) ->
                                if (
                                    name != null &&
                                        items.size > 1 &&
                                        name !in
                                            prefs.list("groups") + listOf("All", "Work", "Private")
                                ) {
                                    prefs.save("groups", prefs.list("groups") + name)
                                    prefs.save("members.$name", items.map { it.id })
                                    total++
                                }
                            }
                            message(
                                if (total == 0) "No more categories with at least two apps."
                                else "Created $total groups"
                            )
                        }
                    }
                    "Default launcher" -> {
                        val roles = ctx.getSystemService(RoleManager::class.java)
                        if (roles.isRoleHeld(RoleManager.ROLE_HOME))
                            open(Intent(Settings.ACTION_HOME_SETTINGS))
                        else open(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                    }
                    "Assistant" -> open(Intent(Intent.ACTION_ASSIST))
                    "Notification access" ->
                        open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    "Usage access" -> open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    "Accessibility" -> open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    "Quick settings" -> open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                    "Notifications",
                    "Recents" -> go(name)
                    "Voice" ->
                        open(Intent(android.speech.RecognizerIntent.ACTION_VOICE_SEARCH_HANDS_FREE))
                    "Camera" ->
                        open(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                    "Audio output" -> open(Intent(Settings.Panel.ACTION_VOLUME))
                    "Do not disturb" -> {
                        val n = ctx.getSystemService(NotificationManager::class.java)
                        if (!n.isNotificationPolicyAccessGranted)
                            open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                        else
                            n.setInterruptionFilter(
                                if (
                                    n.currentInterruptionFilter ==
                                        NotificationManager.INTERRUPTION_FILTER_ALL
                                )
                                    NotificationManager.INTERRUPTION_FILTER_PRIORITY
                                else NotificationManager.INTERRUPTION_FILTER_ALL
                            )
                    }
                    "Flashlight" -> ctx.toggleLight()
                    "Adjacent" ->
                        if (app != null && !app.work) openActivity(app.id.substringAfter(":"), true)
                    "Quick note" -> go("Cards")
                    "Dock overlay" -> {
                        if (mode == "Flow") {
                            message("Switch to Canvas or Hybrid to show the dock.")
                        } else {
                            prefs.set("dockOn", true)
                            prefs.set("dockOverlay", true)
                            if (mode == "Hybrid") prefs.set("hybridDock", true)
                            if (route != "Home") go("Home")
                            dockRevealed = !dockRevealed
                        }
                    }
                    "Add page" -> {
                        val n = prefs.num("pages", 3, 1..15)
                        if (n < 15 && !prefs.yes("locked")) {
                            prefs.set("pages", n + 1)
                            if (mode == "Flow") mode = "Hybrid"
                            go("Home")
                            page = n
                        } else message("The layout is locked or has 15 pages.")
                    }
                    "Snapshot" -> snapshot()
                    "Daily backups" -> {
                        val next = !prefs.yes("dailyBackup")
                        if (runCatching { Snapshots.schedule(ctx, next) }.getOrDefault(false))
                            prefs.set("dailyBackup", next)
                        else message("Scheduling failed.")
                    }
                    "Five minutes" -> {
                        prefs.set("pauseUntil", System.currentTimeMillis() + 300000L)
                        go("Home")
                        message("Break started for five minutes.")
                    }
                    "Lock screen" -> {
                        if (
                            AetherAccessibilityService.current?.performGlobalAction(
                                AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
                            ) != true
                        )
                            go("Gestures")
                    }
                    "Contacts access" -> ctx.contacts()
                    "Calendar access" -> ctx.calendar()
                    "Calendar" ->
                        open(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(
                                    "content://com.android.calendar/time/" +
                                        System.currentTimeMillis()
                                ),
                            )
                        )
                    "Alarm" -> open(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))
                    "Wi-Fi" -> open(Intent(Settings.ACTION_WIFI_SETTINGS))
                    "Bluetooth" -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    "Android settings" -> open(Intent(Settings.ACTION_SETTINGS))
                    "App info" ->
                        if (app != null)
                            repo.service.startAppDetailsActivity(
                                ComponentName.unflattenFromString(
                                    app.id.substringAfter(":").substringBefore("|")
                                )!!,
                                app.user,
                                null,
                                null,
                            )
                    "Uninstall" ->
                        if (app != null && !app.work)
                            open(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.pkg)))
                    "Reload" -> {
                        repo.clear()
                        reload()
                        refreshContext()
                    }
                    "Refresh" -> {
                        lastWeather = ""
                        refreshContext()
                    }
                    "Reindex" -> index()
                    "Add widget" -> ctx.widgets.add()
                    "Hidden apps" -> unlock()
                    "Remove lock" ->
                        if (app != null)
                            unlock("Remove app lock") {
                                if (app.id in prefs.list("appLock")) prefs.toggle("appLock", app.id)
                            }
                    "Focus" -> {
                        focusName = ""
                        focus = !focus
                        go("Home")
                        message(if (focus) "Focus is on" else "Focus is off")
                    }
                    "Continue" ->
                        if (app != null) {
                            overrideBreak = app.id
                            launch(app)
                        }
                    "Switch mode" -> {
                        mode = if (mode == "Flow") "Canvas" else "Flow"
                        go("Home")
                    }
                    "Frame rate" -> prefs.set("fps", !prefs.yes("fps"))
                    "Flow",
                    "Canvas",
                    "Hybrid" -> {
                        mode = name
                        go("Home")
                    }
                    "None" -> Unit
                    else ->
                        if (name.startsWith("activity:")) openActivity(name.drop(9))
                        else if (name.startsWith("tasker:")) {
                            val task = name.drop(7)
                            require(task.isNotBlank() && task.length <= 90)
                            ctx.sendBroadcast(
                                Intent("net.dinglisch.android.taskerm.ACTION_TASK")
                                    .setPackage("net.dinglisch.android.taskerm")
                                    .putExtra("task_name", task)
                                    .putExtra("version_number", "1.1")
                            )
                        } else if (name.startsWith("forget:tree.")) {
                            val key = name.drop(7)
                            val uri = prefs.str(key)
                            prefs.set(key, "")
                            if (
                                prefs.snapshot().none {
                                    it.key.startsWith("tree.") && it.value == uri
                                }
                            )
                                runCatching {
                                    ctx.contentResolver.releasePersistableUriPermission(
                                        Uri.parse(uri),
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                    )
                                }
                        } else if (name.startsWith("restore:")) restoreSnapshot(name.drop(8))
                        else if (name.startsWith("group:") && name.drop(6) in prefs.list("groups"))
                            openGroup(name.drop(6))
                        else if (name.startsWith("profile:")) {
                            val profile =
                                prefs.list("profiles").firstOrNull { it.equals(name.drop(8), true) }
                            if (profile != null) {
                                focusName = profile
                                focus = true
                                go("Home")
                                message("Focus · $profile")
                            } else message("Create this profile in Wellbeing.")
                        } else if (name.startsWith("page:")) {
                            if (mode == "Flow") mode = "Canvas"
                            go("Home")
                            page =
                                (name.drop(5).toInt() - 1).coerceIn(
                                    0,
                                    prefs.num("pages", 3, 1..15) - 1,
                                )
                        } else if (name.startsWith("dial:") || name.startsWith("sms:")) {
                            val number =
                                name
                                    .substringAfter(":")
                                    .filter { it.isDigit() || it == '+' }
                                    .take(24)
                            val dial = name.startsWith("dial:")
                            open(
                                Intent(
                                    if (dial) Intent.ACTION_DIAL else Intent.ACTION_SENDTO,
                                    Uri.fromParts(if (dial) "tel" else "smsto", number, null),
                                )
                            )
                        } else if (name.startsWith("app:"))
                            entries.find { it.id == name.drop(4) }?.let { launch(it) }
                                ?: message("App unavailable")
                        else if (name in routes) go(name)
                }
            }
            .onFailure { message("This action is unavailable on your device.") }
    }
}

val routes =
    listOf(
        "Home",
        "Search",
        "Apps",
        "Settings",
        "Cards",
        "Summary",
        "Widgets",
        "Theme Studio",
        "Backup",
        "Gestures",
        "Desktop",
        "Wellbeing",
        "Glass",
        "Weather",
        "Drawer",
        "Arcade",
        "Favorites",
        "Labs",
        "Groups",
        "Permissions",
        "Quick layout",
        "Appearance",
        "Feed",
        "Badges",
        "Search bar",
        "Folder style",
        "News",
    )

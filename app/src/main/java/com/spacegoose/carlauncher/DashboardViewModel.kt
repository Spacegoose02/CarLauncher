package com.spacegoose.carlauncher

import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import com.spacegoose.carlauncher.assistant.AssistantCommand
import com.spacegoose.carlauncher.assistant.Brain
import com.spacegoose.carlauncher.assistant.CarAssistant
import com.spacegoose.carlauncher.assistant.CarBriefing
import com.spacegoose.carlauncher.assistant.ClaudeConversation
import com.spacegoose.carlauncher.assistant.CommandResult
import com.spacegoose.carlauncher.assistant.LauncherHands
import com.spacegoose.carlauncher.assistant.SpeechInput
import com.spacegoose.carlauncher.assistant.Voice
import com.spacegoose.carlauncher.maps.LaunchOutcome
import com.spacegoose.carlauncher.maps.LaunchStrategy
import com.spacegoose.carlauncher.maps.MapApp
import com.spacegoose.carlauncher.maps.MapLaunchMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.spacegoose.carlauncher.apps.AppEntry
import com.spacegoose.carlauncher.apps.AppRepository
import com.spacegoose.carlauncher.settings.LauncherSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import com.spacegoose.carlauncher.integrations.sports.Scores
import com.spacegoose.carlauncher.headsup.HeadsUp
import com.spacegoose.carlauncher.headsup.HeadsUpItem
import com.spacegoose.carlauncher.headsup.Place
import android.text.format.DateFormat
import com.spacegoose.carlauncher.integrations.sports.TeamPick
import com.spacegoose.carlauncher.layout.DashboardLayout
import com.spacegoose.carlauncher.layout.WidgetType
import com.spacegoose.carlauncher.vehicle.GeoPoint
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import android.os.SystemClock
import com.spacegoose.carlauncher.daynight.SunPosition
import com.spacegoose.carlauncher.phone.QuickContact
import com.spacegoose.carlauncher.settings.DrivingMode
import com.spacegoose.carlauncher.vehicle.obd.PairedDevice
import com.spacegoose.carlauncher.vehicle.obd.TroubleCodeReport

class DashboardViewModel(app: Application) : AndroidViewModel(app) {
    val graph: AppGraph = (app as CarLauncherApp).graph

    private val _settingsLoaded = kotlinx.coroutines.flow.MutableStateFlow(false)

    /**
     * False until the saved settings have been read. The dashboard waits for it, so a cold start (the car
     * starting) doesn't flash the default layout and colours before switching to the chosen ones.
     */
    val settingsLoaded: StateFlow<Boolean> = _settingsLoaded

    val settings: StateFlow<LauncherSettings> =
        graph.settings.settings
            .onEach { _settingsLoaded.value = true }
            .stateIn(viewModelScope, SharingStarted.Eagerly, LauncherSettings())

    val apps: StateFlow<List<AppEntry>> = graph.apps.apps
    val nowPlaying = graph.media.nowPlaying
    val hasNotificationAccess = graph.media.hasNotificationAccess
    val wavelengthInstalled = graph.media.wavelengthInstalled
    val speed = graph.vehicle.speed
    val speedStatus = graph.vehicle.status
    val position = graph.vehicle.position

    // Phone module
    val contacts = graph.contacts.contacts
    val contactsAllowed = graph.contacts.hasPermission
    val recentCalls = graph.contacts.recents

    // Car data module (Bluetooth OBD-II)
    val obdReading = graph.obd.reading
    val obdStatus = graph.obd.status
    val troubleCodes = graph.obd.troubleCodes

    /** Night where the car is (from the GPS position, or the clock until there is one), checked every minute. */
    val isNight: StateFlow<Boolean> = combine(position, minuteTicker()) { p, now ->
        SunPosition.isNight(p?.lat, p?.lon, now)
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, SunPosition.isNight(null, null, System.currentTimeMillis()))

    /** Whether the car counts as moving: on above 12 km/h, off after a minute stopped. */
    val moving: StateFlow<Boolean> = graph.drive.moving

    /** Bigger buttons: always, or while the car is moving, depending on the driving mode setting. */
    val drivingMode: StateFlow<Boolean> = combine(settings, moving) { s, moving ->
        when (s.drivingMode) {
            DrivingMode.OFF -> false
            DrivingMode.ALWAYS -> true
            DrivingMode.WHEN_MOVING -> moving
        }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** The trip computer. */
    val trip = graph.trips.trip

    fun resetTrip() = graph.trips.reset()

    /** The photo behind the cards when the background is "Your photo". */
    val wallpaperPhoto = kotlinx.coroutines.flow.MutableStateFlow<androidx.compose.ui.graphics.ImageBitmap?>(null)

    fun setWallpaperPhoto(context: Context, uri: android.net.Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { graph.wallpaper.save(uri) }
            if (!ok) {
                android.widget.Toast.makeText(context, "Couldn't use that picture", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            wallpaperPhoto.value = withContext(Dispatchers.IO) { graph.wallpaper.load() }
            updateSettings { it.copy(background = com.spacegoose.carlauncher.settings.BackgroundStyle.PHOTO) }
        }
    }

    fun iconPacks(context: Context) = com.spacegoose.carlauncher.apps.IconPacks.installed(context)

    /** The big clock shown when parked and left alone. */
    var ambientOpen by mutableStateOf(false)

    private var lastStartActionsAt = 0L

    /** Between onStart and onStop: the OBD adapter only connects while the dashboard is showing. */
    private var started = false

    /** Layouts and themes from the config server (the cached copy until a sync finishes). */
    val serverConfig = graph.config.config
    val configStatus = graph.config.status
    val configSyncing = graph.config.syncing

    val weather = graph.weather.state
    val sports = graph.sports.state

    /** The heads-up strip above the dock: check engine, weather alerts, rain on the way, live games, drive times. */
    val headsUp: StateFlow<List<HeadsUpItem>> = combine(
        combine(settings, weather, sports, graph.driveTimes.times, minuteTicker()) { s, w, sp, drives, now ->
            { engine: TroubleCodeReport, msgs: List<com.spacegoose.carlauncher.notifications.IncomingMessage> ->
                if (!s.headsUpStrip) emptyList<HeadsUpItem>()
                else HeadsUp.pick(
                    w.now, sp.rows, drives, now,
                    use24h = DateFormat.is24HourFormat(getApplication()), engine = engine, messages = msgs,
                )
            }
        },
        graph.obd.troubleCodes,
        com.spacegoose.carlauncher.notifications.NotificationHub.messages,
        graph.maintenance.state,
    ) { pick, engine, msgs, care ->
        val items = pick(engine, msgs)
        val s = settings.value
        // Maintenance that's due takes the strip's last place, behind anything time-critical.
        val chip = if (!s.headsUpStrip) null
        else HeadsUp.maintenance(com.spacegoose.carlauncher.vehicle.maintenance.Maintenance.statuses(care, System.currentTimeMillis()), s.speedUnit == SpeedUnit.MPH)
        if (chip == null) items else (items.take(HeadsUp.MAX_ITEMS - 1) + chip)
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val dockApps: StateFlow<List<AppEntry>> = combine(settings, apps) { s, list -> resolveDock(s, list) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    var drawerOpen by mutableStateOf(false)
    var settingsOpen by mutableStateOf(false)
    /** The full-screen car view (live graphs, trouble codes, maintenance) and its tab; null when closed. */
    var carTab by mutableStateOf<com.spacegoose.carlauncher.ui.CarTab?>(null)
    /** The full-screen now-playing view. */
    var nowPlayingOpen by mutableStateOf(false)
    var mapStatus by mutableStateOf<String?>(null)

    /** True after the map opened inside its box this session; Home then puts it back there. */
    var mapInBox = false
        private set

    /** The map pane's bounds in screen pixels, for the floating-window fallback. */
    var mapPaneBounds: Rect? = null

    /** The map fills the dashboard; the cards are put away until it is turned off. */
    var mapOnly by mutableStateOf(false)

    /** The map box holds the other app picked for it ([LauncherSettings.boxApp]) rather than the map app. */
    var boxShowsApp by mutableStateOf(false)

    /** The map shortcut apps, in their saved order. */
    val mapShortcuts: StateFlow<List<AppEntry>> = combine(settings, apps) { s, list ->
        s.mapShortcuts.mapNotNull { k -> list.firstOrNull { it.key == k } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The Android Auto and CarPlay buttons, with the installed app each one opens. */
    val projectionButtons: StateFlow<List<com.spacegoose.carlauncher.ui.ProjectionButton>> = combine(settings, apps) { s, list ->
        if (!s.projectionButtons) return@combine emptyList()
        val installed = list.map { com.spacegoose.carlauncher.projection.InstalledApp(it.packageName, it.label) }
        com.spacegoose.carlauncher.projection.ProjectionKind.entries.map { kind ->
            val pkg = com.spacegoose.carlauncher.projection.Projection.pick(kind, projectionChoice(s, kind), installed)
            com.spacegoose.carlauncher.ui.ProjectionButton(kind, pkg?.let { p -> list.firstOrNull { it.packageName == p }?.label })
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun projectionChoice(s: LauncherSettings, kind: com.spacegoose.carlauncher.projection.ProjectionKind) = when (kind) {
        com.spacegoose.carlauncher.projection.ProjectionKind.ANDROID_AUTO -> s.androidAutoApp
        com.spacegoose.carlauncher.projection.ProjectionKind.CARPLAY -> s.carPlayApp
    }

    /** The installed apps that can be picked for a projection button. */
    fun projectionCandidates(kind: com.spacegoose.carlauncher.projection.ProjectionKind): List<AppEntry> {
        val list = apps.value
        val found = com.spacegoose.carlauncher.projection.Projection.candidates(
            kind, list.map { com.spacegoose.carlauncher.projection.InstalledApp(it.packageName, it.label) },
        )
        return found.mapNotNull { f -> list.firstOrNull { it.packageName == f.packageName } }
    }

    /**
     * Opens the phone projection app for [kind] full screen. Its music then plays through the phone, and the media
     * card follows it (see [com.spacegoose.carlauncher.media.chooseMediaSource]). With no such app installed, the
     * app store opens on a search for one.
     */
    fun openProjection(context: Context, kind: com.spacegoose.carlauncher.projection.ProjectionKind) {
        val s = settings.value
        val installed = apps.value.map { com.spacegoose.carlauncher.projection.InstalledApp(it.packageName, it.label) }
        val pkg = com.spacegoose.carlauncher.projection.Projection.pick(kind, projectionChoice(s, kind), installed)
        val entry = pkg?.let { p -> apps.value.firstOrNull { it.packageName == p } }
        if (entry != null) {
            graph.apps.launch(context, entry)
            return
        }
        val query = android.net.Uri.encode(com.spacegoose.carlauncher.projection.Projection.storeQuery(kind))
        openFirst(
            context,
            listOf(
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://search?q=$query")),
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/search?q=$query&c=apps")),
            ),
        )
    }

    fun isMapShortcut(entry: AppEntry): Boolean = entry.key in settings.value.mapShortcuts

    fun toggleMapShortcut(entry: AppEntry) = updateSettings { s ->
        if (entry.key in s.mapShortcuts) s.copy(mapShortcuts = s.mapShortcuts - entry.key)
        else s.copy(mapShortcuts = (s.mapShortcuts + entry.key).take(LauncherSettings.MAX_MAP_SHORTCUTS))
    }

    /** Picks [entry] as the app that can take the map box's place, or clears it with null. */
    fun setBoxApp(entry: AppEntry?) {
        if (entry == null) boxShowsApp = false
        updateSettings { it.copy(boxApp = entry?.key ?: "", boxAppAtStart = if (entry == null) false else it.boxAppAtStart) }
    }

    /** The app picked for the map box, when it is installed. */
    fun boxAppEntry(s: LauncherSettings = settings.value): AppEntry? =
        s.boxApp.takeIf { it.isNotBlank() }?.let { k -> apps.value.firstOrNull { it.key == k } }

    /** Swaps what floats in the map box: the map app, or the other app picked for it. */
    fun swapBox(activity: ComponentActivity) {
        if (boxAppEntry() == null) return
        boxShowsApp = !boxShowsApp
        openMap(activity)
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            viewModelScope.launch { graph.apps.refresh() }
        }
    }

    init {
        viewModelScope.launch { graph.carPhoto.load() }
        // Never hold the dashboard back for long, even if the settings file is slow to read.
        viewModelScope.launch {
            delay(SETTINGS_WAIT_MS)
            _settingsLoaded.value = true
        }
        viewModelScope.launch { settings.collect { graph.media.preference = it.mediaSource } }
        // App icons, from the chosen icon pack when there is one; changing the pack redraws them.
        viewModelScope.launch {
            settings.map { it.iconPack }.distinctUntilChanged().collect { pack ->
                graph.apps.iconPack = pack
                graph.apps.refresh()
            }
        }
        viewModelScope.launch { wallpaperPhoto.value = withContext(Dispatchers.IO) { graph.wallpaper.load() } }
        // The trip is fed by graph.drive, which keeps going while the map covers the dashboard.
        viewModelScope.launch {
            settings.map { it.obdAdapterAddress }.distinctUntilChanged().collect {
                if (started) graph.drive.obdAddressChanged(obdAddress())
            }
        }
        viewModelScope.launch {
            settings.map { it.backgroundTracking }.distinctUntilChanged().collect { on ->
                if (!on) graph.drive.backgroundTurnedOff()
                else if (started) graph.drive.dashboardStarted(obdAddress(), background = true)
            }
        }
        viewModelScope.launch {
            settings.collect {
                graph.drive.rememberParking = it.rememberParking
                graph.drive.spokenAlerts = it.obdSpokenAlerts
                graph.drive.imperial = it.speedUnit == SpeedUnit.MPH
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(app, packageReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onCleared() {
        getApplication<Application>().unregisterReceiver(packageReceiver)
        super.onCleared()
    }

    suspend fun loadedSettings(): LauncherSettings = graph.settings.settings.first()

    private var configWatch: Job? = null

    /**
     * While the dashboard is on screen, keep a request open to the config server so edits made in its web
     * editor show up straight away. Stopped when the launcher is hidden; it catches up when it comes back.
     */
    private fun restartConfigWatch() {
        configWatch?.cancel()
        configWatch = null
        if (!started) return
        configWatch = viewModelScope.launch {
            val url = loadedSettings().configServerUrl
            if (url.isNotBlank()) graph.config.watch(url)
        }
    }

    fun onStart() {
        started = true
        restartConfigWatch()
        graph.media.start()
        if (!safeMode) graph.wavelengthWidget.startListening()
        startIntegrations()
        graph.contacts.start()
        // GPS and the OBD-II adapter, kept running in the background while the map is full screen if allowed.
        graph.drive.dashboardStarted(obdAddress(), settings.value.backgroundTracking)
    }

    fun onStop() {
        started = false
        assistant.onHidden()
        restartConfigWatch()
        graph.media.stop()
        graph.wavelengthWidget.stopListening()
        integrationJobs.forEach { it.cancel() }
        integrationJobs = emptyList()
        graph.contacts.stop()
        graph.drive.dashboardStopped()
    }

    fun onContactsPermissionResult() = graph.contacts.start()

    fun onBluetoothPermissionResult() {
        graph.obd.stop()
        if (started) graph.obd.start(obdAddress())
    }

    fun callContact(context: Context, contact: QuickContact) = graph.contacts.call(context, contact.number)

    fun callNumber(context: Context, number: String) = graph.contacts.call(context, number)

    /** Turn-by-turn from Google Maps, Waze and others, read from their navigation notification. */
    val navigation = com.spacegoose.carlauncher.notifications.NotificationHub.navigation

    /**
     * Opens the device's own voice assistant: the hands-free voice command screen (Google Assistant on most head units),
     * then voice search, then the general assistant.
     */
    fun startVoice(context: Context) {
        val tries = listOf(
            Intent(Intent.ACTION_VOICE_COMMAND),
            Intent(android.speech.RecognizerIntent.ACTION_VOICE_SEARCH_HANDS_FREE),
            Intent(Intent.ACTION_ASSIST),
        )
        for (intent in tries) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) {
                // try the next one
            }
        }
        android.widget.Toast.makeText(context, "No voice assistant found on this device.", android.widget.Toast.LENGTH_SHORT).show()
    }

    // The Claude voice assistant behind the mic button.

    private val hands = LauncherHands(this, app)
    private val ears = SpeechInput(app)
    private val brain = object : Brain {
        private val conversation = ClaudeConversation()
        private var briefing = ""

        override fun prepare() {
            briefing = CarBriefing.write(hands.facts())
        }

        override suspend fun ask(words: String, run: suspend (AssistantCommand) -> CommandResult): String =
            conversation.ask(settings.value.aiApiKey, words, briefing, run)

        override fun forget() {
            conversation.reset()
            hands.forgetPlaces()
        }
    }
    private val voice = object : Voice {
        override suspend fun say(text: String) = graph.speaker.speakAndWait(text)
        override fun stop() = graph.speaker.stop()
    }
    private val assistant = CarAssistant(viewModelScope, ears, voice, brain, hands, onScreen = { started })

    /** What the assistant is doing, or null when it's closed. */
    val assistantState = assistant.state

    /** Whether the mic button talks to Claude; otherwise it opens the device's own assistant. */
    fun claudeVoiceOn(s: LauncherSettings = settings.value): Boolean = s.claudeVoice && s.aiApiKey.isNotBlank()

    /** The mic button, with the microphone allowed. */
    fun talkToClaude(activity: ComponentActivity) {
        hands.attach(activity)
        ambientOpen = false
        assistant.talk()
    }

    fun answerAssistant(yes: Boolean) = assistant.answer(yes)

    fun closeAssistant() = assistant.close()

    private val quickControls = com.spacegoose.carlauncher.system.QuickControls(app)

    /** The quick controls panel's state while it's open, null when closed. */
    var quickState by mutableStateOf<com.spacegoose.carlauncher.system.QuickState?>(null)

    fun openQuickControls(activity: android.app.Activity?) {
        drawerOpen = false
        settingsOpen = false
        quickState = quickControls.read(activity)
    }

    fun setVolume(fraction: Float) {
        quickControls.setVolume(fraction)
        quickState = quickState?.copy(volume = fraction)
    }

    fun setBrightness(activity: android.app.Activity?, fraction: Float) {
        quickControls.setBrightness(activity, fraction)
        quickState = quickState?.copy(brightness = fraction)
    }

    /** Starts the first of [intents] the device can open (system panels differ between head units). */
    fun openFirst(context: Context, intents: List<Intent>) {
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) {
                // try the next one
            }
        }
    }

    fun quickWifi(context: Context) = openFirst(context, listOf(quickControls.wifiIntent(), Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)))
    fun quickBluetooth(context: Context) = openFirst(context, listOf(quickControls.bluetoothIntent()))
    fun quickHotspot(context: Context) = openFirst(context, quickControls.hotspotIntents())
    fun allowSystemBrightness(context: Context) = openFirst(context, listOf(quickControls.allowBrightnessIntent()))

    /** A ringing call (from the phone app's notification), shown full screen with big buttons. */
    val incomingCall = com.spacegoose.carlauncher.notifications.NotificationHub.call

    /** The message whose chip was tapped, shown in the message panel; null when closed. */
    var openMessageKey by mutableStateOf<String?>(null)

    val messages = com.spacegoose.carlauncher.notifications.NotificationHub.messages

    fun readMessageAloud(message: com.spacegoose.carlauncher.notifications.IncomingMessage) =
        graph.speaker.speak(com.spacegoose.carlauncher.notifications.Messages.spoken(message))

    fun replyToMessage(context: Context, key: String, text: String) {
        val sent = com.spacegoose.carlauncher.notifications.NotificationHub.reply(context, key, text)
        android.widget.Toast.makeText(context, if (sent) "Reply sent" else "That app didn't take the reply", android.widget.Toast.LENGTH_SHORT).show()
        if (sent) openMessageKey = null
    }

    fun dismissMessage(key: String) {
        graph.speaker.stop()
        com.spacegoose.carlauncher.notifications.NotificationHub.dismissMessage(key)
        if (openMessageKey == key) openMessageKey = null
    }

    fun answerCall() = com.spacegoose.carlauncher.notifications.NotificationHub.answerCall()

    fun declineCall() = com.spacegoose.carlauncher.notifications.NotificationHub.declineCall()

    /** Brings an app forward by package, e.g. the navigation app behind the navigation card. */
    fun openPackage(context: Context, packageName: String) {
        val launch = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openPhoneApp(context: Context) {
        if (!graph.contacts.openPhoneApp(context)) mapStatus = "No phone app found on this device."
    }

    /** Opens the trouble codes screen and reads the codes again. */
    fun openTroubleCodes() {
        openCar(com.spacegoose.carlauncher.ui.CarTab.CODES)
        graph.obd.scanCodes()
    }

    /** Opens the car screen on [tab]. */
    fun openCar(tab: com.spacegoose.carlauncher.ui.CarTab) {
        drawerOpen = false
        settingsOpen = false
        nowPlayingOpen = false
        carTab = tab
    }

    /** The maintenance schedule and odometer. */
    val maintenance = graph.maintenance.state
    val maintenanceActions = com.spacegoose.carlauncher.ui.MaintenanceActions(
        markDone = graph.maintenance::markDone,
        save = graph.maintenance::upsert,
        remove = graph.maintenance::remove,
        setOdometer = graph.maintenance::setOdometer,
    )

    /** The last few minutes of engine data, for the live graphs. */
    val obdHistory = graph.obd.history

    /** Trouble codes explained by Claude so far. */
    val codeExplanations = graph.codeExplainer.explanations

    fun explainCode(code: com.spacegoose.carlauncher.vehicle.obd.TroubleCode) {
        val s = settings.value
        graph.codeExplainer.explain(s.aiApiKey, code, s.carName, graph.obd.troubleCodes.value.checkEngine)
    }

    fun explainAgain(code: com.spacegoose.carlauncher.vehicle.obd.TroubleCode) {
        graph.codeExplainer.forget(code.code)
        explainCode(code)
    }

    /** The car photo for the My car card. */
    val carPhoto = graph.carPhoto.photo

    fun setCarPhoto(context: Context, uri: android.net.Uri, removeBackground: Boolean) {
        viewModelScope.launch {
            android.widget.Toast.makeText(context, "Preparing the photo...", android.widget.Toast.LENGTH_SHORT).show()
            val how = graph.carPhoto.save(uri, removeBackground)
            android.widget.Toast.makeText(context, how?.message ?: "Couldn't use that picture", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    fun clearCarPhoto() = graph.carPhoto.clear()

    /** Connects to a Wi-Fi or USB adapter (or a Bluetooth one by address), saved in the same setting as before. */
    fun setObdEndpoint(endpoint: com.spacegoose.carlauncher.vehicle.obd.ObdEndpoint?) = updateSettings {
        it.copy(obdAdapterAddress = endpoint?.encode() ?: "", obdAdapterName = endpoint?.describe() ?: "")
    }

    fun requestUsbPermission() = graph.obd.requestUsbPermission()

    fun usbAdapterPresent() = graph.obd.usbAdapterPresent()

    fun scanTroubleCodes() = graph.obd.scanCodes()

    fun clearTroubleCodes() = graph.obd.clearCodes()

    fun pairedObdDevices(): List<PairedDevice> = graph.obd.pairedDevices()

    fun setObdAdapter(device: PairedDevice?) = updateSettings {
        it.copy(obdAdapterAddress = device?.address ?: "", obdAdapterName = device?.name ?: "")
    }

    /**
     * The car started (or the launcher came up fresh): open the map and resume the music, as set.
     * Runs at most once a minute, since a boot both creates the dashboard and sends the car-start intent.
     */
    fun runStartActions(activity: ComponentActivity, carStart: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (lastStartActionsAt != 0L && now - lastStartActionsAt < START_ACTIONS_GAP_MS) return
        lastStartActionsAt = now
        viewModelScope.launch {
            val s = loadedSettings()
            if (carStart && s.resumeMusicOnCarStart) resumeMusic()
            val boxAppFirst = s.boxAppAtStart && s.boxApp.isNotBlank()
            if (s.autoLaunchMap || boxAppFirst) {
                delay(AUTO_LAUNCH_DELAY_MS)
                boxShowsApp = boxAppFirst
                if (!activity.isDestroyed) openMap(activity)
            }
        }
    }

    /** Waits for the music app's session to show up (Wavelength takes a moment to connect), then plays. */
    private fun resumeMusic() {
        viewModelScope.launch {
            withTimeoutOrNull(MUSIC_WAIT_MS) { nowPlaying.first { it != null } }
            graph.media.play()
        }
    }

    // Weather and scores: polled only while the dashboard is on screen and the layout shows the module.

    private var integrationJobs: List<Job> = emptyList()

    private data class WeatherQuery(val url: String, val key: String, val metric: Boolean, val followCar: Boolean)
    private data class SportsQuery(val url: String, val key: String, val teams: List<String>)

    private fun showing(type: WidgetType) = combine(settings, serverConfig) { s, c ->
        val layout = DashboardLayout.resolve(s.layoutId, c.layouts, DashboardLayout.parseCustom(s.customLayoutJson))
        // The top bar shows the weather too.
        layout.contains(type) || (type == WidgetType.WEATHER && layout.frame.hasTopBar)
    }

    private fun startIntegrations() {
        integrationJobs.forEach { it.cancel() }
        val weatherJob = viewModelScope.launch {
            combine(settings, showing(WidgetType.WEATHER)) { s, shown ->
                // The heads-up strip warns of rain even when the weather card isn't on the dashboard.
                if (shown || s.headsUpStrip) WeatherQuery(s.weatherServerUrl, s.weatherKey, s.speedUnit == SpeedUnit.KMH, s.weatherFollowsCar) else null
            }.distinctUntilChanged().collectLatest { q ->
                if (q == null) return@collectLatest
                // Give GPS a moment for a first fix, so the first reading is where the car is.
                if (q.followCar) withTimeoutOrNull(FIRST_FIX_WAIT_MS) { position.first { it != null } }
                while (true) {
                    refreshWeatherNow(q)
                    delay(WEATHER_EVERY_MS)
                }
            }
        }
        val sportsJob = viewModelScope.launch {
            combine(settings, showing(WidgetType.SPORTS)) { s, shown ->
                if (shown || s.headsUpStrip) SportsQuery(s.sportsServerUrl, s.sportsKey, s.sportsTeams) else null
            }.distinctUntilChanged().collectLatest { q ->
                if (q == null) return@collectLatest
                while (true) {
                    graph.sports.refresh(q.url, q.key, q.teams)
                    delay(Scores.refreshDelayMs(graph.sports.state.value.rows))
                }
            }
        }
        val driveJob = viewModelScope.launch {
            settings.map { s ->
                if (!s.headsUpStrip) emptyMap()
                else listOfNotNull(s.homePlace?.let { Place.HOME to it }, s.workPlace?.let { Place.WORK to it }).toMap()
            }.distinctUntilChanged().collectLatest { places ->
                if (places.isEmpty()) {
                    graph.driveTimes.clear()
                    return@collectLatest
                }
                withTimeoutOrNull(FIRST_FIX_WAIT_MS) { position.first { it != null } }
                while (true) {
                    position.value?.let { graph.driveTimes.refresh(it, places) }
                    delay(DRIVE_TIME_EVERY_MS)
                }
            }
        }
        integrationJobs = listOf(weatherJob, sportsJob, driveJob)
    }

    private suspend fun refreshWeatherNow(q: WeatherQuery) {
        val at = if (q.followCar) position.value else null
        graph.weather.refresh(q.url, q.key, q.metric, at)
    }

    /** Tapping the weather card. */
    fun refreshWeather() {
        val s = settings.value
        viewModelScope.launch {
            refreshWeatherNow(WeatherQuery(s.weatherServerUrl, s.weatherKey, s.speedUnit == SpeedUnit.KMH, s.weatherFollowsCar))
        }
    }

    /** Tapping the scores card. */
    fun refreshSports() {
        val s = settings.value
        viewModelScope.launch { graph.sports.refresh(s.sportsServerUrl, s.sportsKey, s.sportsTeams) }
    }

    suspend fun searchTeams(query: String): Result<List<TeamPick>> =
        graph.sports.search(settings.value.sportsServerUrl, query)

    fun addSportsTeam(key: String) = updateSettings { s ->
        s.copy(sportsTeams = (s.sportsTeams + key).distinct().take(MAX_SPORTS_TEAMS))
    }

    /** Saves where the car is now as [place]. False when there's no GPS fix yet. */
    fun setPlaceHere(place: Place): Boolean {
        val here = position.value ?: return false
        updateSettings { s -> if (place == Place.HOME) s.copy(homePlace = here) else s.copy(workPlace = here) }
        return true
    }

    fun clearPlace(place: Place) =
        updateSettings { s -> if (place == Place.HOME) s.copy(homePlace = null) else s.copy(workPlace = null) }

    fun removeSportsTeam(key: String) = updateSettings { s -> s.copy(sportsTeams = s.sportsTeams - key) }

    fun onLocationPermissionResult() {
        graph.vehicle.stop()
        graph.vehicle.start()
        // Now that location is allowed, background tracking can start too.
        if (started) graph.drive.dashboardStarted(obdAddress(), settings.value.backgroundTracking)
    }

    /** Where the car was left, for the map pin and settings. */
    val parkedSpot = graph.parking.spot

    fun forgetParking() = graph.parking.clear()

    /** Opens the parked spot in the device's map app. */
    fun openParkedSpot(context: Context) {
        val spot = parkedSpot.value ?: return
        val uri = android.net.Uri.parse("geo:${spot.lat},${spot.lon}?q=${spot.lat},${spot.lon}(Parked car)")
        openFirst(context, listOf(Intent(Intent.ACTION_VIEW, uri)))
    }

    // Safety net: safe mode after repeated crashes, and the last crash's report.

    /** Started in safe mode: built-in layout, map as a button, no OBD-II or hosted widget, light effects. */
    var safeMode by mutableStateOf(com.spacegoose.carlauncher.system.CrashGuard.safeMode)
        private set

    var lastCrash by mutableStateOf(com.spacegoose.carlauncher.system.CrashGuard.lastCrash(app))
        private set

    fun exitSafeMode() {
        com.spacegoose.carlauncher.system.CrashGuard.exitSafeMode(getApplication())
        safeMode = false
        if (started) graph.drive.obdAddressChanged(settings.value.obdAdapterAddress)
    }

    fun clearCrashLog() {
        com.spacegoose.carlauncher.system.CrashGuard.clearLog(getApplication())
        lastCrash = null
    }

    /** The adapter to use: none in safe mode, in case it's what keeps crashing. */
    private fun obdAddress(s: LauncherSettings = settings.value) = if (safeMode) "" else s.obdAdapterAddress

    /** Light effects: picked by the setting, by the device on Automatic, and always in safe mode. */
    fun lightEffects(s: LauncherSettings): Boolean = safeMode || when (s.effects) {
        com.spacegoose.carlauncher.settings.EffectsLevel.FULL -> false
        com.spacegoose.carlauncher.settings.EffectsLevel.LIGHT -> true
        com.spacegoose.carlauncher.settings.EffectsLevel.AUTO -> com.spacegoose.carlauncher.system.DeviceClass.isSlow(getApplication())
    }

    val deviceIsSlow: Boolean get() = com.spacegoose.carlauncher.system.DeviceClass.isSlow(getApplication())

    // Settings backups on the config server.

    val backupStatus = graph.carSync.status
    val backupDeviceName = graph.carSync.deviceName

    fun backupNow() {
        viewModelScope.launch { graph.carSync.backup() }
    }

    suspend fun listBackups() = graph.carSync.list()

    fun restoreBackup(id: String) {
        viewModelScope.launch {
            graph.carSync.restore(id)
            graph.maintenance.reload()
        }
    }

    /** Home was pressed: bring a floating map back into its box (it may have been minimized or covered). */
    fun onHomePressed(activity: ComponentActivity) {
        assistant.close()
        closeOverlays()
        if (mapInBox && settings.value.reopenMapOnHome) openMap(activity)
    }

    /** Back to the plain dashboard. */
    fun closeOverlays() {
        drawerOpen = false
        settingsOpen = false
        nowPlayingOpen = false
        carTab = null
        quickState = null
        openMessageKey = null
    }

    /** The layout being edited on screen, or null when not editing. */
    var editDraft by mutableStateOf<DashboardLayout?>(null)

    /** The home page showing (0 is the main one). */
    var page by mutableIntStateOf(0)

    fun startEditing(context: Context, current: DashboardLayout, wide: Boolean) {
        if (!wide) {
            android.widget.Toast.makeText(context, "Make the launcher full screen to edit the dashboard", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        drawerOpen = false
        settingsOpen = false
        nowPlayingOpen = false
        quickState = null
        editDraft = current.copy(id = DashboardLayout.CUSTOM_ID, name = "My dashboard")
    }

    fun editLayout(change: (DashboardLayout) -> DashboardLayout) {
        editDraft = editDraft?.let(change)
        page = page.coerceIn(0, (editDraft?.pageCount ?: 1) - 1)
    }

    fun saveEditing() {
        val draft = editDraft ?: return
        editDraft = null
        updateSettings { it.copy(layoutId = DashboardLayout.CUSTOM_ID, customLayoutJson = draft.toJson()) }
    }

    fun cancelEditing() {
        editDraft = null
    }

    /** Throw away the edited layout and go back to the built-in one. */
    fun resetEditing() {
        editDraft = null
        page = 0
        updateSettings { it.copy(layoutId = DashboardLayout.DEFAULT_ID, customLayoutJson = "") }
    }

    fun onBack() {
        when {
            ambientOpen -> ambientOpen = false
            assistantState.value != null -> assistant.close()
            editDraft != null -> editDraft = null
            carTab != null -> carTab = null // drawn over everything else
            settingsOpen -> settingsOpen = false
            drawerOpen -> drawerOpen = false
            nowPlayingOpen -> nowPlayingOpen = false
            quickState != null -> quickState = null
            openMessageKey != null -> openMessageKey = null
        }
    }

    fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) {
        viewModelScope.launch { graph.settings.update(transform) }
    }

    /** Opens what belongs in the map box: the map app, or the other app picked for the box while it is swapped in. */
    fun openMap(activity: ComponentActivity) {
        val s = settings.value
        val boxApp = boxAppEntry(s)?.takeIf { boxShowsApp }
        val outcome = if (boxApp != null) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(boxApp.component)
            graph.maps.launchApp(
                activity, intent, boxApp.packageName, boxApp.label,
                s.mapLaunchMode, mapPaneBounds, s.freeformKnownBroken, s.floatingMapShrink,
            )
        } else {
            graph.maps.launch(activity, s.mapApp, s.mapLaunchMode, mapPaneBounds, s.freeformKnownBroken, s.floatingMapShrink)
        }
        follow(activity, outcome, s, boxApp?.label ?: s.mapApp.label)
    }

    /** Opens [app] where the map app goes, already guiding to [to]. False when it isn't installed. */
    fun navigateInMapApp(activity: ComponentActivity, app: MapApp, to: GeoPoint): Boolean {
        if (activity.packageManager.getLaunchIntentForPackage(app.packageName) == null) return false
        val s = settings.value
        boxShowsApp = false
        val outcome = graph.maps.launchApp(
            activity, LauncherHands.directionsIntent(app, to.lat, to.lon), app.packageName, app.label,
            s.mapLaunchMode, mapPaneBounds, s.freeformKnownBroken, s.floatingMapShrink,
        )
        follow(activity, outcome, s, app.label)
        return true
    }

    private fun follow(activity: ComponentActivity, outcome: LaunchOutcome, s: LauncherSettings, label: String) {
        mapStatus = outcome.message
        val strategy = outcome.strategy ?: return
        viewModelScope.launch {
            delay(VERIFY_DELAY_MS)
            verifyMapLaunch(activity, strategy, s, label)
        }
    }

    /**
     * Android doesn't say whether a window mode was honoured, so look at the result: a floating window
     * leaves the dashboard visible, split-screen puts it in multi-window, and full screen hides it.
     */
    private fun verifyMapLaunch(activity: ComponentActivity, strategy: LaunchStrategy, s: LauncherSettings, label: String) {
        if (activity.isDestroyed) return
        val dashboardVisible = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        when (strategy) {
            LaunchStrategy.FREEFORM -> if (dashboardVisible) {
                mapInBox = true
            } else {
                mapInBox = false
                if (s.mapLaunchMode == MapLaunchMode.AUTO) {
                    updateSettings { it.copy(freeformKnownBroken = true) }
                    mapStatus = "This device opened $label full screen instead of inside the box, " +
                        "so Automatic will use split-screen from now on."
                } else {
                    mapStatus = "This device opened $label full screen instead of inside the box. " +
                        "Try Split-screen in settings."
                }
            }
            LaunchStrategy.LAUNCH_ADJACENT, LaunchStrategy.ENTER_SPLIT_THEN_ADJACENT ->
                mapStatus = if (activity.isInMultiWindowMode) "$label is open in split-screen."
                else "Split-screen didn't start, so $label opened full screen. " +
                    "Turn on the split-screen helper in settings, or pick another mode."
            LaunchStrategy.FULLSCREEN -> Unit
        }
    }

    /** Saves the config server address and fetches its layouts and themes; a blank address forgets them. */
    fun setConfigServer(url: String) {
        val trimmed = url.trim()
        viewModelScope.launch {
            graph.settings.update { it.copy(configServerUrl = trimmed) }
            if (trimmed.isEmpty()) {
                configWatch?.cancel()
                graph.config.clear()
                graph.settings.update { it.copy(themeId = "") }
            } else {
                graph.config.sync(trimmed)
                restartConfigWatch()
            }
        }
    }

    fun syncConfig() {
        val url = settings.value.configServerUrl
        if (url.isNotBlank()) viewModelScope.launch { graph.config.sync(url) }
    }

    fun launchApp(context: Context, entry: AppEntry) {
        drawerOpen = false
        graph.apps.launch(context, entry)
    }

    fun openAppInfo(context: Context, entry: AppEntry) = graph.apps.openAppInfo(context, entry)

    fun isDocked(entry: AppEntry): Boolean = dockApps.value.any { it.key == entry.key }

    fun addToDock(entry: AppEntry) = updateSettings { s ->
        val current = s.dockApps ?: dockApps.value.map { it.key }
        s.copy(dockApps = (current + entry.key).distinct().take(LauncherSettings.MAX_DOCK_APPS))
    }

    fun removeFromDock(entry: AppEntry) = updateSettings { s ->
        val current = s.dockApps ?: dockApps.value.map { it.key }
        s.copy(dockApps = current - entry.key)
    }

    // Wavelength's home-screen widget, hosted in the dashboard

    fun wavelengthWidgetAvailable(): Boolean = graph.wavelengthWidget.isAvailable()

    /** Returns null when bound right away, or the system "allow widget" intent to launch. */
    fun beginAddWavelengthWidget(): Pair<Int, Intent?> {
        val host = graph.wavelengthWidget
        val id = host.allocateId()
        return if (host.bindIfAllowed(id)) {
            saveWidget(id)
            id to null
        } else {
            id to host.bindRequest(id)
        }
    }

    fun finishAddWavelengthWidget(id: Int, allowed: Boolean) {
        if (allowed && graph.wavelengthWidget.isBound(id)) saveWidget(id) else graph.wavelengthWidget.delete(id)
    }

    fun removeWavelengthWidget() {
        graph.wavelengthWidget.delete(settings.value.wavelengthWidgetId)
        updateSettings { it.copy(wavelengthWidgetId = LauncherSettings.NO_WIDGET) }
    }

    private fun saveWidget(id: Int) {
        val old = settings.value.wavelengthWidgetId
        if (old != id) graph.wavelengthWidget.delete(old)
        updateSettings { it.copy(wavelengthWidgetId = id) }
    }

    private companion object {
        const val VERIFY_DELAY_MS = 3000L
        const val WEATHER_EVERY_MS = 10 * 60_000L
        /** The public router asks for light use: one request per saved place every few minutes. */
        const val DRIVE_TIME_EVERY_MS = 3 * 60_000L
        const val MAX_SPORTS_TEAMS = 20
        const val FIRST_FIX_WAIT_MS = 8000L
        const val AUTO_LAUNCH_DELAY_MS = 1200L
        const val START_ACTIONS_GAP_MS = 60_000L
        const val MUSIC_WAIT_MS = 15_000L
        const val SETTINGS_WAIT_MS = 1500L
    }

    private fun minuteTicker() = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000L)
        }
    }

    private fun resolveDock(s: LauncherSettings, list: List<AppEntry>): List<AppEntry> {
        val keys = s.dockApps
        if (keys != null) return keys.mapNotNull { k -> list.firstOrNull { it.key == k } }
        return AppRepository.DEFAULT_DOCK_PACKAGES
            .mapNotNull { pkg -> list.firstOrNull { it.packageName == pkg } }
            .distinctBy { it.packageName }
            .take(6)
    }
}

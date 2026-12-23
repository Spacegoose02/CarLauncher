package com.spacegoose.carlauncher.assistant

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import com.spacegoose.carlauncher.DashboardViewModel
import com.spacegoose.carlauncher.headsup.DriveTimes
import com.spacegoose.carlauncher.maps.MapApp
import com.spacegoose.carlauncher.maps.nav.Destination
import com.spacegoose.carlauncher.maps.nav.Instructions
import com.spacegoose.carlauncher.maps.nav.NavStatus
import com.spacegoose.carlauncher.maps.osm.Geo
import com.spacegoose.carlauncher.maps.osm.MapExtras
import com.spacegoose.carlauncher.notifications.Messages
import com.spacegoose.carlauncher.notifications.NotificationHub
import com.spacegoose.carlauncher.settings.MapPaneContent
import com.spacegoose.carlauncher.ui.CarTab
import com.spacegoose.carlauncher.vehicle.obd.ObdStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference
import java.text.DateFormat
import java.util.Date

/** Carries out Claude's commands with the launcher's own functions, and describes the car for it. Main thread only. */
class LauncherHands(private val vm: DashboardViewModel, private val app: Context) : Hands {
    private val graph = vm.graph
    private var activity = WeakReference<ComponentActivity>(null)

    /** What the last searches found, by the id Claude was given. */
    private val found = LinkedHashMap<String, Destination>()

    fun attach(to: ComponentActivity) {
        activity = WeakReference(to)
    }

    fun forgetPlaces() = found.clear()

    /** The launcher's own map does the directions, unless the map box is set to something else. */
    private val ownDirections: Boolean get() = vm.settings.value.mapPaneContent == MapPaneContent.OPEN_MAP && !vm.safeMode

    /** Moving by the car's own speed or by GPS (about 7 km/h), as on the engine codes screen. */
    private val carMoving: Boolean
        get() = (graph.obd.reading.value.speedKmh ?: 0) > 0 || (vm.speed.value?.metersPerSecond ?: 0f) > 2f

    fun facts(): CarFacts {
        val s = vm.settings.value
        val song = vm.nowPlaying.value
        val now = System.currentTimeMillis()
        return CarFacts(
            now = now,
            clock = DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT).format(Date(now)),
            unit = s.speedUnit,
            carName = s.carName,
            moving = carMoving,
            adapterSetUp = s.obdAdapterAddress.isNotBlank() && !vm.safeMode,
            adapterConnected = vm.obdStatus.value == ObdStatus.CONNECTED,
            reading = vm.obdReading.value,
            codes = vm.troubleCodes.value,
            maintenance = vm.maintenance.value,
            trip = vm.trip.value,
            tankLitres = s.fuelTankLitres,
            song = song?.let { n -> n.title + (if (n.artist.isBlank()) "" else " by ${n.artist}") + " in ${n.appLabel}" },
            playing = song?.isPlaying == true,
            navigation = directions(),
            homeSaved = s.homePlace != null,
            workSaved = s.workPlace != null,
            parkedSaved = vm.parkedSpot.value != null,
            weather = vm.weather.value.now,
            scores = vm.sports.value.rows,
            messagesFrom = waitingMessages().map { it.sender },
        )
    }

    private fun directions(): String? {
        if (ownDirections) {
            MapExtras.get(app).navigator.state.value?.let { n ->
                val left = n.progress?.let {
                    "${Instructions.spokenDuration(it.secondsLeft)} and ${Geo.formatDistance(it.metersLeft, vm.settings.value.speedUnit)} left"
                }
                val how = if (n.status == NavStatus.ARRIVED) "arrived" else left ?: "finding a route"
                return "the launcher is guiding to ${n.destination.name}, $how"
            }
        }
        return NotificationHub.navigation.value?.let { n ->
            listOfNotNull("${n.appLabel} is guiding", n.distance?.let { "in $it: ${n.instruction}" } ?: n.instruction, n.eta).joinToString(", ")
        }
    }

    private fun waitingMessages() = NotificationHub.messages.value
        .filter { System.currentTimeMillis() - it.postedAt < Messages.SHOW_FOR_MS }
        .sortedByDescending { it.postedAt }
        .take(MAX_MESSAGES)

    override suspend fun run(command: AssistantCommand, confirm: suspend (String) -> Boolean): CommandResult = when (command) {
        is AssistantCommand.Navigate -> navigate(command)
        is AssistantCommand.FindPlaces -> findPlaces(command.query)
        AssistantCommand.StopNavigation -> stopNavigation()
        is AssistantCommand.Music -> music(command.action)
        is AssistantCommand.PlayMusic -> playMusic(command.query)
        is AssistantCommand.Volume -> {
            vm.setVolume(command.percent / 100f)
            CommandResult("Volume is at ${command.percent}%.")
        }
        is AssistantCommand.Brightness -> {
            vm.setBrightness(activity.get(), command.percent / 100f)
            CommandResult("Brightness is at ${command.percent}%.")
        }
        is AssistantCommand.OpenApp -> openApp(command.name)
        is AssistantCommand.Show -> show(command.screen)
        is AssistantCommand.Call -> call(command.who, confirm)
        AssistantCommand.ReadMessages -> readMessages()
        is AssistantCommand.Reply -> reply(command, confirm)
        AssistantCommand.ClearCodes -> clearCodes(confirm)
        is AssistantCommand.MaintenanceDone -> maintenanceDone(command.item, confirm)
    }

    private fun failed(why: String) = CommandResult(why, failed = true)

    // ---- Directions ----

    private suspend fun navigate(c: AssistantCommand.Navigate): CommandResult {
        val s = vm.settings.value
        val to = when (val target = c.target.lowercase()) {
            "home" -> s.homePlace?.let { Destination("Home", "", it.lat, it.lon) }
                ?: return failed("Home isn't saved. The driver can set it in settings under Heads-up, while parked at home.")
            "work" -> s.workPlace?.let { Destination("Work", "", it.lat, it.lon) }
                ?: return failed("Work isn't saved. The driver can set it in settings under Heads-up, while parked at work.")
            "parked car" -> vm.parkedSpot.value?.let { Destination("Parked car", "", it.lat, it.lon) }
                ?: return failed("There's no saved parking spot.")
            else -> found[target] ?: return failed("No place has that id. Use find_places first.")
        }
        val mapApp = when (c.app) {
            NavApp.WAZE -> MapApp.WAZE
            NavApp.GOOGLE_MAPS -> MapApp.GOOGLE_MAPS
            NavApp.LAUNCHER -> null
            null -> if (ownDirections) null else s.mapApp
        }
        if (mapApp != null) {
            val screen = activity.get() ?: return failed("The dashboard isn't open.")
            return if (vm.navigateInMapApp(screen, mapApp, to.point)) CommandResult("Opened ${mapApp.label} with directions to ${to.name}.")
            else failed("${mapApp.label} isn't installed.")
        }
        if (vm.safeMode) return failed("The launcher's own map is off in safe mode.")
        val extras = MapExtras.get(app)
        val navigator = extras.navigator
        navigator.unit = s.speedUnit
        navigator.start(to)
        val state = withTimeoutOrNull(ROUTE_WAIT_MS) { navigator.state.first { it == null || it.route != null || it.message != null } }
        val progress = state?.progress
        return when {
            progress != null -> CommandResult(
                "Directions to ${to.name} started: ${Instructions.spokenDuration(progress.secondsLeft)}, " +
                    "${Geo.formatDistance(progress.metersLeft, s.speedUnit)}." +
                    if (navigator.voice) " The launcher says the time and the first turn itself, so don't repeat them." else "",
            )
            vm.position.value == null -> CommandResult("Directions to ${to.name} are set and start once there's a GPS position.")
            else -> CommandResult("Directions to ${to.name} are set, but there's no route yet. ${state?.message ?: "Still looking for one."}")
        }
    }

    private suspend fun findPlaces(query: String): CommandResult {
        val near = vm.position.value
        val places = try {
            MapExtras.get(app).navigator.search(query, near).take(MAX_PLACES)
        } catch (e: java.io.IOException) {
            return failed("The place search couldn't be reached.")
        } catch (e: IllegalStateException) {
            return failed("The place search isn't working right now.")
        }
        if (places.isEmpty()) return CommandResult("Nothing found for \"$query\".")
        return CommandResult(
            places.joinToString("\n") { p ->
                val id = "p${found.size + 1}"
                found[id] = p
                val away = near?.let { ", ${Geo.formatDistance(DriveTimes.distanceMeters(it, p.point), vm.settings.value.speedUnit)} away" }.orEmpty()
                "$id: ${p.name}${if (p.detail.isBlank()) "" else ", ${p.detail}"}$away"
            } + if (near == null) "\nThere's no GPS position yet, so these may not be nearby." else "",
        )
    }

    private fun stopNavigation(): CommandResult {
        val navigator = if (ownDirections) MapExtras.get(app).navigator else null
        if (navigator?.state?.value != null) {
            navigator.stop()
            return CommandResult("The launcher's directions are off.")
        }
        val other = NotificationHub.navigation.value ?: return CommandResult("No directions were running.")
        return failed("${other.appLabel} is giving the directions, and only it can end them.")
    }

    // ---- Music ----

    private suspend fun music(action: MusicAction): CommandResult {
        val media = graph.media
        if (media.sourcePackage == null) return failed("No music app is connected. Opening one with open_app usually fixes that.")
        when (action) {
            MusicAction.PLAY -> {
                media.play()
                val song = withTimeoutOrNull(MUSIC_WAIT_MS) { vm.nowPlaying.first { it?.isPlaying == true } }
                    ?: return failed("The music app was asked to play, but nothing has started.")
                return CommandResult("Playing ${song.title}${if (song.artist.isBlank()) "" else " by ${song.artist}"} in ${song.appLabel}.")
            }
            MusicAction.PAUSE -> media.pause()
            MusicAction.NEXT -> media.next()
            MusicAction.PREVIOUS -> media.previous()
        }
        return CommandResult("Done.")
    }

    private suspend fun playMusic(query: String): CommandResult {
        val before = vm.nowPlaying.value?.title
        if (graph.media.playFromSearch(query)) {
            val song = withTimeoutOrNull(SEARCH_WAIT_MS) { vm.nowPlaying.first { it?.isPlaying == true && it.title != before } }
            return if (song != null) CommandResult("${song.appLabel} is playing ${song.title}${if (song.artist.isBlank()) "" else " by ${song.artist}"}.")
            else CommandResult("The music app was asked for \"$query\", but hasn't changed the song yet.")
        }
        val from = activity.get() ?: return failed("The dashboard isn't open.")
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, query)
        // The app in use first, then whichever one takes it.
        for (pkg in listOfNotNull(graph.media.sourcePackage, "")) {
            try {
                from.startActivity(Intent(intent).apply { if (pkg.isNotEmpty()) setPackage(pkg) }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return CommandResult("Asked the music app for \"$query\". It opens over the dashboard.")
            } catch (e: Exception) {
                // Can't search by voice: try the next.
            }
        }
        return failed("The music app can't be asked for a particular song. It can still play, pause and skip.")
    }

    // ---- Apps and screens ----

    private fun openApp(name: String): CommandResult {
        val from = activity.get() ?: return failed("The dashboard isn't open.")
        val matches = SpokenWords.match(name, vm.apps.value) { it.label }
        return when (matches.size) {
            0 -> failed("No installed app is called \"$name\".")
            1 -> {
                vm.launchApp(from, matches.single())
                CommandResult("Opened ${matches.single().label}.")
            }
            else -> failed("More than one app fits: ${matches.take(MAX_NAMES).joinToString { it.label }}.")
        }
    }

    private fun show(screen: AssistantScreen): CommandResult {
        val needsAdapter = screen == AssistantScreen.ENGINE_CODES || screen == AssistantScreen.LIVE_DATA
        if (needsAdapter && (vm.settings.value.obdAdapterAddress.isBlank() || vm.safeMode)) return failed("That screen needs an OBD-II adapter, and none is set up.")
        if (screen == AssistantScreen.NOW_PLAYING && vm.nowPlaying.value == null) return failed("Nothing is playing.")
        vm.closeOverlays()
        when (screen) {
            AssistantScreen.DASHBOARD -> Unit
            AssistantScreen.ENGINE_CODES -> vm.openTroubleCodes()
            AssistantScreen.LIVE_DATA -> vm.openCar(CarTab.LIVE)
            AssistantScreen.MAINTENANCE -> vm.openCar(CarTab.MAINTENANCE)
            AssistantScreen.NOW_PLAYING -> vm.nowPlayingOpen = true
            AssistantScreen.ALL_APPS -> vm.drawerOpen = true
            AssistantScreen.QUICK_CONTROLS -> vm.openQuickControls(activity.get())
            AssistantScreen.SETTINGS -> vm.settingsOpen = true
        }
        return CommandResult("It's on the screen.")
    }

    // ---- Calls and messages ----

    private suspend fun call(who: String, confirm: suspend (String) -> Boolean): CommandResult {
        val typed = SpokenWords.phoneNumber(who)
        val (name, number) = if (typed != null) typed to typed else {
            if (!vm.contactsAllowed.value) return failed("The launcher isn't allowed to see contacts. The driver can allow it on the Phone card.")
            val matches = SpokenWords.match(who, vm.contacts.value) { it.name }
            when (matches.size) {
                0 -> return failed("No contact is called \"$who\".")
                1 -> matches.single().let { it.name to it.number }
                else -> return failed("More than one contact fits: ${matches.take(MAX_NAMES).joinToString { it.name }}. Ask which one.")
            }
        }
        if (!confirm("Call $name?")) return CommandResult(DECLINED)
        return CommandResult(
            "The launcher starts the call to $name as soon as you've finished speaking, so just say you're calling.",
            afterwards = { graph.contacts.call(activity.get() ?: app, number) },
        )
    }

    private fun readMessages(): CommandResult {
        val waiting = waitingMessages()
        if (waiting.isEmpty()) {
            return if (vm.hasNotificationAccess.value) CommandResult("No messages are waiting.")
            else failed("The launcher can't see messages without notification access, which is in settings under Media.")
        }
        return CommandResult(
            "The launcher is reading ${waiting.size} out loud, from ${waiting.map { it.sender }.distinct().joinToString()}. Add nothing unless the driver asked for more.",
            aloud = waiting.joinToString(" ") { Messages.spoken(it).trimEnd().let { t -> if (t.last() in ".!?") t else "$t." } },
        )
    }

    private suspend fun reply(c: AssistantCommand.Reply, confirm: suspend (String) -> Boolean): CommandResult {
        val matches = SpokenWords.match(c.sender, waitingMessages()) { it.sender }.distinctBy { it.packageName to it.sender }
        val message = when (matches.size) {
            0 -> return failed("No waiting message is from \"${c.sender}\". New messages can't be started, only replied to.")
            1 -> matches.single()
            else -> return failed("More than one fits: ${matches.joinToString { "${it.sender} in ${it.appLabel}" }}.")
        }
        if (!message.canReply) return failed("${message.appLabel} doesn't take replies from here.")
        if (!confirm("Send to ${message.sender}: ${c.text}")) return CommandResult(DECLINED)
        return if (NotificationHub.reply(app, message.key, c.text)) CommandResult("Sent to ${message.sender}.")
        else failed("${message.appLabel} didn't take the reply. The message may have been read or cleared.")
    }

    // ---- The car ----

    private suspend fun clearCodes(confirm: suspend (String) -> Boolean): CommandResult {
        if (vm.obdStatus.value != ObdStatus.CONNECTED) return failed("The OBD-II adapter isn't connected to the car.")
        if (carMoving) return failed(STILL_MOVING)
        if (!confirm("Clear the engine codes? The light goes off, but the cause isn't fixed.")) return CommandResult(DECLINED)
        // It may have set off while being asked.
        if (carMoving) return failed(STILL_MOVING)
        vm.clearTroubleCodes()
        val result = withTimeoutOrNull(CLEAR_WAIT_MS) { vm.troubleCodes.first { !it.clearing } }?.lastClear
            ?: return failed("The car hasn't answered yet, so the codes may not be cleared.")
        return CommandResult(result.message, failed = result != com.spacegoose.carlauncher.vehicle.obd.ClearResult.CLEARED)
    }

    private suspend fun maintenanceDone(item: String, confirm: suspend (String) -> Boolean): CommandResult {
        val items = vm.maintenance.value.items
        val matches = SpokenWords.match(item, items) { it.name }
        val one = matches.singleOrNull()
            ?: return failed("That has to be one of: ${matches.ifEmpty { items }.joinToString { it.name }}.")
        if (!confirm("Record ${one.name} as done today?")) return CommandResult(DECLINED)
        graph.maintenance.markDone(one.id)
        return CommandResult("${one.name} is recorded as done today.")
    }

    companion object {
        private const val DECLINED = "The driver didn't confirm, so nothing was done."
        private const val STILL_MOVING = "Codes can only be cleared with the car stopped."
        private const val MAX_PLACES = 6
        private const val MAX_NAMES = 6
        private const val MAX_MESSAGES = 5
        private const val ROUTE_WAIT_MS = 6_000L
        private const val MUSIC_WAIT_MS = 4_000L
        private const val SEARCH_WAIT_MS = 6_000L
        private const val CLEAR_WAIT_MS = 15_000L

        /** Opens [app] already guiding to a point. */
        fun directionsIntent(app: MapApp, lat: Double, lon: Double): Intent {
            val at = String.format(java.util.Locale.US, "%.6f,%.6f", lat, lon)
            val uri = when (app) {
                MapApp.WAZE -> "https://waze.com/ul?ll=$at&navigate=yes"
                MapApp.GOOGLE_MAPS -> "google.navigation:q=$at"
            }
            return Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(app.packageName)
        }
    }
}

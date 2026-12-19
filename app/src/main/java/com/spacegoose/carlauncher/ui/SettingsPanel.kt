package com.spacegoose.carlauncher.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.spacegoose.carlauncher.config.ServerConfig
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.maps.MapApp
import com.spacegoose.carlauncher.maps.MapLaunchMode
import com.spacegoose.carlauncher.maps.SplitScreenAccessibilityService
import com.spacegoose.carlauncher.settings.AccentColor
import com.spacegoose.carlauncher.settings.LauncherSettings
import com.spacegoose.carlauncher.settings.LiveMapSource
import com.spacegoose.carlauncher.settings.MapPaneContent
import com.spacegoose.carlauncher.layout.DashboardLayout
import com.spacegoose.carlauncher.settings.MediaSourcePreference
import com.spacegoose.carlauncher.settings.ThemeMode
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.spacegoose.carlauncher.automation.CarStart
import com.spacegoose.carlauncher.settings.DrivingMode
import com.spacegoose.carlauncher.vehicle.obd.PairedDevice
import com.spacegoose.carlauncher.integrations.sports.SportsState
import com.spacegoose.carlauncher.integrations.sports.TeamPick
import com.spacegoose.carlauncher.integrations.weather.WeatherState
import com.spacegoose.carlauncher.headsup.Place

@Composable
fun SettingsPanel(
    settings: LauncherSettings,
    onChange: ((LauncherSettings) -> LauncherSettings) -> Unit,
    serverConfig: ServerConfig,
    configStatus: String?,
    configSyncing: Boolean,
    onSetConfigServer: (String) -> Unit,
    onSyncConfig: () -> Unit,
    wavelengthInstalled: Boolean,
    wavelengthWidgetAvailable: Boolean,
    onAddWavelengthWidget: () -> Unit,
    onRemoveWavelengthWidget: () -> Unit,
    pairedObdDevices: () -> List<PairedDevice>,
    onSetObdAdapter: (PairedDevice?) -> Unit,
    onOpenTroubleCodes: () -> Unit,
    onBluetoothPermissionResult: () -> Unit,
    weather: WeatherState,
    sports: SportsState,
    onSearchTeams: suspend (String) -> Result<List<TeamPick>>,
    onAddTeam: (String) -> Unit,
    onRemoveTeam: (String) -> Unit,
    onSetPlaceHere: (Place) -> Boolean,
    onClearPlace: (Place) -> Unit,
    onClose: () -> Unit,
    onEditDashboard: () -> Unit = {},
    onPickWallpaper: (android.net.Uri) -> Unit = {},
    iconPacks: () -> List<com.spacegoose.carlauncher.apps.IconPackInfo> = { emptyList() },
    parkedSpot: com.spacegoose.carlauncher.vehicle.ParkedSpot? = null,
    onOpenParked: () -> Unit = {},
    onForgetParking: () -> Unit = {},
    deviceIsSlow: Boolean = false,
    crashReport: String? = null,
    safeMode: Boolean = false,
    onExitSafeMode: () -> Unit = {},
    onClearCrash: () -> Unit = {},
    backupDeviceName: String = "",
    backupStatus: String? = null,
    onBackup: () -> Unit = {},
    onListBackups: suspend () -> Result<List<com.spacegoose.carlauncher.config.BackupInfo>> = { Result.success(emptyList()) },
    onRestoreBackup: (String) -> Unit = {},
    /** The installed apps each phone projection button can open. */
    projectionCandidates: (com.spacegoose.carlauncher.projection.ProjectionKind) -> List<com.spacegoose.carlauncher.apps.AppEntry> = { emptyList() },
    /** The app picked to swap with the map in the map box, or null. */
    boxAppLabel: String? = null,
    onClearBoxApp: () -> Unit = {},
) {
    val context = LocalContext.current
    fun open(action: String) = context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    // Re-check permissions granted in system settings when the launcher comes back.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    val canComeForward = remember(resumes) { CarStart.canComeForward(context) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPickWallpaper(uri)
    }
    val bluetoothPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        resumes++
        onBluetoothPermissionResult()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Launcher settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                FilledTonalIconButton(onClick = onClose, modifier = Modifier.size(TouchTarget + 8.dp)) {
                    Icon(Icons.Filled.Close, "Close", Modifier.size(36.dp))
                }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Section("Layout")
                val custom = remember(settings.customLayoutJson) { DashboardLayout.parseCustom(settings.customLayoutJson) }
                Choice(
                    "Screen layout",
                    DashboardLayout.available(serverConfig.layouts, custom),
                    DashboardLayout.resolve(settings.layoutId, serverConfig.layouts, custom),
                    { it.name },
                ) { v -> onChange { it.copy(layoutId = v.id) } }
                FilledTonalButton(onClick = onEditDashboard, modifier = Modifier.padding(vertical = 8.dp)) {
                    Text("Edit dashboard on screen")
                }
                Hint("Move, resize, add and remove cards, and add pages you swipe between. You can also long-press an empty part of the dock.")
                val current = DashboardLayout.resolve(settings.layoutId, serverConfig.layouts, custom)
                Choice("Bars around the cards", com.spacegoose.carlauncher.layout.LayoutFrame.entries, current.frame, { it.label }) { v ->
                    // Built-in layouts can't change, so a different frame saves the layout as your own.
                    if (v != current.frame) onChange {
                        it.copy(
                            layoutId = DashboardLayout.CUSTOM_ID,
                            customLayoutJson = current.copy(id = DashboardLayout.CUSTOM_ID, name = "My dashboard", frame = v).toJson(),
                        )
                    }
                }
                Hint("The top bar shows the time, speed, fuel (with an OBD-II adapter) and weather. The side dock puts your apps down the left edge, leaving more height for the map.")
                Section("Map")
                Choice("Map app", MapApp.entries, settings.mapApp, { it.label }) { v -> onChange { it.copy(mapApp = v) } }
                Choice("The map box shows", MapPaneContent.entries, settings.mapPaneContent, { it.label }) { v ->
                    onChange { it.copy(mapPaneContent = v) }
                }
                if (settings.mapPaneContent == MapPaneContent.LIVE_MAP) {
                    Choice("Live Map from", LiveMapSource.entries, settings.liveMapSource, { it.label }) { v ->
                        onChange { it.copy(liveMapSource = v) }
                    }
                }
                Choice("Open the map as", MapLaunchMode.entries, settings.mapLaunchMode, { it.label }) { v ->
                    onChange { it.copy(mapLaunchMode = v) }
                }
                Toggle("Open the map when the car starts", settings.autoLaunchMap) { v ->
                    onChange { it.copy(autoLaunchMap = v) }
                }
                Stepper(
                    label = "Floating map size",
                    value = if (settings.floatingMapShrink == 0) "Fills the box" else "${settings.floatingMapShrink}% smaller",
                    onSmaller = { onChange { it.copy(floatingMapShrink = (it.floatingMapShrink + 4).coerceAtMost(40)) } },
                    onBigger = { onChange { it.copy(floatingMapShrink = (it.floatingMapShrink - 4).coerceAtLeast(0)) } },
                )
                Hint("If the floating map spills out of its box, make it smaller here, then close the map and open it again.")
                Toggle("Home puts the map back in its box", settings.reopenMapOnHome) { v ->
                    onChange { it.copy(reopenMapOnHome = v) }
                }
                if (settings.freeformKnownBroken) {
                    Hint("Automatic uses split-screen because the map didn't open inside the box last time.")
                    Action("Try inside the map box again") { onChange { it.copy(freeformKnownBroken = false) } }
                }
                if (Build.VERSION.SDK_INT < 32) {
                    val running = SplitScreenAccessibilityService.isRunning
                    Hint(
                        if (running) "Split-screen helper is on: the map can open beside the dashboard."
                        else "This Android version can't start split-screen on its own. Turn on the " +
                            "\"Car Launcher split-screen helper\" in Accessibility to allow it."
                    )
                    if (!running) Action("Open Accessibility settings") { open(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
                }
                Toggle("Android Auto and CarPlay buttons on the map", settings.projectionButtons) { v ->
                    onChange { it.copy(projectionButtons = v) }
                }
                if (settings.projectionButtons) {
                    for (kind in com.spacegoose.carlauncher.projection.ProjectionKind.entries) {
                        val options = remember(kind) { projectionCandidates(kind) }
                        val chosen = when (kind) {
                            com.spacegoose.carlauncher.projection.ProjectionKind.ANDROID_AUTO -> settings.androidAutoApp
                            com.spacegoose.carlauncher.projection.ProjectionKind.CARPLAY -> settings.carPlayApp
                        }
                        if (options.size > 1) {
                            Choice(
                                "${kind.label} opens",
                                listOf<String?>(null) + options.map { it.packageName },
                                chosen.takeIf { c -> options.any { it.packageName == c } },
                                { pkg -> pkg?.let { p -> options.firstOrNull { it.packageName == p }?.label } ?: "Automatic" },
                            ) { v ->
                                onChange {
                                    when (kind) {
                                        com.spacegoose.carlauncher.projection.ProjectionKind.ANDROID_AUTO -> it.copy(androidAutoApp = v ?: "")
                                        com.spacegoose.carlauncher.projection.ProjectionKind.CARPLAY -> it.copy(carPlayApp = v ?: "")
                                    }
                                }
                            }
                        }
                    }
                    Hint("They open ZLink, AutoKit, Open Headunit or a similar app on this head unit, and the music card follows the phone while it plays.")
                }
                Text("Map shortcuts and the map box", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                Hint("Long-press any app in All apps to add it to the fold-away shortcuts over the map, or to show it in the map box with a button to swap it with the map.")
                if (boxAppLabel != null) {
                    Toggle("Open $boxAppLabel in the map box when the car starts", settings.boxAppAtStart) { v ->
                        onChange { it.copy(boxAppAtStart = v) }
                    }
                    Action("Stop showing $boxAppLabel in the map box", onClearBoxApp)
                }
                if (settings.mapPaneContent == MapPaneContent.OPEN_MAP) MapExtrasSettingsSection()
                if (settings.mapPaneContent == MapPaneContent.VIDEO) VideoSettingsSection()

                Section("Driving")
                Choice("Bigger buttons", DrivingMode.entries, settings.drivingMode, { it.label }) { v ->
                    onChange { it.copy(drivingMode = v) }
                }
                Hint("Makes the dock, the media buttons and the app list bigger and easier to hit.")
                Toggle("Bring the launcher up when the car starts", settings.launchOnCarStart) { v ->
                    onChange { it.copy(launchOnCarStart = v) }
                }
                Toggle("Resume music when the car starts", settings.resumeMusicOnCarStart) { v ->
                    onChange { it.copy(resumeMusicOnCarStart = v) }
                }
                Toggle("Big clock when parked", settings.ambientWhenParked) { v ->
                    onChange { it.copy(ambientWhenParked = v) }
                }
                Hint("When the car is stopped and the screen hasn't been touched for a minute, show a big clock, the song and the weather. Touch to come back.")
                Toggle("Keep tracking while the map is full screen", settings.backgroundTracking) { v ->
                    onChange { it.copy(backgroundTracking = v) }
                }
                Hint("Speed, the trip computer and car data keep running behind other apps, then stop by themselves after 10 minutes parked.")
                Toggle("Remember where I parked", settings.rememberParking) { v ->
                    onChange { it.copy(rememberParking = v) }
                    if (!v) onForgetParking()
                }
                if (settings.rememberParking) ParkingRow(parkedSpot, onOpenParked, onForgetParking)
                if (settings.launchOnCarStart && !canComeForward) {
                    Hint(
                        "If your head unit sleeps instead of switching off, Android only lets the launcher come " +
                            "back by itself with \"Display over other apps\" turned on."
                    )
                    Action("Turn on Display over other apps") {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }

                Section("Car data (OBD-II)")
                Hint("Rpm, coolant, fuel, battery and engine trouble codes from a Bluetooth ELM327 adapter. Pair it in Bluetooth settings first.")
                val needsBluetoothPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                if (needsBluetoothPermission) {
                    Action("Allow Bluetooth to find the adapter") { bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT) }
                } else {
                    val devices = remember(resumes) { pairedObdDevices() }
                    val current = devices.firstOrNull { it.address == settings.obdAdapterAddress }
                        ?: settings.obdAdapterAddress.takeIf { it.isNotEmpty() }
                            ?.let { PairedDevice(settings.obdAdapterName.ifEmpty { it }, it) }
                    val options = listOf<PairedDevice?>(null) + (devices + listOfNotNull(current)).distinctBy { it.address }
                    Choice("Adapter", options, current, { it?.name ?: "None" }) { v -> onSetObdAdapter(v) }
                    if (devices.isEmpty()) Hint("No paired Bluetooth devices found.")
                }
                if (settings.obdAdapterAddress.isNotEmpty()) {
                    Action("Show engine trouble codes", onOpenTroubleCodes)
                }
                Action("Open Bluetooth settings") { open(Settings.ACTION_BLUETOOTH_SETTINGS) }
                Stepper(
                    label = "Fuel tank size",
                    value = if (settings.fuelTankLitres == 0) "Not set" else "${settings.fuelTankLitres} L",
                    onSmaller = { onChange { it.copy(fuelTankLitres = (it.fuelTankLitres - 5).coerceAtLeast(0)) } },
                    onBigger = { onChange { it.copy(fuelTankLitres = (it.fuelTankLitres + 5).coerceAtMost(150)) } },
                )
                Hint("With the tank size and an adapter that reports the fuel level, the Trip card shows fuel economy.")

                Section("Media")
                Choice("Media card follows", MediaSourcePreference.entries, settings.mediaSource, { it.label }) { v ->
                    onChange { it.copy(mediaSource = v) }
                }
                if (!wavelengthInstalled) Hint("Wavelength isn't installed on this device.")
                if (wavelengthWidgetAvailable) {
                    if (settings.wavelengthWidgetId == LauncherSettings.NO_WIDGET) {
                        Action("Show Wavelength's Now playing widget", onAddWavelengthWidget)
                    } else {
                        Action("Remove Wavelength's widget", onRemoveWavelengthWidget)
                    }
                }
                Action("Let the launcher follow other music apps and turn-by-turn directions") { open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }

                Section("Speed")
                Choice("Units", SpeedUnit.entries, settings.speedUnit, { it.label }) { v -> onChange { it.copy(speedUnit = v) } }

                Section("Weather")
                WeatherSettings(settings, weather, onChange)

                Section("Sports scores")
                SportsSettings(settings, sports, onChange, onSearchTeams, onAddTeam, onRemoveTeam)

                Section("Heads-up")
                Toggle("Show rain on the way, live games and drive times in the dock", settings.headsUpStrip) { v ->
                    onChange { it.copy(headsUpStrip = v) }
                }
                if (settings.headsUpStrip) {
                    PlaceRow(Place.HOME, settings.homePlace != null, onSetPlaceHere, onClearPlace)
                    PlaceRow(Place.WORK, settings.workPlace != null, onSetPlaceHere, onClearPlace)
                    Hint(
                        "Drive times come from the free OpenStreetMap router (router.project-osrm.org), which is sent " +
                            "the car's position and the place every few minutes while the launcher is showing."
                    )
                }

                Section("Look")
                val serverTheme = settings.themeId.takeIf { it.isNotEmpty() }?.let(serverConfig::theme)
                if (serverConfig.themes.isNotEmpty()) {
                    val options = listOf<String?>(null) + serverConfig.themes.map { it.id }
                    Choice("Colours", options, serverTheme?.id, { id -> id?.let { serverConfig.theme(it)?.name } ?: "Built-in" }) { v ->
                        onChange { it.copy(themeId = v ?: "") }
                    }
                }
                if (serverTheme == null) {
                    Choice("Theme", ThemeMode.entries, settings.themeMode, { it.label }) { v -> onChange { it.copy(themeMode = v) } }
                    AccentPicker(settings.accent) { v -> onChange { it.copy(accent = v) } }
                }
                Toggle("Glass over the map (the map fills the screen behind see-through cards)", settings.glassOverMap) { v ->
                    onChange { it.copy(glassOverMap = v) }
                }
                Toggle("Colours follow the music (album art tints the launcher)", settings.musicColors) { v ->
                    onChange { it.copy(musicColors = v) }
                }
                Choice("Big numbers font", com.spacegoose.carlauncher.settings.DisplayFont.entries, settings.displayFont, { it.label }) { v ->
                    onChange { it.copy(displayFont = v) }
                }
                Hint("Used for the clock, the speed, the trip distance and the next turn.")
                Choice("Background", com.spacegoose.carlauncher.settings.BackgroundStyle.entries, settings.background, { it.label }) { v ->
                    if (v == com.spacegoose.carlauncher.settings.BackgroundStyle.PHOTO) {
                        pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    } else {
                        onChange { it.copy(background = v) }
                    }
                }
                if (settings.background == com.spacegoose.carlauncher.settings.BackgroundStyle.PHOTO) {
                    Action("Choose another photo") {
                        pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
                val packs = remember(resumes) { iconPacks() }
                val currentPack = packs.firstOrNull { it.packageName == settings.iconPack }
                Choice("Icon pack", listOf<com.spacegoose.carlauncher.apps.IconPackInfo?>(null) + packs, currentPack, { it?.label ?: "Apps' own icons" }) { v ->
                    onChange { it.copy(iconPack = v?.packageName ?: "") }
                }
                if (packs.isEmpty()) Hint("Install an icon pack from the Play Store (any pack made for Nova or ADW works) and it shows up here.")
                Choice(
                    "Effects",
                    com.spacegoose.carlauncher.settings.EffectsLevel.entries,
                    settings.effects,
                    { level ->
                        if (level == com.spacegoose.carlauncher.settings.EffectsLevel.AUTO) {
                            "Automatic (${if (deviceIsSlow) "light" else "full"} on this device)"
                        } else level.label
                    },
                ) { v -> onChange { it.copy(effects = v) } }
                Hint("Light keeps moving backgrounds still and skips the blurred album art, for smoother cards on slower head units.")
                Toggle("Full screen (hide status bar, navigation bar and taskbar)", settings.hideSystemBars) { v ->
                    onChange { it.copy(hideSystemBars = v) }
                }

                Section("Config server")
                ConfigServer(settings.configServerUrl, configStatus, configSyncing, onSetConfigServer, onSyncConfig)
                if (settings.configServerUrl.isNotBlank()) {
                    ServerKey(settings.configServerKey) { key -> onChange { it.copy(configServerKey = key) } }
                }
                Text("Settings backup", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                BackupSection(
                    serverSet = settings.configServerUrl.isNotBlank(),
                    deviceName = backupDeviceName,
                    status = backupStatus,
                    onBackup = onBackup,
                    onList = onListBackups,
                    onRestore = onRestoreBackup,
                )

                ExtrasSettingsSection()

                Section("Launcher")
                Action("Choose default home app") { open(Settings.ACTION_HOME_SETTINGS) }
                Text("Crashes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                CrashSection(crashReport, safeMode, onExitSafeMode, onClearCrash)
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun ConfigServer(
    savedUrl: String,
    status: String?,
    syncing: Boolean,
    onSave: (String) -> Unit,
    onSync: () -> Unit,
) {
    var text by remember(savedUrl) { mutableStateOf(savedUrl) }
    val focus = LocalFocusManager.current
    val save = {
        focus.clearFocus()
        onSave(text)
    }
    Hint("Layouts and themes made on your own config server (the Docker app in the repo's server folder).")
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text("Server address, e.g. 192.168.1.20:8080") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { save() }),
        textStyle = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (text.trim() != savedUrl) {
            Action(if (text.isBlank()) "Stop using a server" else "Save and sync") { save() }
        } else if (savedUrl.isNotEmpty()) {
            Action(if (syncing) "Syncing..." else "Sync now") { if (!syncing) onSync() }
        }
    }
    status?.let { Hint(it) }
}

/** The config server's admin token, for backups and the parked car on a server that has one. */
@Composable
private fun ServerKey(saved: String, onSave: (String) -> Unit) {
    var text by remember(saved) { mutableStateOf(saved) }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text("Admin token (only if the server has one)") },
        singleLine = true,
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            focus.clearFocus()
            onSave(text.trim())
        }),
        textStyle = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    )
    if (text.trim() != saved) Action("Save token") {
        focus.clearFocus()
        onSave(text.trim())
    }
}

/** "Home: set" with buttons to save where the car is now, or forget it. */
@Composable
private fun PlaceRow(place: Place, isSet: Boolean, onSetHere: (Place) -> Boolean, onClear: (Place) -> Unit) {
    var noFix by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = TouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("${place.emoji} ${place.label}", style = MaterialTheme.typography.bodyLarge)
            Text(
                when {
                    noFix -> "No GPS fix yet, try again in a moment"
                    isSet -> "Saved"
                    else -> "Not set"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FilledTonalButton(
            onClick = { noFix = !onSetHere(place) },
            modifier = Modifier.heightIn(min = TouchTarget - 8.dp),
        ) { Text(if (isSet) "Move to here" else "Set to here") }
        if (isSet) {
            FilledTonalButton(onClick = { onClear(place) }, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) {
                Text("Clear")
            }
        }
    }
}

@Composable
internal fun Section(title: String) {
    Spacer(Modifier.height(20.dp))
    Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
}

@Composable
internal fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 6.dp),
    )
}

@Composable
internal fun Action(label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.padding(vertical = 6.dp).heightIn(min = TouchTarget - 8.dp)) {
        Text(label)
    }
}

@Composable
private fun Stepper(label: String, value: String, onSmaller: () -> Unit, onBigger: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = TouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalButton(onClick = onSmaller, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) { Text("Smaller") }
        FilledTonalButton(onClick = onBigger, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) { Text("Bigger") }
    }
}

@Composable
internal fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = TouchTarget).clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(label: String, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(name(option), style = MaterialTheme.typography.bodyLarge) },
                    modifier = Modifier.heightIn(min = TouchTarget - 12.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentPicker(selected: AccentColor, onSelect: (AccentColor) -> Unit) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text("Accent colour", style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 8.dp)) {
            AccentColor.entries.forEach { accent ->
                Box(
                    Modifier
                        .size(TouchTarget)
                        .background(Color(accent.argb), CircleShape)
                        .then(
                            if (accent == selected) Modifier.border(4.dp, MaterialTheme.colorScheme.onBackground, CircleShape)
                            else Modifier
                        )
                        .clickable { onSelect(accent) },
                )
            }
        }
    }
}

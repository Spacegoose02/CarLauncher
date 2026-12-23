package com.spacegoose.carlauncher.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import android.graphics.Rect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.coerceIn
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spacegoose.carlauncher.DashboardViewModel
import com.spacegoose.carlauncher.layout.DashboardLayout
import com.spacegoose.carlauncher.layout.WidgetType
import com.spacegoose.carlauncher.layout.WidgetRow
import com.spacegoose.carlauncher.layout.CardPos
import com.spacegoose.carlauncher.layout.LayoutEditor
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.currentStateAsState
import com.spacegoose.carlauncher.headsup.HeadsUpKind
import com.spacegoose.carlauncher.media.NowPlaying
import com.spacegoose.carlauncher.settings.LauncherSettings
import com.spacegoose.carlauncher.settings.MapPaneContent
import com.spacegoose.carlauncher.vehicle.SourceStatus

private val Gap = 16.dp
private const val OverlayWidthFraction = 0.44f
private const val MinOverlayFraction = 0.3f
private const val ShortScreenDp = 640
private const val WideAspect = 1.7f

@Composable
fun DashboardScreen(vm: DashboardViewModel, artTint: Color?) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val dock by vm.dockApps.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val notificationAccess by vm.hasNotificationAccess.collectAsStateWithLifecycle()
    val wavelengthInstalled by vm.wavelengthInstalled.collectAsStateWithLifecycle()
    val speed by vm.speed.collectAsStateWithLifecycle()
    val speedStatus by vm.speedStatus.collectAsStateWithLifecycle()
    val position by vm.position.collectAsStateWithLifecycle()
    val serverConfig by vm.serverConfig.collectAsStateWithLifecycle()
    val configStatus by vm.configStatus.collectAsStateWithLifecycle()
    val configSyncing by vm.configSyncing.collectAsStateWithLifecycle()
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val contactsAllowed by vm.contactsAllowed.collectAsStateWithLifecycle()
    val obdReading by vm.obdReading.collectAsStateWithLifecycle()
    val obdStatus by vm.obdStatus.collectAsStateWithLifecycle()
    val troubleCodes by vm.troubleCodes.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val headsUp by vm.headsUp.collectAsStateWithLifecycle()
    val navigation by vm.navigation.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val recentCalls by vm.recentCalls.collectAsStateWithLifecycle()
    val incomingCall by vm.incomingCall.collectAsStateWithLifecycle()
    val sports by vm.sports.collectAsStateWithLifecycle()
    val trip by vm.trip.collectAsStateWithLifecycle()
    val wallpaperPhoto by vm.wallpaperPhoto.collectAsStateWithLifecycle()
    val parkedSpot by vm.parkedSpot.collectAsStateWithLifecycle()
    val backupStatus by vm.backupStatus.collectAsStateWithLifecycle()
    val moving by vm.moving.collectAsStateWithLifecycle()
    val maintenance by vm.maintenance.collectAsStateWithLifecycle()
    val obdHistory by vm.obdHistory.collectAsStateWithLifecycle()
    val codeExplanations by vm.codeExplanations.collectAsStateWithLifecycle()
    val carPhoto by vm.carPhoto.collectAsStateWithLifecycle()
    val mapShortcuts by vm.mapShortcuts.collectAsStateWithLifecycle()
    val projection by vm.projectionButtons.collectAsStateWithLifecycle()
    // The background glows with the album art while a song plays (see [musicAccent]).
    val musicTint = musicAccent(settings, nowPlaying, artTint)

    // Wide window: widgets + map pane. Narrow (we're one half of split-screen): widgets only, Waze has the rest.
    val configuration = LocalConfiguration.current
    val wide = configuration.screenWidthDp >= 600
    // A tall screen (portrait tablets and head units): the map box goes across the top and the cards below it.
    val portrait = wide && configuration.screenHeightDp > configuration.screenWidthDp
    // Short screens (head units such as the Atoto S8 at 1024x600 or 1280x720): tighter gaps and a dock that
    // takes a fixed share of the height, so the cards above keep enough room.
    val short = configuration.screenHeightDp < ShortScreenDp ||
        configuration.screenWidthDp >= configuration.screenHeightDp * WideAspect
    val gap = if (short) 10.dp else Gap
    val sizes = LocalCarSizes.current
    val dockHeight = if (short) (configuration.screenHeightDp.dp * 0.17f).coerceIn(72.dp, sizes.dock) else sizes.dock

    var pendingWidgetId by rememberSaveable { mutableIntStateOf(LauncherSettings.NO_WIDGET) }
    val bindWidget = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        vm.finishAddWavelengthWidget(pendingWidgetId, result.resultCode == Activity.RESULT_OK)
        pendingWidgetId = LauncherSettings.NO_WIDGET
    }
    val addWidget: () -> Unit = {
        val (id, request) = vm.beginAddWavelengthWidget()
        if (request != null) {
            pendingWidgetId = id
            bindWidget.launch(request)
        }
    }
    // The mic: Claude once a key is set, asking for the microphone the first time; otherwise the device's assistant.
    val assistant by vm.assistantState.collectAsStateWithLifecycle()
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        val screen = activity as? ComponentActivity
        if (allowed && screen != null) vm.talkToClaude(screen) else vm.startVoice(context)
    }
    val onVoice: () -> Unit = {
        val screen = activity as? ComponentActivity
        when {
            screen == null || !vm.claudeVoiceOn() -> vm.startVoice(context)
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED ->
                vm.talkToClaude(screen)
            else -> microphone.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val openMap: () -> Unit = { (activity as? ComponentActivity)?.let(vm::openMap) }

    // The map box reports where it is, so the map app can float exactly over it.
    val reportBounds = Modifier.onGloballyPositioned { coords ->
        val r = coords.boundsInWindow()
        val origin = IntArray(2)
        activity?.window?.decorView?.getLocationOnScreen(origin)
        vm.mapPaneBounds = Rect(
            r.left.toInt() + origin[0], r.top.toInt() + origin[1],
            r.right.toInt() + origin[0], r.bottom.toInt() + origin[1],
        )
    }

    // The map itself: an OpenStreetMap map, the Waze Live Map, or the button that opens the map app over it.
    @Composable
    fun MapContent(modifier: Modifier, fullScreen: Boolean = false) {
        // Safe mode keeps the map out of the launcher's own process: just the button that opens the map app.
        when (if (vm.safeMode) MapPaneContent.BUTTON else settings.mapPaneContent) {
            MapPaneContent.OPEN_MAP -> OpenMapPane(
                position = position,
                locationAllowed = speedStatus != SourceStatus.NEEDS_PERMISSION,
                mapApp = settings.mapApp,
                onOpenMap = openMap,
                modifier = modifier,
                speedUnit = settings.speedUnit,
                parked = if (settings.rememberParking) parkedSpot?.point else null,
                speedMps = speed?.metersPerSecond,
                home = settings.homePlace,
                work = settings.workPlace,
                shape = if (fullScreen) androidx.compose.ui.graphics.RectangleShape else CardShape,
            )
            MapPaneContent.LIVE_MAP -> LiveMapPane(
                position = position,
                locationAllowed = speedStatus != SourceStatus.NEEDS_PERMISSION,
                mapApp = settings.mapApp,
                source = settings.liveMapSource,
                onOpenMap = openMap,
                modifier = modifier,
            )
            MapPaneContent.BUTTON -> MapPane(
                mapApp = settings.mapApp,
                mode = settings.mapLaunchMode,
                status = vm.mapStatus,
                onOpenMap = openMap,
                modifier = modifier,
            )
            MapPaneContent.VIDEO -> VideoPane(moving = moving, onOpenMap = openMap, modifier = modifier)
        }
    }

    val boxApp = remember(settings.boxApp, apps) { vm.boxAppEntry(settings) }

    // The buttons over the map: the fold-away tray (Android Auto, CarPlay, shortcuts), map only, and the swap.
    @Composable
    fun BoxScope.MapControls() {
        MapBoxControls(
            trayOpen = settings.mapTrayOpen,
            onTrayOpen = { open -> vm.updateSettings { it.copy(mapTrayOpen = open) } },
            projection = projection,
            onProjection = { vm.openProjection(context, it) },
            shortcuts = mapShortcuts,
            onShortcut = { vm.launchApp(context, it) },
            mapOnly = vm.mapOnly,
            onMapOnly = { vm.mapOnly = it },
            swapLabel = boxApp?.let { if (vm.boxShowsApp) "Show ${settings.mapApp.label}" else "Show ${it.label}" },
            onSwap = { (activity as? ComponentActivity)?.let(vm::swapBox) },
        )
    }

    // The map module. Behind glass the map fills the screen, and this box is the clear gap the map app floats in.
    @Composable
    fun MapModule(modifier: Modifier, glassGap: Boolean) {
        Box(modifier.then(reportBounds)) {
            if (!glassGap) MapContent(Modifier.fillMaxSize())
            MapControls()
        }
    }

    @Composable
    fun Widget(type: WidgetType, modifier: Modifier, hostsNavigation: Boolean = false, glassGap: Boolean = false) {
        // While navigating, the next turn takes over one card (see navHost) rather than moving anything.
        val nav = navigation
        if (nav != null && hostsNavigation) {
            NavigationCard(nav, onOpen = { vm.openPackage(context, nav.packageName) }, modifier = modifier)
            return
        }
        when (type) {
            WidgetType.CLOCK -> ClockCard(modifier)
            WidgetType.SPEEDOMETER -> SpeedCard(speed, speedStatus, settings.speedUnit, vm::onLocationPermissionResult, modifier)
            WidgetType.MEDIA -> MediaCard(
                nowPlaying = nowPlaying,
                wavelengthInstalled = wavelengthInstalled,
                hasNotificationAccess = notificationAccess,
                onPlayPause = vm.graph.media::playPause,
                onPrevious = vm.graph.media::previous,
                onNext = vm.graph.media::next,
                onOpenApp = { vm.graph.media.openSourceApp() },
                onOpenNowPlaying = {
                    vm.drawerOpen = false
                    vm.settingsOpen = false
                    vm.nowPlayingOpen = true
                },
                artTint = artTint,
                modifier = modifier,
            )
            WidgetType.WAVELENGTH_WIDGET ->
                WavelengthWidgetCard(vm.graph.wavelengthWidget, settings.wavelengthWidgetId, modifier)
            WidgetType.MAP -> MapModule(modifier, glassGap)
            WidgetType.PHONE -> PhoneCard(
                contacts = contacts,
                allowed = contactsAllowed,
                onPermissionResult = vm::onContactsPermissionResult,
                onCall = { vm.callContact(context, it) },
                onOpenKeypad = { vm.openPhoneApp(context) },
                recents = recentCalls,
                onCallNumber = { vm.callNumber(context, it) },
                modifier = modifier,
            )
            WidgetType.CAR_DATA -> CarDataCard(
                reading = obdReading,
                status = obdStatus,
                unit = settings.speedUnit,
                codes = troubleCodes,
                onPermissionResult = vm::onBluetoothPermissionResult,
                onOpenCodes = vm::openTroubleCodes,
                modifier = modifier,
            )
            WidgetType.WEATHER -> WeatherCard(weather, vm::refreshWeather, modifier)
            WidgetType.SPORTS -> SportsCard(sports, vm.graph.images, vm::refreshSports, modifier)
            WidgetType.TRIP -> TripCard(trip, settings.speedUnit, settings.fuelTankLitres, vm::resetTrip, modifier)
            WidgetType.MAINTENANCE -> MaintenanceCard(maintenance, settings.speedUnit, { vm.openCar(CarTab.MAINTENANCE) }, modifier)
            WidgetType.MY_CAR -> MyCarCard(
                photo = carPhoto,
                carName = settings.carName,
                // The car's own speed when the adapter gives it, otherwise GPS.
                speed = obdReading.speedKmh?.let { kmh -> settings.speedUnit.fromMetersPerSecond(kmh / 3.6f) }
                    ?: speed?.let { settings.speedUnit.fromMetersPerSecond(it.metersPerSecond) },
                unit = settings.speedUnit,
                maintenance = maintenance,
                reading = obdReading,
                onOpen = { vm.openCar(if (settings.obdAdapterAddress.isNotBlank() && !vm.safeMode) CarTab.LIVE else CarTab.MAINTENANCE) },
                modifier = modifier,
            )
            WidgetType.PLAYER -> PlayerCard(
                nowPlaying = nowPlaying,
                wavelengthInstalled = wavelengthInstalled,
                onPlayPause = vm.graph.media::playPause,
                onPrevious = vm.graph.media::previous,
                onNext = vm.graph.media::next,
                onOpenApp = { vm.graph.media.openSourceApp() },
                onOpenNowPlaying = {
                    vm.drawerOpen = false
                    vm.settingsOpen = false
                    vm.nowPlayingOpen = true
                },
                artTint = artTint,
                modifier = modifier,
            )
            WidgetType.GAUGE -> GaugeCard(
                reading = speed,
                status = speedStatus,
                unit = settings.speedUnit,
                rpm = obdReading.rpm.takeIf { settings.obdAdapterAddress.isNotBlank() && !vm.safeMode },
                onPermissionResult = vm::onLocationPermissionResult,
                modifier = modifier,
            )
        }
    }

    val safeMode = vm.safeMode
    val widgetBound = remember(settings.wavelengthWidgetId, safeMode) {
        !safeMode && vm.graph.wavelengthWidget.isBound(settings.wavelengthWidgetId)
    }
    val obdSetUp = settings.obdAdapterAddress.isNotBlank() && !safeMode
    // Modules that can't show: the Wavelength widget until it's added, car data until an OBD-II adapter is
    // picked, and the map when the launcher is only half the screen (Waze has the other half).
    val hidden: (WidgetType) -> Boolean = {
        (it == WidgetType.WAVELENGTH_WIDGET && !widgetBound) || (it == WidgetType.MAP && !wide) ||
            (it == WidgetType.CAR_DATA && !obdSetUp)
    }
    // The chosen layout: the one edited on screen, one from the config server, or a built-in.
    val chosen = remember(settings.layoutId, settings.customLayoutJson, serverConfig, safeMode) {
        if (safeMode) DashboardLayout.resolve(DashboardLayout.DEFAULT_ID, emptyList())
        else DashboardLayout.resolve(settings.layoutId, serverConfig.layouts, DashboardLayout.parseCustom(settings.customLayoutJson))
    }
    val layout = remember(chosen, widgetBound, wide, obdSetUp) {
        chosen.without(hidden).let { if (wide) it else it.singleColumn() }
    }
    // While editing, the draft shows as it is: cards that can't show yet stand in as placeholders.
    val draft = vm.editDraft
    val shown = draft ?: layout
    val page = vm.page.coerceIn(0, shown.pageCount - 1)
    // The card the navigation card stands in for: the first of these on the page showing. Speed, media and the
    // map are never taken over.
    val navHost = remember(shown, page) { shown.typesOn(page).let { on -> NavHostOrder.firstOrNull { it in on } } }
    val segments = remember(shown) { segmentsOf(shown) }
    LaunchedEffect(layout.hasMap) { if (!layout.hasMap) vm.mapPaneBounds = null }
    // The bars around the cards. A narrow window (split-screen) keeps the plain dock: it has no room to spare.
    val frame = if (wide && !portrait) shown.frame else com.spacegoose.carlauncher.layout.LayoutFrame.DOCK
    // Glass: the map fills the screen behind see-through cards. Not while editing, so the cards stay easy to see.
    val glass = settings.glassOverMap && wide && shown.hasMap && !safeMode && draft == null
    // Map only: the cards step aside and the map takes the dashboard.
    val mapOnly = vm.mapOnly && wide && shown.hasMap && draft == null
    val topBarHeight = (configuration.screenHeightDp.dp * 0.085f).coerceIn(48.dp, 72.dp)
    val sideDockWidth = (dockHeight + 8.dp).coerceIn(84.dp, 128.dp)

    // A stack of rows of cards. slot is the column's place among the card columns, or -1 for the map's column.
    @Composable
    fun CardsColumn(rows: List<WidgetRow>, modifier: Modifier, onPage: Int, slot: Int, order: Int) {
        var n = order
        Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
            rows.forEachIndexed { r, row ->
                Row(Modifier.weight(row.weight).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.widgets.forEachIndexed { i, type ->
                        val base = Modifier.weight(1f).fillMaxHeight()
                        if (draft != null && type != WidgetType.MAP) {
                            Box(base) {
                                if (hidden(type)) NotSetUpCard(type, Modifier.fillMaxSize()) else Widget(type, Modifier.fillMaxSize())
                                if (slot >= 0) {
                                    EditCardOverlay(type, CardPos(onPage, slot, r, i), draft, vm::editLayout, Modifier.fillMaxSize())
                                }
                            }
                        } else {
                            // Not the map: its on-screen position places the floating map app.
                            Widget(
                                type,
                                if (type == WidgetType.MAP) base else base.enterOnOpen(n++),
                                hostsNavigation = type == navHost && onPage == page,
                                glassGap = glass,
                            )
                        }
                    }
                }
            }
            if (draft != null && slot >= 0) EditColumnFooter(draft, onPage, slot, vm::editLayout)
        }
    }

    // With the map floating in its box, overlays stay beside it so the map never covers them: they open
    // over the widest stretch of columns on one side of the map.
    fun BoxScope.besideMap(): Modifier {
        val around = shown.widthAroundMap()
        return when {
            !wide -> Modifier.fillMaxSize()
            // Tall screen: below the map box, which keeps the top.
            portrait && shown.hasMap -> Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(1f - PortraitMapShare)
            portrait -> Modifier.fillMaxSize()
            around == null -> Modifier.fillMaxHeight().fillMaxWidth(OverlayWidthFraction)
            around.second > around.first ->
                Modifier.align(Alignment.TopEnd).fillMaxHeight().fillMaxWidth(around.second.coerceAtLeast(MinOverlayFraction))
            else -> Modifier.fillMaxHeight().fillMaxWidth(around.first.coerceAtLeast(MinOverlayFraction))
        }
    }

    // Parked and left alone for a minute: the big clock. Any touch on the launcher restarts the wait.
    var touches by remember { mutableIntStateOf(0) }
    // Only while the launcher is in front, so coming back from another app doesn't land on the clock.
    val lifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val inFront = lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    val canRest = inFront && settings.ambientWhenParked && !moving && draft == null && incomingCall == null && assistant == null &&
        !vm.settingsOpen && !vm.drawerOpen && vm.carTab == null && vm.quickState == null && vm.openMessageKey == null
    LaunchedEffect(canRest, touches) {
        if (canRest) {
            delay(AmbientAfterMs)
            vm.ambientOpen = true
        }
    }
    LaunchedEffect(canRest) { if (!canRest) vm.ambientOpen = false }

    // Background, dashboard, then the full-screen player on top.
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Watch touches without taking them, so the cards underneath still get them.
                awaitPointerEventScope {
                    while (true) {
                        // Presses only: counting every move would redraw the dashboard while dragging.
                        if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) touches++
                    }
                }
            },
    ) {
        WallpaperLayer(settings.background, wallpaperPhoto, androidx.compose.material3.MaterialTheme.colorScheme.primary)
        MusicBackdrop(
            musicTint,
            if (musicTint != null) nowPlaying?.art else null,
            opaque = settings.background == com.spacegoose.carlauncher.settings.BackgroundStyle.PLAIN,
        )
        // Glass: the map fills the screen behind everything, and the cards over it are see-through.
        if (glass) MapContent(Modifier.fillMaxSize(), fullScreen = true)
        val onHeadsUpTap: (com.spacegoose.carlauncher.headsup.HeadsUpItem) -> Unit = { item ->
            when (item.kind) {
                HeadsUpKind.CHECK_ENGINE -> vm.openTroubleCodes()
                HeadsUpKind.MAINTENANCE -> vm.openCar(CarTab.MAINTENANCE)
                HeadsUpKind.MESSAGE -> vm.openMessageKey = item.ref
                else -> Unit
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            CompositionLocalProvider(LocalGlassAlpha provides if (glass) GlassOverMapAlpha else LocalGlassAlpha.current) {
                // Cards ease in one after another when the launcher opens, left to right, top to bottom.
                Column(Modifier.fillMaxSize().padding(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                    if (safeMode) SafeModeBanner(onSettings = { vm.settingsOpen = true }, onExit = vm::exitSafeMode)
                    if (frame.hasTopBar) {
                        TopBar(
                            speed = speed,
                            speedStatus = speedStatus,
                            unit = settings.speedUnit,
                            fuelPercent = obdReading.fuelPercent.takeIf { obdSetUp },
                            weather = weather.now,
                            onWeather = vm::refreshWeather,
                            onQuickControls = { vm.openQuickControls(activity) },
                            onSettings = { vm.settingsOpen = true },
                            headsUp = if (frame == com.spacegoose.carlauncher.layout.LayoutFrame.SIDE_DOCK) headsUp else emptyList(),
                            onHeadsUpTap = onHeadsUpTap,
                            modifier = Modifier.fillMaxWidth().height(topBarHeight).enterOnOpen(0),
                        )
                    }
                    // The map's column stays put; the card columns either side of it swipe between pages.
                    @Composable
                    fun SegmentView(seg: Segment, modifier: Modifier) {
                        when (seg) {
                            is Segment.Map -> CardsColumn(shown.columns[seg.column].rows, modifier, 0, -1, seg.column * 4)
                            is Segment.Cards -> PagedSide(shown.pageCount, page, { vm.page = it }, gap, modifier) { p ->
                                val grid = shown.pageRows(p)
                                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                                    seg.slots.forEach { k ->
                                        val col = shown.columns[shown.slots[k]]
                                        CardsColumn(grid[k], Modifier.weight(col.weight).fillMaxHeight(), p, k, shown.slots[k] * 4)
                                    }
                                }
                            }
                        }
                    }
                    fun weightOf(seg: Segment): Float = when (seg) {
                        is Segment.Map -> shown.columns[seg.column].weight
                        is Segment.Cards -> seg.slots.sumOf { shown.columns[shown.slots[it]].weight.toDouble() }.toFloat()
                    }
                    val mapSegment = segments.firstOrNull { it is Segment.Map }
                    // Map only: the card columns step aside and the map's column takes the whole width.
                    val visible = if (mapOnly) segments.filter { it is Segment.Map } else segments
                    if (portrait && mapSegment != null) {
                        // Tall screen: the map box across the top, every card column side by side below it.
                        SegmentView(mapSegment, Modifier.weight(if (mapOnly) 1f else PortraitMapShare).fillMaxWidth())
                        if (!mapOnly) {
                            Row(Modifier.weight(1f - PortraitMapShare).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                                segments.filter { it !is Segment.Map }.forEach { seg ->
                                    SegmentView(seg, Modifier.weight(weightOf(seg)).fillMaxHeight())
                                }
                            }
                        }
                    } else {
                        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                            if (frame == com.spacegoose.carlauncher.layout.LayoutFrame.SIDE_DOCK && draft == null) {
                                SideDock(
                                    apps = dock,
                                    onOpenDrawer = { vm.drawerOpen = true },
                                    onOpenMap = openMap,
                                    onLaunch = { vm.launchApp(context, it) },
                                    onRemove = vm::removeFromDock,
                                    onVoice = onVoice,
                                    onLongPress = { vm.startEditing(context, chosen, wide) },
                                    pageCount = shown.pageCount,
                                    page = page,
                                    modifier = Modifier.width(sideDockWidth).fillMaxHeight().enterOnOpen(1),
                                )
                            }
                            visible.forEach { seg -> SegmentView(seg, Modifier.weight(weightOf(seg)).fillMaxHeight()) }
                        }
                    }
                    if (draft != null) {
                        EditBar(
                            layout = draft,
                            page = page,
                            onAddPage = {
                                vm.editLayout(LayoutEditor::addPage)
                                vm.page = (vm.editDraft?.pageCount ?: 1) - 1
                            },
                            onDeletePage = { vm.editLayout { LayoutEditor.removePage(it, page) } },
                            onReset = vm::resetEditing,
                            onCancel = vm::cancelEditing,
                            onDone = vm::saveEditing,
                            modifier = Modifier.fillMaxWidth().height(dockHeight),
                        )
                    } else if (frame != com.spacegoose.carlauncher.layout.LayoutFrame.SIDE_DOCK) Dock(
                        apps = dock,
                        onOpenDrawer = { vm.drawerOpen = true },
                        onOpenMap = openMap,
                        onOpenSettings = { vm.settingsOpen = true },
                        onLaunch = { vm.launchApp(context, it) },
                        onRemove = vm::removeFromDock,
                        // What matters right now (rain, live games, drive times) rides in the dock, so the cards
                        // and the map box never move when it changes.
                        headsUp = headsUp,
                        onVoice = onVoice,
                        onQuickControls = { vm.openQuickControls(activity) },
                        onHeadsUpTap = onHeadsUpTap,
                        onLongPress = { vm.startEditing(context, chosen, wide) },
                        pageCount = shown.pageCount,
                        page = page,
                        modifier = Modifier.fillMaxWidth().height(dockHeight).enterOnOpen(shown.columns.size * 4),
                    )
                }
            }

            val overlayModifier = besideMap()
            if (vm.drawerOpen) Box(overlayModifier) {
                AppDrawer(
                    apps = apps,
                    isDocked = vm::isDocked,
                    onLaunch = { vm.launchApp(context, it) },
                    onAddToDock = vm::addToDock,
                    onRemoveFromDock = vm::removeFromDock,
                    onAppInfo = { vm.openAppInfo(context, it) },
                    onClose = { vm.drawerOpen = false },
                    isMapShortcut = { it.key in settings.mapShortcuts },
                    onToggleMapShortcut = vm::toggleMapShortcut,
                    isBoxApp = { it.key == settings.boxApp },
                    onSetBoxApp = vm::setBoxApp,
                )
            }
            if (vm.settingsOpen) Box(overlayModifier) {
                SettingsPanel(
                    settings = settings,
                    onChange = vm::updateSettings,
                    serverConfig = serverConfig,
                    configStatus = configStatus,
                    configSyncing = configSyncing,
                    onSetConfigServer = vm::setConfigServer,
                    onSyncConfig = vm::syncConfig,
                    wavelengthInstalled = wavelengthInstalled,
                    wavelengthWidgetAvailable = remember(wavelengthInstalled) { vm.wavelengthWidgetAvailable() },
                    onAddWavelengthWidget = addWidget,
                    onRemoveWavelengthWidget = vm::removeWavelengthWidget,
                    pairedObdDevices = vm::pairedObdDevices,
                    onSetObdAdapter = vm::setObdAdapter,
                    onOpenTroubleCodes = vm::openTroubleCodes,
                    onBluetoothPermissionResult = vm::onBluetoothPermissionResult,
                    weather = weather,
                    sports = sports,
                    onSearchTeams = vm::searchTeams,
                    onAddTeam = vm::addSportsTeam,
                    onRemoveTeam = vm::removeSportsTeam,
                    onSetPlaceHere = vm::setPlaceHere,
                    onClearPlace = vm::clearPlace,
                    onClose = { vm.settingsOpen = false },
                    onEditDashboard = { vm.startEditing(context, chosen, wide) },
                    onPickWallpaper = { vm.setWallpaperPhoto(context, it) },
                    iconPacks = { vm.iconPacks(context) },
                    parkedSpot = parkedSpot,
                    onOpenParked = { vm.openParkedSpot(context) },
                    onForgetParking = vm::forgetParking,
                    deviceIsSlow = vm.deviceIsSlow,
                    crashReport = vm.lastCrash,
                    safeMode = vm.safeMode,
                    onExitSafeMode = vm::exitSafeMode,
                    onClearCrash = vm::clearCrashLog,
                    backupDeviceName = vm.backupDeviceName,
                    backupStatus = backupStatus,
                    onBackup = vm::backupNow,
                    onListBackups = vm::listBackups,
                    onRestoreBackup = vm::restoreBackup,
                    car = CarSettingsHooks(
                        onSetEndpoint = vm::setObdEndpoint,
                        onRequestUsbPermission = vm::requestUsbPermission,
                        usbAdapterPresent = vm::usbAdapterPresent,
                        onPickCarPhoto = { uri, removeBackground -> vm.setCarPhoto(context, uri, removeBackground) },
                        onClearCarPhoto = vm::clearCarPhoto,
                        hasCarPhoto = carPhoto != null,
                        onOpenMaintenance = { vm.openCar(CarTab.MAINTENANCE) },
                    ),
                    projectionCandidates = vm::projectionCandidates,
                    boxAppLabel = boxApp?.label,
                    onClearBoxApp = { vm.setBoxApp(null) },
                )
            }
        }

        // The car screen (live graphs, engine codes, maintenance) covers the dashboard until closed.
        AnimatedVisibility(
            visible = vm.carTab != null,
            enter = fadeIn(tween(250)) + scaleIn(tween(250), initialScale = 0.96f),
            exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.96f),
        ) {
            // Keep showing the last tab while the screen fades out.
            var lastTab by remember { mutableStateOf(CarTab.MAINTENANCE) }
            vm.carTab?.let { lastTab = it }
            val tabs = if (obdSetUp) CarTab.entries else listOf(CarTab.MAINTENANCE)
            CarScreen(
                tab = lastTab,
                tabs = tabs,
                carName = settings.carName,
                onTab = { t ->
                    if (t == CarTab.CODES && vm.carTab != CarTab.CODES) vm.openTroubleCodes() else vm.carTab = t
                },
                onClose = { vm.carTab = null },
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            ) { tab ->
                when (tab) {
                    CarTab.LIVE -> LiveDataPane(obdHistory, obdReading, obdStatus, settings.speedUnit, Modifier.fillMaxSize())
                    CarTab.CODES -> {
                        // Moving by the car's own speed or by GPS (about 7 km/h): clearing codes waits until it's stopped.
                        val carMoving = (obdReading.speedKmh ?: 0) > 0 || (speed?.metersPerSecond ?: 0f) > 2f
                        TroubleCodesScreen(
                            report = troubleCodes,
                            status = obdStatus,
                            carMoving = carMoving,
                            onScan = vm::scanTroubleCodes,
                            onClear = vm::clearTroubleCodes,
                            onClose = null,
                            explain = if (settings.aiApiKey.isBlank()) null
                            else CodeExplain(codeExplanations, vm::explainCode, vm::explainAgain),
                        )
                    }
                    CarTab.MAINTENANCE -> MaintenancePane(maintenance, settings.speedUnit, vm.maintenanceActions, Modifier.fillMaxSize())
                }
            }
        }

        // Quick controls, dropped down over the dashboard.
        vm.quickState?.let { q ->
            QuickControlsPanel(
                state = q,
                onVolume = vm::setVolume,
                onBrightness = { vm.setBrightness(activity, it) },
                onAllowSystemBrightness = { vm.allowSystemBrightness(context) },
                onWifi = { vm.quickWifi(context) },
                onBluetooth = { vm.quickBluetooth(context) },
                onHotspot = { vm.quickHotspot(context) },
                onClose = { vm.quickState = null },
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }

        // A message opened from its chip.
        val openMessage = vm.openMessageKey?.let { key -> messages.firstOrNull { it.key == key } }
        if (openMessage != null) {
            MessagePanel(
                message = openMessage,
                driving = LocalReducedMotion.current,
                onReadAloud = { vm.readMessageAloud(openMessage) },
                onReply = { vm.replyToMessage(context, openMessage.key, it) },
                onDismiss = { vm.dismissMessage(openMessage.key) },
                onClose = { vm.openMessageKey = null },
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }

        // The full-screen player covers the dashboard until it's closed.
        val playingNow = nowPlaying
        AnimatedVisibility(
            visible = vm.nowPlayingOpen && playingNow != null,
            enter = fadeIn(tween(250)) + scaleIn(tween(250), initialScale = 0.96f),
            exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.96f),
        ) {
            // Keep showing the last song while the player fades out after the music source goes away.
            var shown by remember { mutableStateOf(playingNow) }
            if (playingNow != null) shown = playingNow
            shown?.let { song ->
                NowPlayingScreen(
                    nowPlaying = song,
                    artTint = artTint,
                    onPlayPause = vm.graph.media::playPause,
                    onPrevious = vm.graph.media::previous,
                    onNext = vm.graph.media::next,
                    onOpenApp = {
                        vm.nowPlayingOpen = false
                        vm.graph.media.openSourceApp()
                    },
                    onClose = { vm.nowPlayingOpen = false },
                    modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                )
            }
        }

        // The parked screen, over everything but a ringing call.
        AnimatedVisibility(visible = vm.ambientOpen, enter = fadeIn(tween(800)), exit = fadeOut(tween(250))) {
            AmbientScreen(
                nowPlaying = nowPlaying,
                weather = weather.now,
                accent = musicTint ?: androidx.compose.material3.MaterialTheme.colorScheme.primary,
                onWake = { vm.ambientOpen = false },
            )
        }

        // The voice assistant, beside the map and over whatever else is open.
        LaunchedEffect(incomingCall != null) { if (incomingCall != null) vm.closeAssistant() }
        assistant?.let { a ->
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Box(besideMap(), contentAlignment = Alignment.BottomCenter) {
                    AssistantPanel(
                        state = a,
                        onTalk = onVoice,
                        onAnswer = vm::answerAssistant,
                        onDeviceAssistant = {
                            vm.closeAssistant()
                            vm.startVoice(context)
                        },
                        onClose = vm::closeAssistant,
                        modifier = Modifier.padding(gap),
                    )
                }
            }
        }

        // A ringing call covers everything, with buttons big enough to hit without looking.
        val ringing = incomingCall
        AnimatedVisibility(visible = ringing != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            var shownCall by remember { mutableStateOf(ringing) }
            if (ringing != null) shownCall = ringing
            shownCall?.let { call ->
                IncomingCallScreen(
                    call = call,
                    onAnswer = { vm.answerCall() },
                    onDecline = { vm.declineCall() },
                    modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                )
            }
        }
    }
}

/**
 * The colour the launcher takes from the music: the album art's colour while a song plays and
 * "Colours follow the music" is on, otherwise null (the theme's own accent).
 */
fun musicAccent(settings: LauncherSettings, nowPlaying: NowPlaying?, artTint: Color?): Color? =
    artTint.takeIf { settings.musicColors && nowPlaying?.isPlaying == true }

/** A stretch of the dashboard: the map's column, or the card columns on one side of it. */
private sealed interface Segment {
    data class Map(val column: Int) : Segment
    /** Positions in [DashboardLayout.slots]. */
    data class Cards(val slots: List<Int>) : Segment
}

private fun segmentsOf(l: DashboardLayout): List<Segment> {
    val m = l.mapColumn
    if (m < 0) return listOf(Segment.Cards(l.slots.indices.toList()))
    // Card columns left of the map have slot positions 0 until m; the rest come after it.
    val left = (0 until m).toList()
    val right = (m until l.slots.size).toList()
    return listOfNotNull(
        Segment.Cards(left).takeIf { left.isNotEmpty() },
        Segment.Map(m),
        Segment.Cards(right).takeIf { right.isNotEmpty() },
    )
}

/**
 * The card columns on one side of the map, swiping between pages. With cards on both sides of the map there are
 * two of these, and both follow the shared [page], so a swipe on either turns the whole page.
 */
@Composable
private fun PagedSide(
    count: Int,
    page: Int,
    onPage: (Int) -> Unit,
    gap: Dp,
    modifier: Modifier,
    content: @Composable (Int) -> Unit,
) {
    if (count <= 1) {
        Box(modifier) { content(0) }
        return
    }
    val state = rememberPagerState(initialPage = page) { count }
    val report by rememberUpdatedState(onPage)
    LaunchedEffect(state) { snapshotFlow { state.settledPage }.collect { report(it) } }
    LaunchedEffect(page, count) { if (state.currentPage != page) state.animateScrollToPage(page) }
    HorizontalPager(state, modifier, pageSpacing = gap) { p -> content(p) }
}

private const val AmbientAfterMs = 60_000L

/** On a tall screen, the share of the height the map box takes, above the cards. */
private const val PortraitMapShare = 0.45f

private val NavHostOrder = listOf(WidgetType.CLOCK, WidgetType.WEATHER, WidgetType.SPORTS, WidgetType.PHONE, WidgetType.CAR_DATA)

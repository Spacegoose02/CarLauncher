package com.spacegoose.carlauncher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.headsup.HeadsUpItem
import com.spacegoose.carlauncher.integrations.ImageCache
import com.spacegoose.carlauncher.layout.CardPos
import com.spacegoose.carlauncher.layout.DashboardLayout
import com.spacegoose.carlauncher.layout.WidgetRow
import com.spacegoose.carlauncher.layout.WidgetType
import com.spacegoose.carlauncher.maps.MapLaunchMode
import com.spacegoose.carlauncher.media.NowPlaying
import com.spacegoose.carlauncher.notifications.NavInstruction
import com.spacegoose.carlauncher.settings.LauncherSettings
import com.spacegoose.carlauncher.ui.CarDataCard
import com.spacegoose.carlauncher.ui.ClockCard
import com.spacegoose.carlauncher.ui.Dock
import com.spacegoose.carlauncher.ui.EditBar
import com.spacegoose.carlauncher.ui.EditCardOverlay
import com.spacegoose.carlauncher.ui.EditColumnFooter
import com.spacegoose.carlauncher.ui.LocalDisplayFont
import com.spacegoose.carlauncher.ui.LocalReducedMotion
import com.spacegoose.carlauncher.ui.MaintenanceCard
import com.spacegoose.carlauncher.ui.MapPane
import com.spacegoose.carlauncher.ui.MyCarCard
import com.spacegoose.carlauncher.ui.MediaCard
import com.spacegoose.carlauncher.ui.MusicBackdrop
import com.spacegoose.carlauncher.ui.NotSetUpCard
import com.spacegoose.carlauncher.ui.PhoneCard
import com.spacegoose.carlauncher.ui.SpeedCard
import com.spacegoose.carlauncher.ui.SportsCard
import com.spacegoose.carlauncher.ui.TripCard
import com.spacegoose.carlauncher.ui.WallpaperLayer
import com.spacegoose.carlauncher.ui.WeatherCard
import com.spacegoose.carlauncher.ui.family
import com.spacegoose.carlauncher.ui.NavigationCard
import com.spacegoose.carlauncher.ui.theme.CarLauncherTheme
import com.spacegoose.carlauncher.ui.theme.MusicAccentTheme
import com.spacegoose.carlauncher.vehicle.SourceStatus
import com.spacegoose.carlauncher.vehicle.obd.ObdStatus
import com.spacegoose.carlauncher.vehicle.obd.TroubleCodeReport

/** What the made-up dashboard shows. */
data class DocScene(
    val settings: LauncherSettings = LauncherSettings(),
    val layout: DashboardLayout = DashboardLayout.MapRight,
    val nowPlaying: NowPlaying? = DocFakes.nowPlaying,
    val codes: TroubleCodeReport = DocFakes.codesClear,
    val headsUp: List<HeadsUpItem> = DocFakes.headsUp,
    /** Shown in place of the first of clock, weather, sports, phone, car data. */
    val navigation: NavInstruction? = null,
    /** Show the layout editor over the dashboard. */
    val editing: Boolean = false,
)

/** The launcher's theme and the local values DashboardActivity provides, held still for a screenshot. */
@Composable
fun DocTheme(settings: LauncherSettings, tint: Color?, content: @Composable () -> Unit) {
    CarLauncherTheme(settings) {
        MusicAccentTheme(tint.takeIf { settings.musicColors }) {
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalDisplayFont provides settings.displayFont.family,
            ) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
            }
        }
    }
}

/**
 * The dashboard as [com.spacegoose.carlauncher.ui.DashboardScreen] lays it out (columns of rows of cards, the dock
 * along the bottom), drawn with the real cards but fed from [DocFakes] instead of the view model.
 */
@Composable
fun DocDashboard(scene: DocScene, overlay: @Composable BoxScope.() -> Unit = {}) {
    val tint = DocFakes.artTint.takeIf { scene.nowPlaying?.isPlaying == true }
    DocTheme(scene.settings, tint) {
        val configuration = LocalConfiguration.current
        val short = configuration.screenHeightDp < 640 || configuration.screenWidthDp >= configuration.screenHeightDp * 1.7f
        val gap = if (short) 10.dp else 16.dp
        val dockHeight = if (short) (configuration.screenHeightDp.dp * 0.17f).coerceIn(72.dp, 96.dp) else 96.dp
        val layout = scene.layout.without { it == WidgetType.WAVELENGTH_WIDGET }
        val images = ImageCache()
        val navHost = listOf(WidgetType.CLOCK, WidgetType.WEATHER, WidgetType.SPORTS, WidgetType.PHONE, WidgetType.CAR_DATA)
            .firstOrNull { layout.contains(it) }

        @Composable
        fun Widget(type: WidgetType, modifier: Modifier) {
            val nav = scene.navigation
            if (nav != null && type == navHost) {
                NavigationCard(nav, onOpen = {}, modifier = modifier)
                return
            }
            when (type) {
                WidgetType.CLOCK -> ClockCard(modifier)
                WidgetType.SPEEDOMETER -> SpeedCard(DocFakes.speed, SourceStatus.ACTIVE, scene.settings.speedUnit, {}, modifier)
                WidgetType.MEDIA -> MediaCard(
                    nowPlaying = scene.nowPlaying,
                    wavelengthInstalled = true,
                    hasNotificationAccess = true,
                    onPlayPause = {}, onPrevious = {}, onNext = {}, onOpenApp = {}, onOpenNowPlaying = {},
                    artTint = tint,
                    modifier = modifier,
                )
                WidgetType.WAVELENGTH_WIDGET -> NotSetUpCard(type, modifier)
                WidgetType.MAP -> MapPane(scene.settings.mapApp, MapLaunchMode.AUTO, null, {}, modifier)
                WidgetType.PHONE -> PhoneCard(DocFakes.contacts, true, {}, {}, {}, modifier)
                WidgetType.CAR_DATA -> CarDataCard(DocFakes.obd, ObdStatus.CONNECTED, scene.settings.speedUnit, scene.codes, {}, {}, modifier)
                WidgetType.WEATHER -> WeatherCard(DocFakes.weather, {}, modifier)
                WidgetType.SPORTS -> SportsCard(DocFakes.sports, images, {}, modifier)
                WidgetType.TRIP -> TripCard(DocFakes.trip, scene.settings.speedUnit, 55, {}, modifier)
                WidgetType.MAINTENANCE -> MaintenanceCard(DocFakes.maintenance, scene.settings.speedUnit, {}, modifier)
                WidgetType.MY_CAR -> MyCarCard(
                    DocFakes.carPhoto, "2019 Mazda 3", 60, scene.settings.speedUnit, DocFakes.maintenance, DocFakes.obd, {}, modifier,
                )
            }
        }

        val slots = layout.slots

        @Composable
        fun CardsColumn(rows: List<WidgetRow>, modifier: Modifier, slot: Int) {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
                rows.forEachIndexed { r, row ->
                    Row(Modifier.weight(row.weight).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.widgets.forEachIndexed { i, type ->
                            val base = Modifier.weight(1f).fillMaxHeight()
                            if (scene.editing && type != WidgetType.MAP) {
                                Box(base) {
                                    Widget(type, Modifier.fillMaxSize())
                                    EditCardOverlay(type, CardPos(0, slot, r, i), layout, {}, Modifier.fillMaxSize())
                                }
                            } else {
                                Widget(type, base)
                            }
                        }
                    }
                }
                if (scene.editing && slot >= 0) EditColumnFooter(layout, 0, slot, {})
            }
        }

        WallpaperLayer(scene.settings.background, null, MaterialTheme.colorScheme.primary)
        MusicBackdrop(
            tint,
            if (tint != null) scene.nowPlaying?.art else null,
            opaque = scene.settings.background == com.spacegoose.carlauncher.settings.BackgroundStyle.PLAIN,
        )
        Column(Modifier.fillMaxSize().padding(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                layout.columns.forEachIndexed { c, col ->
                    CardsColumn(col.rows, Modifier.weight(col.weight).fillMaxHeight(), slots.indexOf(c))
                }
            }
            if (scene.editing) {
                EditBar(layout, 0, {}, {}, {}, {}, {}, Modifier.fillMaxWidth().height(dockHeight))
            } else {
                Dock(
                    apps = DocFakes.dock,
                    onOpenDrawer = {}, onOpenMap = {}, onOpenSettings = {}, onLaunch = {}, onRemove = {},
                    headsUp = scene.headsUp,
                    onVoice = {},
                    onQuickControls = {},
                    modifier = Modifier.fillMaxWidth().height(dockHeight),
                )
            }
        }
        Box(Modifier.fillMaxSize()) { overlay() }
    }
}

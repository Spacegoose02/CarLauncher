package com.spacegoose.carlauncher.settings

import com.spacegoose.carlauncher.maps.MapApp
import com.spacegoose.carlauncher.maps.MapLaunchMode
import com.spacegoose.carlauncher.vehicle.SpeedUnit

/** What the map box shows while the map app isn't floating over it. */
enum class MapPaneContent(val label: String) {
    OPEN_MAP("OpenStreetMap"),
    LIVE_MAP("Waze Live Map"),
    BUTTON("Open button only"),
    /** Videos from a folder or USB stick, only while parked. */
    VIDEO("Videos (when parked)"),
}

/** Which Waze web map the Live Map box loads. */
enum class LiveMapSource(val label: String) {
    IFRAME_PAGE("Waze embed in a page"),
    EMBED("Waze embed"),
    FULL_SITE("waze.com Live Map"),
}

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("Follow system"),
    /** Light from sunrise to sunset, dark at night, worked out from where the car is. */
    AUTO_SUN("Light by day, dark at night"),
}

/** When the dashboard uses its bigger, easier-to-hit buttons. */
enum class DrivingMode(val label: String) {
    OFF("Off"),
    WHEN_MOVING("While moving"),
    ALWAYS("Always"),
}

enum class AccentColor(val label: String, val argb: Long) {
    SKY("Sky", 0xFF4FC3F7),
    NEON("Neon", 0xFFFF2BD6),
    LIME("Lime", 0xFF9CCC65),
    AMBER("Amber", 0xFFFFB300),
    CORAL("Coral", 0xFFFF7043),
    VIOLET("Violet", 0xFFB388FF),
}

/** Which app the media card follows. */
enum class MediaSourcePreference(val label: String) {
    WAVELENGTH_FIRST("Wavelength first"),
    WAVELENGTH_ONLY("Wavelength only"),
    ANY_APP("Whatever is playing"),
}

data class LauncherSettings(
    val mapApp: MapApp = MapApp.WAZE,
    val mapLaunchMode: MapLaunchMode = MapLaunchMode.AUTO,
    val mapPaneContent: MapPaneContent = MapPaneContent.OPEN_MAP,
    /** Which dashboard layout to use, by [com.spacegoose.carlauncher.layout.DashboardLayout.id]. */
    val layoutId: String = com.spacegoose.carlauncher.layout.DashboardLayout.DEFAULT_ID,
    /** The layout made with "Edit dashboard", as JSON; empty until the dashboard is edited on screen. */
    val customLayoutJson: String = "",
    val liveMapSource: LiveMapSource = LiveMapSource.IFRAME_PAGE,
    val autoLaunchMap: Boolean = false,
    /** Bigger buttons, dock and text for use while driving. */
    val drivingMode: DrivingMode = DrivingMode.WHEN_MOVING,
    /** Bring the launcher up by itself when the car (or head unit) powers on. */
    val launchOnCarStart: Boolean = true,
    /** Resume the music when the car starts. */
    val resumeMusicOnCarStart: Boolean = false,
    /** The paired Bluetooth OBD-II (ELM327) adapter's address; empty when none is set up. */
    val obdAdapterAddress: String = "",
    val obdAdapterName: String = "",
    /** Pressing Home puts a floating map back in its box. */
    val reopenMapOnHome: Boolean = true,
    /** Set when "inside the map box" was tried and the map opened full screen: Automatic then uses split-screen. */
    val freeformKnownBroken: Boolean = false,
    /** How much smaller than the box to make the floating map, in percent (some devices add a frame). */
    val floatingMapShrink: Int = 0,
    val speedUnit: SpeedUnit = SpeedUnit.MPH,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accent: AccentColor = AccentColor.SKY,
    /** The accent and a soft background glow take their colour from the album art while music plays. */
    val musicColors: Boolean = true,
    /** A theme from the config server, by id; empty uses [themeMode] and [accent]. */
    val themeId: String = "",
    /** The self-hosted config server (layouts and themes), e.g. "http://192.168.1.20:8080"; empty when none. */
    val configServerUrl: String = "",
    /** The config server's token, needed for settings backups and the parked car (see its README). */
    val configServerKey: String = "",
    val hideSystemBars: Boolean = true,
    val mediaSource: MediaSourcePreference = MediaSourcePreference.WAVELENGTH_FIRST,
    /** The hosted Wavelength "Now playing" widget, or -1 when none is added. */
    val wavelengthWidgetId: Int = NO_WIDGET,
    /** Dock apps as flattened component names; null until the user changes the dock (defaults apply). */
    val dockApps: List<String>? = null,
    /** Weather Scout (github.com/Spacegoose02/weather-scout) for the weather module. */
    val weatherServerUrl: String = DEFAULT_WEATHER_SERVER,
    /** A Weather Scout app key ("wsk_..."), only needed when that server requires sign-in. */
    val weatherKey: String = "",
    /** Weather where the car is (GPS) rather than the server's home location. */
    val weatherFollowsCar: Boolean = true,
    /** Stat Scraps (github.com/Spacegoose02/sports-tracker) for the sports module. */
    val sportsServerUrl: String = DEFAULT_SPORTS_SERVER,
    /** The Stat Scraps account's feed key: the module then shows the teams followed on the site. */
    val sportsKey: String = "",
    /** Without a key: teams picked in the launcher, as "sport:teamId" (e.g. "cfb:259"), or a sport like "f1". */
    val sportsTeams: List<String> = DEFAULT_SPORTS_TEAMS,
    /** Saved places for drive times on the heads-up strip; null until set. */
    val homePlace: com.spacegoose.carlauncher.vehicle.GeoPoint? = null,
    val workPlace: com.spacegoose.carlauncher.vehicle.GeoPoint? = null,
    /** The strip above the dock: rain on the way, live games, drive times. */
    val headsUpStrip: Boolean = true,
    /** The tank size in litres, for the trip computer's fuel economy; 0 when not set. */
    val fuelTankLitres: Int = 0,
    /** A big clock and the album art when parked and the screen hasn't been touched for a minute. */
    val ambientWhenParked: Boolean = true,
    val displayFont: DisplayFont = DisplayFont.STANDARD,
    val background: BackgroundStyle = BackgroundStyle.PLAIN,
    /** An installed icon pack (ADW/Nova format), by package name; empty for the apps' own icons. */
    val iconPack: String = "",
    /** Keep GPS, the trip computer and OBD-II running while another app covers the dashboard. */
    val backgroundTracking: Boolean = true,
    /** Blur, glow and moving backgrounds: full, light (still and cheaper to draw), or picked for the device. */
    val effects: EffectsLevel = EffectsLevel.AUTO,
    /** Remember where the car was left and show it on the map. */
    val rememberParking: Boolean = true,
    /** The car's year, make and model ("2019 Mazda 3"), for the My car card and code explanations; empty when not set. */
    val carName: String = "",
    /** Say overheating, a battery that isn't charging, low fuel and the check engine light out loud. */
    val obdSpokenAlerts: Boolean = true,
    /** The person's own Claude API key, for the voice assistant and explaining trouble codes; empty turns both off. */
    val aiApiKey: String = "",
    /** The mic button talks to Claude (with a key set) rather than opening the device's own assistant. */
    val claudeVoice: Boolean = true,
    /** The map fills the whole screen behind see-through glass cards. */
    val glassOverMap: Boolean = false,
    /** Android Auto and CarPlay buttons on the map box. */
    val projectionButtons: Boolean = true,
    /** The app the Android Auto button opens, by package name; empty picks an installed one by itself. */
    val androidAutoApp: String = "",
    /** The app the CarPlay button opens, by package name; empty picks an installed one by itself. */
    val carPlayApp: String = "",
    /** Apps on the fold-away shortcut tray over the map, as flattened component names. */
    val mapShortcuts: List<String> = emptyList(),
    /** The shortcut tray over the map is folded out (false: folded away to a small tab). */
    val mapTrayOpen: Boolean = true,
    /** Another app that can float in the map box instead of the map app, as a flattened component name; empty for none. */
    val boxApp: String = "",
    /** At start, the map box opens [boxApp] rather than the map app. */
    val boxAppAtStart: Boolean = false,
) {
    companion object {
        const val NO_WIDGET = -1
        const val MAX_DOCK_APPS = 8
        const val MAX_MAP_SHORTCUTS = 6
        const val DEFAULT_WEATHER_SERVER = "https://wx.sgiu.net"
        const val DEFAULT_SPORTS_SERVER = "https://scores.sgiu.net"
        /** Virginia Tech football, Stat Scraps' own default team. */
        val DEFAULT_SPORTS_TEAMS = listOf("cfb:259")
    }
}

/** The typeface for the big numbers: the clock, speed, trip distance and the next turn. */
enum class DisplayFont(val label: String) {
    STANDARD("Standard"),
    ORBITRON("Orbitron (futuristic)"),
    EXO("Exo 2 (sporty)"),
    RAJDHANI("Rajdhani (narrow, technical)"),
}

/** What sits behind the cards. */
enum class BackgroundStyle(val label: String) {
    PLAIN("Plain"),
    AURORA("Aurora (slowly moving, in your accent colour)"),
    SUNSET("Sunset (slowly moving)"),
    PHOTO("Your photo"),
    DEVICE("Device wallpaper"),
}

/** How much drawing the eye candy may cost. Older head units get the light version on Automatic. */
enum class EffectsLevel(val label: String) {
    AUTO("Automatic"),
    FULL("Full"),
    LIGHT("Light (for slower head units)"),
}

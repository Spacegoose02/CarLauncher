package com.spacegoose.carlauncher.settings

import com.spacegoose.carlauncher.headsup.DriveTimes
import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.spacegoose.carlauncher.maps.MapApp
import com.spacegoose.carlauncher.maps.MapLaunchMode
import com.spacegoose.carlauncher.maps.osm.MapSettingsBackup
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.launcherDataStore by preferencesDataStore(
    name = "launcher_settings",
    // A damaged settings file (power cut mid-write) starts fresh instead of crashing the launcher on every start.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * Settings live in one DataStore so a later "profile sync" feature can export/import them as a unit.
 */
class SettingsRepository(context: Context) {
    private val store = context.applicationContext.launcherDataStore

    val settings: Flow<LauncherSettings> = store.data
        // A file that can't be read at all: carry on with the defaults rather than crash.
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map(::read)

    suspend fun update(transform: (LauncherSettings) -> LauncherSettings) {
        store.edit { prefs -> write(prefs, transform(read(prefs))) }
    }

    /** The maintenance tracker's odometer and schedule (JSON), kept here so settings backups include it. */
    suspend fun readMaintenance(): String? = store.data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }.first()[Keys.MAINTENANCE]

    suspend fun saveMaintenance(json: String) {
        store.edit { it[Keys.MAINTENANCE] = json }
    }

    /**
     * Every saved setting as JSON, for a backup on the config server: each key with its type and value, so
     * settings added later round-trip without this code knowing them. Device-specific ones are left out.
     */
    suspend fun exportJson(): JsonObject {
        val prefs = store.data.first()
        return buildJsonObject {
            for ((key, value) in prefs.asMap()) {
                if (key.name in NOT_BACKED_UP) continue
                val entry: JsonObject = when (value) {
                    is Boolean -> typed("b", JsonPrimitive(value))
                    is Int -> typed("i", JsonPrimitive(value))
                    is Long -> typed("l", JsonPrimitive(value))
                    is Float -> typed("f", JsonPrimitive(value))
                    is Double -> typed("d", JsonPrimitive(value))
                    is String -> typed("s", JsonPrimitive(value))
                    is Set<*> -> typed("ss", JsonArray(value.map { JsonPrimitive(it.toString()) }))
                    else -> continue
                }
                put(key.name, entry)
            }
        }
    }

    /** Replaces this device's settings with a backup from [exportJson] (device-specific ones are kept). Returns how many were restored. */
    @Suppress("UNCHECKED_CAST")
    suspend fun importJson(settings: JsonObject): Int {
        var count = 0
        store.edit { prefs ->
            val keep = prefs.asMap().filterKeys { it.name in NOT_BACKED_UP }
            prefs.clear()
            for ((k, v) in keep) prefs[k as Preferences.Key<Any>] = v
            for ((name, raw) in settings) {
                if (name in NOT_BACKED_UP || name.startsWith(MapSettingsBackup.PREFIX)) continue
                val entry = raw as? JsonObject ?: continue
                val v = entry["v"] ?: continue
                val ok = runCatching {
                    when ((entry["t"] as? JsonPrimitive)?.content) {
                        "b" -> prefs[booleanPreferencesKey(name)] = v.jsonPrimitive.boolean
                        "i" -> prefs[intPreferencesKey(name)] = v.jsonPrimitive.int
                        "l" -> prefs[longPreferencesKey(name)] = v.jsonPrimitive.long
                        "f" -> prefs[floatPreferencesKey(name)] = v.jsonPrimitive.float
                        "d" -> prefs[doublePreferencesKey(name)] = v.jsonPrimitive.double
                        "s" -> prefs[stringPreferencesKey(name)] = v.jsonPrimitive.content
                        "ss" -> prefs[stringSetPreferencesKey(name)] = v.jsonArray.map { it.jsonPrimitive.content }.toSet()
                        else -> return@runCatching false
                    }
                    true
                }.getOrDefault(false)
                if (ok) count++
            }
        }
        return count
    }

    private fun typed(type: String, value: JsonElement) = buildJsonObject {
        put("t", JsonPrimitive(type))
        put("v", value)
    }

    private object Keys {
        val MAP_APP = stringPreferencesKey("map_app")
        val MAP_MODE = stringPreferencesKey("map_launch_mode")
        val MAP_PANE = stringPreferencesKey("map_pane_content")
        val LIVE_SOURCE = stringPreferencesKey("live_map_source")
        val AUTO_MAP = booleanPreferencesKey("auto_launch_map")
        val REOPEN_MAP = booleanPreferencesKey("reopen_map_on_home")
        val FREEFORM_BROKEN = booleanPreferencesKey("freeform_known_broken")
        val FLOAT_SHRINK = intPreferencesKey("floating_map_shrink")
        val SPEED_UNIT = stringPreferencesKey("speed_unit")
        val THEME = stringPreferencesKey("theme_mode")
        val ACCENT = stringPreferencesKey("accent")
        val MUSIC_COLORS = booleanPreferencesKey("music_colors")
        val HIDE_BARS = booleanPreferencesKey("hide_system_bars")
        val MEDIA_SOURCE = stringPreferencesKey("media_source")
        val WL_WIDGET = intPreferencesKey("wavelength_widget_id")
        val DOCK = stringPreferencesKey("dock_apps")
        val LAYOUT = stringPreferencesKey("layout_id")
        val CUSTOM_LAYOUT = stringPreferencesKey("custom_layout")
        val THEME_ID = stringPreferencesKey("theme_id")
        val CONFIG_URL = stringPreferencesKey("config_server_url")
        val CONFIG_KEY = stringPreferencesKey("config_server_key")
        val DRIVING_MODE = stringPreferencesKey("driving_mode")
        val CAR_START_LAUNCH = booleanPreferencesKey("launch_on_car_start")
        val CAR_START_MUSIC = booleanPreferencesKey("resume_music_on_car_start")
        val OBD_ADDRESS = stringPreferencesKey("obd_adapter_address")
        val OBD_NAME = stringPreferencesKey("obd_adapter_name")
        val WEATHER_URL = stringPreferencesKey("weather_server_url")
        val WEATHER_KEY = stringPreferencesKey("weather_key")
        val WEATHER_FOLLOWS_CAR = booleanPreferencesKey("weather_follows_car")
        val SPORTS_URL = stringPreferencesKey("sports_server_url")
        val SPORTS_KEY = stringPreferencesKey("sports_key")
        val SPORTS_TEAMS = stringPreferencesKey("sports_teams")
        val HOME_PLACE = stringPreferencesKey("home_place")
        val WORK_PLACE = stringPreferencesKey("work_place")
        val HEADS_UP = booleanPreferencesKey("heads_up_strip")
        val TANK = intPreferencesKey("fuel_tank_litres")
        val AMBIENT = booleanPreferencesKey("ambient_when_parked")
        val DISPLAY_FONT = stringPreferencesKey("display_font")
        val BACKGROUND = stringPreferencesKey("background")
        val ICON_PACK = stringPreferencesKey("icon_pack")
        val BACKGROUND_TRACKING = booleanPreferencesKey("background_tracking")
        val EFFECTS = stringPreferencesKey("effects")
        val PARKING = booleanPreferencesKey("remember_parking")
        val MAINTENANCE = stringPreferencesKey("maintenance")
        val CAR_NAME = stringPreferencesKey("car_name")
        val OBD_ALERTS = booleanPreferencesKey("obd_spoken_alerts")
        val AI_KEY = stringPreferencesKey("ai_api_key")
        val CLAUDE_VOICE = booleanPreferencesKey("claude_voice")
        val GLASS_MAP = booleanPreferencesKey("glass_over_map")
        val PROJECTION_BUTTONS = booleanPreferencesKey("projection_buttons")
        val ANDROID_AUTO_APP = stringPreferencesKey("android_auto_app")
        val CARPLAY_APP = stringPreferencesKey("carplay_app")
        val MAP_SHORTCUTS = stringPreferencesKey("map_shortcuts")
        val MAP_TRAY_OPEN = booleanPreferencesKey("map_tray_open")
        val BOX_APP = stringPreferencesKey("box_app")
        val BOX_APP_AT_START = booleanPreferencesKey("box_app_at_start")
    }

    private fun read(p: Preferences): LauncherSettings {
        val d = LauncherSettings()
        return LauncherSettings(
            mapApp = enumOr(p[Keys.MAP_APP], d.mapApp),
            mapLaunchMode = enumOr(p[Keys.MAP_MODE], d.mapLaunchMode),
            mapPaneContent = enumOr(p[Keys.MAP_PANE], d.mapPaneContent),
            liveMapSource = enumOr(p[Keys.LIVE_SOURCE], d.liveMapSource),
            autoLaunchMap = p[Keys.AUTO_MAP] ?: d.autoLaunchMap,
            reopenMapOnHome = p[Keys.REOPEN_MAP] ?: d.reopenMapOnHome,
            freeformKnownBroken = p[Keys.FREEFORM_BROKEN] ?: d.freeformKnownBroken,
            floatingMapShrink = p[Keys.FLOAT_SHRINK] ?: d.floatingMapShrink,
            speedUnit = enumOr(p[Keys.SPEED_UNIT], d.speedUnit),
            themeMode = enumOr(p[Keys.THEME], d.themeMode),
            accent = enumOr(p[Keys.ACCENT], d.accent),
            musicColors = p[Keys.MUSIC_COLORS] ?: d.musicColors,
            hideSystemBars = p[Keys.HIDE_BARS] ?: d.hideSystemBars,
            mediaSource = enumOr(p[Keys.MEDIA_SOURCE], d.mediaSource),
            wavelengthWidgetId = p[Keys.WL_WIDGET] ?: d.wavelengthWidgetId,
            layoutId = p[Keys.LAYOUT] ?: d.layoutId,
            customLayoutJson = p[Keys.CUSTOM_LAYOUT] ?: d.customLayoutJson,
            themeId = p[Keys.THEME_ID] ?: d.themeId,
            configServerUrl = p[Keys.CONFIG_URL] ?: d.configServerUrl,
            configServerKey = p[Keys.CONFIG_KEY] ?: d.configServerKey,
            drivingMode = enumOr(p[Keys.DRIVING_MODE], d.drivingMode),
            launchOnCarStart = p[Keys.CAR_START_LAUNCH] ?: d.launchOnCarStart,
            resumeMusicOnCarStart = p[Keys.CAR_START_MUSIC] ?: d.resumeMusicOnCarStart,
            obdAdapterAddress = p[Keys.OBD_ADDRESS] ?: d.obdAdapterAddress,
            obdAdapterName = p[Keys.OBD_NAME] ?: d.obdAdapterName,
            dockApps = p[Keys.DOCK]?.split('\n')?.filter { it.isNotBlank() },
            weatherServerUrl = p[Keys.WEATHER_URL] ?: d.weatherServerUrl,
            weatherKey = p[Keys.WEATHER_KEY] ?: d.weatherKey,
            weatherFollowsCar = p[Keys.WEATHER_FOLLOWS_CAR] ?: d.weatherFollowsCar,
            sportsServerUrl = p[Keys.SPORTS_URL] ?: d.sportsServerUrl,
            sportsKey = p[Keys.SPORTS_KEY] ?: d.sportsKey,
            sportsTeams = p[Keys.SPORTS_TEAMS]?.split(',')?.filter { it.isNotBlank() } ?: d.sportsTeams,
            homePlace = DriveTimes.decode(p[Keys.HOME_PLACE]),
            workPlace = DriveTimes.decode(p[Keys.WORK_PLACE]),
            headsUpStrip = p[Keys.HEADS_UP] ?: d.headsUpStrip,
            fuelTankLitres = p[Keys.TANK] ?: d.fuelTankLitres,
            ambientWhenParked = p[Keys.AMBIENT] ?: d.ambientWhenParked,
            displayFont = enumOr(p[Keys.DISPLAY_FONT], d.displayFont),
            background = enumOr(p[Keys.BACKGROUND], d.background),
            iconPack = p[Keys.ICON_PACK] ?: d.iconPack,
            backgroundTracking = p[Keys.BACKGROUND_TRACKING] ?: d.backgroundTracking,
            effects = enumOr(p[Keys.EFFECTS], d.effects),
            rememberParking = p[Keys.PARKING] ?: d.rememberParking,
            carName = p[Keys.CAR_NAME] ?: d.carName,
            obdSpokenAlerts = p[Keys.OBD_ALERTS] ?: d.obdSpokenAlerts,
            aiApiKey = p[Keys.AI_KEY] ?: d.aiApiKey,
            claudeVoice = p[Keys.CLAUDE_VOICE] ?: d.claudeVoice,
            glassOverMap = p[Keys.GLASS_MAP] ?: d.glassOverMap,
            projectionButtons = p[Keys.PROJECTION_BUTTONS] ?: d.projectionButtons,
            androidAutoApp = p[Keys.ANDROID_AUTO_APP] ?: d.androidAutoApp,
            carPlayApp = p[Keys.CARPLAY_APP] ?: d.carPlayApp,
            mapShortcuts = p[Keys.MAP_SHORTCUTS]?.split('\n')?.filter { it.isNotBlank() } ?: d.mapShortcuts,
            mapTrayOpen = p[Keys.MAP_TRAY_OPEN] ?: d.mapTrayOpen,
            boxApp = p[Keys.BOX_APP] ?: d.boxApp,
            boxAppAtStart = p[Keys.BOX_APP_AT_START] ?: d.boxAppAtStart,
        )
    }

    private fun write(p: MutablePreferences, s: LauncherSettings) {
        p[Keys.MAP_APP] = s.mapApp.name
        p[Keys.MAP_MODE] = s.mapLaunchMode.name
        p[Keys.MAP_PANE] = s.mapPaneContent.name
        p[Keys.LIVE_SOURCE] = s.liveMapSource.name
        p[Keys.AUTO_MAP] = s.autoLaunchMap
        p[Keys.REOPEN_MAP] = s.reopenMapOnHome
        p[Keys.FREEFORM_BROKEN] = s.freeformKnownBroken
        p[Keys.FLOAT_SHRINK] = s.floatingMapShrink
        p[Keys.SPEED_UNIT] = s.speedUnit.name
        p[Keys.THEME] = s.themeMode.name
        p[Keys.ACCENT] = s.accent.name
        p[Keys.MUSIC_COLORS] = s.musicColors
        p[Keys.HIDE_BARS] = s.hideSystemBars
        p[Keys.MEDIA_SOURCE] = s.mediaSource.name
        p[Keys.WL_WIDGET] = s.wavelengthWidgetId
        p[Keys.LAYOUT] = s.layoutId
        p[Keys.CUSTOM_LAYOUT] = s.customLayoutJson
        p[Keys.THEME_ID] = s.themeId
        p[Keys.CONFIG_URL] = s.configServerUrl
        p[Keys.CONFIG_KEY] = s.configServerKey
        p[Keys.DRIVING_MODE] = s.drivingMode.name
        p[Keys.CAR_START_LAUNCH] = s.launchOnCarStart
        p[Keys.CAR_START_MUSIC] = s.resumeMusicOnCarStart
        p[Keys.OBD_ADDRESS] = s.obdAdapterAddress
        p[Keys.OBD_NAME] = s.obdAdapterName
        p[Keys.WEATHER_URL] = s.weatherServerUrl
        p[Keys.WEATHER_KEY] = s.weatherKey
        p[Keys.WEATHER_FOLLOWS_CAR] = s.weatherFollowsCar
        p[Keys.SPORTS_URL] = s.sportsServerUrl
        p[Keys.SPORTS_KEY] = s.sportsKey
        p[Keys.SPORTS_TEAMS] = s.sportsTeams.joinToString(",")
        p[Keys.HOME_PLACE] = DriveTimes.encode(s.homePlace)
        p[Keys.WORK_PLACE] = DriveTimes.encode(s.workPlace)
        p[Keys.HEADS_UP] = s.headsUpStrip
        p[Keys.TANK] = s.fuelTankLitres
        p[Keys.AMBIENT] = s.ambientWhenParked
        p[Keys.DISPLAY_FONT] = s.displayFont.name
        p[Keys.BACKGROUND] = s.background.name
        p[Keys.ICON_PACK] = s.iconPack
        p[Keys.BACKGROUND_TRACKING] = s.backgroundTracking
        p[Keys.EFFECTS] = s.effects.name
        p[Keys.PARKING] = s.rememberParking
        p[Keys.CAR_NAME] = s.carName
        p[Keys.OBD_ALERTS] = s.obdSpokenAlerts
        p[Keys.AI_KEY] = s.aiApiKey
        p[Keys.CLAUDE_VOICE] = s.claudeVoice
        p[Keys.GLASS_MAP] = s.glassOverMap
        p[Keys.PROJECTION_BUTTONS] = s.projectionButtons
        p[Keys.ANDROID_AUTO_APP] = s.androidAutoApp
        p[Keys.CARPLAY_APP] = s.carPlayApp
        p[Keys.MAP_SHORTCUTS] = s.mapShortcuts.joinToString("\n")
        p[Keys.MAP_TRAY_OPEN] = s.mapTrayOpen
        p[Keys.BOX_APP] = s.boxApp
        p[Keys.BOX_APP_AT_START] = s.boxAppAtStart
        val dock = s.dockApps
        if (dock == null) p.remove(Keys.DOCK) else p[Keys.DOCK] = dock.joinToString("\n")
    }

    private companion object {
        /**
         * Belong to this device, not to the person: the hosted widget, the server itself, what this device can do.
         * The AI key is a secret that bills its owner, so it stays on the device too.
         */
        val NOT_BACKED_UP = setOf("wavelength_widget_id", "config_server_url", "config_server_key", "freeform_known_broken", "ai_api_key")
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        name?.let { n -> enumValues<T>().firstOrNull { it.name == n } } ?: default
}

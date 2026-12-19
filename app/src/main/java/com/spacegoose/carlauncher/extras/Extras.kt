package com.spacegoose.carlauncher.extras

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

/** Which way round the dashboard is drawn. */
enum class ScreenOrientation(val label: String) {
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait"),
    AUTO("Turn with the screen"),
}

/** Settings for the extras: the welcome animation, the screen's orientation, updates and the map box's videos. */
data class ExtrasSettings(
    /** A short animation when the car starts. */
    val welcomeAnimation: Boolean = true,
    val orientation: ScreenOrientation = ScreenOrientation.LANDSCAPE,
    /** Look for a new release on GitHub once a day. */
    val checkForUpdates: Boolean = true,
    /** The folder (a document tree, on the tablet or a USB stick) the map box plays videos from; empty when none. */
    val videoFolder: String = "",
    val videoFolderName: String = "",
    /** Video sound on (it plays through the car's speakers like any media). */
    val videoSound: Boolean = true,
    /** When the last update check ran, in wall-clock millis. Not backed up. */
    val lastUpdateCheck: Long = 0,
    /** A release the person said "later" to, so it isn't offered again until a newer one comes. Not backed up. */
    val skippedVersion: String = "",
)

private val Context.extrasStore by preferencesDataStore(
    name = "launcher_extras",
    // A damaged file (power cut mid-write) starts fresh instead of crashing the launcher on every start.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class ExtrasSettingsRepository(context: Context) {
    private val store = context.applicationContext.extrasStore

    private object Keys {
        val WELCOME = booleanPreferencesKey("welcome_animation")
        val ORIENTATION = stringPreferencesKey("orientation")
        val UPDATES = booleanPreferencesKey("check_for_updates")
        val VIDEO_FOLDER = stringPreferencesKey("video_folder")
        val VIDEO_FOLDER_NAME = stringPreferencesKey("video_folder_name")
        val VIDEO_SOUND = booleanPreferencesKey("video_sound")
        val LAST_CHECK = longPreferencesKey("last_update_check")
        val SKIPPED = stringPreferencesKey("skipped_version")
    }

    val settings = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map(::read)

    suspend fun current(): ExtrasSettings = settings.first()

    suspend fun update(transform: (ExtrasSettings) -> ExtrasSettings) {
        store.edit { p ->
            val s = transform(read(p))
            p[Keys.WELCOME] = s.welcomeAnimation
            p[Keys.ORIENTATION] = s.orientation.name
            p[Keys.UPDATES] = s.checkForUpdates
            p[Keys.VIDEO_FOLDER] = s.videoFolder
            p[Keys.VIDEO_FOLDER_NAME] = s.videoFolderName
            p[Keys.VIDEO_SOUND] = s.videoSound
            p[Keys.LAST_CHECK] = s.lastUpdateCheck
            p[Keys.SKIPPED] = s.skippedVersion
        }
    }

    /**
     * The settings that belong to the person, for a backup file. The video folder is left out: its permission
     * belongs to this device and doesn't survive a move.
     */
    suspend fun exportJson(): JsonObject {
        val s = current()
        return buildJsonObject {
            put("welcome_animation", JsonPrimitive(s.welcomeAnimation))
            put("orientation", JsonPrimitive(s.orientation.name))
            put("check_for_updates", JsonPrimitive(s.checkForUpdates))
            put("video_sound", JsonPrimitive(s.videoSound))
        }
    }

    suspend fun importJson(json: JsonObject) {
        fun bool(key: String) = runCatching { json[key]?.jsonPrimitive?.booleanOrNull }.getOrNull()
        val orientation = runCatching { json["orientation"]?.jsonPrimitive?.content }.getOrNull()
            ?.let { n -> ScreenOrientation.entries.firstOrNull { it.name == n } }
        update { s ->
            s.copy(
                welcomeAnimation = bool("welcome_animation") ?: s.welcomeAnimation,
                orientation = orientation ?: s.orientation,
                checkForUpdates = bool("check_for_updates") ?: s.checkForUpdates,
                videoSound = bool("video_sound") ?: s.videoSound,
            )
        }
    }

    private fun read(p: Preferences): ExtrasSettings {
        val d = ExtrasSettings()
        return ExtrasSettings(
            welcomeAnimation = p[Keys.WELCOME] ?: d.welcomeAnimation,
            orientation = p[Keys.ORIENTATION]?.let { n -> ScreenOrientation.entries.firstOrNull { it.name == n } } ?: d.orientation,
            checkForUpdates = p[Keys.UPDATES] ?: d.checkForUpdates,
            videoFolder = p[Keys.VIDEO_FOLDER] ?: d.videoFolder,
            videoFolderName = p[Keys.VIDEO_FOLDER_NAME] ?: d.videoFolderName,
            videoSound = p[Keys.VIDEO_SOUND] ?: d.videoSound,
            lastUpdateCheck = p[Keys.LAST_CHECK] ?: d.lastUpdateCheck,
            skippedVersion = p[Keys.SKIPPED] ?: d.skippedVersion,
        )
    }
}

/**
 * The extras, kept apart from the main settings and the view model so they plug in with few changes elsewhere.
 * One per process, like [com.spacegoose.carlauncher.maps.osm.MapExtras].
 */
class Extras private constructor(context: Context) {
    private val app = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = ExtrasSettingsRepository(app)
    val state: StateFlow<ExtrasSettings> = settings.settings.stateIn(scope, SharingStarted.Eagerly, ExtrasSettings())
    val updates = com.spacegoose.carlauncher.update.Updater(app, settings, scope)
    val gnss = com.spacegoose.carlauncher.vehicle.GnssMonitor(app)
    val videos = VideoLibrary(app)
    val backup = LocalBackup(app, settings)

    fun update(transform: (ExtrasSettings) -> ExtrasSettings) {
        scope.launch { settings.update(transform) }
    }

    private val _welcome = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** True while the welcome animation should play. */
    val welcome: StateFlow<Boolean> = _welcome

    /** The car started: play the welcome, if it's turned on. [force] plays it anyway (the settings preview). */
    fun playWelcome(force: Boolean = false) {
        scope.launch { if (force || settings.current().welcomeAnimation) _welcome.value = true }
    }

    fun welcomeDone() {
        _welcome.value = false
    }

    /** The Android orientation for [ScreenOrientation]. */
    fun requestedOrientation(o: ScreenOrientation): Int = when (o) {
        ScreenOrientation.LANDSCAPE -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        ScreenOrientation.PORTRAIT -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        ScreenOrientation.AUTO -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
    }

    companion object {
        @Volatile private var instance: Extras? = null

        fun get(context: Context): Extras =
            instance ?: synchronized(this) { instance ?: Extras(context).also { instance = it } }
    }
}

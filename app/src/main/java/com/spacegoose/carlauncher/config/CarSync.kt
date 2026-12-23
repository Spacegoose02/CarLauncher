package com.spacegoose.carlauncher.config

import android.content.Context
import android.os.Build
import com.spacegoose.carlauncher.extras.ExtrasSettingsRepository
import com.spacegoose.carlauncher.integrations.Http
import com.spacegoose.carlauncher.integrations.NeedsKeyException
import com.spacegoose.carlauncher.maps.osm.MapExtrasSettingsRepository
import com.spacegoose.carlauncher.maps.osm.MapSettingsBackup
import com.spacegoose.carlauncher.settings.LauncherSettings
import com.spacegoose.carlauncher.settings.SettingsRepository
import com.spacegoose.carlauncher.vehicle.ParkedSpot
import com.spacegoose.carlauncher.vehicle.ParkingRepository
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/** One backup on the server, for the restore list. */
@Serializable
data class BackupInfo(val id: String, val device: String = "", val savedAt: String = "", val keys: Int = 0)

/**
 * The car's own data on the config server: a backup of the settings (made a little after each change, and
 * on demand) that a new head unit can restore, and where the car was parked, for the server's web page.
 */
@OptIn(FlowPreview::class)
class CarSync(
    context: Context,
    private val settings: SettingsRepository,
    parking: ParkingRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val extras = ExtrasSettingsRepository(context)
    private val mapSettings = MapExtrasSettingsRepository(context)
    private val json = Json { ignoreUnknownKeys = true }
    private var latest = LauncherSettings()

    /** This head unit's name, and the id its backup is saved under. */
    val deviceName: String = listOf(Build.MANUFACTURER, Build.MODEL)
        .filter { !it.isNullOrBlank() }
        .distinctBy { it.lowercase() }
        .joinToString(" ")
        .ifBlank { "Car" }
    val deviceId: String = deviceName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(64).ifBlank { "car" }

    private val _status = MutableStateFlow<String?>(null)
    /** The last backup or restore, in words, for settings. */
    val status: StateFlow<String?> = _status.asStateFlow()

    init {
        scope.launch { settings.settings.collect { latest = it } }
        // Back up a little after the settings stop changing, so a run of edits makes one upload.
        scope.launch {
            combine(settings.settings, mapSettings.settings) { s, map -> s to map }
                .drop(1).distinctUntilChanged().debounce(AUTO_BACKUP_AFTER_MS).collect { (s, _) ->
                if (s.configServerUrl.isNotBlank()) backup(quiet = true)
            }
        }
        parking.onParked = { spot -> scope.launch { sendParking(spot) } }
    }

    private fun base(): String? = ServerConfig.normalizeUrl(latest.configServerUrl)

    private fun id(text: String) = URLEncoder.encode(text, "UTF-8")

    /** Saves the settings to the server. [quiet] keeps an automatic backup that found no connection out of the status line. */
    suspend fun backup(quiet: Boolean = false): Boolean {
        val base = base() ?: return false
        val key = latest.configServerKey
        return try {
            val saved = JsonObject(settings.exportJson() + MapSettingsBackup.export(mapSettings.settings.first()))
            val extrasSaved = extras.exportJson()
            val body = buildJsonObject {
                put("format", JsonPrimitive("carlauncher-settings"))
                put("formatVersion", JsonPrimitive(1))
                put("device", JsonPrimitive(deviceName))
                put("app", JsonPrimitive("carlauncher"))
                put("settings", saved)
                put("extras", extrasSaved)
            }
            withContext(Dispatchers.IO) { Http.send("PUT", "$base/api/backups/${id(deviceId)}", key, body.toString()) }
            _status.value = "Settings backed up to the server just now."
            true
        } catch (e: Exception) {
            // No signal is normal in a car, but a missing token never fixes itself: always say so.
            if (e is NeedsKeyException) _status.value = NEEDS_TOKEN
            else if (!quiet) _status.value = "Backup failed: ${Http.describe(e)}"
            false
        }
    }

    /** The backups on the server, newest first. */
    suspend fun list(): Result<List<BackupInfo>> {
        val base = base() ?: return Result.failure(IllegalStateException("Set the config server first."))
        return runCatching {
            val text = withContext(Dispatchers.IO) { Http.send("GET", "$base/api/backups", latest.configServerKey, null) } ?: "[]"
            json.decodeFromString(ListSerializer(BackupInfo.serializer()), text)
        }
    }

    /** Replaces this device's settings with the backup [backupId]. */
    suspend fun restore(backupId: String): Boolean {
        val base = base() ?: return false
        return try {
            val text = withContext(Dispatchers.IO) { Http.send("GET", "$base/api/backups/${id(backupId)}", latest.configServerKey, null) }
            val root = text?.let { json.parseToJsonElement(it).jsonObject }
            val saved = root?.get("settings") as? JsonObject
            if (saved == null) {
                _status.value = "That backup is gone from the server."
                return false
            }
            val count = settings.importJson(saved) + MapSettingsBackup.count(saved)
            mapSettings.update { MapSettingsBackup.restore(it, saved) }
            (root["extras"] as? JsonObject)?.let { extras.importJson(it) }
            _status.value = "Restored $count settings from the backup."
            true
        } catch (e: Exception) {
            _status.value = if (e is NeedsKeyException) NEEDS_TOKEN else "Restore failed: ${Http.describe(e)}"
            false
        }
    }

    private suspend fun sendParking(spot: ParkedSpot) {
        val base = base() ?: return
        runCatching {
            val body = buildJsonObject {
                put("lat", JsonPrimitive(spot.lat))
                put("lon", JsonPrimitive(spot.lon))
                put("at", JsonPrimitive(spot.at))
                put("device", JsonPrimitive(deviceName))
            }
            withContext(Dispatchers.IO) { Http.send("PUT", "$base/api/parking", latest.configServerKey, body.toString()) }
        }.onFailure { if (it is NeedsKeyException) _status.value = NEEDS_TOKEN }
    }

    private companion object {
        const val AUTO_BACKUP_AFTER_MS = 30_000L
        const val NEEDS_TOKEN = "Not backed up or restored: the server needs its token. Add it below the server address."
    }
}

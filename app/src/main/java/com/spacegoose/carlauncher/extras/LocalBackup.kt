package com.spacegoose.carlauncher.extras

import android.content.Context
import android.net.Uri
import android.os.Build
import com.spacegoose.carlauncher.CarLauncherApp
import com.spacegoose.carlauncher.maps.osm.MapExtrasSettingsRepository
import com.spacegoose.carlauncher.maps.osm.MapSettingsBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The settings backup file: the same shape the config server keeps ("carlauncher-settings", version 1), so a
 * file saved here, one downloaded from the server's page, and a server backup are all the same thing.
 * Pure, so it can be unit tested.
 */
object BackupFile {
    const val FORMAT = "carlauncher-settings"
    const val VERSION = 1
    /** Bigger than any real backup by far: a wrong file picked by mistake is refused before it's read. */
    const val MAX_BYTES = 2 * 1024 * 1024

    data class Contents(val settings: JsonObject, val extras: JsonObject?, val device: String, val savedAt: String)

    fun build(settings: JsonObject, extras: JsonObject, device: String, savedAt: String): String =
        buildJsonObject {
            put("format", JsonPrimitive(FORMAT))
            put("formatVersion", JsonPrimitive(VERSION))
            put("app", JsonPrimitive("carlauncher"))
            put("device", JsonPrimitive(device))
            put("savedAt", JsonPrimitive(savedAt))
            put("settings", settings)
            put("extras", extras)
        }.let { prettyJson.encodeToString(JsonObject.serializer(), it) }

    /** Reads a backup, or explains in words why it can't. */
    fun parse(text: String): Result<Contents> = runCatching {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }
            .getOrElse { throw IllegalArgumentException("That file isn't a Car Launcher backup.") }
        val format = (root["format"] as? JsonPrimitive)?.content
        if (format != null && format != FORMAT) throw IllegalArgumentException("That file isn't a Car Launcher backup.")
        val version = (root["formatVersion"] as? JsonPrimitive)?.intOrNull ?: VERSION
        if (version > VERSION) throw IllegalArgumentException("That backup is from a newer Car Launcher. Update the app first.")
        val settings = root["settings"] as? JsonObject
            ?: throw IllegalArgumentException("That file isn't a Car Launcher backup.")
        Contents(
            settings = settings,
            extras = root["extras"] as? JsonObject,
            device = (root["device"] as? JsonPrimitive)?.content.orEmpty(),
            savedAt = (root["savedAt"] as? JsonPrimitive)?.content.orEmpty(),
        )
    }

    /** "carlauncher-settings-2026-12-19.json" */
    fun fileName(date: Date): String = "carlauncher-settings-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)}.json"

    private val prettyJson = Json { prettyPrint = true }
}

/** Saves the settings to a file (a USB stick, an SD card, the tablet) and restores them, with no server. */
class LocalBackup(context: Context, private val extras: ExtrasSettingsRepository) {
    private val app = context.applicationContext
    private val settings get() = (app as CarLauncherApp).graph.settings
    private val mapSettings = MapExtrasSettingsRepository(app)

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    fun suggestedName(): String = BackupFile.fileName(Date())

    suspend fun save(uri: Uri): Boolean = try {
        val device = listOf(Build.MANUFACTURER, Build.MODEL).filter { !it.isNullOrBlank() }.joinToString(" ")
        val savedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())
        val all = JsonObject(settings.exportJson() + MapSettingsBackup.export(mapSettings.settings.first()))
        val text = BackupFile.build(all, extras.exportJson(), device, savedAt)
        withContext(Dispatchers.IO) {
            val out = app.contentResolver.openOutputStream(uri, "wt") ?: throw IllegalStateException("Couldn't open the file.")
            out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        }
        _status.value = "Settings saved to the file. Keep it somewhere safe, like the USB stick."
        true
    } catch (e: Exception) {
        _status.value = "Couldn't save the file: ${e.message ?: e.javaClass.simpleName}"
        false
    }

    suspend fun restore(uri: Uri): Boolean = try {
        val text = withContext(Dispatchers.IO) {
            val input = app.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Couldn't open the file.")
            input.use { stream ->
                val bytes = stream.readNBytesCompat(BackupFile.MAX_BYTES + 1)
                if (bytes.size > BackupFile.MAX_BYTES) throw IllegalArgumentException("That file is too big to be a backup.")
                String(bytes, Charsets.UTF_8)
            }
        }
        val contents = BackupFile.parse(text).getOrThrow()
        val count = settings.importJson(contents.settings) + MapSettingsBackup.count(contents.settings)
        mapSettings.update { MapSettingsBackup.restore(it, contents.settings) }
        contents.extras?.let { extras.importJson(it) }
        val from = contents.device.takeIf { it.isNotBlank() }?.let { " from $it" }.orEmpty()
        _status.value = "Restored $count settings$from."
        true
    } catch (e: Exception) {
        _status.value = e.message ?: "Couldn't read that file."
        false
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

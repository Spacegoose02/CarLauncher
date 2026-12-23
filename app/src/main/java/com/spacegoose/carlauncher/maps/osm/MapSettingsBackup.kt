package com.spacegoose.carlauncher.maps.osm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject

/**
 * The map's settings in a settings backup. They have their own store, but travel among the launcher's settings
 * under a [PREFIX], in the same type-and-value form, so older config servers keep them too. Pure, so it can be
 * unit tested.
 */
object MapSettingsBackup {
    const val PREFIX = "map_extras."

    fun export(s: MapExtrasSettings): JsonObject = buildJsonObject {
        fun bool(name: String, v: Boolean) = put(PREFIX + name, typed("b", JsonPrimitive(v)))
        fun text(name: String, v: String) = put(PREFIX + name, typed("s", JsonPrimitive(v)))
        bool("camera_alerts", s.cameraAlerts)
        bool("camera_sound", s.cameraSound)
        text("offline_use", s.offlineUse.name)
        bool("traffic", s.traffic)
        text("tomtom_key", s.tomTomKey)
        bool("nav_voice", s.navVoice)
        bool("speed_limit", s.speedLimit)
        bool("street_names", s.streetNames)
        bool("road_alerts", s.roadAlerts)
        bool("road_alert_sound", s.roadAlertSound)
    }

    /** [now] with what the [backup] holds; anything missing (an older backup) or unreadable stays as it is. */
    fun restore(now: MapExtrasSettings, backup: JsonObject): MapExtrasSettings {
        fun value(name: String) = (backup[PREFIX + name] as? JsonObject)?.get("v") as? JsonPrimitive
        fun bool(name: String, old: Boolean) = value(name)?.booleanOrNull ?: old
        fun text(name: String) = value(name)?.takeIf { it.isString }?.content
        return now.copy(
            cameraAlerts = bool("camera_alerts", now.cameraAlerts),
            cameraSound = bool("camera_sound", now.cameraSound),
            offlineUse = text("offline_use")?.let { n -> OfflineMapUse.entries.firstOrNull { it.name == n } } ?: now.offlineUse,
            traffic = bool("traffic", now.traffic),
            tomTomKey = text("tomtom_key") ?: now.tomTomKey,
            navVoice = bool("nav_voice", now.navVoice),
            speedLimit = bool("speed_limit", now.speedLimit),
            streetNames = bool("street_names", now.streetNames),
            roadAlerts = bool("road_alerts", now.roadAlerts),
            roadAlertSound = bool("road_alert_sound", now.roadAlertSound),
        )
    }

    /** How many map settings [backup] holds. */
    fun count(backup: JsonObject): Int = backup.keys.count { it.startsWith(PREFIX) }

    private fun typed(type: String, value: JsonPrimitive) = buildJsonObject {
        put("t", JsonPrimitive(type))
        put("v", value)
    }
}

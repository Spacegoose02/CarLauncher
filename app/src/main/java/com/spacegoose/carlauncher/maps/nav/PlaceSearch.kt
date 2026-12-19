package com.spacegoose.carlauncher.maps.nav

import com.spacegoose.carlauncher.maps.osm.Geo
import com.spacegoose.carlauncher.vehicle.GeoPoint
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.util.Locale

/** Somewhere to drive to. */
@Serializable
data class Destination(
    val name: String,
    /** The address or area under the name, e.g. "12 Main Street, Springfield". */
    val detail: String = "",
    val lat: Double,
    val lon: Double,
) {
    val point: GeoPoint get() = GeoPoint(lat, lon)
}

/**
 * Place search with Photon (photon.komoot.io), the free OpenStreetMap search made for typing in a box:
 * no key, and results near the car come first.
 */
object PlaceSearch {
    const val SERVER = "https://photon.komoot.io"
    private val json = Json { ignoreUnknownKeys = true }

    fun url(query: String, near: GeoPoint?, limit: Int = 8, base: String = SERVER): String {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val bias = near?.let { String.format(Locale.US, "&lat=%.5f&lon=%.5f", it.lat, it.lon) } ?: ""
        return "${base.trimEnd('/')}/api/?q=$q&limit=$limit$bias"
    }

    /** Photon's GeoJSON answer as destinations, nearest first when [near] is known and they are about as good. */
    fun parse(text: String, near: GeoPoint? = null): List<Destination> {
        val root = json.parseToJsonElement(text) as? JsonObject ?: return emptyList()
        val features = root["features"] as? JsonArray ?: return emptyList()
        val seen = mutableSetOf<String>()
        return features.mapNotNull { f ->
            val o = f as? JsonObject ?: return@mapNotNull null
            val coords = (o["geometry"] as? JsonObject)?.get("coordinates") as? JsonArray ?: return@mapNotNull null
            val lon = coords.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val lat = coords.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val p = o["properties"] as? JsonObject ?: JsonObject(emptyMap())
            fun s(k: String) = (p[k] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val street = listOf(s("housenumber"), s("street")).filter { it.isNotEmpty() }.joinToString(" ")
            val name = s("name").ifEmpty { street }.ifEmpty { s("city") }
            if (name.isEmpty()) return@mapNotNull null
            val place = listOf(s("city").ifEmpty { s("county") }, s("state"))
                .filter { it.isNotEmpty() && it != name }.distinct()
            val detail = (listOf(street).filter { it.isNotEmpty() && it != name } + place).joinToString(", ")
            val d = Destination(name, detail, lat, lon)
            if (!seen.add("$name|$detail")) null else d
        }
    }

    /** "40.7128, -74.0060" typed or pasted as a place. */
    fun coordinates(text: String): Destination? {
        val parts = text.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return Destination(String.format(Locale.US, "%.5f, %.5f", lat, lon), "", lat, lon)
    }

    /** "3.2 mi" from the car, for the results list. */
    fun distanceLabel(from: GeoPoint?, to: Destination, unit: com.spacegoose.carlauncher.vehicle.SpeedUnit): String? =
        from?.let { Geo.formatDistance(Geo.distanceMeters(it, to.point), unit) }
}

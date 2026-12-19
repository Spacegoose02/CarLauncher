package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.maps.nav.Instructions
import com.spacegoose.carlauncher.maps.nav.Maneuver
import com.spacegoose.carlauncher.maps.nav.OsrmRoutes
import com.spacegoose.carlauncher.maps.nav.PlaceSearch
import com.spacegoose.carlauncher.maps.nav.Polyline
import com.spacegoose.carlauncher.maps.nav.Route
import com.spacegoose.carlauncher.maps.nav.RouteTracker
import com.spacegoose.carlauncher.maps.nav.TurnIcon
import com.spacegoose.carlauncher.maps.nav.VoicePrompts
import com.spacegoose.carlauncher.vehicle.GeoPoint
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTest {
    /** Metres to degrees of latitude, near enough. */
    private fun north(m: Double) = m / 111_195.0
    private fun east(m: Double, lat: Double) = m / (111_195.0 * Math.cos(Math.toRadians(lat)))

    private val lat0 = 40.0
    private val lon0 = -75.0
    private val start = GeoPoint(lat0, lon0)
    // North 1 km, then east 500 m: one right turn.
    private val corner = GeoPoint(lat0 + north(1000.0), lon0)
    private val end = GeoPoint(corner.lat, lon0 + east(500.0, corner.lat))

    /** North [up] metres, then east 500 m. */
    private fun lRoute(up: Int = 1000): Route {
        val turn = GeoPoint(lat0 + north(up.toDouble()), lon0)
        val points = (0..up / 100).map { GeoPoint(lat0 + north(it * 100.0), lon0) } +
            (1..5).map { GeoPoint(turn.lat, lon0 + east(it * 100.0, turn.lat)) }
        return Route(
            points = points,
            maneuvers = listOf(
                Maneuver("depart", null, start, "Main Street", distance = up.toDouble(), duration = up / 10.0, bearingAfter = 0.0),
                Maneuver("turn", "right", turn, "Oak Avenue", distance = 500.0, duration = 50.0),
                Maneuver("arrive", "left", points.last(), "Oak Avenue", distance = 0.0, duration = 0.0),
            ),
            distance = up + 500.0,
            duration = up / 10.0 + 50,
        )
    }

    @Test fun polylineRoundTrips() {
        // Google's documented example.
        val pts = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, pts.size)
        assertEquals(38.5, pts[0].lat, 1e-6)
        assertEquals(-120.2, pts[0].lon, 1e-6)
        assertEquals(43.252, pts[2].lat, 1e-6)
        assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@", Polyline.encode(pts))
        val six = listOf(GeoPoint(51.123456, -0.654321), GeoPoint(51.2, -0.6))
        val back = Polyline.decode(Polyline.encode(six, 6), 6)
        assertEquals(51.123456, back[0].lat, 1e-7)
        assertEquals(-0.6, back[1].lon, 1e-7)
    }

    @Test fun buildsTheRouteRequest() {
        val url = OsrmRoutes.url(GeoPoint(40.0, -75.0), GeoPoint(40.5, -74.5), heading = 92.6)
        assertTrue(url.startsWith("https://router.project-osrm.org/route/v1/driving/-75.000000,40.000000;-74.500000,40.500000?"))
        assertTrue(url.contains("steps=true"))
        assertTrue(url.contains("geometries=polyline6"))
        assertTrue(url.endsWith("&bearings=92,60;"))
        assertFalse(OsrmRoutes.url(start, end).contains("bearings"))
    }

    @Test fun parsesAnOsrmRoute() {
        val line = Polyline.encode(lRoute().points, 6).replace("\\", "\\\\")
        val body = """
            {"code":"Ok","routes":[{"geometry":"$line","distance":1500.2,"duration":151.0,"legs":[{"steps":[
              {"name":"Main Street","ref":"","distance":1000,"duration":100,"maneuver":{"type":"depart","location":[-75.0,40.0],"bearing_after":0}},
              {"name":"Oak Avenue","ref":"PA 23","destinations":"Springfield","distance":500,"duration":50,"maneuver":{"type":"turn","modifier":"right","location":[${corner.lon},${corner.lat}],"bearing_after":90}},
              {"name":"Oak Avenue","distance":0,"duration":0,"maneuver":{"type":"arrive","modifier":"left","location":[${end.lon},${end.lat}]}}
            ]}]}]}
        """.trimIndent()
        val route = OsrmRoutes.parse(body)!!
        assertEquals(16, route.points.size)
        assertEquals(3, route.maneuvers.size)
        assertEquals("right", route.maneuvers[1].modifier)
        assertEquals("Oak Avenue (PA 23)", route.maneuvers[1].roadLabel)
        assertEquals(1000.0, route.maneuverAlong[1], 2.0)
        assertEquals(1500.0, route.length, 3.0)
        assertNull(OsrmRoutes.parse("""{"code":"NoRoute","routes":[]}"""))
    }

    @Test fun wordsForManeuvers() {
        fun m(type: String, mod: String?, name: String = "Main Street", exit: Int? = null, ref: String = "", exits: String = "", dest: String = "") =
            Maneuver(type, mod, start, name, ref = ref, exit = exit, exitRef = exits, destinations = dest, distance = 0.0, duration = 0.0)
        assertEquals("Turn left onto Main Street", Instructions.text(m("turn", "left")))
        assertEquals("Bear right onto Main Street", Instructions.text(m("turn", "slight right")))
        assertEquals("Make a U-turn onto Main Street", Instructions.text(m("turn", "uturn")))
        assertEquals("At the roundabout, take the 2nd exit onto Main Street", Instructions.text(m("roundabout", "right", exit = 2)))
        assertEquals("Take exit 12A onto I 95", Instructions.text(m("off ramp", "right", name = "", ref = "I 95", exits = "12A")))
        assertEquals("Take the ramp on the left towards Boston", Instructions.text(m("on ramp", "left", name = "", dest = "Boston")))
        assertEquals("Keep left at the fork onto Main Street", Instructions.text(m("fork", "slight left")))
        assertEquals("Arrive at Joe's Pizza, on the right", Instructions.text(m("arrive", "right"), "Joe's Pizza"))
        assertEquals("Head east on Main Street", Instructions.text(m("depart", null).copy(bearingAfter = 88.0)))
        assertEquals("At the end of the road, turn right onto Main Street", Instructions.text(m("end of road", "right")))
        assertEquals(TurnIcon.LEFT, Instructions.icon(m("turn", "left")))
        assertEquals(TurnIcon.RAMP_RIGHT, Instructions.icon(m("off ramp", "slight right")))
        assertEquals(TurnIcon.ROUNDABOUT_RIGHT, Instructions.icon(m("roundabout", "left")))
        assertEquals(TurnIcon.ARRIVE, Instructions.icon(m("arrive", null)))
    }

    @Test fun spokenDistances() {
        assertEquals("500 feet", Instructions.spokenDistance(152.0, SpeedUnit.MPH))
        assertEquals("a quarter mile", Instructions.spokenDistance(400.0, SpeedUnit.MPH))
        assertEquals("half a mile", Instructions.spokenDistance(800.0, SpeedUnit.MPH))
        assertEquals("2.5 miles", Instructions.spokenDistance(4023.0, SpeedUnit.MPH))
        assertEquals("300 meters", Instructions.spokenDistance(310.0, SpeedUnit.KMH))
        assertEquals("1.5 kilometers", Instructions.spokenDistance(1500.0, SpeedUnit.KMH))
        assertEquals("12 min", Instructions.formatDuration(700.0))
        assertEquals("1 h 5 min", Instructions.formatDuration(3900.0))
        assertEquals("1 hour 5 minutes", Instructions.spokenDuration(3900.0))
        assertEquals("1 minute", Instructions.spokenDuration(20.0))
    }

    @Test fun tracksProgressAlongTheRoute() {
        val route = lRoute()
        val tracker = RouteTracker(route)
        // 300 m up Main Street, 5 m to the side of the line.
        val p = tracker.update(GeoPoint(lat0 + north(300.0), lon0 + east(5.0, lat0)))
        assertEquals(1, p.nextIndex)
        assertEquals(700.0, p.metersToNext, 3.0)
        assertEquals(1200.0, p.metersLeft, 3.0)
        assertEquals(5.0, p.offRouteMeters, 1.0)
        assertEquals(120.0, p.secondsLeft, 2.0)
        // Round the corner: the next maneuver is arriving.
        val q = tracker.update(GeoPoint(corner.lat, lon0 + east(200.0, corner.lat)))
        assertEquals(2, q.nextIndex)
        assertEquals(300.0, q.metersToNext, 3.0)
    }

    @Test fun noticesLeavingTheRoute() {
        val tracker = RouteTracker(lRoute())
        val off = GeoPoint(lat0 + north(500.0), lon0 - east(120.0, lat0))
        assertFalse(tracker.isOffRoute(tracker.update(off), 1_000))
        assertFalse(tracker.isOffRoute(tracker.update(off), 3_000))
        assertTrue(tracker.isOffRoute(tracker.update(off), 5_500))
        // Back on the line resets it.
        val on = GeoPoint(lat0 + north(520.0), lon0)
        assertFalse(tracker.isOffRoute(tracker.update(on), 6_000))
        assertFalse(tracker.isOffRoute(tracker.update(off), 7_000))
    }

    @Test fun speaksEachPromptOnce() {
        val route = lRoute(2000)
        val tracker = RouteTracker(route)
        val voice = VoicePrompts(SpeedUnit.MPH)
        fun at(m: Double) = voice.next(route, tracker.update(GeoPoint(lat0 + north(m), lon0)), 13.0, "Joe's")
        // 1.9 km before the turn: nothing yet (the early warning starts at 800 m at this speed).
        assertNull(at(100.0))
        assertEquals("In half a mile, turn right onto Oak Avenue", at(1300.0))
        assertNull(at(1310.0))
        val near = at(1810.0)
        assertNotNull(near)
        assertTrue(near!!, near.startsWith("In 600 feet, turn right"))
        assertNull(at(1820.0))
        assertEquals("Turn right onto Oak Avenue", at(1950.0))
        assertNull(at(1960.0))
        // A short stretch gets no early warning.
        val short = lRoute(1000)
        val t2 = RouteTracker(short)
        val v2 = VoicePrompts(SpeedUnit.MPH)
        assertNull(v2.next(short, t2.update(GeoPoint(lat0 + north(300.0), lon0)), 13.0, ""))
    }

    @Test fun parsesPlaceSearch() {
        val body = """
            {"type":"FeatureCollection","features":[
              {"geometry":{"type":"Point","coordinates":[-75.1,40.1]},"properties":{"name":"Joe's Pizza","housenumber":"12","street":"Main Street","city":"Springfield","state":"Pennsylvania"}},
              {"geometry":{"type":"Point","coordinates":[-75.2,40.2]},"properties":{"housenumber":"5","street":"Oak Avenue","city":"Springfield"}},
              {"geometry":{"type":"Point","coordinates":[-75.1,40.1]},"properties":{"name":"Joe's Pizza","housenumber":"12","street":"Main Street","city":"Springfield","state":"Pennsylvania"}},
              {"geometry":{"type":"Point","coordinates":[-75.3,40.3]},"properties":{}}
            ]}
        """.trimIndent()
        val results = PlaceSearch.parse(body)
        assertEquals(2, results.size)
        assertEquals("Joe's Pizza", results[0].name)
        assertEquals("12 Main Street, Springfield, Pennsylvania", results[0].detail)
        assertEquals(40.1, results[0].lat, 1e-9)
        assertEquals("5 Oak Avenue", results[1].name)
        assertEquals("Springfield", results[1].detail)
        val url = PlaceSearch.url("joe's pizza", GeoPoint(40.0, -75.0))
        assertEquals("https://photon.komoot.io/api/?q=joe%27s+pizza&limit=8&lat=40.00000&lon=-75.00000", url)
        assertEquals(40.71, PlaceSearch.coordinates("40.71, -74.00")!!.lat, 1e-9)
        assertNull(PlaceSearch.coordinates("pizza"))
    }
}

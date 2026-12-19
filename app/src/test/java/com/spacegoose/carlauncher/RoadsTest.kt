package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.maps.osm.HazardKind
import com.spacegoose.carlauncher.maps.osm.MapRegionListing
import com.spacegoose.carlauncher.maps.osm.OverpassRoads
import com.spacegoose.carlauncher.maps.osm.Road
import com.spacegoose.carlauncher.maps.osm.RoadMatcher
import com.spacegoose.carlauncher.maps.osm.RoadTile
import com.spacegoose.carlauncher.maps.osm.SpeedLimits
import com.spacegoose.carlauncher.vehicle.GeoPoint
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadsTest {
    private val lat0 = 40.0
    private val lon0 = -75.0
    private fun n(m: Double) = lat0 + m / 111_195.0
    private fun e(m: Double) = lon0 + m / (111_195.0 * Math.cos(Math.toRadians(lat0)))

    /**
     * Main Street runs north in two pieces (split at 300 m); Oak Avenue crosses at 200 m, Pine Street at 500 m,
     * and Elm Court (unnamed side road) is ignored.
     */
    private fun roads() = listOf(
        Road(1, name = "Main Street", highway = "residential", maxSpeed = "25 mph",
            coords = listOf(n(0.0), lon0, n(100.0), lon0, n(200.0), lon0, n(300.0), lon0)),
        Road(2, name = "Main Street", highway = "residential", maxSpeed = "35 mph", maxSpeedBackward = "30 mph",
            coords = listOf(n(300.0), lon0, n(400.0), lon0, n(500.0), lon0, n(700.0), lon0)),
        Road(3, name = "Oak Avenue", highway = "residential",
            coords = listOf(n(200.0), e(-150.0), n(200.0), lon0, n(200.0), e(150.0))),
        Road(4, name = "Pine Street", highway = "tertiary", oneway = true,
            coords = listOf(n(500.0), e(-150.0), n(500.0), lon0)),
        Road(5, name = "", highway = "residential",
            coords = listOf(n(400.0), lon0, n(400.0), e(80.0))),
    )

    @Test fun parsesSpeedLimits() {
        assertEquals(50, SpeedLimits.parse("50")!!.value)
        assertEquals(SpeedUnit.KMH, SpeedLimits.parse("50")!!.unit)
        assertEquals(SpeedUnit.MPH, SpeedLimits.parse("30 mph")!!.unit)
        assertEquals(30, SpeedLimits.parse("30 mph")!!.value)
        assertEquals(60, SpeedLimits.parse("60;40")!!.value)
        assertNull(SpeedLimits.parse("none"))
        assertNull(SpeedLimits.parse("RU:urban"))
        assertNull(SpeedLimits.parse("signals"))
        assertNull(SpeedLimits.parse(null))
        assertEquals(13.4, SpeedLimits.parse("30 mph")!!.metersPerSecond, 0.1)
    }

    @Test fun matchesTheRoadAndReadsItsLimit() {
        val m = RoadMatcher(roads())
        val info = m.match(GeoPoint(n(100.0), e(4.0)), heading = 2.0)!!
        assertEquals("Main Street", info.road.name)
        assertTrue(info.forward)
        assertEquals(25, info.limit!!.value)
        // Going south on the second piece uses its backward limit.
        val south = m.match(GeoPoint(n(450.0), e(-3.0)), heading = 181.0)!!
        assertEquals(2L, south.road.id)
        assertEquals(30, south.limit!!.value)
        // Off any road.
        assertNull(m.match(GeoPoint(n(100.0), e(100.0)), heading = 0.0))
    }

    @Test fun listsCrossStreetsAheadAcrossRoadPieces() {
        val m = RoadMatcher(roads())
        val north = m.match(GeoPoint(n(50.0), lon0), heading = 0.0)!!
        assertEquals(listOf("Oak Avenue", "Pine Street"), north.crossStreets.map { it.name })
        assertEquals(150.0, north.crossStreets[0].meters, 3.0)
        assertEquals(450.0, north.crossStreets[1].meters, 3.0)
        // Heading south from 450 m: Oak Avenue is 250 m behind... ahead, that is, going south.
        val south = m.match(GeoPoint(n(450.0), lon0), heading = 180.0)!!
        assertEquals(listOf("Oak Avenue"), south.crossStreets.map { it.name })
        assertEquals(250.0, south.crossStreets[0].meters, 3.0)
    }

    @Test fun picksTheRoadGoingOurWay() {
        // On the junction with Oak Avenue, heading east: Oak Avenue, not Main Street.
        val m = RoadMatcher(roads())
        assertEquals("Oak Avenue", m.match(GeoPoint(n(201.0), e(10.0)), heading = 90.0)!!.road.name)
    }

    @Test fun parsesOverpassRoadsAndHazards() {
        val body = """
            {"elements":[
              {"type":"way","id":10,"tags":{"highway":"primary","name":"High Street","maxspeed":"40 mph","toll":"yes","oneway":"yes"},
               "geometry":[{"lat":40.0,"lon":-75.0},{"lat":40.001,"lon":-75.0}]},
              {"type":"way","id":11,"tags":{"highway":"primary","name":"High Street","toll":"yes","oneway":"yes"},
               "geometry":[{"lat":40.001,"lon":-75.0},{"lat":40.002,"lon":-75.0}]},
              {"type":"way","id":12,"tags":{"highway":"secondary","tunnel":"yes"},
               "geometry":[{"lat":40.1,"lon":-75.0},{"lat":40.101,"lon":-75.0}]},
              {"type":"node","id":20,"lat":40.0005,"lon":-75.0,"tags":{"railway":"level_crossing"}},
              {"type":"node","id":21,"lat":40.0006,"lon":-75.0,"tags":{"traffic_calming":"hump"}},
              {"type":"node","id":22,"lat":40.0007,"lon":-75.0,"tags":{"barrier":"toll_booth"}}
            ]}
        """.trimIndent()
        val (roads, hazards) = OverpassRoads.parse(body)
        assertEquals(3, roads.size)
        assertTrue(roads[0].oneway && roads[0].toll)
        assertEquals("40 mph", roads[0].maxSpeed)
        val kinds = hazards.groupBy { it.kind }
        assertEquals(1, kinds[HazardKind.LEVEL_CROSSING]?.size)
        assertEquals(1, kinds[HazardKind.SPEED_BUMP]?.size)
        // The booth, and the toll road's start (way 11 starts where way 10 ends, so that end doesn't count).
        assertEquals(2, kinds[HazardKind.TOLL]?.size)
        // Both ends of a two-way tunnel.
        assertEquals(2, kinds[HazardKind.TUNNEL]?.size)
    }

    @Test fun warnsAboutHazardsAhead() {
        val (_, hazards) = OverpassRoads.parse(
            """{"elements":[{"type":"node","id":20,"lat":${n(200.0)},"lon":$lon0,"tags":{"railway":"level_crossing"}},
               {"type":"node","id":21,"lat":${n(60.0)},"lon":${e(60.0)},"tags":{"traffic_calming":"bump"}}]}"""
        )
        val m = RoadMatcher(roads())
        val alert = m.nextHazard(GeoPoint(n(0.0), lon0), 0.0, hazards, null)
        assertNotNull(alert)
        assertEquals(HazardKind.LEVEL_CROSSING, alert!!.hazard.kind)
        assertEquals(200.0, alert.meters, 2.0)
        // Going the other way, nothing.
        assertNull(m.nextHazard(GeoPoint(n(0.0), lon0), 180.0, hazards, null))
    }

    @Test fun tilesAroundThePoint() {
        val tiles = RoadTile.around(GeoPoint(40.0051, -74.9951), 300.0)
        assertTrue(tiles.size in 1..4)
        assertTrue(RoadTile.of(40.0051, -74.9951) in tiles)
        val t = RoadTile.of(40.0051, -74.9951)
        assertTrue(40.0051 >= t.south && 40.0051 < t.south + RoadTile.TILE_DEGREES)
        assertTrue(-74.9951 >= t.west && -74.9951 < t.west + RoadTile.TILE_DEGREES)
    }

    @Test fun readsDatesFromTheMapList() {
        val html = """
            <a href="canada.map">canada.map</a>              2025-10-28 09:03  1.2G
            <a href="germany.map">germany.map</a>            03-Nov-2025 11:20  4.1G
            <a href="us/">us/</a>                     2025-10-28 09:03    -
        """.trimIndent()
        val rows = MapRegionListing.parse(html, "europe/")
        assertEquals("2025-10-28", rows[0].date)
        assertEquals("Oct 2025", rows[0].dateLabel)
        assertEquals("2025-11-03", rows[1].date)
        assertEquals("4.1 GB", rows[1].size)
        assertEquals("germany.map", rows[1].fileName)
        assertTrue(rows[2].isFolder)
    }
}

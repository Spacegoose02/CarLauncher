package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.notifications.Navigation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavigationParseTest {
    @Test fun googleMapsStyle() {
        val p = Navigation.parse("0.3 mi", "Turn left onto Main St", "12 min · 5.2 mi · 6:42 PM ETA")!!
        assertEquals("0.3 mi", p.distance)
        assertEquals("Turn left onto Main St", p.instruction)
        assertEquals("12 min · 5.2 mi · 6:42 PM ETA", p.eta)
    }

    @Test fun wazeStyleDistanceAfter() {
        val p = Navigation.parse("Turn right onto Elm St", "In 500 ft", null)!!
        assertEquals("500 ft", p.distance)
        assertEquals("Turn right onto Elm St", p.instruction)
        assertNull(p.eta)
    }

    @Test fun distanceInsideTheInstruction() {
        val p = Navigation.parse("Keep left in 2 km", "Arrival 18:05", null)!!
        assertEquals("2 km", p.distance)
        assertEquals("Keep left", p.instruction)
        assertEquals("Arrival 18:05", p.eta)
    }

    @Test fun leadingDistance() {
        val p = Navigation.parse("400 m · Take exit 12", null, null)!!
        assertEquals("400 m", p.distance)
        assertEquals("Take exit 12", p.instruction)
    }

    @Test fun nothingToShow() {
        assertNull(Navigation.parse(null, "  ", null))
    }
}

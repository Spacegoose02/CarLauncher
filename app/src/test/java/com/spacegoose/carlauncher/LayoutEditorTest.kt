package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.layout.CardPos
import com.spacegoose.carlauncher.layout.DashboardLayout
import com.spacegoose.carlauncher.layout.LayoutEditor
import com.spacegoose.carlauncher.layout.MoveDirection
import com.spacegoose.carlauncher.layout.WidgetType
import com.spacegoose.carlauncher.layout.WidgetType.CLOCK
import com.spacegoose.carlauncher.layout.WidgetType.MEDIA
import com.spacegoose.carlauncher.layout.WidgetType.SPEEDOMETER
import com.spacegoose.carlauncher.layout.WidgetType.WAVELENGTH_WIDGET
import com.spacegoose.carlauncher.layout.WidgetType.WEATHER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutEditorTest {
    private val base = DashboardLayout.MapRight // [clock, speed] / [media] / [wavelength] | map

    private fun rows(l: DashboardLayout, page: Int = 0, slot: Int = 0) = l.pageRows(page)[slot].map { it.widgets }

    @Test fun mapColumnIsNotASlot() {
        assertEquals(listOf(0), base.slots)
        assertEquals(listOf(0, 2), DashboardLayout.WideShort.slots)
    }

    @Test fun leftAndRightSwapInARow() {
        val l = LayoutEditor.move(base, CardPos(0, 0, 0, 0), MoveDirection.RIGHT)
        assertEquals(listOf(SPEEDOMETER, CLOCK), rows(l).first())
    }

    @Test fun cantMovePastTheEdge() {
        assertFalse(LayoutEditor.canMove(base, CardPos(0, 0, 0, 0), MoveDirection.LEFT))
        assertFalse(LayoutEditor.canMove(DashboardLayout.NoMap, CardPos(0, 0, 0, 0), MoveDirection.UP))
    }

    @Test fun upStepsOutThenJoins() {
        // Speed steps out of the clock's row into its own row above.
        val out = LayoutEditor.move(base, CardPos(0, 0, 0, 1), MoveDirection.UP)
        assertEquals(listOf(listOf(SPEEDOMETER), listOf(CLOCK), listOf(MEDIA), listOf(WAVELENGTH_WIDGET)), rows(out))
        // Media, on its own, joins the clock's row.
        val joined = LayoutEditor.move(out, CardPos(0, 0, 2, 0), MoveDirection.UP)
        assertEquals(listOf(listOf(SPEEDOMETER), listOf(CLOCK, MEDIA), listOf(WAVELENGTH_WIDGET)), rows(joined))
    }

    @Test fun twoUpsSwapLoneCards() {
        val a = LayoutEditor.move(base, CardPos(0, 0, 2, 0), MoveDirection.UP) // wavelength joins media
        val b = LayoutEditor.move(a, CardPos(0, 0, 1, 1), MoveDirection.UP) // and steps out above it
        assertEquals(listOf(listOf(CLOCK, SPEEDOMETER), listOf(WAVELENGTH_WIDGET), listOf(MEDIA)), rows(b))
    }

    @Test fun downIsTheMirror() {
        val l = LayoutEditor.move(base, CardPos(0, 0, 0, 0), MoveDirection.DOWN)
        assertEquals(listOf(listOf(SPEEDOMETER), listOf(CLOCK), listOf(MEDIA), listOf(WAVELENGTH_WIDGET)), rows(l))
        assertFalse(LayoutEditor.canMove(base, CardPos(0, 0, 2, 0), MoveDirection.DOWN))
    }

    @Test fun movingAcrossTheMapSkipsIt() {
        val wide = DashboardLayout.WideShort // [clock][speed][car] | map | [media][phone]
        val l = LayoutEditor.move(wide, CardPos(0, 0, 0, 0), MoveDirection.RIGHT)
        assertEquals(listOf(listOf(CLOCK), listOf(MEDIA), listOf(WidgetType.PHONE)), rows(l, slot = 1))
        assertTrue(l.hasMap)
    }

    @Test fun removeAndAdd() {
        val removed = LayoutEditor.remove(base, CardPos(0, 0, 1, 0))
        assertEquals(listOf(listOf(CLOCK, SPEEDOMETER), listOf(WAVELENGTH_WIDGET)), rows(removed))
        assertTrue(MEDIA in LayoutEditor.addable(removed, 0))
        assertFalse(WidgetType.MAP in LayoutEditor.addable(removed, 0))
        val added = LayoutEditor.add(removed, 0, 0, WEATHER)
        assertEquals(listOf(WEATHER), rows(added).last())
    }

    @Test fun pagesKeepTheMapAndSurviveJson() {
        val two = LayoutEditor.add(LayoutEditor.addPage(base), 1, 0, WEATHER)
        assertEquals(2, two.pageCount)
        assertEquals(setOf(WidgetType.MAP, WEATHER), two.typesOn(1))
        assertEquals(two, DashboardLayout.fromJson(two.toJson()))
        assertEquals(1, LayoutEditor.removePage(two, 1).pageCount)
        assertEquals(two, LayoutEditor.removePage(two, 0))
    }

    @Test fun aColumnEmptyOnTheMainPageStaysForItsPages() {
        val emptied = LayoutEditor.remove(LayoutEditor.remove(LayoutEditor.remove(LayoutEditor.remove(base,
            CardPos(0, 0, 0, 0)), CardPos(0, 0, 0, 0)), CardPos(0, 0, 0, 0)), CardPos(0, 0, 0, 0))
        val paged = LayoutEditor.add(LayoutEditor.addPage(emptied), 1, 0, WEATHER)
        val shown = paged.without { false }
        assertEquals(2, shown.columns.size)
        assertEquals(listOf(listOf(WEATHER)), rows(shown, page = 1))
        assertEquals(1, emptied.without { false }.columns.size)
    }

    @Test fun droppingTheMapKeepsPagesAligned() {
        val paged = LayoutEditor.add(LayoutEditor.addPage(DashboardLayout.WideShort), 1, 1, WEATHER)
        val noMap = paged.without { it == WidgetType.MAP }
        assertEquals(listOf(0, 1), noMap.slots)
        assertEquals(listOf(listOf(WEATHER)), rows(noMap, page = 1, slot = 1))
    }

    @Test fun resizing() {
        val taller = LayoutEditor.resizeRow(base, CardPos(0, 0, 1, 0), taller = true)
        assertTrue(taller.columns[0].rows[1].weight > base.columns[0].rows[1].weight)
        val wider = LayoutEditor.resizeColumn(base, 0, wider = true)
        assertTrue(wider.columns[0].weight > base.columns[0].weight)
        assertEquals(base.columns[1], wider.columns[1])
    }

    @Test fun customParsesOrIsNull() {
        assertEquals(null, DashboardLayout.parseCustom(""))
        assertEquals(null, DashboardLayout.parseCustom("{nope"))
        val c = base.copy(id = DashboardLayout.CUSTOM_ID)
        assertEquals(c, DashboardLayout.resolve(DashboardLayout.CUSTOM_ID, emptyList(), DashboardLayout.parseCustom(c.toJson())))
    }
}

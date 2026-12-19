package com.spacegoose.carlauncher.layout

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The modules the dashboard can show. New modules (weather, ...) get a new entry here. */
@Serializable
enum class WidgetType {
    CLOCK, SPEEDOMETER, MEDIA, WAVELENGTH_WIDGET, MAP, WEATHER, SPORTS,
    /** Favourite contacts to call, and a keypad button. */
    PHONE,
    /** Rpm, coolant, fuel and battery from a Bluetooth OBD-II (ELM327) adapter. Hidden until one is set up. */
    CAR_DATA,
    /** Distance, driving time, average and top speed, and fuel economy for the trip so far. */
    TRIP,
    /** Oil changes, filters, tires, insurance: what's due next, by distance or date. */
    MAINTENANCE,
    /** A photo of the car with its name, speed, odometer, next maintenance, fuel and battery. */
    MY_CAR,
    /** A tall player: round album art with the song's progress as a ring around it, then big controls. */
    PLAYER,
    /** A cockpit-style dial speedometer with tick marks and a needle, and rpm when an OBD-II adapter is set up. */
    GAUGE,
}

/**
 * What frames the cards: the dock along the bottom (the classic look), a slim top bar (time, speed, fuel,
 * weather) over the cards with the dock still along the bottom, or the top bar with the apps in a side dock on
 * the left, which leaves the most height for the map.
 */
@Serializable
enum class LayoutFrame(val label: String) {
    DOCK("Dock along the bottom"),
    TOP_BAR("Top bar and dock"),
    SIDE_DOCK("Top bar and side dock"),
    ;

    val hasTopBar: Boolean get() = this != DOCK
}

@Serializable
data class WidgetRow(val widgets: List<WidgetType>, val weight: Float = 1f)

@Serializable
data class LayoutColumn(val rows: List<WidgetRow>, val weight: Float = 1f)

/**
 * An extra home page. Its columns fill the main page's card columns (every column except the map's) in order,
 * so swiping changes the cards while the map stays where it is. A page column's own weight is ignored.
 */
@Serializable
data class LayoutPage(val columns: List<LayoutColumn>)

/**
 * A dashboard layout: columns side by side, each a stack of rows of modules, with the dock along the bottom.
 * It is plain JSON (see [toJson]/[fromJson]) so layouts can be shared as files or built on a config server
 * later; the launcher ships a few built-in ones.
 */
@Serializable
data class DashboardLayout(
    val id: String,
    val name: String,
    val columns: List<LayoutColumn>,
    /** Pages after the first, swiped to sideways. */
    val pages: List<LayoutPage> = emptyList(),
    /** The bars around the cards. */
    val frame: LayoutFrame = LayoutFrame.DOCK,
) {

    val hasMap: Boolean get() = contains(WidgetType.MAP)

    fun contains(type: WidgetType): Boolean = columns.any { c -> c.rows.any { type in it.widgets } }

    /**
     * The share of the width (0 to 1) to the left and to the right of the map's column, or null without a map.
     * Overlays (the app drawer, settings) open on the wider side so a floating map never covers them.
     */
    fun widthAroundMap(): Pair<Float, Float>? {
        val i = columns.indexOfFirst { c -> c.rows.any { WidgetType.MAP in it.widgets } }
        if (i < 0) return null
        val total = columns.sumOf { it.weight.toDouble() }.toFloat().takeIf { it > 0f } ?: return null
        val left = columns.take(i).sumOf { it.weight.toDouble() }.toFloat() / total
        val right = columns.drop(i + 1).sumOf { it.weight.toDouble() }.toFloat() / total
        return left to right
    }

    /** True when the map sits in the first (leftmost) column. */
    val mapOnLeft: Boolean get() = columns.firstOrNull()?.rows?.any { WidgetType.MAP in it.widgets } == true

    /** The map's column, or -1. It stays put while the other columns swipe between pages. */
    val mapColumn: Int get() = columns.indexOfFirst { c -> c.rows.any { WidgetType.MAP in it.widgets } }

    /** The card columns (every column but the map's), by index in [columns]. Pages fill these in order. */
    val slots: List<Int> get() = mapColumn.let { m -> columns.indices.filter { it != m } }

    val pageCount: Int get() = 1 + pages.size

    /** The cards of each card column on [page] (0 is the main page), one list of rows per entry in [slots]. */
    fun pageRows(page: Int): List<List<WidgetRow>> =
        if (page == 0) slots.map { columns[it].rows }
        else slots.indices.map { pages.getOrNull(page - 1)?.columns?.getOrNull(it)?.rows.orEmpty() }

    /** [pageRows] put back. */
    fun withPageRows(page: Int, rows: List<List<WidgetRow>>): DashboardLayout {
        if (page == 0) {
            val s = slots
            return copy(columns = columns.mapIndexed { i, c -> s.indexOf(i).let { k -> if (k < 0) c else c.copy(rows = rows[k]) } })
        }
        return copy(pages = pages.mapIndexed { i, p -> if (i == page - 1) LayoutPage(rows.map { LayoutColumn(it) }) else p })
    }

    /** Every module on [page], the map's column included. */
    fun typesOn(page: Int): Set<WidgetType> {
        val fixed = columns.getOrNull(mapColumn)?.rows.orEmpty()
        return (fixed + pageRows(page).flatten()).flatMap { it.widgets }.toSet()
    }

    /**
     * Drop modules that can't show right now (e.g. the map when Waze already has half the screen). A column left
     * empty goes too, unless one of the other pages still has cards in it.
     */
    fun without(predicate: (WidgetType) -> Boolean): DashboardLayout {
        fun LayoutColumn.filtered() =
            copy(rows = rows.map { r -> r.copy(widgets = r.widgets.filterNot(predicate)) }.filter { it.widgets.isNotEmpty() })
        val main = columns.map { it.filtered() }
        val extra = pages.map { p -> LayoutPage(p.columns.map { it.filtered() }) }
        val s = slots
        val keep = main.indices.map { i ->
            main[i].rows.isNotEmpty() ||
                s.indexOf(i).let { k -> k >= 0 && extra.any { p -> p.columns.getOrNull(k)?.rows?.isNotEmpty() == true } }
        }
        val keptSlots = s.indices.filter { keep[s[it]] }
        return copy(
            columns = main.filterIndexed { i, _ -> keep[i] },
            pages = extra.map { p -> LayoutPage(keptSlots.map { p.columns.getOrNull(it) ?: LayoutColumn(emptyList()) }) },
        )
    }

    /** Everything in one column: for a narrow window (the launcher is one half of split-screen). */
    fun singleColumn(): DashboardLayout = copy(
        columns = listOf(LayoutColumn(columns.flatMap { it.rows })),
        pages = pages.map { p -> LayoutPage(listOf(LayoutColumn(p.columns.flatMap { it.rows }))) },
    )

    fun toJson(): String = json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true; coerceInputValues = true }

        fun fromJson(text: String): DashboardLayout = json.decodeFromString(serializer(), text)

        private val Widgets = LayoutColumn(
            listOf(
                WidgetRow(listOf(WidgetType.CLOCK, WidgetType.SPEEDOMETER), weight = 1f),
                WidgetRow(listOf(WidgetType.MEDIA), weight = 1.4f),
                WidgetRow(listOf(WidgetType.WAVELENGTH_WIDGET), weight = 0.55f),
            ),
            weight = 0.42f,
        )
        private val Map = LayoutColumn(listOf(WidgetRow(listOf(WidgetType.MAP))), weight = 0.58f)

        val MapRight = DashboardLayout("map_right", "Map on the right", listOf(Widgets, Map))
        val MapLeft = DashboardLayout("map_left", "Map on the left", listOf(Map, Widgets))
        val NoMap = DashboardLayout(
            "no_map", "No map",
            listOf(
                LayoutColumn(
                    listOf(
                        WidgetRow(listOf(WidgetType.CLOCK)),
                        WidgetRow(listOf(WidgetType.SPEEDOMETER)),
                    ),
                    weight = 0.32f,
                ),
                LayoutColumn(
                    listOf(
                        WidgetRow(listOf(WidgetType.MEDIA), weight = 1.6f),
                        WidgetRow(listOf(WidgetType.WAVELENGTH_WIDGET), weight = 0.5f),
                    ),
                    weight = 0.68f,
                ),
            ),
        )

        /** Map on the right, with weather and your teams' scores beside the clock and speed. */
        val MapWithInfo = DashboardLayout(
            "map_info", "Map with weather and scores",
            listOf(
                LayoutColumn(
                    listOf(
                        WidgetRow(listOf(WidgetType.CLOCK, WidgetType.SPEEDOMETER), weight = 1f),
                        WidgetRow(listOf(WidgetType.WEATHER, WidgetType.SPORTS), weight = 1.2f),
                        WidgetRow(listOf(WidgetType.MEDIA), weight = 1.2f),
                    ),
                    weight = 0.42f,
                ),
                Map,
            ),
        )

        /**
         * For wide, short screens such as the Atoto S8 (about 1280x720, or 1024x600 on the 7-inch): three
         * columns so nothing is squashed into a short row, with the map in the middle and the big buttons
         * (media, phone) on the driver-friendly right side.
         */
        val WideShort = DashboardLayout(
            "wide_short", "Wide screen (Atoto S8)",
            listOf(
                LayoutColumn(
                    listOf(
                        WidgetRow(listOf(WidgetType.CLOCK)),
                        WidgetRow(listOf(WidgetType.SPEEDOMETER)),
                        WidgetRow(listOf(WidgetType.CAR_DATA)),
                    ),
                    weight = 0.22f,
                ),
                LayoutColumn(listOf(WidgetRow(listOf(WidgetType.MAP))), weight = 0.48f),
                LayoutColumn(
                    listOf(
                        WidgetRow(listOf(WidgetType.MEDIA), weight = 1.3f),
                        WidgetRow(listOf(WidgetType.PHONE), weight = 1f),
                    ),
                    weight = 0.30f,
                ),
            ),
        )

        /**
         * The map gets most of the screen: a slim top bar, the apps in a dock down the left side, and one tall
         * player card beside the map.
         */
        val Wide = DashboardLayout(
            "wide", "Wide (side dock, big map)",
            listOf(
                LayoutColumn(listOf(WidgetRow(listOf(WidgetType.PLAYER))), weight = 0.32f),
                LayoutColumn(listOf(WidgetRow(listOf(WidgetType.MAP))), weight = 0.68f),
            ),
            frame = LayoutFrame.SIDE_DOCK,
        )

        /** A dial speedometer and the car's numbers on the left, the map in the middle, the player on the right. */
        val Cockpit = DashboardLayout(
            "cockpit", "Cockpit (dial speedometer)",
            listOf(
                LayoutColumn(
                    listOf(
                        WidgetRow(listOf(WidgetType.GAUGE), weight = 1.7f),
                        WidgetRow(listOf(WidgetType.TRIP), weight = 1f),
                    ),
                    weight = 0.3f,
                ),
                LayoutColumn(listOf(WidgetRow(listOf(WidgetType.MAP))), weight = 0.41f),
                LayoutColumn(listOf(WidgetRow(listOf(WidgetType.PLAYER))), weight = 0.29f),
            ),
            frame = LayoutFrame.TOP_BAR,
        )

        val BuiltIn = listOf(MapRight, MapLeft, NoMap, MapWithInfo, WideShort, Wide, Cockpit)
        const val DEFAULT_ID = "map_right"
        /** The layout made by editing the dashboard on screen. */
        const val CUSTOM_ID = "custom"

        fun byId(id: String): DashboardLayout = BuiltIn.firstOrNull { it.id == id } ?: MapRight

        /** The layouts to offer: the server's first, then built-ins it doesn't replace (same id wins from the server). */
        fun available(fromServer: List<DashboardLayout>, custom: DashboardLayout? = null): List<DashboardLayout> =
            listOfNotNull(custom) + fromServer + BuiltIn.filter { b -> fromServer.none { it.id == b.id } }

        fun resolve(id: String, fromServer: List<DashboardLayout>, custom: DashboardLayout? = null): DashboardLayout =
            available(fromServer, custom).firstOrNull { it.id == id } ?: byId(id)

        /** The saved on-screen layout, or null when there is none or it doesn't parse. */
        fun parseCustom(text: String): DashboardLayout? =
            if (text.isBlank()) null else runCatching { fromJson(text) }.getOrNull()
    }
}

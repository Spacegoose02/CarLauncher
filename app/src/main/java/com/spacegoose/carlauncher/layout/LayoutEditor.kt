package com.spacegoose.carlauncher.layout

/** Where a card is: the page, the card column (an index into [DashboardLayout.slots]), the row and its place in the row. */
data class CardPos(val page: Int, val slot: Int, val row: Int, val index: Int)

enum class MoveDirection { LEFT, RIGHT, UP, DOWN }

/**
 * The edits behind "Edit dashboard". Each takes a layout and returns the changed one, leaving it as it was when
 * the edit can't apply (a card already at the edge, say). The map never moves, so the floating map keeps its box.
 */
object LayoutEditor {
    private const val ROW_STEP = 1.25f
    private const val MIN_ROW = 0.4f
    private const val MAX_ROW = 3f
    private const val COLUMN_STEP = 1.2f
    private const val MIN_COLUMN = 0.12f
    private const val MAX_COLUMN = 1f
    const val MAX_PAGES = 5

    /**
     * Left and right swap a card with its neighbour in the row, or move it to the next column at the row's edge.
     * Up and down read like text: a card sharing a row steps out into a row of its own above or below; a card on
     * its own joins the row above or below. So pressing Up twice on a lone card swaps it with the card above.
     */
    fun move(layout: DashboardLayout, pos: CardPos, dir: MoveDirection): DashboardLayout {
        val grid = layout.pageRows(pos.page).map { it.toMutableList() }.toMutableList()
        val rows = grid.getOrNull(pos.slot) ?: return layout
        val row = rows.getOrNull(pos.row) ?: return layout
        val card = row.widgets.getOrNull(pos.index) ?: return layout
        val alone = row.widgets.size == 1
        when (dir) {
            MoveDirection.LEFT, MoveDirection.RIGHT -> {
                val step = if (dir == MoveDirection.LEFT) -1 else 1
                val to = pos.index + step
                if (to in row.widgets.indices) {
                    val w = row.widgets.toMutableList()
                    w[pos.index] = w[to]
                    w[to] = card
                    rows[pos.row] = row.copy(widgets = w)
                } else {
                    val target = grid.getOrNull(pos.slot + step) ?: return layout
                    removeCard(rows, pos.row, pos.index)
                    target.add(pos.row.coerceAtMost(target.size), WidgetRow(listOf(card), row.weight))
                }
            }
            MoveDirection.UP -> when {
                !alone -> {
                    removeCard(rows, pos.row, pos.index)
                    rows.add(pos.row, WidgetRow(listOf(card), row.weight))
                }
                pos.row == 0 -> return layout
                else -> {
                    rows.removeAt(pos.row)
                    val above = rows[pos.row - 1]
                    rows[pos.row - 1] = above.copy(widgets = above.widgets + card)
                }
            }
            MoveDirection.DOWN -> when {
                !alone -> {
                    removeCard(rows, pos.row, pos.index)
                    rows.add(pos.row + 1, WidgetRow(listOf(card), row.weight))
                }
                pos.row == rows.lastIndex -> return layout
                else -> {
                    rows.removeAt(pos.row)
                    val below = rows[pos.row]
                    rows[pos.row] = below.copy(widgets = listOf(card) + below.widgets)
                }
            }
        }
        return layout.withPageRows(pos.page, grid)
    }

    fun canMove(layout: DashboardLayout, pos: CardPos, dir: MoveDirection): Boolean = move(layout, pos, dir) != layout

    fun remove(layout: DashboardLayout, pos: CardPos): DashboardLayout {
        val grid = layout.pageRows(pos.page).map { it.toMutableList() }.toMutableList()
        val rows = grid.getOrNull(pos.slot) ?: return layout
        if (rows.getOrNull(pos.row)?.widgets?.getOrNull(pos.index) == null) return layout
        removeCard(rows, pos.row, pos.index)
        return layout.withPageRows(pos.page, grid)
    }

    /** A new card, in its own row at the bottom of the column. */
    fun add(layout: DashboardLayout, page: Int, slot: Int, type: WidgetType): DashboardLayout {
        if (type == WidgetType.MAP) return layout
        val grid = layout.pageRows(page).toMutableList()
        if (slot !in grid.indices) return layout
        grid[slot] = grid[slot] + WidgetRow(listOf(type))
        return layout.withPageRows(page, grid)
    }

    /** Make the card's row taller or shorter. */
    fun resizeRow(layout: DashboardLayout, pos: CardPos, taller: Boolean): DashboardLayout {
        val grid = layout.pageRows(pos.page).map { it.toMutableList() }.toMutableList()
        val rows = grid.getOrNull(pos.slot) ?: return layout
        val row = rows.getOrNull(pos.row) ?: return layout
        val w = (if (taller) row.weight * ROW_STEP else row.weight / ROW_STEP).coerceIn(MIN_ROW, MAX_ROW)
        rows[pos.row] = row.copy(weight = w)
        return layout.withPageRows(pos.page, grid)
    }

    /** Make a card column wider or narrower, on every page; the map takes up the difference. */
    fun resizeColumn(layout: DashboardLayout, slot: Int, wider: Boolean): DashboardLayout {
        val i = layout.slots.getOrNull(slot) ?: return layout
        val c = layout.columns[i]
        val w = (if (wider) c.weight * COLUMN_STEP else c.weight / COLUMN_STEP).coerceIn(MIN_COLUMN, MAX_COLUMN)
        return layout.copy(columns = layout.columns.mapIndexed { k, col -> if (k == i) col.copy(weight = w) else col })
    }

    /** An empty page at the end, with the same columns as the main one. */
    fun addPage(layout: DashboardLayout): DashboardLayout {
        if (layout.slots.isEmpty() || layout.pageCount >= MAX_PAGES) return layout
        return layout.copy(pages = layout.pages + LayoutPage(layout.slots.map { LayoutColumn(emptyList()) }))
    }

    /** Remove an extra page (the main page, 0, stays). */
    fun removePage(layout: DashboardLayout, page: Int): DashboardLayout {
        if (page < 1 || page > layout.pages.size) return layout
        return layout.copy(pages = layout.pages.filterIndexed { i, _ -> i != page - 1 })
    }

    /** The modules that can be added to [page]: everything not already on it, except the map. */
    fun addable(layout: DashboardLayout, page: Int): List<WidgetType> {
        val on = layout.typesOn(page)
        return WidgetType.entries.filter { it != WidgetType.MAP && it !in on }
    }

    private fun removeCard(rows: MutableList<WidgetRow>, row: Int, index: Int) {
        val r = rows[row]
        val left = r.widgets.filterIndexed { i, _ -> i != index }
        if (left.isEmpty()) rows.removeAt(row) else rows[row] = r.copy(widgets = left)
    }
}

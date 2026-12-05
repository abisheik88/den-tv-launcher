package com.abisheik.den.ui.home

/**
 * Where a D-pad press lands on Home and in the All apps grid, as the spec's Remote table says. Pure, so the rules
 * are JVM-tested; the activities turn a [Target] into a focused view.
 */
object HomeNav {
    enum class Dir { LEFT, RIGHT, UP, DOWN }

    /** What has focus now. */
    sealed interface Focus {
        /** A pill in the top bar. */
        data class Bar(val index: Int, val count: Int) : Focus

        /** Tile [column] of row [row]; [rowTiles] holds the tile count of every row (0 = a row without tiles). */
        data class Tile(val row: Int, val column: Int, val rowTiles: List<Int>) : Focus
    }

    sealed interface Target {
        /** Consume the key and leave focus where it is. */
        data object Stay : Target

        /** Another pill of the bar. */
        data class Pill(val index: Int) : Target

        /** The pill whose centre is closest to the focused tile's. */
        data object NearestPill : Target

        /** The tile Up came from (Down from the bar). */
        data object LastTile : Target

        /** Another tile in the same row. */
        data class Column(val column: Int) : Target

        /** The tile of [row] whose centre is closest to the focused tile's. */
        data class Row(val row: Int) : Target
    }

    fun move(focus: Focus, dir: Dir): Target = when (focus) {
        is Focus.Bar -> when (dir) {
            Dir.LEFT -> step(focus.index, -1, focus.count)?.let { Target.Pill(it) } ?: Target.Stay
            Dir.RIGHT -> step(focus.index, 1, focus.count)?.let { Target.Pill(it) } ?: Target.Stay
            Dir.UP -> Target.Stay
            Dir.DOWN -> Target.LastTile
        }
        is Focus.Tile -> {
            val count = focus.rowTiles.getOrElse(focus.row) { 0 }
            when (dir) {
                Dir.LEFT -> step(focus.column, -1, count)?.let { Target.Column(it) } ?: Target.Stay
                Dir.RIGHT -> step(focus.column, 1, count)?.let { Target.Column(it) } ?: Target.Stay
                Dir.UP -> nextRow(focus.rowTiles, focus.row, -1)?.let { Target.Row(it) } ?: Target.NearestPill
                Dir.DOWN -> nextRow(focus.rowTiles, focus.row, 1)?.let { Target.Row(it) } ?: Target.Stay
            }
        }
    }

    /** The nearest row after [from] in direction [delta] that has tiles, or null. */
    fun nextRow(rowTiles: List<Int>, from: Int, delta: Int): Int? {
        var r = from + delta
        while (r in rowTiles.indices) {
            if (rowTiles[r] > 0) return r
            r += delta
        }
        return null
    }

    /** The first row that has tiles, or null. */
    fun firstRow(rowTiles: List<Int>): Int? = nextRow(rowTiles, -1, 1)

    /**
     * A move in a grid of [count] tiles, [columns] wide, from [index]: the new index, or null to stay. Left/Right stop
     * at the row ends; Down into a shorter last row lands on its last tile.
     */
    fun grid(index: Int, count: Int, columns: Int, dir: Dir): Int? {
        if (index !in 0 until count || columns <= 0) return null
        val col = index % columns
        return when (dir) {
            Dir.LEFT -> if (col == 0) null else index - 1
            Dir.RIGHT -> if (col == columns - 1 || index == count - 1) null else index + 1
            Dir.UP -> (index - columns).takeIf { it >= 0 }
            Dir.DOWN -> when {
                index + columns < count -> index + columns
                index / columns < (count - 1) / columns -> count - 1
                else -> null
            }
        }
    }

    private fun step(index: Int, delta: Int, count: Int): Int? = (index + delta).takeIf { it in 0 until count }
}

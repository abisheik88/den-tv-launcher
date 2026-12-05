package com.abisheik.den.ui.home

import com.abisheik.den.ui.home.HomeNav.Dir
import com.abisheik.den.ui.home.HomeNav.Focus
import com.abisheik.den.ui.home.HomeNav.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeNavTest {
    private val rows = listOf(6, 0, 12, 3)

    private fun tile(row: Int, column: Int) = Focus.Tile(row, column, rows)

    @Test fun leftRightMoveWithinTheRow() {
        assertEquals(Target.Column(3), HomeNav.move(tile(0, 2), Dir.RIGHT))
        assertEquals(Target.Column(1), HomeNav.move(tile(0, 2), Dir.LEFT))
    }

    @Test fun leftRightStopAtBothRowEnds() {
        assertEquals(Target.Stay, HomeNav.move(tile(0, 0), Dir.LEFT))
        assertEquals(Target.Stay, HomeNav.move(tile(0, 5), Dir.RIGHT))
        assertEquals(Target.Stay, HomeNav.move(tile(3, 2), Dir.RIGHT))
    }

    @Test fun upDownSkipRowsWithoutTiles() {
        assertEquals(Target.Row(2), HomeNav.move(tile(0, 4), Dir.DOWN))
        assertEquals(Target.Row(0), HomeNav.move(tile(2, 9), Dir.UP))
        assertEquals(Target.Row(3), HomeNav.move(tile(2, 9), Dir.DOWN))
    }

    @Test fun upFromTheFirstRowGoesToTheBar() {
        assertEquals(Target.NearestPill, HomeNav.move(tile(0, 3), Dir.UP))
        val leadingEmpty = Focus.Tile(1, 0, listOf(0, 4))
        assertEquals(Target.NearestPill, HomeNav.move(leadingEmpty, Dir.UP))
    }

    @Test fun downFromTheLastRowStays() {
        assertEquals(Target.Stay, HomeNav.move(tile(3, 0), Dir.DOWN))
    }

    @Test fun barStopsAtBothEndsAndUpDoesNothing() {
        assertEquals(Target.Pill(1), HomeNav.move(Focus.Bar(0, 5), Dir.RIGHT))
        assertEquals(Target.Stay, HomeNav.move(Focus.Bar(0, 5), Dir.LEFT))
        assertEquals(Target.Stay, HomeNav.move(Focus.Bar(4, 5), Dir.RIGHT))
        assertEquals(Target.Pill(3), HomeNav.move(Focus.Bar(4, 5), Dir.LEFT))
        assertEquals(Target.Stay, HomeNav.move(Focus.Bar(2, 5), Dir.UP))
    }

    @Test fun downFromTheBarReturnsToTheLastTile() {
        assertEquals(Target.LastTile, HomeNav.move(Focus.Bar(2, 5), Dir.DOWN))
    }

    @Test fun firstRowWithTiles() {
        assertEquals(0, HomeNav.firstRow(rows))
        assertEquals(2, HomeNav.firstRow(listOf(0, 0, 1)))
        assertNull(HomeNav.firstRow(listOf(0, 0)))
        assertNull(HomeNav.firstRow(emptyList()))
    }

    @Test fun gridLeftRightStopAtRowEnds() {
        // 14 tiles, 6 wide: rows 0-5, 6-11, 12-13.
        assertNull(HomeNav.grid(6, 14, 6, Dir.LEFT))
        assertEquals(6, HomeNav.grid(7, 14, 6, Dir.LEFT))
        assertNull(HomeNav.grid(5, 14, 6, Dir.RIGHT))
        assertEquals(13, HomeNav.grid(12, 14, 6, Dir.RIGHT))
        assertNull(HomeNav.grid(13, 14, 6, Dir.RIGHT))
    }

    @Test fun gridUpDownKeepTheColumn() {
        assertEquals(9, HomeNav.grid(3, 14, 6, Dir.DOWN))
        assertEquals(3, HomeNav.grid(9, 14, 6, Dir.UP))
        assertNull(HomeNav.grid(3, 14, 6, Dir.UP))
    }

    @Test fun gridDownIntoAShortLastRowLandsOnItsLastTile() {
        assertEquals(13, HomeNav.grid(10, 14, 6, Dir.DOWN))
        assertEquals(12, HomeNav.grid(6, 14, 6, Dir.DOWN))
        assertNull(HomeNav.grid(12, 14, 6, Dir.DOWN))
        assertNull(HomeNav.grid(2, 6, 6, Dir.DOWN))
    }

    @Test fun gridOutOfRangeStays() {
        assertNull(HomeNav.grid(-1, 14, 6, Dir.DOWN))
        assertNull(HomeNav.grid(0, 0, 6, Dir.RIGHT))
    }
}

package todov.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkerCountBarTest {
    @Test
    fun allRowsShowWhenTheyFit() {
        assertEquals(3, MarkerCountBar.visibleCountRows(3, 3))
        assertEquals(0, MarkerCountBar.visibleCountRows(0, 0))
    }

    @Test
    fun theEllipsisTakesTheLastRowThatFits() {
        assertEquals(2, MarkerCountBar.visibleCountRows(5, 3))
        assertEquals(0, MarkerCountBar.visibleCountRows(5, 1))
        assertEquals(0, MarkerCountBar.visibleCountRows(5, -2))
    }
}

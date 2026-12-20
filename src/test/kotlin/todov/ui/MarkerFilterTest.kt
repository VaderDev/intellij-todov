package todov.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkerFilterTest {
    private val order = listOf("P1", "P2", "P3", "P4", "P5")

    private fun keys(vararg keys: String) = keys.toSet()

    @Test
    fun noKeysAcceptsAllMarkers() {
        assertTrue(MarkerFilter.ALL.accepts("P1"))
        assertFalse(MarkerFilter.ALL.isActive)
        assertFalse(MarkerFilter(keys("P2")).accepts("P1"))
    }

    @Test
    fun onlyReplacesTheKeys() {
        assertEquals(MarkerFilter(keys("P1"), "P1"), MarkerFilter(keys("P2", "P3")).only("P1"))
        assertEquals(keys("P1"), MarkerFilter(keys("P1", "P2")).only("P1").keys)
        assertEquals(MarkerFilter(emptySet(), "P1"), MarkerFilter(keys("P1")).only("P1"))
    }

    @Test
    fun toggleAddsAndRemovesOneKey() {
        assertEquals(MarkerFilter(keys("P1", "P2"), "P2"), MarkerFilter(keys("P1")).toggle("P2"))
        assertEquals(keys("P2"), MarkerFilter(keys("P1", "P2")).toggle("P1").keys)
        assertFalse(MarkerFilter(keys("P1")).toggle("P1").isActive)
        assertEquals(keys("P1"), MarkerFilter.ALL.toggle("P1").keys)
    }

    @Test
    fun rangeSelectsFromTheAnchorInBothDirections() {
        val anchored = MarkerFilter.ALL.only("P2")
        assertEquals(MarkerFilter(keys("P2", "P3", "P4"), "P2"), anchored.range("P4", order))
        assertEquals(MarkerFilter(keys("P1", "P2"), "P2"), anchored.range("P4", order).range("P1", order))
    }

    @Test
    fun addedRangeKeepsTheOtherKeys() {
        val anchored = MarkerFilter.ALL.only("P4").toggle("P1")
        assertEquals(MarkerFilter(keys("P1", "P4"), "P1"), anchored)
        assertEquals(MarkerFilter(keys("P1", "P2", "P4"), "P1"), anchored.range("P2", order, add = true))
        assertEquals(MarkerFilter(keys("P1", "P2"), "P1"), anchored.range("P2", order))
    }

    @Test
    fun addedRangeWithoutAnAnchorAddsTheKey() {
        assertEquals(MarkerFilter(keys("P1", "P3"), "P3"), MarkerFilter(keys("P1")).range("P3", order, add = true))
    }

    @Test
    fun rangeWithoutAnAnchorActsAsOnly() {
        assertEquals(MarkerFilter(keys("P3"), "P3"), MarkerFilter.ALL.range("P3", order))
        assertEquals(MarkerFilter(keys("P3"), "P3"), MarkerFilter(keys("P1"), "gone").range("P3", order))
    }

    @Test
    fun retainDropsMissingMarkers() {
        assertEquals(MarkerFilter(keys("P2")), MarkerFilter(keys("P1", "P2"), "P1").retain(listOf("P2", "P3")))
        assertEquals(MarkerFilter(keys("P2"), "P2"), MarkerFilter(keys("P1", "P2"), "P2").retain(listOf("P2")))
    }
}

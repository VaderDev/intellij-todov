package todov.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkerFilterTest {
    private fun filter(vararg keys: String) = MarkerFilter(keys.toSet())

    @Test
    fun noKeysAcceptsAllMarkers() {
        assertTrue(MarkerFilter.ALL.accepts("P1"))
        assertFalse(MarkerFilter.ALL.isActive)
        assertFalse(filter("P2").accepts("P1"))
    }

    @Test
    fun onlyReplacesTheKeys() {
        assertEquals(filter("P1"), filter("P2", "P3").only("P1"))
        assertEquals(filter("P1"), filter("P1", "P2").only("P1"))
        assertEquals(MarkerFilter.ALL, filter("P1").only("P1"))
    }

    @Test
    fun toggleAddsAndRemovesOneKey() {
        assertEquals(filter("P1", "P2"), filter("P1").toggle("P2"))
        assertEquals(filter("P2"), filter("P1", "P2").toggle("P1"))
        assertEquals(MarkerFilter.ALL, filter("P1").toggle("P1"))
        assertEquals(filter("P1"), MarkerFilter.ALL.toggle("P1"))
    }

    @Test
    fun retainDropsMissingMarkers() {
        assertEquals(filter("P2"), filter("P1", "P2").retain(listOf("P2", "P3")))
    }
}

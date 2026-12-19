package todov.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import todov.core.ConflictMarkers.ConflictLine

class ConflictMarkersTest {
    @Test
    fun `finds marker lines with their offset, line and label`() {
        val text = "<<<<<<< HEAD\nours\n=======\ntheirs\n>>>>>>> feature\nplain\n<<<<<<< Updated upstream\n"
        assertEquals(
            listOf(ConflictLine(0, 0, "HEAD"), ConflictLine(text.lastIndexOf("<<<<<<<"), 6, "Updated upstream")),
            ConflictMarkers.find(text),
        )
    }

    @Test
    fun `ignores markers that do not start a line`() {
        assertEquals(emptyList<ConflictLine>(), ConflictMarkers.find("x <<<<<<< HEAD\n // <<<<<<<\n<<<<<< six\n"))
    }

    @Test
    fun `a marker without label or newline gives an empty label`() {
        assertEquals(listOf(ConflictLine(2, 1, "")), ConflictMarkers.find("a\n<<<<<<<"))
    }

    @Test
    fun `a longer marker run still counts once`() {
        assertEquals(listOf(ConflictLine(0, 0, "x")), ConflictMarkers.find("<<<<<<<<<< x"))
    }

    @Test
    fun `containsAny follows the same line start rule`() {
        assertTrue(ConflictMarkers.containsAny("a\n<<<<<<< HEAD\n"))
        assertFalse(ConflictMarkers.containsAny("x <<<<<<< HEAD\n<<<<<< six\n"))
    }
}

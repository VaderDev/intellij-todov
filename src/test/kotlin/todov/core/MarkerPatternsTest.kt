package todov.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import todov.model.MarkerKind
import todov.model.MarkerSpec

class MarkerPatternsTest {
    private fun marker(literal: String) = MarkerSpec(MarkerKind.TODO_PATTERN, literal, "x", 0)

    @Test
    fun `literal of realistic pattern strings`() {
        assertEquals("TODO P1", MarkerPatterns.literalOf("\\bTODO P1\\b.*"))
        assertEquals("!!!", MarkerPatterns.literalOf("\\!\\!\\!.*"))
        assertEquals("???", MarkerPatterns.literalOf("\\?\\?\\?.*"))
        assertEquals("<<<", MarkerPatterns.literalOf("\\<\\<\\<.*"))
        assertEquals("<<<", MarkerPatterns.literalOf("<<<.*"))
        assertEquals("todo", MarkerPatterns.literalOf("\\btodo\\b.*"))
        assertEquals("TODO P2", MarkerPatterns.literalOf("\\bTODO\\sP2\\b.*"))
        assertEquals("FIXME", MarkerPatterns.literalOf("FIXME"))
    }

    @Test
    fun `literal keeps escaped characters and an escaped dot before the star`() {
        assertEquals("a\\b", MarkerPatterns.literalOf("a\\\\b.*"))
        assertEquals("TODO.*", MarkerPatterns.literalOf("TODO\\.*"))
        assertEquals("", MarkerPatterns.literalOf(".*"))
    }

    private val defaults = MarkerSpec.defaults()

    private fun labelOf(text: String, ignoreCase: Boolean = false): String? =
        defaults.getOrNull(MarkerPatterns.indexOf(defaults, text, ignoreCase))?.label

    @Test
    fun `index of picks the marker whose literal starts the text`() {
        assertEquals("P1", labelOf("TODO P1: fix"))
        assertEquals("P2", labelOf("TODO P2"))
        assertEquals("!!!", labelOf("!!!crash"))
        assertEquals("<<<", labelOf("<<<< HEAD"))
        assertEquals(null, labelOf("TODO P10 later"))
        assertEquals(null, labelOf("TODO fix"))
        assertEquals(null, labelOf("fix TODO P1"))
    }

    @Test
    fun `index of honors case and prefers the longest literal`() {
        assertEquals(null, labelOf("todo p1: fix", ignoreCase = false))
        assertEquals("P1", labelOf("todo p1: fix", ignoreCase = true))
        val markers = listOf(marker("TODO"), marker("TODO P1"), marker("TODO P1 A"))
        assertEquals(1, MarkerPatterns.indexOf(markers, "TODO P1 B", ignoreCase = false))
        assertEquals(2, MarkerPatterns.indexOf(markers, "TODO P1 A", ignoreCase = false))
        assertEquals(0, MarkerPatterns.indexOf(markers, "TODO x", ignoreCase = false))
        assertEquals(-1, MarkerPatterns.indexOf(listOf(MarkerSpec(MarkerKind.CONFLICT, "", "C", 0, 0), marker("")), "x", false))
    }

    @Test
    fun `strip marker removes the literal and the separators after it`() {
        assertEquals("fix overflow", MarkerPatterns.stripMarker("TODO P1: fix overflow", "TODO P1", false))
        assertEquals("tidy up", MarkerPatterns.stripMarker("TODO P2 - tidy up ", "TODO P2", false))
        assertEquals("crash", MarkerPatterns.stripMarker("!!!crash", "!!!", false))
        assertEquals("", MarkerPatterns.stripMarker("???", "???", false))
        assertEquals("fix", MarkerPatterns.stripMarker("todo p1: fix", "TODO P1", ignoreCase = true))
        assertEquals("todo p1: fix", MarkerPatterns.stripMarker("todo p1: fix", "TODO P1", ignoreCase = false))
        assertEquals("a - b: c", MarkerPatterns.stripMarker("<<< a - b: c", "<<<", false))
    }
}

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

    @Test
    fun `matches by literal and honors case sensitivity`() {
        assertTrue(MarkerPatterns.matches(marker("TODO P1"), "\\bTODO P1\\b.*", caseSensitive = true))
        assertFalse(MarkerPatterns.matches(marker("todo p1"), "\\bTODO P1\\b.*", caseSensitive = true))
        assertTrue(MarkerPatterns.matches(marker("todo p1"), "\\bTODO P1\\b.*", caseSensitive = false))
        assertFalse(MarkerPatterns.matches(marker("TODO P1"), "\\bTODO P11\\b.*", caseSensitive = true))
        assertTrue(MarkerPatterns.matches(marker("!!!"), "\\!\\!\\!.*", caseSensitive = true))
        assertFalse(MarkerPatterns.matches(marker(""), ".*", caseSensitive = true))
    }

    @Test
    fun `conflict markers never match a TODO pattern`() {
        assertFalse(MarkerPatterns.matches(MarkerSpec(MarkerKind.CONFLICT, "", "C", 0), ".*", caseSensitive = false))
    }

    @Test
    fun `strip marker removes the literal and the separators after it`() {
        assertEquals("fix overflow", MarkerPatterns.stripMarker("TODO P1: fix overflow", "TODO P1", true))
        assertEquals("tidy up", MarkerPatterns.stripMarker("TODO P2 - tidy up ", "TODO P2", true))
        assertEquals("crash", MarkerPatterns.stripMarker("!!!crash", "!!!", true))
        assertEquals("", MarkerPatterns.stripMarker("???", "???", true))
        assertEquals("fix", MarkerPatterns.stripMarker("todo p1: fix", "TODO P1", false))
        assertEquals("todo p1: fix", MarkerPatterns.stripMarker("todo p1: fix", "TODO P1", true))
        assertEquals("a - b: c", MarkerPatterns.stripMarker("<<< a - b: c", "<<<", true))
    }
}

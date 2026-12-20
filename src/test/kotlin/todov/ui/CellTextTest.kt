package todov.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import todov.model.LineChange
import todov.model.MarkerKind
import todov.model.MarkerSpec

private fun committed(epochMillis: Long) = LineChange.Committed(epochMillis, "", "rev", null)

class CellTextTest {
    private val format: (Long) -> String = { "t=$it" }

    @Test
    fun locationShowsOneBasedLine() {
        assertEquals("src/main.cpp:1", CellText.location("src/main.cpp", 0))
        assertEquals("main.cpp:42", CellText.location("main.cpp", 41))
    }

    /** One width unit per character. */
    private fun fit(text: String, maxWidth: Int) = CellText.fitStart(text, maxWidth) { it.length }

    @Test
    fun fitStartCutsWholeDirectoriesFirst() {
        assertEquals("src/core/a.cpp:3", fit("src/core/a.cpp:3", 16))
        assertEquals("\u2026/core/a.cpp:3", fit("src/core/a.cpp:3", 15))
        assertEquals("\u2026/a.cpp:3", fit("src/core/a.cpp:3", 10))
        assertEquals("\u2026\\b\\a.cpp:3", fit("C:\\x\\b\\a.cpp:3", 11))
    }

    @Test
    fun fitStartCutsInsideTheFileNameWhenNoDirectoryFits() {
        assertEquals("\u2026a.cpp:3", fit("src/core/a.cpp:3", 8))
        assertEquals("\u2026p:3", fit("src/a.cpp:3", 4))
        assertEquals("\u2026", fit("abc", 0))
    }

    @Test
    fun lastChangeTextPerState() {
        assertEquals("t=1234", CellText.lastChange(committed(1234), format))
        assertEquals("Uncommitted", CellText.lastChange(LineChange.Uncommitted, format))
        assertEquals("...", CellText.lastChange(LineChange.Loading, format))
        assertEquals("", CellText.lastChange(LineChange.Unavailable, format))
    }

    @Test
    fun prioShowsLabelOrNothing() {
        assertEquals("P1", CellText.prio(MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P1", "P1", 0x1565C0, 0x1565C0)))
        assertEquals("C", CellText.prio(MarkerSpec.defaults().first()))
        assertEquals("", CellText.prio(null))
    }
}

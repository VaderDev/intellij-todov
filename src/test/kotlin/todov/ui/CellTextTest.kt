package todov.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import todov.model.LineEditTime
import todov.model.MarkerKind
import todov.model.MarkerSpec

class CellTextTest {
    private val format: (Long) -> String = { "t=$it" }

    @Test
    fun locationShowsOneBasedLine() {
        assertEquals("main.cpp:1", CellText.location("main.cpp", 0))
        assertEquals("main.cpp:42", CellText.location("main.cpp", 41))
    }

    @Test
    fun lastChangeTextPerState() {
        assertEquals("t=1234", CellText.lastChange(LineEditTime.Committed(1234), format))
        assertEquals("Uncommitted", CellText.lastChange(LineEditTime.Uncommitted, format))
        assertEquals("...", CellText.lastChange(LineEditTime.Loading, format))
        assertEquals("", CellText.lastChange(LineEditTime.Unavailable, format))
    }

    @Test
    fun prioShowsLabelOrNothing() {
        assertEquals("P1", CellText.prio(MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P1", "P1", 0x1565C0)))
        assertEquals("C", CellText.prio(MarkerSpec.defaults().first()))
        assertEquals("", CellText.prio(null))
    }
}

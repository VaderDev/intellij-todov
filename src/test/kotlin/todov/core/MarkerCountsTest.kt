package todov.core

import com.intellij.testFramework.LightVirtualFile
import org.junit.Assert.assertEquals
import org.junit.Test
import todov.model.MarkerSpec
import todov.model.TodoEntry

class MarkerCountsTest {
    private val markers = MarkerSpec.defaults()
    private val file = LightVirtualFile("a.txt")

    private fun entry(markerIndex: Int) =
        TodoEntry(file, 0, 0, markerIndex, markers.getOrNull(markerIndex), "x")

    @Test
    fun countsFollowTheMarkerOrderWithUnmatchedLast() {
        val entries = listOf(entry(4), entry(TodoEntry.UNMATCHED), entry(0), entry(4), entry(2))
        assertEquals(
            listOf("Git" to 1, "???" to 1, "P1" to 2, null to 1),
            MarkerCounts.of(entries).map { it.marker?.label to it.count },
        )
    }

    @Test
    fun noEntriesGiveNoCounts() {
        assertEquals(emptyList<MarkerCount>(), MarkerCounts.of(emptyList()))
    }
}

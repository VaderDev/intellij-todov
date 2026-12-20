package todov.core

import com.intellij.testFramework.LightVirtualFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import todov.model.Author
import todov.model.LineChange
import todov.model.MarkerSpec
import todov.model.SecondarySort
import todov.model.TodoEntry

private fun committed(epochMillis: Long) = LineChange.Committed(epochMillis, Author(""), "rev", null)

class TodoSorterTest {
    private val markers = MarkerSpec.defaults()
    private val fileA = LightVirtualFile("a.txt")
    private val fileB = LightVirtualFile("b.txt")

    private fun entry(markerIndex: Int, file: LightVirtualFile, line: Int, text: String = "$markerIndex ${file.name}:$line") =
        TodoEntry(file, line, line * 10, markerIndex, markers.getOrNull(markerIndex), text)

    private fun sort(
        entries: List<TodoEntry>,
        secondary: SecondarySort,
        times: Map<TodoEntry, LineChange> = emptyMap(),
        seed: Long = 0,
    ) = TodoSorter.sort(entries, secondary, { times[it] ?: LineChange.Unavailable }, seed, NOW)

    @Test
    fun `file line sorts by marker, then file path, then line`() {
        val p1b = entry(4, fileB, 1)
        val p1a9 = entry(4, fileA, 9)
        val p1a2 = entry(4, fileA, 2)
        val bang = entry(1, fileB, 5)
        val conflict = entry(0, fileB, 7)
        val unmatched = TodoEntry(fileA, 0, 0, TodoEntry.UNMATCHED, null, "FIXME")
        assertEquals(
            listOf(conflict, bang, p1a2, p1a9, p1b, unmatched),
            sort(listOf(unmatched, p1b, p1a9, bang, p1a2, conflict), SecondarySort.FILE_LINE),
        )
    }

    @Test
    fun `newest first puts uncommitted on top and untimed entries last within each marker`() {
        val old = entry(4, fileA, 1)
        val recent = entry(4, fileA, 2)
        val uncommitted = entry(4, fileB, 3)
        val loading = entry(4, fileB, 1)
        val unavailable = entry(4, fileA, 5)
        val otherMarker = entry(1, fileA, 9)
        val times = mapOf(
            old to committed(100),
            recent to committed(300),
            uncommitted to LineChange.Uncommitted,
            loading to LineChange.Loading,
            unavailable to LineChange.Unavailable,
            otherMarker to committed(1),
        )
        val input = listOf(unavailable, old, loading, otherMarker, uncommitted, recent)
        assertEquals(
            listOf(otherMarker, uncommitted, recent, old, unavailable, loading),
            sort(input, SecondarySort.EDIT_TIME_NEWEST, times),
        )
        assertEquals(
            listOf(otherMarker, old, recent, uncommitted, unavailable, loading),
            sort(input, SecondarySort.EDIT_TIME_OLDEST, times),
        )
    }

    @Test
    fun `uncommitted sorts as now and equal times tie by file and line`() {
        val future = entry(4, fileA, 1)
        val uncommitted = entry(4, fileA, 2)
        val sameB = entry(4, fileB, 0)
        val sameA = entry(4, fileA, 7)
        val times = mapOf(
            future to committed(NOW + 1),
            uncommitted to LineChange.Uncommitted,
            sameB to committed(50),
            sameA to committed(50),
        )
        assertEquals(
            listOf(future, uncommitted, sameA, sameB),
            sort(listOf(sameB, uncommitted, sameA, future), SecondarySort.EDIT_TIME_NEWEST, times),
        )
    }

    @Test
    fun `random keeps the marker order and the same seed gives the same order`() {
        val entries = (0 until 40).map { entry(if (it % 2 == 0) 4 else 1, fileA, it) }
        val sorted = sort(entries, SecondarySort.RANDOM, seed = 42)
        assertEquals(sorted, sort(entries.reversed(), SecondarySort.RANDOM, seed = 42))
        assertEquals(sorted.map { it.markerIndex }, sorted.map { it.markerIndex }.sorted())
        assertNotEquals(sorted, sort(entries, SecondarySort.RANDOM, seed = 43))
        assertNotEquals(sorted, sort(entries, SecondarySort.FILE_LINE))
    }

    @Test
    fun `random ignores line shifts`() {
        val entries = (0 until 20).map { entry(4, fileA, it, text = "item $it") }
        val shifted = entries.map { it.copy(line = it.line + 3, offset = it.offset + 30) }
        assertEquals(
            sort(entries, SecondarySort.RANDOM, seed = 7).map { it.text },
            sort(shifted, SecondarySort.RANDOM, seed = 7).map { it.text },
        )
    }

    @Test
    fun `random inserts a new entry without moving the others relative to each other`() {
        val entries = (0 until 30).map { entry(4, fileA, it, text = "item $it") }
        val before = sort(entries, SecondarySort.RANDOM, seed = 99)
        val positions = mutableSetOf<Int>()
        for (i in 0 until 20) {
            val added = entry(4, fileB, i, text = "new $i")
            val after = sort(entries + added, SecondarySort.RANDOM, seed = 99)
            assertEquals(before, after - added)
            positions += after.indexOf(added)
        }
        // A new entry does not always land at the same place, such as the end.
        assertTrue("new entries all landed at $positions", positions.size > 1)
    }

    @Test
    fun `file line and random never ask for last changes`() {
        val entries = listOf(entry(4, fileA, 1), entry(1, fileB, 2))
        for (secondary in listOf(SecondarySort.FILE_LINE, SecondarySort.RANDOM)) {
            TodoSorter.sort(entries, secondary, { throw AssertionError("lineChange called for $secondary") }, 0, NOW)
        }
    }

    private companion object {
        const val NOW = 1_000_000L
    }
}

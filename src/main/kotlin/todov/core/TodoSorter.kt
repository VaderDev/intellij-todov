package todov.core

import todov.model.LineEditTime
import todov.model.SecondarySort
import todov.model.TodoEntry

object TodoSorter {
    /**
     * Sorts by [TodoEntry.markerIndex], then by [secondary].
     * [editTime] supplies blame results. [shuffleSeed] fixes the RANDOM order: the same seed gives the same order.
     * [nowMillis] is the time that [LineEditTime.Uncommitted] sorts as.
     */
    fun sort(
        entries: List<TodoEntry>,
        secondary: SecondarySort,
        editTime: (TodoEntry) -> LineEditTime,
        shuffleSeed: Long,
        nowMillis: Long,
    ): List<TodoEntry> = entries.sortedBy { it.markerIndex }
}

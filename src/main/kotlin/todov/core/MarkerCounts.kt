package todov.core

import todov.model.MarkerSpec
import todov.model.TodoEntry

/** Number of entries of one marker. [marker] is null for the entries that match no marker. */
data class MarkerCount(val markerKey: String, val marker: MarkerSpec?, val count: Int)

object MarkerCounts {
    /** Counts per marker that has entries, in marker order. The unmatched entries come last. */
    fun of(entries: List<TodoEntry>): List<MarkerCount> =
        entries.groupBy { it.markerIndex }.toSortedMap().values.map { group ->
            MarkerCount(group.first().markerKey, group.first().marker, group.size)
        }
}

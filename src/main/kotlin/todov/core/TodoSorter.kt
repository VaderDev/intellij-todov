package todov.core

import todov.model.LineChange
import todov.model.SecondarySort
import todov.model.TodoEntry

object TodoSorter {
    private val byFileAndLine: Comparator<TodoEntry> = compareBy<TodoEntry>({ it.file.path }, { it.line })

    /**
     * Sorts by [TodoEntry.markerIndex], then by [secondary].
     * [lineChange] supplies blame results. [shuffleSeed] fixes the RANDOM order: the same seed gives the same order.
     * [nowMillis] is the time that [LineChange.Uncommitted] sorts as.
     * Only the EDIT_TIME sorts call [lineChange], because it can start a VCS blame.
     * They put Loading and Unavailable entries after the timed entries of the same marker.
     */
    fun sort(
        entries: List<TodoEntry>,
        secondary: SecondarySort,
        lineChange: (TodoEntry) -> LineChange,
        shuffleSeed: Long,
        nowMillis: Long,
    ): List<TodoEntry> {
        val withinMarker: Comparator<TodoEntry> = when (secondary) {
            SecondarySort.FILE_LINE -> byFileAndLine
            SecondarySort.EDIT_TIME_NEWEST -> byLastChange(lineChange, nowMillis, newestFirst = true)
            SecondarySort.EDIT_TIME_OLDEST -> byLastChange(lineChange, nowMillis, newestFirst = false)
            SecondarySort.RANDOM -> compareBy<TodoEntry> { shuffleRank(shuffleSeed, it.stableKey) }.then(byFileAndLine)
        }
        return entries.sortedWith(compareBy<TodoEntry> { it.markerIndex }.then(withinMarker))
    }

    private fun byLastChange(lineChange: (TodoEntry) -> LineChange, nowMillis: Long, newestFirst: Boolean): Comparator<TodoEntry> {
        fun timeOf(entry: TodoEntry): Long? = when (val time = lineChange(entry)) {
            is LineChange.Committed -> time.epochMillis
            LineChange.Uncommitted -> nowMillis
            LineChange.Loading, LineChange.Unavailable -> null
        }
        val timed: Comparator<Long> = if (newestFirst) reverseOrder() else naturalOrder()
        return compareBy(nullsLast(timed)) { entry: TodoEntry -> timeOf(entry) }.then(byFileAndLine)
    }

    /**
     * Sort rank of an entry in the RANDOM order. Every entry gets its rank independently of the others,
     * so a new entry lands at a random position and the other entries keep their relative order.
     */
    private fun shuffleRank(seed: Long, stableKey: String): Long = mix64(seed xor mix64(fnv1a64(stableKey)))

    private fun fnv1a64(text: String): Long {
        var hash = -0x340d631b7bdddcdbL
        for (c in text) {
            hash = (hash xor c.code.toLong()) * 0x100000001b3L
        }
        return hash
    }

    /** SplitMix64 finalizer: a bijection that spreads every input bit over the whole result. */
    private fun mix64(value: Long): Long {
        var z = value + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}

package todov.model

/** Last VCS change of a line, from blame. */
sealed interface LineEditTime {
    /** The line comes from a commit with this author time. */
    data class Committed(val epochMillis: Long) : LineEditTime

    /** The line has uncommitted changes, or the file is not tracked yet. Sorts as "now". */
    data object Uncommitted : LineEditTime

    /** Blame for the file is still running. */
    data object Loading : LineEditTime

    /** The file is not under VCS, or blame failed. */
    data object Unavailable : LineEditTime
}

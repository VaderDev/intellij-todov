package todov.model

/** Last VCS change of a line, from blame. */
sealed interface LineChange {
    /**
     * The line comes from a commit. Lines of one commit share one instance.
     * [author] has an empty name when the VCS gives no author. [message] is null when the VCS gives no commit messages.
     */
    data class Committed(
        /** Author time of the commit. */
        val epochMillis: Long,
        val author: Author,
        /** Revision id as the VCS prints it: the full commit hash for Git. */
        val revision: String,
        val message: String?,
    ) : LineChange

    /** The line has uncommitted changes, or the file is not tracked yet. Sorts as "now". */
    data object Uncommitted : LineChange

    /** Blame for the file is still running. */
    data object Loading : LineChange

    /** The file is not under VCS, or blame failed. */
    data object Unavailable : LineChange
}

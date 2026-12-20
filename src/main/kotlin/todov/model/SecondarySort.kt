package todov.model

/** Order of the entries that share one marker. The workspace file stores the constant names, so keep them. */
enum class SecondarySort(val displayName: String) {
    FILE_LINE("File and line"),
    EDIT_TIME_NEWEST("Last change, newest first"),
    EDIT_TIME_OLDEST("Last change, oldest first"),
    RANDOM("Random");

    /** The sort needs the last change of each entry, so it starts a VCS blame per file. */
    val usesLastChange: Boolean get() = this == EDIT_TIME_NEWEST || this == EDIT_TIME_OLDEST
}

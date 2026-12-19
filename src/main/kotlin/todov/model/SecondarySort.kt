package todov.model

/** Order of the entries that share one marker. */
enum class SecondarySort(val displayName: String) {
    FILE_LINE("File and line"),
    EDIT_TIME_NEWEST("Last change, newest first"),
    EDIT_TIME_OLDEST("Last change, oldest first"),
    RANDOM("Random"),
}

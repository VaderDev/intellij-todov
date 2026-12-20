package todov.model

/** How the Last change column shows a commit time. */
enum class TimeFormat(val displayName: String) {
    /** "5 days ago". A time a year or more ago shows as a date. */
    RELATIVE("Relative"),

    /** Date and time. */
    ABSOLUTE("Date and Time"),
}

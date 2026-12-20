package todov.model

/** How the Prio column shows the marker color. */
enum class PrioStyle(val displayName: String) {
    /** The cell background fades from the marker color into the normal background. */
    GRADIENT("Gradient"),

    /** The label has the marker color. */
    TEXT("Text"),

    /** A badge in the marker color stands before the label. */
    BADGE("Badge"),
}

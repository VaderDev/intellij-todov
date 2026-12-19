package todov.model

enum class MarkerKind {
    /** A Git conflict block, found by its `<<<<<<<` line. */
    CONFLICT,

    /** A TODO pattern from Settings > Editor > TODO. */
    TODO_PATTERN,
}

/** One entry of the marker order. The position in the list is the primary sort key. */
data class MarkerSpec(
    var kind: MarkerKind = MarkerKind.TODO_PATTERN,
    /** Marker literal of a TODO pattern: "TODO P1" matches the pattern `\bTODO P1\b.*`. Empty for CONFLICT. */
    var pattern: String = "",
    /** Short text in the Prio column: "!", "P1". */
    var label: String = "",
    /** Badge color as 0xRRGGBB. */
    var color: Int = 0,
) {
    companion object {
        fun defaults(): List<MarkerSpec> = listOf(
            MarkerSpec(MarkerKind.CONFLICT, "", "C", 0xB000B0),
            MarkerSpec(MarkerKind.TODO_PATTERN, "!!!", "!", 0xE53935),
            MarkerSpec(MarkerKind.TODO_PATTERN, "???", "?", 0xFB8C00),
            MarkerSpec(MarkerKind.TODO_PATTERN, "<<<", "<", 0xFDD835),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P1", "P1", 0x1565C0),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P2", "P2", 0x1E88E5),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P3", "P3", 0x42A5F5),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P4", "P4", 0x90A4AE),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P5", "P5", 0xB0BEC5),
        )
    }
}

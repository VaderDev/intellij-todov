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
    /** Short text in the Prio column: "!!!", "P1". */
    var label: String = "",
    /** Label color on a light theme as 0xRRGGBB. [UNSET_COLOR] until [todov.settings.TodoVSettings.normalize] fills it. */
    var lightColor: Int = UNSET_COLOR,
    /** Label color on a dark theme as 0xRRGGBB. [UNSET_COLOR] until [todov.settings.TodoVSettings.normalize] fills it. */
    var darkColor: Int = UNSET_COLOR,
) {
    companion object {
        /** No color stored, for example in settings saved before a color field existed. */
        const val UNSET_COLOR: Int = -1

        fun defaults(): List<MarkerSpec> = listOf(
            MarkerSpec(MarkerKind.CONFLICT, "", "Git", 0x8250DF, 0xB392F0),
            MarkerSpec(MarkerKind.TODO_PATTERN, "!!!", "!!!", 0xC4432B, 0xE8714F),
            MarkerSpec(MarkerKind.TODO_PATTERN, "???", "???", 0x9A7000, 0xFDD835),
            MarkerSpec(MarkerKind.TODO_PATTERN, "<<<", "<<<", 0x6E7A00, 0x8ACA3F),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P1", "P1", 0x0070D5, 0x3A96FF),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P2", "P2", 0x186EB9, 0x4697E6),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P3", "P3", 0x2C6B9E, 0x5697CE),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P4", "P4", 0x3D6583, 0x6894B6),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P5", "P5", 0x4B5E6A, 0x79909F),
        )
    }
}

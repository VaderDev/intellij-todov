package todov.core

/** Finds the start lines of Git conflict blocks in a text. */
object ConflictMarkers {
    const val START_MARKER: String = "<<<<<<<"

    /** One `<<<<<<<` line. [line] is 0-based. [label] is the text after the markers: "HEAD". */
    data class ConflictLine(val offset: Int, val line: Int, val label: String)

    /** Returns every line of [text] that starts with [START_MARKER]. [text] uses "\n" line breaks, as IDE documents do. */
    fun find(text: CharSequence): List<ConflictLine> {
        val result = mutableListOf<ConflictLine>()
        var line = 0
        var counted = 0
        var start = nextMarkerLine(text, 0)
        while (start >= 0) {
            for (i in counted until start) if (text[i] == '\n') line++
            counted = start
            var end = text.indexOf('\n', start)
            if (end < 0) end = text.length
            result += ConflictLine(start, line, text.subSequence(start, end).toString().trimStart('<').trim())
            start = nextMarkerLine(text, end)
        }
        return result
    }

    fun containsAny(text: CharSequence): Boolean = nextMarkerLine(text, 0) >= 0

    /** Offset of the next line start at or after [from] that begins with [START_MARKER], or -1. */
    private fun nextMarkerLine(text: CharSequence, from: Int): Int {
        var candidate = text.indexOf(START_MARKER, from)
        while (candidate > 0 && text[candidate - 1] != '\n') {
            candidate = text.indexOf(START_MARKER, candidate + 1)
        }
        return candidate
    }
}

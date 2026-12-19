package todov.core

import com.intellij.psi.search.TodoPattern
import todov.model.MarkerKind
import todov.model.MarkerSpec

/** Links the marker literals of [MarkerSpec] to the regex strings of TODO patterns. */
object MarkerPatterns {
    /**
     * Derives the marker literal from a TODO pattern string: `\bTODO P1\b.*` -> `TODO P1`, `\!\!\!.*` -> `!!!`.
     * Drops `\b` and a trailing `.*`, maps `\s` to a space and unescapes every other `\X`.
     * Other regex syntax stays as it is, so a complex pattern gives a literal that no marker matches.
     */
    fun literalOf(patternString: String): String {
        val tokens = mutableListOf<String>()
        var i = 0
        while (i < patternString.length) {
            val c = patternString[i]
            if (c == '\\' && i + 1 < patternString.length) {
                tokens += "\\" + patternString[i + 1]
                i += 2
            } else {
                tokens += c.toString()
                i++
            }
        }
        if (tokens.size >= 2 && tokens[tokens.size - 2] == "." && tokens.last() == "*") {
            tokens.subList(tokens.size - 2, tokens.size).clear()
        }
        return tokens.joinToString("") { token ->
            when {
                token == "\\b" -> ""
                token == "\\s" -> " "
                token.length == 2 && token[0] == '\\' -> token.substring(1)
                else -> token
            }
        }
    }

    /** True when [marker] is a TODO_PATTERN marker whose literal is the literal of [patternString]. */
    fun matches(marker: MarkerSpec, patternString: String, caseSensitive: Boolean): Boolean =
        marker.kind == MarkerKind.TODO_PATTERN &&
            marker.pattern.isNotEmpty() &&
            marker.pattern.equals(literalOf(patternString), ignoreCase = !caseSensitive)

    fun matches(marker: MarkerSpec, pattern: TodoPattern): Boolean = matches(marker, pattern.patternString, pattern.isCaseSensitive)

    /** Position of the first marker in [markers] that matches [pattern], or -1. */
    fun indexOf(markers: List<MarkerSpec>, pattern: TodoPattern): Int = markers.indexOfFirst { matches(it, pattern) }

    /** True when some registered TODO pattern in [patterns] matches [marker]. CONFLICT markers always match. */
    fun isRegistered(marker: MarkerSpec, patterns: Array<TodoPattern>): Boolean =
        marker.kind == MarkerKind.CONFLICT || patterns.any { matches(marker, it) }

    /**
     * Removes [literal] and the separators after it from the start of [text]: `TODO P1: fix overflow` -> `fix overflow`.
     * Returns the trimmed [text] when it does not start with [literal].
     */
    fun stripMarker(text: String, literal: String, caseSensitive: Boolean): String {
        val trimmed = text.trim()
        if (literal.isEmpty() || !trimmed.startsWith(literal, ignoreCase = !caseSensitive)) return trimmed
        return trimmed.substring(literal.length).trimStart { it == ':' || it == '-' || it.isWhitespace() }
    }
}

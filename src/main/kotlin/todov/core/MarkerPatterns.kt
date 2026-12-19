package todov.core

import com.intellij.psi.search.TodoPattern
import todov.model.MarkerKind
import todov.model.MarkerSpec

/** Links the marker literals of [MarkerSpec] to TODO texts and to the TODO patterns of Settings > Editor > TODO. */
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

    /**
     * Position of the TODO_PATTERN marker in [markers] whose literal starts [text], or -1.
     * The longest literal wins, so `TODO P1: x` gets "TODO P1" over "TODO".
     * A literal that ends in a word character needs a word end after it: "TODO P1" does not match `TODO P10`.
     */
    fun indexOf(markers: List<MarkerSpec>, text: String, ignoreCase: Boolean): Int {
        var bestIndex = -1
        markers.forEachIndexed { index, marker ->
            if (marker.kind == MarkerKind.TODO_PATTERN &&
                startsWithMarker(text, marker.pattern, ignoreCase) &&
                (bestIndex < 0 || marker.pattern.length > markers[bestIndex].pattern.length)
            ) {
                bestIndex = index
            }
        }
        return bestIndex
    }

    private fun startsWithMarker(text: String, literal: String, ignoreCase: Boolean): Boolean {
        if (literal.isEmpty() || !text.startsWith(literal, ignoreCase)) return false
        return !isWordChar(literal.last()) || text.length == literal.length || !isWordChar(text[literal.length])
    }

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

    /**
     * True when some pattern in [patterns] finds the literal of [marker], so the TODO index has its items.
     * `\btodo\b.*` without case sensitivity finds "TODO P1". CONFLICT markers do not need a pattern.
     */
    fun isRegistered(marker: MarkerSpec, patterns: Array<TodoPattern>): Boolean =
        marker.kind == MarkerKind.CONFLICT ||
            marker.pattern.isNotEmpty() && patterns.any { it.pattern?.matcher(marker.pattern)?.lookingAt() == true }

    /**
     * Removes [literal] and the separators after it from the start of [text]: `TODO P1: fix overflow` -> `fix overflow`.
     * Returns the trimmed [text] when it does not start with [literal].
     */
    fun stripMarker(text: String, literal: String, ignoreCase: Boolean): String {
        val trimmed = text.trim()
        if (literal.isEmpty() || !trimmed.startsWith(literal, ignoreCase)) return trimmed
        return trimmed.substring(literal.length).trimStart { it == ':' || it == '-' || it.isWhitespace() }
    }
}

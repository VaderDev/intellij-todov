package todov.core

import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.psi.search.TodoAttributes
import com.intellij.psi.search.TodoPattern
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import todov.model.MarkerKind
import todov.model.MarkerSpec

/** A platform test, because [TodoPattern] needs the application to compile its regex. */
class MarkerRegistrationTest : BasePlatformTestCase() {
    private fun marker(literal: String) = MarkerSpec(MarkerKind.TODO_PATTERN, literal, "x", 0)

    private fun pattern(patternString: String, caseSensitive: Boolean) =
        TodoPattern(patternString, TodoAttributes(TextAttributes()), caseSensitive)

    fun `test a marker is registered when a pattern finds its literal`() {
        val todo = arrayOf(pattern("\\btodo\\b.*", caseSensitive = false))
        assertTrue(MarkerPatterns.isRegistered(marker("TODO P1"), todo))
        assertFalse(MarkerPatterns.isRegistered(marker("!!!"), todo))
        assertFalse(MarkerPatterns.isRegistered(marker(""), todo))
        assertFalse(MarkerPatterns.isRegistered(marker("TODO P1"), arrayOf(pattern("\\btodo\\b.*", caseSensitive = true))))
        assertTrue(MarkerPatterns.isRegistered(marker("!!!"), arrayOf(pattern("\\!\\!\\!.*", caseSensitive = true))))
        assertTrue(MarkerPatterns.isRegistered(MarkerSpec(MarkerKind.CONFLICT, "", "C", 0, 0), emptyArray()))
    }
}

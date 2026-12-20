package todov.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import todov.model.Author
import todov.model.LineChange
import todov.model.MarkerKind
import todov.model.MarkerSpec

private fun committed(epochMillis: Long) = LineChange.Committed(epochMillis, Author(""), "rev", null)

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

class CellTextTest {
    private val format: (Long) -> String = { "t=$it" }

    @Test
    fun locationShowsOneBasedLine() {
        assertEquals("src/main.cpp:1", CellText.location("src/main.cpp", 0))
        assertEquals("main.cpp:42", CellText.location("main.cpp", 41))
    }

    /** One width unit per character. */
    private fun fit(text: String, maxWidth: Int) = CellText.fitStart(text, maxWidth) { it.length }

    @Test
    fun fitStartCutsWholeDirectoriesFirst() {
        assertEquals("src/core/a.cpp:3", fit("src/core/a.cpp:3", 16))
        assertEquals("\u2026/core/a.cpp:3", fit("src/core/a.cpp:3", 15))
        assertEquals("\u2026/a.cpp:3", fit("src/core/a.cpp:3", 10))
        assertEquals("\u2026\\b\\a.cpp:3", fit("C:\\x\\b\\a.cpp:3", 11))
    }

    @Test
    fun fitStartCutsInsideTheFileNameWhenNoDirectoryFits() {
        assertEquals("\u2026a.cpp:3", fit("src/core/a.cpp:3", 8))
        assertEquals("\u2026p:3", fit("src/a.cpp:3", 4))
        assertEquals("\u2026", fit("abc", 0))
    }

    @Test
    fun fromCommitTextPerState() {
        val text: (LineChange.Committed) -> String = { format(it.epochMillis) }
        assertEquals("t=1234", CellText.fromCommit(committed(1234), "U", text))
        assertEquals("U", CellText.fromCommit(LineChange.Uncommitted, "U", text))
        assertEquals("", CellText.fromCommit(LineChange.Uncommitted, text = text))
        assertEquals("...", CellText.fromCommit(LineChange.Loading, "U", text))
        assertEquals("", CellText.fromCommit(LineChange.Unavailable, "U", text))
    }

    @Test
    fun relativeTimeCountsTheLargestUnit() {
        val now = 1_000L * DAY
        fun relative(age: Long) = CellText.relativeTime(now - age, now, format)
        assertEquals("just now", relative(59_000))
        assertEquals("just now", relative(-5 * MINUTE))
        assertEquals("1 minute ago", relative(MINUTE))
        assertEquals("59 minutes ago", relative(HOUR - 1))
        assertEquals("2 hours ago", relative(2 * HOUR))
        assertEquals("1 day ago", relative(DAY))
        assertEquals("6 days ago", relative(7 * DAY - 1))
        assertEquals("4 weeks ago", relative(29 * DAY))
        assertEquals("1 month ago", relative(30 * DAY))
        assertEquals("11 months ago", relative(359 * DAY))
        assertEquals("12 months ago", relative(364 * DAY))
    }

    @Test
    fun relativeTimeShowsTheDateFromOneYear() {
        val now = 1_000L * DAY
        assertEquals("t=${now - 365 * DAY}", CellText.relativeTime(now - 365 * DAY, now, format))
    }

    @Test
    fun shortRevisionKeepsShortIds() {
        assertEquals("1a2b3c4d", CellText.shortRevision("1a2b3c4d5e6f"))
        assertEquals("1234", CellText.shortRevision("1234"))
    }

    @Test
    fun subjectIsTheFirstNonBlankLine() {
        assertEquals("Fix x", CellText.subject("\n  Fix x  \n\nDetails"))
        assertEquals("", CellText.subject(null))
        assertEquals("", CellText.subject(" \n"))
    }

    @Test
    fun prioShowsLabelOrNothing() {
        assertEquals("P1", CellText.prio(MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P1", "P1", 0x1565C0, 0x1565C0)))
        assertEquals("Git", CellText.prio(MarkerSpec.defaults().first()))
        assertEquals("", CellText.prio(null))
    }
}

package todov.vcs

import com.intellij.openapi.vcs.annotate.FileAnnotation
import com.intellij.openapi.vcs.annotate.LineAnnotationAspect
import com.intellij.openapi.vcs.history.VcsFileRevision
import com.intellij.openapi.vcs.history.VcsRevisionNumber
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import todov.model.Author
import todov.model.LineChange
import java.util.Date

class FileLineChangesTest : BasePlatformTestCase() {
    fun testMapLinesSkipsInsertedAndChangedLines() {
        val annotated = "a\nb\nc\nd\n"
        val document = "a\nnew\nb\nC\nd\n"
        val map = FileLineChanges.mapLines(document, annotated)!!
        assertEquals(listOf(0, -1, 1, -1, 3), map.take(5))
    }

    fun testMapLinesFollowsDeletedLines() {
        val map = FileLineChanges.mapLines("a\nd\n", "a\nb\nc\nd\n")!!
        assertEquals(listOf(0, 3), map.take(2))
    }

    fun testAllZeroRevisionIsNotCommitted() {
        assertTrue(FileLineChanges.isNotCommitted(Revision("0000000000000000000000000000000000000000")))
        assertFalse(FileLineChanges.isNotCommitted(Revision("1a2b3c")))
        assertFalse(FileLineChanges.isNotCommitted(Revision("")))
    }

    fun testFromAnnotationMapsDocumentLinesToCommits() {
        val annotation = FakeAnnotation(
            content = "one\r\ntwo\r\nthree\r\nfour\r\n",
            lines = listOf(
                Line(Revision("aaa"), 1000L, "Ann <ann@x.org>"),
                Line(Revision("000"), 2000L, "Not Committed Yet"),
                Line(Revision("bbb"), 3000L, " Bob "),
                Line(Revision("aaa"), 1000L, "Ann <ann@x.org>"),
            ),
            messages = mapOf("aaa" to "Fix the parser"),
        )
        val changes = FileLineChanges.fromAnnotation("inserted\none\ntwo\nthree\nfour\n", annotation)

        assertEquals(LineChange.Uncommitted, changes.at(0))
        assertEquals(LineChange.Committed(1000L, Author("Ann", "ann@x.org"), "aaa", "Fix the parser"), changes.at(1))
        assertEquals(LineChange.Uncommitted, changes.at(2))
        assertEquals(LineChange.Committed(3000L, Author("Bob"), "bbb", null), changes.at(3))
        assertSame(changes.at(1), changes.at(4))
        assertEquals(LineChange.Unavailable, changes.at(99))
    }

    fun testFromAnnotationWithoutAuthorAspectLeavesAuthorEmpty() {
        val annotation = FakeAnnotation("one\n", listOf(Line(Revision("aaa"), 1000L, "Ann")), withAuthors = false)
        assertEquals(LineChange.Committed(1000L, Author(""), "aaa", null), FileLineChanges.fromAnnotation("one\n", annotation).at(0))
    }

    fun testParseAuthorSplitsNameAndEmail() {
        assertEquals(Author("Ann Lee [annie]", "ann@x.org"), FileLineChanges.parseAuthor(" Ann Lee [annie] <ann@x.org> "))
        assertEquals(Author("svnuser"), FileLineChanges.parseAuthor("svnuser"))
        assertEquals(Author("", "ann@x.org"), FileLineChanges.parseAuthor("<ann@x.org>"))
    }

    private class Line(val revision: VcsRevisionNumber, val millis: Long, val author: String)

    private class Revision(private val text: String) : VcsRevisionNumber {
        override fun asString(): String = text
        override fun compareTo(other: VcsRevisionNumber): Int = text.compareTo(other.asString())
    }

    private inner class FakeAnnotation(
        private val content: String,
        private val lines: List<Line>,
        private val messages: Map<String, String> = emptyMap(),
        private val withAuthors: Boolean = true,
    ) : FileAnnotation(project) {
        override fun getAnnotatedContent(): String = content
        override fun getCurrentRevision(): VcsRevisionNumber? = null
        override fun getAspects(): Array<LineAnnotationAspect> = if (withAuthors) arrayOf(AuthorAspect()) else emptyArray()
        override fun getLineCount(): Int = lines.size
        override fun getToolTip(lineNumber: Int): String? = null
        override fun getLineRevisionNumber(lineNumber: Int): VcsRevisionNumber? = lines.getOrNull(lineNumber)?.revision
        override fun getLineDate(lineNumber: Int): Date? = lines.getOrNull(lineNumber)?.let { Date(it.millis) }
        override fun getRevisions(): List<VcsFileRevision> = messages.map { (revision, message) ->
            object : VcsFileRevision by VcsFileRevision.NULL {
                override fun getRevisionNumber(): VcsRevisionNumber = Revision(revision)
                override fun getCommitMessage(): String = message
            }
        }

        private inner class AuthorAspect : LineAnnotationAspect {
            override fun getValue(line: Int): String = lines[line].author
            override fun getTooltipText(line: Int): String? = null
            override fun getId(): String = LineAnnotationAspect.AUTHOR
            override fun isShowByDefault(): Boolean = true
        }
    }
}

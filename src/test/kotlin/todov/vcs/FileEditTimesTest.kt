package todov.vcs

import com.intellij.openapi.vcs.annotate.FileAnnotation
import com.intellij.openapi.vcs.annotate.LineAnnotationAspect
import com.intellij.openapi.vcs.history.VcsFileRevision
import com.intellij.openapi.vcs.history.VcsRevisionNumber
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import todov.model.LineEditTime
import java.util.Date

class FileEditTimesTest : BasePlatformTestCase() {
    fun testMapLinesSkipsInsertedAndChangedLines() {
        val annotated = "a\nb\nc\nd\n"
        val document = "a\nnew\nb\nC\nd\n"
        val map = FileEditTimes.mapLines(document, annotated)!!
        assertEquals(listOf(0, -1, 1, -1, 3), map.take(5))
    }

    fun testMapLinesFollowsDeletedLines() {
        val map = FileEditTimes.mapLines("a\nd\n", "a\nb\nc\nd\n")!!
        assertEquals(listOf(0, 3), map.take(2))
    }

    fun testAllZeroRevisionIsNotCommitted() {
        assertTrue(FileEditTimes.isNotCommitted(Revision("0000000000000000000000000000000000000000")))
        assertFalse(FileEditTimes.isNotCommitted(Revision("1a2b3c")))
        assertFalse(FileEditTimes.isNotCommitted(Revision("")))
    }

    fun testFromAnnotationMapsDocumentLinesToCommits() {
        val annotation = FakeAnnotation(
            content = "one\r\ntwo\r\nthree\r\n",
            lines = listOf(Revision("aaa") to 1000L, Revision("000") to 2000L, Revision("bbb") to 3000L),
        )
        val times = FileEditTimes.fromAnnotation("inserted\none\ntwo\nthree\n", annotation)

        assertEquals(LineEditTime.Uncommitted, times.at(0))
        assertEquals(LineEditTime.Committed(1000L), times.at(1))
        assertEquals(LineEditTime.Uncommitted, times.at(2))
        assertEquals(LineEditTime.Committed(3000L), times.at(3))
        assertEquals(LineEditTime.Unavailable, times.at(99))
    }

    private class Revision(private val text: String) : VcsRevisionNumber {
        override fun asString(): String = text
        override fun compareTo(other: VcsRevisionNumber): Int = text.compareTo(other.asString())
    }

    private inner class FakeAnnotation(
        private val content: String,
        private val lines: List<Pair<VcsRevisionNumber, Long>>,
    ) : FileAnnotation(project) {
        override fun getAnnotatedContent(): String = content
        override fun getCurrentRevision(): VcsRevisionNumber? = null
        override fun getAspects(): Array<LineAnnotationAspect> = emptyArray()
        override fun getLineCount(): Int = lines.size
        override fun getToolTip(lineNumber: Int): String? = null
        override fun getLineRevisionNumber(lineNumber: Int): VcsRevisionNumber? = lines.getOrNull(lineNumber)?.first
        override fun getLineDate(lineNumber: Int): Date? = lines.getOrNull(lineNumber)?.let { Date(it.second) }
        override fun getRevisions(): List<VcsFileRevision>? = null
    }
}

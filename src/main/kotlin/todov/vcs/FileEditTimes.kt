package todov.vcs

import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vcs.annotate.FileAnnotation
import com.intellij.openapi.vcs.history.VcsRevisionNumber
import com.intellij.util.diff.Diff
import com.intellij.util.diff.FilesTooBigForDiffException
import todov.model.LineEditTime

/** Blame result of one file, indexed by the line of the document text that was blamed. */
internal sealed interface FileEditTimes {
    /** [line] is 0-based. */
    fun at(line: Int): LineEditTime

    /** All lines share [time]: the file is untracked, not under VCS, or blame failed. */
    class Uniform(private val time: LineEditTime) : FileEditTimes {
        override fun at(line: Int): LineEditTime = time
    }

    class PerLine(
        /** Commit time per document line. [UNCOMMITTED] for a line that is in no commit. */
        private val millis: LongArray,
    ) : FileEditTimes {
        override fun at(line: Int): LineEditTime {
            if (line !in millis.indices) return LineEditTime.Unavailable
            val value = millis[line]
            return if (value == UNCOMMITTED) LineEditTime.Uncommitted else LineEditTime.Committed(value)
        }
    }

    companion object {
        const val UNCOMMITTED: Long = -1

        /**
         * Reads the commit time of each line of [documentText] from [annotation].
         * The annotation can describe an older text than the document, for example HEAD of a modified file.
         */
        fun fromAnnotation(documentText: CharSequence, annotation: FileAnnotation): FileEditTimes {
            val annotatedText = annotation.annotatedContent
            val lineMap = if (annotatedText != null) {
                mapLines(documentText, StringUtil.convertLineSeparators(annotatedText))
            } else {
                // The VCS gives no annotated text to compare with. Assume the document matches it line by line.
                IntArray(Diff.splitLines(documentText).size) { it }
            } ?: return Uniform(LineEditTime.Unavailable)
            val annotatedLineCount = annotation.lineCount
            val millis = LongArray(lineMap.size) { line ->
                val annotatedLine = lineMap[line]
                if (annotatedLine in 0 until annotatedLineCount) commitMillis(annotation, annotatedLine) else UNCOMMITTED
            }
            return PerLine(millis)
        }

        /**
         * Returns, for each line of [documentText], the line of [annotatedText] it comes from, or -1 when the line
         * is new or changed. Returns null when the texts are too big to compare.
         */
        fun mapLines(documentText: CharSequence, annotatedText: CharSequence): IntArray? {
            val change = try {
                Diff.buildChanges(documentText, annotatedText)
            } catch (_: FilesTooBigForDiffException) {
                return null
            }
            return IntArray(Diff.splitLines(documentText).size) { Diff.translateLine(change, it, false) }
        }

        private fun commitMillis(annotation: FileAnnotation, line: Int): Long {
            val revision = annotation.getLineRevisionNumber(line)
            val date = annotation.getLineDate(line)
            return if (revision == null || date == null || isNotCommitted(revision)) UNCOMMITTED else date.time
        }

        /** Git blames lines that are not committed yet with the all-zero hash. */
        internal fun isNotCommitted(revision: VcsRevisionNumber): Boolean {
            val text = revision.asString()
            return text.isNotEmpty() && text.all { it == '0' }
        }
    }
}

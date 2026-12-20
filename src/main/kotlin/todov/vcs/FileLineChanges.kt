package todov.vcs

import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vcs.annotate.FileAnnotation
import com.intellij.openapi.vcs.annotate.LineAnnotationAspect
import com.intellij.openapi.vcs.history.VcsRevisionNumber
import com.intellij.util.diff.Diff
import com.intellij.util.diff.FilesTooBigForDiffException
import todov.model.Author
import todov.model.LineChange

/** Blame result of one file, indexed by the line of the document text that was blamed. */
internal sealed interface FileLineChanges {
    /** [line] is 0-based. */
    fun at(line: Int): LineChange

    /** All lines share [change]: the file is untracked, not under VCS, or blame failed. */
    class Uniform(private val change: LineChange) : FileLineChanges {
        override fun at(line: Int): LineChange = change
    }

    /** One value per document line. */
    class PerLine(private val changes: Array<LineChange>) : FileLineChanges {
        override fun at(line: Int): LineChange = changes.getOrNull(line) ?: LineChange.Unavailable
    }

    companion object {
        /**
         * Reads the commit of each line of [documentText] from [annotation].
         * The annotation can describe an older text than the document, for example HEAD of a modified file.
         */
        fun fromAnnotation(documentText: CharSequence, annotation: FileAnnotation): FileLineChanges {
            val annotatedText = annotation.annotatedContent
            val lineMap = if (annotatedText != null) {
                mapLines(documentText, StringUtil.convertLineSeparators(annotatedText))
            } else {
                // The VCS gives no annotated text to compare with. Assume the document matches it line by line.
                IntArray(Diff.splitLines(documentText).size) { it }
            } ?: return Uniform(LineChange.Unavailable)
            val commits = CommitReader(annotation)
            val annotatedLineCount = annotation.lineCount
            return PerLine(Array(lineMap.size) { line ->
                val annotatedLine = lineMap[line]
                if (annotatedLine in 0 until annotatedLineCount) commits.at(annotatedLine) else LineChange.Uncommitted
            })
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

        /**
         * Reads the value of the author aspect. Git gives `Ann <ann@x.org>`, other VCSs can give a user name alone:
         * `svnuser` -> Author("svnuser").
         */
        internal fun parseAuthor(text: String): Author {
            val match = NAME_AND_EMAIL.matchEntire(text.trim()) ?: return Author(text.trim())
            return Author(match.groupValues[1].trim(), match.groupValues[2].trim())
        }

        private val NAME_AND_EMAIL = Regex("(.*)<([^<>]*)>")

        /** Git blames lines that are not committed yet with the all-zero hash. */
        internal fun isNotCommitted(revision: VcsRevisionNumber): Boolean {
            val text = revision.asString()
            return text.isNotEmpty() && text.all { it == '0' }
        }
    }
}

/** Reads the commits of the annotated lines. Lines of one revision share one [LineChange.Committed]. */
private class CommitReader(private val annotation: FileAnnotation) {
    private val authors = annotation.aspects.firstOrNull { it.id == LineAnnotationAspect.AUTHOR }
    private val messages: Map<String, String?> =
        annotation.revisions.orEmpty().associate { it.revisionNumber.asString() to it.commitMessage }
    private val commits = HashMap<String, LineChange.Committed>()

    /** [line] is a line of the annotated content. */
    fun at(line: Int): LineChange {
        val revision = annotation.getLineRevisionNumber(line)
        val date = annotation.getLineDate(line)
        if (revision == null || date == null || FileLineChanges.isNotCommitted(revision)) return LineChange.Uncommitted
        val id = revision.asString()
        return commits.getOrPut(id) { LineChange.Committed(date.time, FileLineChanges.parseAuthor(authors?.getValue(line).orEmpty()), id, messages[id]) }
    }
}

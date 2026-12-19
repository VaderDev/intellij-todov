package todov.core

import com.intellij.ide.todo.TodoConfiguration
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.impl.LoadTextUtil
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiManager
import com.intellij.psi.SingleRootFileViewProvider
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.LocalSearchScope
import com.intellij.psi.search.PsiTodoSearchHelper
import com.intellij.psi.search.SearchScope
import com.intellij.psi.search.TodoItem
import com.intellij.psi.search.TodoPattern
import todov.model.MarkerKind
import todov.model.MarkerSpec
import todov.model.TodoEntry
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap

/** Finds TODO items and Git conflict blocks. */
@Service(Service.Level.PROJECT)
class TodoCollector(private val project: Project) {
    private class ScannedFile(val modificationStamp: Long, val conflicts: List<ConflictMarkers.ConflictLine>)

    /** Conflict lines per file, valid while the file or document keeps its modification stamp. */
    private val conflictCache = ConcurrentHashMap<VirtualFile, ScannedFile>()

    /**
     * Returns one entry per TODO item and per conflict block in [scope], unsorted.
     * [markers] is the marker order that sets [TodoEntry.markerIndex].
     * Call it from a background thread. It takes the read actions it needs and checks for cancellation.
     *
     * TODO items come from the platform TODO index. In dumb mode the call waits for smart mode, so the list
     * never shows a partial set of TODO items as complete.
     * Conflict blocks need no index. When [markers] has no CONFLICT marker, the conflict search is off.
     * A line that is both a conflict start and a TODO item gives only the conflict entry.
     */
    fun collect(scope: SearchScope, markers: List<MarkerSpec>): List<TodoEntry> {
        val conflicts = collectConflicts(scope, markers)
        val conflictLines = conflicts.mapTo(HashSet()) { it.file to it.line }
        val todos = collectTodos(scope, markers).filter { (it.file to it.line) !in conflictLines }
        return conflicts + todos
    }

    private fun collectTodos(scope: SearchScope, markers: List<MarkerSpec>): List<TodoEntry> {
        val files = ReadAction.nonBlocking(Callable {
            val result = mutableListOf<VirtualFile>()
            PsiTodoSearchHelper.getInstance(project).processFilesWithTodoItems { psiFile ->
                ProgressManager.checkCanceled()
                psiFile.virtualFile?.takeIf { scope.contains(it) }?.let(result::add)
                true
            }
            result
        }).inSmartMode(project).executeSynchronously()

        val resolver = MarkerResolver(markers, TodoConfiguration.getInstance().todoPatterns)
        // One read action per file keeps each one short, so typing in the editor does not restart the whole search.
        return files.flatMap { file ->
            ReadAction.nonBlocking(Callable { todosIn(file, resolver) })
                .inSmartMode(project)
                .executeSynchronously()
        }
    }

    private fun todosIn(file: VirtualFile, resolver: MarkerResolver): List<TodoEntry> {
        if (!file.isValid) return emptyList()
        val psiFile = PsiManager.getInstance(project).findFile(file) ?: return emptyList()
        val text = psiFile.viewProvider.contents
        return PsiTodoSearchHelper.getInstance(project).findTodoItems(psiFile).map { resolver.toEntry(file, text, it) }
    }

    /** Maps TODO items to markers. One instance serves one [collect] call on one thread. */
    private class MarkerResolver(private val markers: List<MarkerSpec>, private val registered: Array<TodoPattern>) {
        private val markerIndexes = HashMap<TodoPattern, Int>()
        private val specificFirst =
            compareBy<TodoPattern>({ markerIndexOf(it) >= 0 }, { MarkerPatterns.literalOf(it.patternString).length })

        private fun markerIndexOf(pattern: TodoPattern): Int =
            markerIndexes.getOrPut(pattern) { MarkerPatterns.indexOf(markers, pattern) }

        /**
         * The platform reports one item per start offset, with the first pattern that matched there.
         * "TODO P1: x" also matches `\btodo\b.*`, so the most specific registered pattern that matches [itemText] wins.
         */
        private fun patternOf(item: TodoItem, itemText: String): TodoPattern? =
            registered.filter { it.pattern?.matcher(itemText)?.lookingAt() == true }.maxWithOrNull(specificFirst) ?: item.pattern

        fun toEntry(file: VirtualFile, fileText: CharSequence, item: TodoItem): TodoEntry {
            val offset = item.textRange.startOffset
            val itemText = fileText.subSequence(offset, item.textRange.endOffset).toString().substringBefore('\n')
            val line = StringUtil.offsetToLineNumber(fileText, offset)
            val pattern = patternOf(item, itemText)
            val markerIndex = if (pattern == null) -1 else markerIndexOf(pattern)
            if (pattern == null || markerIndex < 0) {
                return TodoEntry(file, line, offset, TodoEntry.UNMATCHED, null, itemText.trim())
            }
            val marker = markers[markerIndex]
            val text = MarkerPatterns.stripMarker(itemText, marker.pattern, pattern.isCaseSensitive)
            return TodoEntry(file, line, offset, markerIndex, marker, text)
        }
    }

    /**
     * Conflict lines are not comments, so the TODO index misses them. The word and trigram indexes skip
     * non-identifier characters, so no platform index knows `<<<<<<<`, and Find in Files would read every file too.
     * This search reads each file in scope once and caches the result by modification stamp.
     * Later calls read only the files that changed.
     */
    private fun collectConflicts(scope: SearchScope, markers: List<MarkerSpec>): List<TodoEntry> {
        val conflictIndex = markers.indexOfFirst { it.kind == MarkerKind.CONFLICT }
        if (conflictIndex < 0) return emptyList()
        val marker = markers[conflictIndex]
        val files = ReadAction.nonBlocking(Callable { scannableFiles(scope) }).executeSynchronously()
        val result = mutableListOf<TodoEntry>()
        for (file in files) {
            ProgressManager.checkCanceled()
            conflictsIn(file).mapTo(result) { TodoEntry(file, it.line, it.offset, conflictIndex, marker, it.label) }
        }
        conflictCache.keys.removeIf { !it.isValid }
        return result
    }

    private fun scannableFiles(scope: SearchScope): List<VirtualFile> {
        fun isScannable(file: VirtualFile) = file.isValid && !file.isDirectory && !file.fileType.isBinary &&
            !SingleRootFileViewProvider.isTooLargeForIntelligence(file)

        return when (scope) {
            is LocalSearchScope -> scope.virtualFiles.filter(::isScannable)
            is GlobalSearchScope -> {
                val result = mutableListOf<VirtualFile>()
                ProjectFileIndex.getInstance(project).iterateContent { file ->
                    ProgressManager.checkCanceled()
                    if (scope.contains(file) && isScannable(file)) result += file
                    true
                }
                result
            }
            else -> emptyList()
        }
    }

    private fun conflictsIn(file: VirtualFile): List<ConflictMarkers.ConflictLine> {
        // A loaded document can hold unsaved changes, so it wins over the file content.
        val document = FileDocumentManager.getInstance().getCachedDocument(file)
        val stamp = document?.modificationStamp ?: file.modificationStamp
        conflictCache[file]?.takeIf { it.modificationStamp == stamp }?.let { return it.conflicts }
        // The stamp is read before the text, so a change in between only causes one more scan on the next call.
        val text = if (document != null) {
            ReadAction.compute<CharSequence, RuntimeException> { document.immutableCharSequence }
        } else {
            LoadTextUtil.loadText(file)
        }
        val conflicts = ConflictMarkers.find(text)
        conflictCache[file] = ScannedFile(stamp, conflicts)
        return conflicts
    }
}

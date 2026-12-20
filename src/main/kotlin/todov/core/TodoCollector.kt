package todov.core

import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.readAction
import com.intellij.openapi.application.smartReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.impl.LoadTextUtil
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.LocalSearchScope
import com.intellij.psi.search.PsiTodoSearchHelper
import com.intellij.psi.search.SearchScope
import com.intellij.psi.search.TodoItem
import todov.model.MarkerKind
import todov.model.MarkerSpec
import todov.model.TodoEntry
import java.util.concurrent.Callable

/** Finds TODO items and Git conflict blocks. */
@Service(Service.Level.PROJECT)
class TodoCollector(private val project: Project) {
    /**
     * Returns one entry per TODO item and per conflict block in [scope], unsorted.
     * [markers] is the marker order that sets [TodoEntry.markerIndex].
     * Call it from a background dispatcher. It suspends between short read actions, so it never blocks the EDT or
     * a write action: a write action cancels the running read action, which then restarts. Cancel the coroutine to stop it.
     *
     * TODO items come from the platform TODO index. In dumb mode the call waits for smart mode, so the list
     * never shows a partial set of TODO items as complete.
     * When [markers] has no CONFLICT marker, the conflict search is off.
     * A line that is both a conflict start and a TODO item gives only the conflict entry.
     */
    suspend fun collect(scope: SearchScope, markers: List<MarkerSpec>): List<TodoEntry> {
        val conflicts = collectConflicts(scope, markers)
        val conflictLines = conflicts.mapTo(HashSet()) { it.file to it.line }
        val todos = collectTodos(scope, markers).filter { (it.file to it.line) !in conflictLines }
        return conflicts + todos
    }

    private suspend fun collectTodos(scope: SearchScope, markers: List<MarkerSpec>): List<TodoEntry> {
        // CLion 2026.3 scans the files for the TODO index on several threads, which requires a progress indicator.
        // A coroutine read action has none, so a non-blocking read action gives one. A write action restarts it.
        val files = runUnderJobIndicator {
            ReadAction.nonBlocking(Callable {
                val result = mutableListOf<VirtualFile>()
                PsiTodoSearchHelper.getInstance(project).processFilesWithTodoItems { psiFile ->
                    ProgressManager.checkCanceled()
                    psiFile.virtualFile?.takeIf { scope.contains(it) }?.let(result::add)
                    true
                }
                result
            }).inSmartMode(project).executeSynchronously()
        }

        // One read action per file keeps each one short, so typing in the editor does not restart the whole search.
        return files.flatMap { file -> smartReadAction(project) { todosIn(file, markers) } }
    }

    private fun todosIn(file: VirtualFile, markers: List<MarkerSpec>): List<TodoEntry> {
        if (!file.isValid) return emptyList()
        val psiFile = PsiManager.getInstance(project).findFile(file) ?: return emptyList()
        val text = psiFile.viewProvider.contents
        return PsiTodoSearchHelper.getInstance(project).findTodoItems(psiFile).map { toEntry(file, text, it, markers) }
    }

    /**
     * Matches the marker literals against the item text, not against the TODO patterns.
     * So `\btodo\b.*` alone gives "TODO P1: x" the marker "TODO P1".
     * The case sensitivity of the pattern that found the item applies.
     */
    private fun toEntry(file: VirtualFile, fileText: CharSequence, item: TodoItem, markers: List<MarkerSpec>): TodoEntry {
        val offset = item.textRange.startOffset
        val itemText = fileText.subSequence(offset, item.textRange.endOffset).toString().substringBefore('\n').trim()
        val line = StringUtil.offsetToLineNumber(fileText, offset)
        val ignoreCase = item.pattern?.isCaseSensitive == false
        val markerIndex = MarkerPatterns.indexOf(markers, itemText, ignoreCase)
        if (markerIndex < 0) return TodoEntry(file, line, offset, TodoEntry.UNMATCHED, null, itemText)
        val marker = markers[markerIndex]
        return TodoEntry(file, line, offset, markerIndex, marker, MarkerPatterns.stripMarker(itemText, marker.pattern, ignoreCase))
    }

    /**
     * Conflict lines are not comments, so the TODO index misses them. [ConflictFileIndex] finds the files,
     * so the search reads only files that have a conflict.
     */
    private suspend fun collectConflicts(scope: SearchScope, markers: List<MarkerSpec>): List<TodoEntry> {
        val conflictIndex = markers.indexOfFirst { it.kind == MarkerKind.CONFLICT }
        if (conflictIndex < 0) return emptyList()
        val marker = markers[conflictIndex]
        val files = smartReadAction(project) { candidateFiles(scope) }
        return files.flatMap { file ->
            readAction { conflictsIn(file) }.map { TodoEntry(file, it.line, it.offset, conflictIndex, marker, it.label) }
        }
    }

    private fun candidateFiles(scope: SearchScope): Collection<VirtualFile> = when (scope) {
        is GlobalSearchScope -> ConflictFileIndex.filesWithConflicts(scope)
        // A local scope holds a few files, so reading them all is cheap.
        is LocalSearchScope -> scope.virtualFiles.filter { it.isValid && !it.isDirectory && !it.fileType.isBinary }
        else -> emptyList()
    }

    private fun conflictsIn(file: VirtualFile): List<ConflictMarkers.ConflictLine> {
        if (!file.isValid) return emptyList()
        // A loaded document can hold unsaved changes, so it wins over the file content.
        val document = FileDocumentManager.getInstance().getCachedDocument(file)
        return ConflictMarkers.find(document?.immutableCharSequence ?: LoadTextUtil.loadText(file))
    }
}

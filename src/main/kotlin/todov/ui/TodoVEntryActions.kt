package todov.ui

import com.intellij.ide.projectView.ProjectView
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DataKey
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.IdeActions
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowId
import com.intellij.openapi.wm.ToolWindowManager
import todov.model.LineChange
import todov.model.TodoEntry
import todov.vcs.LineChangeService
import java.awt.datatransfer.StringSelection

/** The entry of the selected row. The TODO V panel provides it with the platform file and navigation keys. */
val TODO_ENTRY: DataKey<TodoEntry> = DataKey.create("todov.entry")

/** An action on the selected entry. Disabled without a selection. */
internal abstract class EntryAction(text: String, description: String? = null) : DumbAwareAction(text, description, null) {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        val entry = e.getData(TODO_ENTRY)
        val project = e.project
        e.presentation.isEnabled = entry != null && project != null && isEnabledFor(project, entry)
    }

    override fun actionPerformed(e: AnActionEvent) {
        perform(e.project ?: return, e.getData(TODO_ENTRY) ?: return)
    }

    protected open fun isEnabledFor(project: Project, entry: TodoEntry): Boolean = true

    protected abstract fun perform(project: Project, entry: TodoEntry)
}

/** Copies a text of the selected entry. [text] returns null when the entry has no such text. */
internal class CopyEntryTextAction(
    text: String,
    description: String,
    private val copied: (Project, TodoEntry) -> String?,
) : EntryAction(text, description) {
    override fun isEnabledFor(project: Project, entry: TodoEntry): Boolean = !copied(project, entry).isNullOrEmpty()

    override fun perform(project: Project, entry: TodoEntry) {
        copied(project, entry)?.let { CopyPasteManager.getInstance().setContents(StringSelection(it)) }
    }
}

internal class SelectInProjectViewAction : EntryAction("Select in Project View", "Show the file in the Project tool window") {
    override fun perform(project: Project, entry: TodoEntry) {
        val file = entry.file.takeIf { it.isValid } ?: return
        val toolWindow = ToolWindowManager.getInstance(project).getToolWindow(ToolWindowId.PROJECT_VIEW) ?: return
        toolWindow.activate { ProjectView.getInstance(project).select(null, file, true) }
    }
}

/** Makes the marker of the selected entry the only filter marker. */
internal class ShowOnlyMarkerAction(private val setFilter: (MarkerFilter) -> Unit) :
    EntryAction("Show Only This Marker", "Hide the items of the other markers") {
    override fun perform(project: Project, entry: TodoEntry) = setFilter(MarkerFilter(setOf(entry.markerKey), entry.markerKey))
}

internal class ShowAllMarkersAction(private val isFiltered: () -> Boolean, private val setFilter: (MarkerFilter) -> Unit) :
    DumbAwareAction("Show All Markers", "Clear the marker filter", null) {
    /** [isFiltered] reads the state of the panel, which lives on the EDT. */
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = isFiltered()
    }

    override fun actionPerformed(e: AnActionEvent) = setFilter(MarkerFilter.ALL)
}

/**
 * The context menu of the list: the entry actions, then [viewActions].
 * Platform actions read the file and the navigation target from the data context.
 */
internal fun entryContextActions(viewActions: List<AnAction>): DefaultActionGroup {
    val actionManager = ActionManager.getInstance()
    fun platform(id: String) = actionManager.getAction(id)
    return DefaultActionGroup().apply {
        addAll(listOfNotNull(platform(IdeActions.ACTION_EDIT_SOURCE)))
        addSeparator()
        add(CopyEntryTextAction("Copy Text", "Copy the text without the marker") { _, entry -> entry.text })
        add(CopyEntryTextAction("Copy Location", "Copy the path and the line") { project, entry ->
            CellText.location(relativePath(project, entry.file), entry.line)
        })
        add(CopyEntryTextAction("Copy Revision", "Copy the revision of the last change") { project, entry ->
            (LineChangeService.getInstance(project).get(entry) as? LineChange.Committed)?.revision
        })
        addSeparator()
        add(SelectInProjectViewAction())
        addAll(listOfNotNull(platform(SELECT_IN), platform(REVEAL_IN), platform(SHOW_FILE_HISTORY)))
        addSeparator()
        addAll(viewActions)
    }
}

private const val SELECT_IN = "SelectIn"
private const val REVEAL_IN = "RevealIn"
private const val SHOW_FILE_HISTORY = "Vcs.ShowTabbedFileHistory"

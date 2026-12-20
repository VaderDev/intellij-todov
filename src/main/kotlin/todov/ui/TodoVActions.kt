package todov.ui

import com.intellij.icons.AllIcons
import com.intellij.ide.util.scopeChooser.ScopeChooserCombo
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.Presentation
import com.intellij.openapi.actionSystem.ToggleAction
import com.intellij.openapi.actionSystem.ex.ActionUtil
import com.intellij.openapi.actionSystem.ex.ComboBoxAction
import com.intellij.openapi.actionSystem.ex.CustomComponentAction
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import todov.model.SecondarySort
import todov.model.TimeFormat
import todov.settings.TodoVConfigurable
import javax.swing.JComponent

/**
 * Shows the scope chooser among the title actions. The toolbar asks for the component once per presentation,
 * and a Swing component has one parent, so the action belongs to one toolbar only.
 */
internal class ScopeComboAction(private val combo: ScopeChooserCombo) : AnAction(), CustomComponentAction, DumbAware {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT

    override fun actionPerformed(e: AnActionEvent) {}

    override fun createCustomComponent(presentation: Presentation, place: String): JComponent = combo
}

internal class RefreshTodoVAction(private val service: TodoListService) :
    DumbAwareAction("Refresh", "Search for TODO items and blame their lines again", AllIcons.Actions.Refresh) {
    override fun actionPerformed(e: AnActionEvent) = service.refresh()
}

/** Selects the [SecondarySort]. */
internal class SecondarySortAction(
    private val viewState: TodoVViewState,
    private val service: TodoListService,
) : ComboBoxAction(), DumbAware {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        e.presentation.text = viewState.secondarySort.displayName
        e.presentation.description = "Order of the items that share one marker"
    }

    override fun createPopupActionGroup(button: JComponent, dataContext: DataContext): DefaultActionGroup =
        DefaultActionGroup(SecondarySort.entries.map(::SelectSortAction))

    private inner class SelectSortAction(private val sort: SecondarySort) : ToggleAction(sort.displayName), DumbAware {
        override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

        override fun isSelected(e: AnActionEvent): Boolean = viewState.secondarySort == sort

        override fun setSelected(e: AnActionEvent, state: Boolean) {
            if (viewState.secondarySort == sort) return
            viewState.secondarySort = sort
            service.requestSort()
        }
    }
}

internal class ReshuffleAction(
    private val viewState: TodoVViewState,
    private val service: TodoListService,
) : DumbAwareAction("Reshuffle", "Make a new random order", null) {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        e.presentation.putClientProperty(ActionUtil.SHOW_TEXT_IN_TOOLBAR, true)
        e.presentation.isEnabledAndVisible = viewState.secondarySort == SecondarySort.RANDOM
    }

    override fun actionPerformed(e: AnActionEvent) {
        viewState.reshuffle()
        service.requestSort()
    }
}

/** Shows or hides a hideable column. [onChange] applies the new visibility to the table. */
internal class ToggleColumnAction(
    private val column: TodoVColumn,
    private val viewState: TodoVViewState,
    private val onChange: () -> Unit,
) : ToggleAction(column.menuName), DumbAware {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun isSelected(e: AnActionEvent): Boolean = viewState.isVisible(column)

    override fun setSelected(e: AnActionEvent, state: Boolean) {
        viewState.setVisible(column, state)
        onChange()
    }
}

/** Selects the [TimeFormat] of the Last change column. [onChange] repaints the table. */
internal class SelectTimeFormatAction(
    private val format: TimeFormat,
    private val viewState: TodoVViewState,
    private val onChange: () -> Unit,
) : ToggleAction(format.displayName), DumbAware {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun isSelected(e: AnActionEvent): Boolean = viewState.timeFormat == format

    override fun setSelected(e: AnActionEvent, state: Boolean) {
        viewState.timeFormat = format
        onChange()
    }
}

/** Column toggles and the time format, for the header menu and the Columns submenus. */
internal fun columnActions(viewState: TodoVViewState, onColumnsChange: () -> Unit, onFormatChange: () -> Unit): DefaultActionGroup =
    DefaultActionGroup("Columns", true).apply {
        templatePresentation.icon = AllIcons.Actions.Show
        TodoVColumn.entries.filter { it.hideable }.forEach { add(ToggleColumnAction(it, viewState, onColumnsChange)) }
        addSeparator("Last Change Format")
        TimeFormat.entries.forEach { add(SelectTimeFormatAction(it, viewState, onFormatChange)) }
    }

internal class OpenTodoVSettingsAction(private val project: Project) :
    DumbAwareAction("Settings", "Open Settings > Tools > TODO V", AllIcons.General.Settings) {
    override fun actionPerformed(e: AnActionEvent) {
        ShowSettingsUtil.getInstance().showSettingsDialog(project, TodoVConfigurable::class.java)
    }
}

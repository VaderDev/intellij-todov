package todov.ui

import com.intellij.ide.util.scopeChooser.ScopeChooserCombo
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.Separator
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.ex.ToolWindowManagerListener
import com.intellij.psi.search.ProjectScope
import com.intellij.ui.Cell
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.TableSpeedSearch
import com.intellij.ui.table.JBTable
import com.intellij.util.PairFunction
import com.intellij.util.ui.JBUI
import todov.core.ProjectFilesScope
import todov.model.TodoEntry
import todov.settings.TodoVSettings
import todov.vcs.EditTimeService
import java.awt.BorderLayout
import java.awt.event.ActionEvent
import java.awt.event.ItemEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import javax.swing.AbstractAction
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.KeyStroke
import javax.swing.ListSelectionModel

/** Content of the TODO V tool window: a toolbar and the table of TODO items. */
class TodoVPanel(private val project: Project, private val toolWindow: ToolWindow) :
    SimpleToolWindowPanel(true, true), Disposable {
    private val service = TodoListService.getInstance(project)
    private val viewState = TodoVViewState.getInstance(project)
    private val model = TodoVColumn.createModel()
    private val table = JBTable(model)
    private val scopeCombo = ScopeChooserCombo()

    init {
        Disposer.register(this, scopeCombo)
        setUpTable()
        toolbar = createToolbar()
        setContent(ScrollPaneFactory.createScrollPane(table))

        service.addListener(object : TodoListService.Listener {
            override fun snapshotChanged(snapshot: TodoListService.Snapshot) = show(snapshot)
            override fun editTimesChanged() = table.repaint()
        }, this)
        project.messageBus.connect(this).subscribe(ToolWindowManagerListener.TOPIC, object : ToolWindowManagerListener {
            override fun stateChanged(toolWindowManager: ToolWindowManager) = updateVisibility()
            override fun toolWindowShown(shownToolWindow: ToolWindow) = updateVisibility()
        })
        show(service.snapshot)
        setUpScopeCombo()
        updateVisibility()
    }

    override fun dispose() {
        service.setVisible(false)
    }

    private fun setUpTable() {
        TodoVCellRenderer.install(table, project, EditTimeService.getInstance(project))
        table.setShowGrid(false)
        table.tableHeader.reorderingAllowed = false
        table.selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
        columnOf(TodoVColumn.TEXT).preferredWidth = JBUI.scale(TEXT_WIDTH)
        columnOf(TodoVColumn.LOCATION).preferredWidth = JBUI.scale(LOCATION_WIDTH)
        columnOf(TodoVColumn.LAST_CHANGE).preferredWidth = JBUI.scale(LAST_CHANGE_WIDTH)
        updatePrioColumnWidth()

        TableSpeedSearch.installOn(table, PairFunction<Any?, Cell, String?> { value, cell ->
            if (cell.column == TodoVColumn.TEXT.ordinal) (value as? TodoEntry)?.text else null
        })
        object : DoubleClickListener() {
            override fun onDoubleClick(event: MouseEvent): Boolean {
                openSelected()
                return true
            }
        }.installOn(table)
        table.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), OPEN_ACTION_KEY)
        table.actionMap.put(OPEN_ACTION_KEY, object : AbstractAction() {
            override fun actionPerformed(event: ActionEvent) = openSelected()
        })
    }

    private fun createToolbar(): JComponent {
        val group = DefaultActionGroup(
            RefreshTodoVAction(service),
            Separator.create(),
            SecondarySortAction(viewState, service),
            ReshuffleAction(viewState, service),
            Separator.create(),
            OpenTodoVSettingsAction(project),
        )
        val actionToolbar = ActionManager.getInstance().createActionToolbar(TOOLBAR_PLACE, group, true)
        actionToolbar.targetComponent = this
        return JPanel(BorderLayout()).apply {
            border = JBUI.Borders.emptyLeft(SCOPE_COMBO_INSET)
            add(scopeCombo, BorderLayout.WEST)
            add(actionToolbar.component, BorderLayout.CENTER)
        }
    }

    private fun setUpScopeCombo() {
        // The combo fills its list asynchronously and fires a SELECTED event for the preselected scope when done.
        scopeCombo.comboBox.addItemListener { event ->
            if (event.stateChange != ItemEvent.SELECTED) return@addItemListener
            val scope = scopeCombo.selectedScope ?: return@addItemListener
            val scopeName = scopeCombo.selectedScopeName
            viewState.scopeName = scopeName
            service.setScope(if (scopeName == ProjectScope.getProjectFilesScopeName()) ProjectFilesScope(project) else scope)
        }
        val preselect = viewState.scopeName ?: ProjectScope.getProjectFilesScopeName()
        scopeCombo.init(project, false, true, preselect, null)
    }

    private fun updateVisibility() {
        service.setVisible(toolWindow.isVisible)
    }

    private fun show(snapshot: TodoListService.Snapshot) {
        val selectedKey = selectedEntry()?.stableKey
        model.items = snapshot.entries
        val row = if (selectedKey == null) -1 else snapshot.entries.indexOfFirst { it.stableKey == selectedKey }
        if (row >= 0) table.selectionModel.setSelectionInterval(row, row)
        table.setPaintBusy(snapshot.collecting)
        table.emptyText.text = if (snapshot.collecting) "Searching for TODO items..." else "No TODO items in this scope"
        updatePrioColumnWidth()
    }

    /** Fixed width that fits the badge and the longest marker label. */
    private fun updatePrioColumnWidth() {
        val metrics = table.getFontMetrics(table.font)
        val textWidth = TodoVSettings.getInstance().markers.maxOf { metrics.stringWidth(it.label) }
        val width = MarkerBadgeIcon.of(0).iconWidth + textWidth + JBUI.scale(PRIO_PADDING)
        columnOf(TodoVColumn.PRIO).apply {
            minWidth = width
            maxWidth = width
            preferredWidth = width
            resizable = false
        }
    }

    private fun columnOf(column: TodoVColumn) = table.columnModel.getColumn(column.ordinal)

    private fun selectedEntry(): TodoEntry? {
        val row = table.selectedRow
        return if (row in 0 until model.rowCount) model.getItem(row) else null
    }

    private fun openSelected() {
        val entry = selectedEntry() ?: return
        if (!entry.file.isValid) return
        OpenFileDescriptor(project, entry.file, entry.offset).navigate(true)
    }

    companion object {
        private const val TOOLBAR_PLACE = "TodoV.Toolbar"
        private const val OPEN_ACTION_KEY = "todov.openSelected"
        private const val SCOPE_COMBO_INSET = 4
        private const val TEXT_WIDTH = 600
        private const val LOCATION_WIDTH = 200
        private const val LAST_CHANGE_WIDTH = 140

        /** Space for the icon-text gap and the cell insets of the Prio column. */
        private const val PRIO_PADDING = 16
    }
}

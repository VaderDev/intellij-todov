package todov.ui

import com.intellij.ide.util.scopeChooser.ScopeChooserCombo
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataSink
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.Separator
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.ex.ToolWindowManagerListener
import com.intellij.psi.search.ProjectScope
import com.intellij.ui.AutoScrollToSourceHandler
import com.intellij.ui.Cell
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.JBColor
import com.intellij.ui.PopupHandler
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.TableSpeedSearch
import com.intellij.ui.table.JBTable
import com.intellij.util.PairFunction
import com.intellij.util.ui.JBUI
import todov.core.MarkerCounts
import todov.core.ProjectFilesScope
import todov.model.TodoEntry
import todov.settings.TodoVSettings
import todov.settings.TodoVSettingsListener
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.event.ActionEvent
import java.awt.event.ItemEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.AbstractAction
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.KeyStroke
import javax.swing.ListSelectionModel
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.table.TableCellRenderer

/**
 * Content of the TODO V tool window: the table of TODO items. The list actions sit in the title bar.
 * A bar on the left holds the view toggles and, below them, the entry count per marker.
 */
class TodoVPanel(private val project: Project, private val toolWindow: ToolWindow) :
    SimpleToolWindowPanel(false, true), Disposable {
    private val service = TodoListService.getInstance(project)
    private val viewState = TodoVViewState.getInstance(project)
    private val model = TodoVColumn.createModel()
    private val table = JBTable(model)

    /** Every column, also the hidden ones. The table column model holds only the visible ones. */
    private val tableColumns = TodoVColumn.entries.associateWith { table.columnModel.getColumn(it.ordinal) }
    private val scopeCombo = ScopeChooserCombo()

    private val singleClickNavigation = object : AutoScrollToSourceHandler() {
        override fun isAutoScrollMode(): Boolean = viewState.singleClickNavigation

        override fun setAutoScrollMode(state: Boolean) {
            viewState.singleClickNavigation = state
        }

        override val actionName: String get() = "Navigate with Single Click"

        override val actionDescription: String get() = "Open the item in the editor on a single click or a keyboard selection"
    }

    private val countBar = MarkerCountBar(::setMarkerFilter)

    private var markerFilter = MarkerFilter.ALL

    /** Keeps relative times such as "5 minutes ago" current while nothing else repaints the table. */
    private val repaintTimer = Timer(RELATIVE_TIME_REPAINT_MILLIS) { table.repaint() }

    init {
        Disposer.register(this, scopeCombo)
        Disposer.register(this) { repaintTimer.stop() }
        repaintTimer.start()
        setUpTable()
        setUpTitleActions()
        setUpSideBar()
        setContent(ScrollPaneFactory.createScrollPane(table))

        service.addListener(::show, this)
        ApplicationManager.getApplication().messageBus.connect(this).subscribe(TodoVSettings.TOPIC, object : TodoVSettingsListener {
            override fun prioAppearanceChanged() {
                updatePrioColumnWidth()
                table.repaint()
            }
        })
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
        // The model never changes its columns. Hidden columns must stay out of the column model.
        table.autoCreateColumnsFromModel = false
        TodoVCellRenderer.install(tableColumns, project, { service.snapshot.lineChange(it) }, viewState)
        table.setShowGrid(false)
        table.tableHeader.reorderingAllowed = false
        table.selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
        tableColumns.forEach { (column, tableColumn) ->
            if (column.preferredWidth > 0) tableColumn.preferredWidth = JBUI.scale(column.preferredWidth)
        }
        installPrioHeaderRenderer()
        updatePrioColumnWidth()
        updateColumnVisibility()
        PopupHandler.installPopupMenu(table.tableHeader, createColumnActions(), HEADER_POPUP_PLACE)
        installContextMenu()
        singleClickNavigation.install(table)

        TableSpeedSearch.installOn(table, PairFunction<Any?, Cell, String?> { value, cell ->
            if (table.convertColumnIndexToModel(cell.column) == TodoVColumn.TEXT.ordinal) (value as? TodoEntry)?.text else null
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

    private fun createColumnActions() = columnActions(viewState, ::onColumnsChange, table::repaint)

    private fun onColumnsChange() {
        updateColumnVisibility()
        // A shown blame column can need last changes that the list does not have yet.
        service.requestSort()
    }

    private fun installContextMenu() {
        // Swing selects a row on a left click only. The menu acts on the selection, so a right click selects too.
        // This listener runs before the popup handler, because Swing calls mouse listeners in the order they were added.
        table.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(event: MouseEvent) {
                if (!SwingUtilities.isRightMouseButton(event)) return
                val row = table.rowAtPoint(event.point)
                if (row >= 0) table.selectionModel.setSelectionInterval(row, row)
            }
        })
        val viewActions = listOf(
            ShowOnlyMarkerAction(::setMarkerFilter),
            ShowAllMarkersAction({ markerFilter.isActive }, ::setMarkerFilter),
            Separator.create(),
            createColumnActions(),
            Separator.create(),
            RefreshTodoVAction(service),
        )
        PopupHandler.installPopupMenu(table, entryContextActions(viewActions), CONTEXT_POPUP_PLACE)
    }

    override fun uiDataSnapshot(sink: DataSink) {
        super.uiDataSnapshot(sink)
        val entry = selectedEntry() ?: return
        sink.set(TODO_ENTRY, entry)
        if (!entry.file.isValid) return
        sink.set(CommonDataKeys.VIRTUAL_FILE, entry.file)
        sink.set(CommonDataKeys.VIRTUAL_FILE_ARRAY, arrayOf(entry.file))
        sink.set(CommonDataKeys.NAVIGATABLE, OpenFileDescriptor(project, entry.file, entry.offset))
    }

    /**
     * Puts the actions in the title bar, so the list gets the whole content area.
     * Title actions, not tab actions: tab actions do not show for a tool window with one unnamed content.
     * Title actions hide until hover unless "Always show tool window header icons" is on in Advanced Settings.
     */
    private fun setUpTitleActions() {
        toolWindow.setTitleActions(
            listOf(
                ScopeComboAction(scopeCombo),
                RefreshTodoVAction(service),
                Separator.create(),
                SecondarySortAction(viewState, service),
                ReshuffleAction(viewState, service),
                Separator.create(),
                OpenTodoVSettingsAction(project),
            ),
        )
    }

    private fun setUpSideBar() {
        val actions = DefaultActionGroup(singleClickNavigation.createToggleAction(), createColumnActions())
        val toolbar = ActionManager.getInstance().createActionToolbar(SIDE_TOOLBAR_PLACE, actions, false)
        toolbar.targetComponent = table
        // The panel draws no line next to its toolbar in the new UI, so the bar draws its own.
        setToolbar(JPanel(BorderLayout()).apply {
            border = JBUI.Borders.customLineRight(JBColor.border())
            // A wide count, such as 1000, widens the bar. The toolbar puts its buttons at its left edge, so it gets
            // its preferred width in a centering panel instead of the whole bar width.
            val buttons = JPanel(FlowLayout(FlowLayout.CENTER, 0, 0)).apply {
                border = JBUI.Borders.customLineBottom(JBColor.border())
                add(toolbar.component)
            }
            add(buttons, BorderLayout.NORTH)
            add(countBar, BorderLayout.CENTER)
        })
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

    private fun setMarkerFilter(filter: MarkerFilter) {
        markerFilter = filter
        show(service.snapshot)
    }

    private fun show(snapshot: TodoListService.Snapshot) {
        val counts = MarkerCounts.of(snapshot.entries)
        // A filter marker can have no items left, for example after the last one was done. It then only hides items.
        if (!snapshot.collecting) markerFilter = markerFilter.retain(counts.map { it.markerKey })
        val filter = markerFilter
        val entries = if (filter.isActive) snapshot.entries.filter { filter.accepts(it.markerKey) } else snapshot.entries

        val selectedKey = selectedEntry()?.stableKey
        // Setting equal items would still reset the table and make it flicker.
        if (model.items != entries) model.items = entries
        table.repaint()
        val row = if (selectedKey == null) -1 else entries.indexOfFirst { it.stableKey == selectedKey }
        if (row >= 0) table.selectionModel.setSelectionInterval(row, row)
        table.setPaintBusy(snapshot.collecting)
        table.emptyText.text = when {
            snapshot.collecting -> "Searching for TODO items..."
            snapshot.failure != null -> "The search failed: ${snapshot.failure}"
            filter.isActive -> "No TODO items of the filter markers"
            else -> "No TODO items in this scope"
        }
        if (!snapshot.collecting && snapshot.failure != null) {
            table.emptyText.appendSecondaryText("Details are in Help | Show Log", SimpleTextAttributes.GRAYED_ATTRIBUTES, null)
        }
        countBar.font = TodoVCellRenderer.prioFont(table)
        countBar.setCounts(counts)
        countBar.filter = filter
        tableColumns.getValue(TodoVColumn.PRIO).headerValue = if (filter.keys.size > 1) entries.size.toString() else ""
        table.tableHeader.repaint()
        updatePrioColumnWidth()
    }

    /** The Prio header is centered over the labels. */
    private fun installPrioHeaderRenderer() {
        // JBTableHeader's renderer sets the alignment on each call, so the shared label does not stay centered.
        tableColumns.getValue(TodoVColumn.PRIO).headerRenderer = TableCellRenderer { table, value, selected, focused, row, column ->
            table.tableHeader.defaultRenderer.getTableCellRendererComponent(table, value, selected, focused, row, column)
                .apply { (this as? JLabel)?.horizontalAlignment = SwingConstants.CENTER }
        }
    }

    /** Fits the widest label and the header text. */
    private fun updatePrioColumnWidth() {
        val settings = TodoVSettings.getInstance()
        val prioColumn = tableColumns.getValue(TodoVColumn.PRIO)
        val viewIndex = table.convertColumnIndexToView(TodoVColumn.PRIO.ordinal)
        val header = prioColumn.headerRenderer.getTableCellRendererComponent(table, prioColumn.headerValue, false, false, -1, viewIndex)
        val width = maxOf(TodoVCellRenderer.prioWidth(table, settings.markers, settings.prioStyle), header.preferredSize.width)
        prioColumn.apply {
            minWidth = width
            maxWidth = width
            preferredWidth = width
            resizable = false
        }
    }

    private fun updateColumnVisibility() {
        val columnModel = table.columnModel
        tableColumns.values.forEach(columnModel::removeColumn)
        TodoVColumn.entries.filter(viewState::isVisible).forEach { columnModel.addColumn(tableColumns.getValue(it)) }
    }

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
        private const val OPEN_ACTION_KEY = "todov.openSelected"
        private const val HEADER_POPUP_PLACE = "TodoVHeaderPopup"
        private const val CONTEXT_POPUP_PLACE = "TodoVPopup"
        private const val SIDE_TOOLBAR_PLACE = "TodoVSideToolbar"
        private const val RELATIVE_TIME_REPAINT_MILLIS = 60_000
    }
}

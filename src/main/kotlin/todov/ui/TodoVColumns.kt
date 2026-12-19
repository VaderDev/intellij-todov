package todov.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.ui.ColoredTableCellRenderer
import com.intellij.ui.SimpleTextAttributes
import com.intellij.util.text.DateFormatUtil
import com.intellij.util.ui.ColumnInfo
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.ListTableModel
import todov.model.LineEditTime
import todov.model.MarkerSpec
import todov.model.TodoEntry
import todov.vcs.EditTimeService
import javax.swing.JTable

/** Cell texts of the TODO V table. */
object CellText {
    const val UNCOMMITTED = "Uncommitted"
    const val LOADING = "..."

    fun prio(marker: MarkerSpec?): String = marker?.label.orEmpty()

    /** [line] is 0-based. The text shows it 1-based. */
    fun location(fileName: String, line: Int): String = "$fileName:${line + 1}"

    fun lastChange(time: LineEditTime, formatDateTime: (Long) -> String): String = when (time) {
        is LineEditTime.Committed -> formatDateTime(time.epochMillis)
        LineEditTime.Uncommitted -> UNCOMMITTED
        LineEditTime.Loading -> LOADING
        LineEditTime.Unavailable -> ""
    }
}

/**
 * Columns of the TODO V table. Each column value is the [TodoEntry]; the renderers pick what they show.
 * [tooltip] is the header tooltip, or null for none.
 */
enum class TodoVColumn(val title: String, val tooltip: String? = null) {
    // No header text on purpose: the column is only as wide as the badge and the widest label.
    PRIO("", "Prio"),
    TEXT("Text"),
    LOCATION("Location"),
    LAST_CHANGE("Last change");

    companion object {
        /**
         * The column values are entries, not texts, on purpose: speed search and other cell walkers then do not
         * ask [EditTimeService] for the edit time of every row.
         */
        fun createModel(): ListTableModel<TodoEntry> {
            val columns = entries.map { column ->
                object : ColumnInfo<TodoEntry, TodoEntry>(column.title) {
                    override fun valueOf(item: TodoEntry): TodoEntry = item

                    override fun getTooltipText(): String? = column.tooltip
                }
            }
            return ListTableModel<TodoEntry>(*columns.toTypedArray()).apply { isSortable = false }
        }
    }
}

/** Renders one [TodoVColumn]. */
class TodoVCellRenderer(
    private val project: Project,
    private val column: TodoVColumn,
    private val editTimes: EditTimeService,
) : ColoredTableCellRenderer() {
    override fun customizeCellRenderer(table: JTable, value: Any?, selected: Boolean, hasFocus: Boolean, row: Int, col: Int) {
        val entry = value as? TodoEntry ?: return
        when (column) {
            TodoVColumn.PRIO -> {
                val marker = entry.marker ?: return
                icon = MarkerBadgeIcon.of(marker.color)
                iconTextGap = JBUI.scale(ICON_TEXT_GAP)
                append(CellText.prio(marker))
            }
            TodoVColumn.TEXT -> append(entry.text)
            TodoVColumn.LOCATION -> {
                append(CellText.location(entry.file.name, entry.line))
                toolTipText = relativePath(entry)
            }
            TodoVColumn.LAST_CHANGE -> {
                val time = editTimes.get(entry)
                val attributes = if (time is LineEditTime.Committed) {
                    SimpleTextAttributes.REGULAR_ATTRIBUTES
                } else {
                    SimpleTextAttributes.GRAYED_ATTRIBUTES
                }
                append(CellText.lastChange(time, DateFormatUtil::formatDateTime), attributes)
            }
        }
    }

    private fun relativePath(entry: TodoEntry): String {
        val projectDir = project.guessProjectDir()
        return projectDir?.let { VfsUtilCore.getRelativePath(entry.file, it) } ?: entry.file.presentableUrl
    }

    companion object {
        private const val ICON_TEXT_GAP = 4

        fun install(table: JTable, project: Project, editTimes: EditTimeService) {
            TodoVColumn.entries.forEach { column ->
                table.columnModel.getColumn(column.ordinal).cellRenderer = TodoVCellRenderer(project, column, editTimes)
            }
        }
    }
}

package todov.ui

import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.ui.ColorUtil
import com.intellij.ui.ColoredTableCellRenderer
import com.intellij.ui.JBColor
import com.intellij.ui.SimpleTextAttributes
import com.intellij.util.text.DateFormatUtil
import com.intellij.util.ui.ColumnInfo
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.ListTableModel
import com.intellij.util.ui.UIUtil
import todov.model.LineChange
import todov.model.MarkerSpec
import todov.model.PrioStyle
import todov.model.TodoEntry
import todov.settings.TodoVSettings
import todov.vcs.LineChangeService
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import javax.swing.JTable
import javax.swing.SwingConstants

/** Cell texts of the TODO V table. */
object CellText {
    const val UNCOMMITTED = "Uncommitted"
    const val LOADING = "..."

    fun prio(marker: MarkerSpec?): String = marker?.label.orEmpty()

    const val ELLIPSIS = "\u2026"

    /** [line] is 0-based. The text shows it 1-based. */
    fun location(path: String, line: Int): String = "$path:${line + 1}"

    /**
     * Cuts the start of [text] until it fits [maxWidth], with [ELLIPSIS] in front: `src/core/a.cpp:3` -> `…/core/a.cpp:3`.
     * Cuts before a path separator while one is left, then inside the last segment.
     */
    fun fitStart(text: String, maxWidth: Int, width: (String) -> Int): String {
        if (width(text) <= maxWidth) return text
        val lastSeparator = text.indexOfLast(::isSeparator)
        for (start in 1 until text.length) {
            if (start <= lastSeparator && !isSeparator(text[start])) continue
            val candidate = ELLIPSIS + text.substring(start)
            if (width(candidate) <= maxWidth) return candidate
        }
        return ELLIPSIS
    }

    /** Relative paths use "/", but a file outside the project shows a Windows path with "\". */
    private fun isSeparator(c: Char): Boolean = c == '/' || c == '\\'

    fun lastChange(time: LineChange, formatDateTime: (Long) -> String): String = when (time) {
        is LineChange.Committed -> formatDateTime(time.epochMillis)
        LineChange.Uncommitted -> UNCOMMITTED
        LineChange.Loading -> LOADING
        LineChange.Unavailable -> ""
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
         * ask [LineChangeService] for the last change of every row.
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
    private val lineChanges: LineChangeService,
) : ColoredTableCellRenderer() {
    /** Start color of the Prio gradient for the cell being painted. null paints the plain background. */
    private var gradientTint: Color? = null

    override fun customizeCellRenderer(table: JTable, value: Any?, selected: Boolean, hasFocus: Boolean, row: Int, col: Int) {
        gradientTint = null
        val entry = value as? TodoEntry ?: return
        when (column) {
            TodoVColumn.PRIO -> customizePrio(table, entry.marker ?: return)
            TodoVColumn.TEXT -> append(entry.text)
            TodoVColumn.LOCATION -> {
                val location = CellText.location(relativePath(entry), entry.line)
                val available = table.columnModel.getColumn(col).width - insets.left - insets.right - ipad.left - ipad.right
                append(CellText.fitStart(location, available, getFontMetrics(font)::stringWidth))
                toolTipText = location
            }
            TodoVColumn.LAST_CHANGE -> {
                val time = lineChanges.get(entry)
                val attributes = if (time is LineChange.Committed) {
                    SimpleTextAttributes.REGULAR_ATTRIBUTES
                } else {
                    SimpleTextAttributes.GRAYED_ATTRIBUTES
                }
                append(CellText.lastChange(time, DateFormatUtil::formatDateTime), attributes)
            }
        }
    }

    private fun customizePrio(table: JTable, marker: MarkerSpec) {
        font = prioFont(table)
        // A badge stays at the left edge, so the badges line up and only the labels center.
        setTextAlign(SwingConstants.CENTER)
        val color = labelColor(marker)
        val label = CellText.prio(marker)
        val settings = TodoVSettings.getInstance()
        when (settings.prioStyle) {
            PrioStyle.GRADIENT -> {
                gradientTint = ColorUtil.withAlpha(color, settings.gradientOpacity / PERCENT)
                append(label, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
            }
            PrioStyle.TEXT -> append(label, SimpleTextAttributes(SimpleTextAttributes.STYLE_BOLD, color))
            PrioStyle.BADGE -> {
                icon = MarkerBadgeIcon(color)
                iconTextGap = JBUI.scale(ICON_TEXT_GAP)
                append(label, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
            }
        }
    }

    override fun paintBackground(g: Graphics2D, x: Int, width: Int, height: Int) {
        super.paintBackground(g, x, width, height)
        val tint = gradientTint ?: return
        val g2 = g.create() as Graphics2D
        try {
            g2.paint = GradientPaint(x.toFloat(), 0f, tint, (x + width).toFloat(), 0f, ColorUtil.withAlpha(tint, 0.0))
            g2.fillRect(x, 0, width, height)
        } finally {
            g2.dispose()
        }
    }

    private fun relativePath(entry: TodoEntry): String {
        val projectDir = project.guessProjectDir()
        return projectDir?.let { VfsUtilCore.getRelativePath(entry.file, it) } ?: entry.file.presentableUrl
    }

    companion object {
        private const val ICON_TEXT_GAP = 4

        private const val PERCENT = 100.0

        /** Space for the cell insets of the Prio column. */
        private const val PRIO_PADDING = 12

        fun install(table: JTable, project: Project, lineChanges: LineChangeService) {
            TodoVColumn.entries.forEach { column ->
                table.columnModel.getColumn(column.ordinal).cellRenderer = TodoVCellRenderer(project, column, lineChanges)
            }
        }

        /** Bold editor font at the table font size. */
        fun prioFont(table: JTable): Font =
            UIUtil.getFontWithFallback(EditorColorsManager.getInstance().globalScheme.editorFontName, Font.BOLD, table.font.size)

        /** Width of the Prio column that fits the longest label of [markers] in [style]. */
        fun prioWidth(table: JTable, markers: List<MarkerSpec>, style: PrioStyle): Int {
            val metrics = table.getFontMetrics(prioFont(table))
            val textWidth = markers.maxOf { metrics.stringWidth(it.label) }
            val badgeWidth = if (style == PrioStyle.BADGE) MarkerBadgeIcon(Color.GRAY).iconWidth + JBUI.scale(ICON_TEXT_GAP) else 0
            return textWidth + badgeWidth + JBUI.scale(PRIO_PADDING)
        }

        /** Color of [marker] for the current theme. */
        fun labelColor(marker: MarkerSpec): JBColor = JBColor(marker.lightColor and RGB_MASK, marker.darkColor and RGB_MASK)

        private const val RGB_MASK = 0xFFFFFF
    }
}

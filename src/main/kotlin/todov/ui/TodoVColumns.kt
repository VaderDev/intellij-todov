package todov.ui

import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.fileTypes.FileTypeRegistry
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.util.text.HtmlBuilder
import com.intellij.openapi.util.text.HtmlChunk
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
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
import todov.model.TimeFormat
import todov.model.TodoEntry
import todov.settings.TodoVSettings
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import javax.swing.JTable
import javax.swing.SwingConstants
import javax.swing.table.TableColumn
import kotlin.math.roundToInt

/** Cell texts of the TODO V table. */
object CellText {
    const val UNCOMMITTED = "Uncommitted"
    const val LOADING = "..."
    const val ELLIPSIS = "\u2026"

    fun prio(marker: MarkerSpec?): String = marker?.label.orEmpty()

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

    /** [text] gives the text of a committed line. [uncommitted] is the text of a line in no commit. */
    fun fromCommit(change: LineChange, uncommitted: String = "", text: (LineChange.Committed) -> String): String = when (change) {
        is LineChange.Committed -> text(change)
        LineChange.Uncommitted -> uncommitted
        LineChange.Loading -> LOADING
        LineChange.Unavailable -> ""
    }

    const val SHORT_REVISION_LENGTH = 8

    /** Git hashes shorten to [SHORT_REVISION_LENGTH] characters. Shorter revision ids, such as SVN numbers, stay whole. */
    fun shortRevision(revision: String): String = revision.take(SHORT_REVISION_LENGTH)

    /** First non-blank line of [message]: `"Fix x\n\nDetails"` -> `"Fix x"`. */
    fun subject(message: String?): String = message?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }.orEmpty()

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR
    private const val WEEK = 7 * DAY
    private const val MONTH = 30 * DAY
    private const val YEAR = 365 * DAY

    /**
     * Age of [epochMillis] at [nowMillis]: "just now", "5 minutes ago", "3 weeks ago".
     * A time a year or more ago gives [formatDate] instead. A future time, from clock skew, gives "just now".
     */
    fun relativeTime(epochMillis: Long, nowMillis: Long, formatDate: (Long) -> String): String {
        val age = nowMillis - epochMillis
        return when {
            age >= YEAR -> formatDate(epochMillis)
            age >= MONTH -> ago(age / MONTH, "month")
            age >= WEEK -> ago(age / WEEK, "week")
            age >= DAY -> ago(age / DAY, "day")
            age >= HOUR -> ago(age / HOUR, "hour")
            age >= MINUTE -> ago(age / MINUTE, "minute")
            else -> "just now"
        }
    }

    private fun ago(count: Long, unit: String): String = if (count == 1L) "1 $unit ago" else "$count ${unit}s ago"
}

/**
 * Columns of the TODO V table. Each column value is the [TodoEntry]; the renderers pick what they show.
 * [tooltip] is the header tooltip, or null for none. [menuName] names the column in the column menu.
 * The user can hide a [hideable] column. [defaultVisible] applies until the user shows or hides a column.
 */
enum class TodoVColumn(
    val title: String,
    val tooltip: String? = null,
    val hideable: Boolean = true,
    val defaultVisible: Boolean = true,
    /** Preferred width before the IDE zoom. 0 for the Prio column, which gets the width of its widest label. */
    val preferredWidth: Int,
) {
    // No header title on purpose: the column is only as wide as the badge and the widest label.
    // A filter of several markers puts its item count in the header.
    PRIO("", "Prio", hideable = false, preferredWidth = 0),
    TEXT("Text", hideable = false, preferredWidth = 600),
    LOCATION("Location", preferredWidth = 200),
    LAST_CHANGE("Last change", preferredWidth = 140),
    AUTHOR("Author", "Author of the last change", defaultVisible = false, preferredWidth = 120),
    COMMIT("Commit", "Revision of the last change", defaultVisible = false, preferredWidth = 80),
    COMMIT_MESSAGE("Commit message", "Subject of the last change", defaultVisible = false, preferredWidth = 300);

    val menuName: String get() = title.ifEmpty { tooltip.orEmpty() }

    /** The column shows the last change, so a visible one needs blame. */
    val usesBlame: Boolean get() = this == LAST_CHANGE || this == AUTHOR || this == COMMIT || this == COMMIT_MESSAGE

    companion object {
        /** The column values are entries, not texts, on purpose: the renderers pick what they show. */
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

/** Path of [file] relative to the project directory, or the full path for a file outside it. */
internal fun relativePath(project: Project, file: VirtualFile): String =
    project.guessProjectDir()?.let { VfsUtilCore.getRelativePath(file, it) } ?: file.presentableUrl

/** Renders one [TodoVColumn]. [lineChange] gives the last change of an entry. */
class TodoVCellRenderer(
    private val project: Project,
    private val column: TodoVColumn,
    private val lineChange: (TodoEntry) -> LineChange,
    private val viewState: TodoVViewState,
) : ColoredTableCellRenderer() {
    /** Start color of the Prio gradient for the cell being painted. null paints the plain background. */
    private var gradientTint: Color? = null

    /** Length of the Prio gradient as a fraction of the cell width. */
    private var gradientLength = 1.0

    override fun customizeCellRenderer(table: JTable, value: Any?, selected: Boolean, hasFocus: Boolean, row: Int, col: Int) {
        gradientTint = null
        val entry = value as? TodoEntry ?: return
        when (column) {
            TodoVColumn.PRIO -> customizePrio(table, entry.marker ?: return)
            TodoVColumn.TEXT -> append(entry.text)
            TodoVColumn.LOCATION -> {
                icon = FileTypeRegistry.getInstance().getFileTypeByFileName(entry.file.nameSequence).icon
                val location = CellText.location(relativePath(project, entry.file), entry.line)
                val available = table.columnModel.getColumn(col).width - insets.left - insets.right - ipad.left - ipad.right -
                    (icon?.iconWidth ?: 0) - iconTextGap
                append(CellText.fitStart(location, available, getFontMetrics(font)::stringWidth))
                toolTipText = location
            }
            TodoVColumn.LAST_CHANGE -> appendCommitText(entry) { formatTime(it.epochMillis) }
            TodoVColumn.AUTHOR -> appendCommitText(entry) { viewState.authorFormat.format(it.author) }
            TodoVColumn.COMMIT -> appendCommitText(entry) { CellText.shortRevision(it.revision) }
            TodoVColumn.COMMIT_MESSAGE -> appendCommitText(entry) { CellText.subject(it.message) }
        }
    }

    /**
     * Appends the blame text of [entry] that [text] gives. Lines without a commit get a grayed state text in the
     * Last change column only. A committed line gets a tooltip that describes its commit.
     */
    private fun appendCommitText(entry: TodoEntry, text: (LineChange.Committed) -> String) {
        val change = lineChange(entry)
        val uncommitted = if (column == TodoVColumn.LAST_CHANGE) CellText.UNCOMMITTED else ""
        if (change is LineChange.Committed) {
            append(text(change))
            toolTipText = commitTooltip(change)
        } else {
            append(CellText.fromCommit(change, uncommitted, text), SimpleTextAttributes.GRAYED_ATTRIBUTES)
        }
    }

    private fun formatTime(epochMillis: Long): String = when (viewState.timeFormat) {
        TimeFormat.RELATIVE -> CellText.relativeTime(epochMillis, System.currentTimeMillis(), DateFormatUtil::formatDate)
        TimeFormat.ABSOLUTE -> DateFormatUtil.formatDateTime(epochMillis)
    }

    private fun commitTooltip(change: LineChange.Committed): String {
        val html = HtmlBuilder()
            .append(HtmlChunk.text(CellText.shortRevision(change.revision)).bold())
            .append(" ")
            .append(listOf(change.author.nameAndEmail, DateFormatUtil.formatDateTime(change.epochMillis)).filter { it.isNotEmpty() }.joinToString(", "))
        val message = change.message?.trim().orEmpty()
        if (message.isNotEmpty()) html.br().br().appendWithSeparators(HtmlChunk.br(), message.lines().map(HtmlChunk::text))
        return html.wrapWithHtmlBody().toString()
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
                gradientLength = settings.gradientSize / PERCENT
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
        val length = (width * gradientLength).toFloat()
        // A zero length would give GradientPaint two equal points.
        if (length < 1f) return
        val g2 = g.create() as Graphics2D
        try {
            g2.paint = GradientPaint(x.toFloat(), 0f, tint, x + length, 0f, ColorUtil.withAlpha(tint, 0.0))
            g2.fillRect(x, 0, length.roundToInt(), height)
        } finally {
            g2.dispose()
        }
    }

    companion object {
        private const val ICON_TEXT_GAP = 4

        private const val PERCENT = 100.0

        /** Space for the cell insets of the Prio column. */
        private const val PRIO_PADDING = 12

        fun install(columns: Map<TodoVColumn, TableColumn>, project: Project, lineChange: (TodoEntry) -> LineChange, viewState: TodoVViewState) {
            columns.forEach { (column, tableColumn) ->
                tableColumn.cellRenderer = TodoVCellRenderer(project, column, lineChange, viewState)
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

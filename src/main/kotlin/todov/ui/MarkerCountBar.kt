package todov.ui

import com.intellij.ide.ui.UISettings
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.util.text.HtmlBuilder
import com.intellij.openapi.util.text.HtmlChunk
import com.intellij.ui.ColorUtil
import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import todov.core.MarkerCount
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JComponent
import javax.swing.SwingUtilities
import javax.swing.ToolTipManager

/**
 * Vertical strip with the number of entries per marker in the marker colors, and the total under a line.
 * The numbers are centered, so they line up with the toolbar buttons above them.
 * When the counts do not fit, an ellipsis takes the place of the last count that fits.
 * A click on a count shows only its marker, or all markers when it is the only filter marker. Ctrl+click (Cmd+click
 * on macOS) adds or removes the marker. Shift+click shows the markers from the last clicked one to the clicked one,
 * Ctrl+Shift+click adds them. A click on the total shows all markers.
 */
internal class MarkerCountBar(private val onFilterChange: (MarkerFilter) -> Unit) : JComponent() {
    private var counts: List<MarkerCount> = emptyList()
    private var total = 0

    var filter: MarkerFilter = MarkerFilter.ALL
        set(value) {
            field = value
            repaint()
        }

    private class Layout(
        val rowHeight: Int,
        /** Top of the first row. */
        val top: Int,
        val visibleCounts: List<MarkerCount>,
        val hiddenCounts: List<MarkerCount>,
        val lineY: Int,
        val totalTop: Int,
    ) {
        fun rowTop(row: Int): Int = top + row * rowHeight

        /** Row at [y]: a count index, [visibleCounts].size for the ellipsis, or -1. */
        fun rowAt(y: Int): Int = if (y < top) -1 else (y - top) / rowHeight
    }

    init {
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        ToolTipManager.sharedInstance().registerComponent(this)
        addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(event: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(event)) onClick(event)
            }
        })
    }

    fun setCounts(counts: List<MarkerCount>) {
        if (counts == this.counts) return
        this.counts = counts
        total = counts.sumOf { it.count }
        revalidate()
        repaint()
    }

    override fun getPreferredSize(): Dimension {
        val metrics = getFontMetrics(font)
        val texts = counts.map { it.count.toString() } + total.toString() + ELLIPSIS
        val width = texts.maxOf(metrics::stringWidth) + 2 * JBUI.scale(SIDE_PADDING) + insets.left + insets.right
        return Dimension(width, 0)
    }

    override fun getMinimumSize(): Dimension = preferredSize

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        try {
            UISettings.setupAntialiasing(g2)
            g2.font = font
            val layout = computeLayout()
            layout.visibleCounts.forEachIndexed { row, count ->
                val top = layout.rowTop(row)
                if (count.markerKey in filter.keys) {
                    g2.color = JBUI.CurrentTheme.ActionButton.pressedBackground()
                    val inset = JBUI.scale(FILTER_INSET)
                    g2.fillRoundRect(inset, top, width - insets.right - 2 * inset, layout.rowHeight, JBUI.scale(ARC), JBUI.scale(ARC))
                }
                drawCentered(g2, count.count.toString(), top, layout.rowHeight, colorOf(count))
            }
            if (layout.hiddenCounts.isNotEmpty()) {
                drawCentered(g2, ELLIPSIS, layout.rowTop(layout.visibleCounts.size), layout.rowHeight, UIUtil.getContextHelpForeground())
            }
            g2.color = JBColor.border()
            val padding = JBUI.scale(SIDE_PADDING)
            g2.drawLine(insets.left + padding, layout.lineY, width - insets.right - padding, layout.lineY)
            drawCentered(g2, total.toString(), layout.totalTop, layout.rowHeight, UIUtil.getLabelForeground())
        } finally {
            g2.dispose()
        }
    }

    override fun getToolTipText(event: MouseEvent): String? {
        val layout = computeLayout()
        if (event.y >= layout.lineY) return tooltip(listOf("Total: ${items(total)}"), listOf("Click to show all markers"))
        val row = layout.rowAt(event.y)
        return when {
            row in layout.visibleCounts.indices -> tooltip(listOf(describe(layout.visibleCounts[row])), FILTER_HINTS)
            row == layout.visibleCounts.size && layout.hiddenCounts.isNotEmpty() -> tooltip(layout.hiddenCounts.map(::describe), emptyList())
            else -> null
        }
    }

    /** [lines] in the label color, then [hints] in the context help color. */
    private fun tooltip(lines: List<String>, hints: List<String>): String {
        val hintColor = ColorUtil.toHex(UIUtil.getContextHelpForeground())
        val chunks = lines.map(HtmlChunk::text) + hints.map { HtmlChunk.text(it).wrapWith(HtmlChunk.font(hintColor)) }
        return HtmlBuilder().appendWithSeparators(HtmlChunk.br(), chunks).wrapWithHtmlBody().toString()
    }

    private fun onClick(event: MouseEvent) {
        val layout = computeLayout()
        if (event.y >= layout.lineY) {
            onFilterChange(MarkerFilter.ALL)
            return
        }
        val key = layout.visibleCounts.getOrNull(layout.rowAt(event.y))?.markerKey ?: return
        val add = if (SystemInfo.isMac) event.isMetaDown else event.isControlDown
        onFilterChange(when {
            event.isShiftDown -> filter.range(key, counts.map { it.markerKey }, add)
            add -> filter.toggle(key)
            else -> filter.only(key)
        })
    }

    private fun computeLayout(): Layout {
        val metrics = getFontMetrics(font)
        val rowHeight = metrics.height + JBUI.scale(ROW_GAP)
        val top = insets.top + JBUI.scale(TOP_PADDING)
        val lineGap = JBUI.scale(LINE_GAP)
        val totalBlock = 2 * lineGap + 1 + rowHeight
        val capacity = (height - insets.bottom - top - totalBlock) / rowHeight
        val visible = visibleCountRows(counts.size, capacity)
        val rowsHeight = if (visible < counts.size) (visible + 1) * rowHeight else visible * rowHeight
        val lineY = top + rowsHeight + lineGap
        return Layout(rowHeight, top, counts.take(visible), counts.drop(visible), lineY, lineY + 1 + lineGap)
    }

    private fun drawCentered(g: Graphics2D, text: String, top: Int, rowHeight: Int, color: Color) {
        val metrics = g.fontMetrics
        g.color = color
        val x = insets.left + (width - insets.left - insets.right - metrics.stringWidth(text)) / 2
        g.drawString(text, x, top + (rowHeight - metrics.height) / 2 + metrics.ascent)
    }

    private fun colorOf(count: MarkerCount): Color =
        count.marker?.let(TodoVCellRenderer::labelColor) ?: UIUtil.getContextHelpForeground()

    private fun describe(count: MarkerCount): String = "${count.marker?.label ?: "No marker"}: ${items(count.count)}"

    private fun items(count: Int): String = if (count == 1) "1 item" else "$count items"

    companion object {
        private const val ELLIPSIS = "\u2026"
        private val ADD_KEY = if (SystemInfo.isMac) "Cmd" else "Ctrl"
        private val FILTER_HINTS = listOf(
            "Click to show only this marker",
            "$ADD_KEY+click to add or remove it",
            "Shift+click to show the range from the last clicked marker",
            "$ADD_KEY+Shift+click to add that range",
        )
        private const val SIDE_PADDING = 6
        private const val TOP_PADDING = 4
        private const val ROW_GAP = 2
        private const val LINE_GAP = 3
        private const val FILTER_INSET = 2
        private const val ARC = 6

        /**
         * Number of count rows that fit [capacity] rows. When [countRows] do not all fit, the ellipsis takes one row:
         * `visibleCountRows(5, 3) -> 2`.
         */
        fun visibleCountRows(countRows: Int, capacity: Int): Int = when {
            countRows <= capacity -> countRows
            capacity <= 1 -> 0
            else -> capacity - 1
        }
    }
}

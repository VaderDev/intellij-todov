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
 * When the counts do not fit, the total stays at the bottom and covers the last counts, as a cell covers the overflow
 * of the cell before it. The tooltip of the total lists the covered counts.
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
        /** Top of the total block: the gap, the line and the total. The block covers the counts under it. */
        val coverTop: Int,
        val lineY: Int,
        val totalTop: Int,
    ) {
        fun rowTop(row: Int): Int = top + row * rowHeight

        /** Row at [y], or -1 above the first row. A row index past the counts means no count. */
        fun rowAt(y: Int): Int = if (y < top) -1 else (y - top) / rowHeight

        /** The total block covers the row, completely or in part. */
        fun isCovered(row: Int): Boolean = rowTop(row) + rowHeight > coverTop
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
        val texts = counts.map { it.count.toString() } + total.toString()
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
            paintCounts(g2.create(0, 0, width, layout.coverTop) as Graphics2D, layout)
            g2.color = JBColor.border()
            val padding = JBUI.scale(SIDE_PADDING)
            g2.drawLine(insets.left + padding, layout.lineY, width - insets.right - padding, layout.lineY)
            drawCentered(g2, total.toString(), layout.totalTop, layout.rowHeight, UIUtil.getLabelForeground())
        } finally {
            g2.dispose()
        }
    }

    /** Paints the counts into [g], which clips them at the total block. Disposes [g]. */
    private fun paintCounts(g: Graphics2D, layout: Layout) {
        try {
            counts.forEachIndexed { row, count ->
                val top = layout.rowTop(row)
                if (top >= layout.coverTop) return
                if (count.markerKey in filter.keys) {
                    g.color = JBUI.CurrentTheme.ActionButton.pressedBackground()
                    val inset = JBUI.scale(FILTER_INSET)
                    g.fillRoundRect(inset, top, width - insets.right - 2 * inset, layout.rowHeight, JBUI.scale(ARC), JBUI.scale(ARC))
                }
                drawCentered(g, count.count.toString(), top, layout.rowHeight, colorOf(count))
            }
        } finally {
            g.dispose()
        }
    }

    override fun getToolTipText(event: MouseEvent): String? {
        val layout = computeLayout()
        if (event.y >= layout.coverTop) {
            val covered = counts.filterIndexed { row, _ -> layout.isCovered(row) }.map(::describe)
            return tooltip(listOf("Total: ${items(total)}") + covered, listOf("Click to show all markers"))
        }
        val count = counts.getOrNull(layout.rowAt(event.y)) ?: return null
        return tooltip(listOf(describe(count)), FILTER_HINTS)
    }

    /** [lines] in the label color, then [hints] in the context help color. */
    private fun tooltip(lines: List<String>, hints: List<String>): String {
        val hintColor = ColorUtil.toHex(UIUtil.getContextHelpForeground())
        val chunks = lines.map(HtmlChunk::text) + hints.map { HtmlChunk.text(it).wrapWith(HtmlChunk.font(hintColor)) }
        return HtmlBuilder().appendWithSeparators(HtmlChunk.br(), chunks).wrapWithHtmlBody().toString()
    }

    private fun onClick(event: MouseEvent) {
        val layout = computeLayout()
        if (event.y >= layout.coverTop) {
            onFilterChange(MarkerFilter.ALL)
            return
        }
        val key = counts.getOrNull(layout.rowAt(event.y))?.markerKey ?: return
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
        val coverTop = minOf(top + counts.size * rowHeight, height - insets.bottom - totalBlock)
        val lineY = coverTop + lineGap
        return Layout(rowHeight, top, coverTop, lineY, lineY + 1 + lineGap)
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
    }
}

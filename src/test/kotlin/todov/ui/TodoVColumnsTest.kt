package todov.ui

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import todov.model.MarkerSpec
import todov.model.TodoEntry
import java.awt.Color
import java.awt.image.BufferedImage

class TodoVColumnsTest : BasePlatformTestCase() {
    fun testModelHasOneColumnPerTodoVColumn() {
        val model = TodoVColumn.createModel()
        assertEquals(listOf("", "Text", "Location", "Last change"), (0 until model.columnCount).map(model::getColumnName))
        assertEquals(listOf("Prio", null, null, null), model.columnInfos.map { it.tooltipText })
        assertFalse(model.isSortable)
    }

    fun testCellValuesAreTheEntries() {
        val file = myFixture.addFileToProject("a.cpp", "// TODO P1 fix\n// FIXME later\n").virtualFile
        val p1 = MarkerSpec.defaults().first { it.label == "P1" }
        val entries = listOf(
            TodoEntry(file, 0, 3, 4, p1, "fix"),
            TodoEntry(file, 1, 18, TodoEntry.UNMATCHED, null, "FIXME later"),
        )
        val model = TodoVColumn.createModel()
        model.items = entries

        assertEquals(2, model.rowCount)
        for (row in entries.indices) {
            for (column in TodoVColumn.entries) {
                assertSame(entries[row], model.getValueAt(row, column.ordinal))
            }
        }
        assertEquals("a.cpp:2", CellText.location(file.name, entries[1].line))
    }

    fun testBadgePaintsMarkerColor() {
        val icon = MarkerBadgeIcon(Color(0xE53935))
        assertTrue(icon.iconWidth > 0)
        assertEquals(icon.iconWidth, icon.iconHeight)

        val image = BufferedImage(icon.iconWidth, icon.iconHeight, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        icon.paintIcon(null, g, 0, 0)
        g.dispose()
        val center = Color(image.getRGB(icon.iconWidth / 2, icon.iconHeight / 2), true)
        assertEquals(Color(0xE53935), Color(center.rgb and 0xFFFFFF))
    }
}

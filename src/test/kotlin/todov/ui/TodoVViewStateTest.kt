package todov.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodoVViewStateTest {
    private fun visible(state: TodoVViewState) = TodoVColumn.entries.filter(state::isVisible)

    @Test
    fun defaultsShowTheDefaultVisibleColumns() {
        assertEquals(TodoVColumn.entries.filter { it.defaultVisible }, visible(TodoVViewState()))
    }

    @Test
    fun setVisibleKeepsTheOtherColumns() {
        val state = TodoVViewState()
        state.setVisible(TodoVColumn.AUTHOR, true)
        state.setVisible(TodoVColumn.LOCATION, false)
        assertEquals(
            listOf(TodoVColumn.PRIO, TodoVColumn.TEXT, TodoVColumn.LAST_CHANGE, TodoVColumn.AUTHOR),
            visible(state),
        )
    }

    @Test
    fun fixedColumnsCannotBeHidden() {
        val state = TodoVViewState()
        state.setVisible(TodoVColumn.TEXT, false)
        assertTrue(state.isVisible(TodoVColumn.TEXT))
        assertNull(state.state.visibleColumns)
    }
}

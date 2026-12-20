package todov.ui

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import todov.model.AuthorFormat
import todov.model.SecondarySort
import todov.model.TimeFormat
import kotlin.random.Random

/** Per-project choices of the TODO V tool window. */
@Service(Service.Level.PROJECT)
@State(name = "TodoVViewState", storages = [Storage(StoragePathMacros.WORKSPACE_FILE)])
class TodoVViewState : SimplePersistentStateComponent<TodoVViewState.State>(State()) {
    class State : BaseState() {
        /** Display name of the selected scope, as the scope chooser shows it. null selects "Project Files". */
        var scopeName by string()
        var secondarySort by enum(SecondarySort.EDIT_TIME_NEWEST)
        var shuffleSeed by property(0L)

        /** Names of the visible hideable columns, comma-separated. null shows [TodoVColumn.defaultVisible] columns. */
        var visibleColumns by string()
        var timeFormat by enum(TimeFormat.RELATIVE)
        var authorFormat by enum(AuthorFormat.NAME)

        /** A single click or a keyboard selection opens the entry in the editor, without focus. */
        var singleClickNavigation by property(true)
    }

    var scopeName: String?
        get() = state.scopeName
        set(value) {
            state.scopeName = value
        }

    var secondarySort: SecondarySort
        get() = state.secondarySort
        set(value) {
            state.secondarySort = value
        }

    val shuffleSeed: Long get() = state.shuffleSeed

    var timeFormat: TimeFormat
        get() = state.timeFormat
        set(value) {
            state.timeFormat = value
        }

    var authorFormat: AuthorFormat
        get() = state.authorFormat
        set(value) {
            state.authorFormat = value
        }

    var singleClickNavigation: Boolean
        get() = state.singleClickNavigation
        set(value) {
            state.singleClickNavigation = value
        }

    /** A visible column or the secondary sort shows the last change, so the list needs blame. */
    val needsLineChanges: Boolean
        get() = secondarySort.usesLastChange || TodoVColumn.entries.any { it.usesBlame && isVisible(it) }

    fun isVisible(column: TodoVColumn): Boolean {
        if (!column.hideable) return true
        val names = state.visibleColumns ?: return column.defaultVisible
        return column.name in names.split(COLUMN_SEPARATOR)
    }

    fun setVisible(column: TodoVColumn, visible: Boolean) {
        if (!column.hideable) return
        val shown = TodoVColumn.entries.filter { it.hideable && if (it == column) visible else isVisible(it) }
        state.visibleColumns = shown.joinToString(COLUMN_SEPARATOR) { it.name }
    }

    fun reshuffle() {
        state.shuffleSeed = Random.nextLong()
    }

    companion object {
        private const val COLUMN_SEPARATOR = ","

        fun getInstance(project: Project): TodoVViewState = project.service()
    }
}

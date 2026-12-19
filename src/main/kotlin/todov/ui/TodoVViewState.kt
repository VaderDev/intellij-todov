package todov.ui

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import todov.model.SecondarySort
import kotlin.random.Random

/** Per-project choices of the TODO V tool window. */
@Service(Service.Level.PROJECT)
@State(name = "TodoVViewState", storages = [Storage(StoragePathMacros.WORKSPACE_FILE)])
class TodoVViewState : SimplePersistentStateComponent<TodoVViewState.State>(State()) {
    class State : BaseState() {
        /** Display name of the selected scope, as the scope chooser shows it. null selects "Project Files". */
        var scopeName by string()
        var secondarySort by enum(SecondarySort.FILE_LINE)
        var shuffleSeed by property(0L)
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

    fun reshuffle() {
        state.shuffleSeed = Random.nextLong()
    }

    companion object {
        fun getInstance(project: Project): TodoVViewState = project.service()
    }
}

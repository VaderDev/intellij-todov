package todov.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.util.messages.Topic
import todov.model.MarkerSpec

/** Application-wide marker order. Publishes [TOPIC] after a change. */
@Service(Service.Level.APP)
@State(name = "TodoVSettings", storages = [Storage("todov.xml")])
class TodoVSettings : PersistentStateComponent<TodoVSettings.State> {
    class State {
        var markers: MutableList<MarkerSpec> = MarkerSpec.defaults().toMutableList()
    }

    private var state = State()

    val markers: List<MarkerSpec> get() = state.markers

    override fun getState(): State = state

    override fun loadState(state: State) {
        this.state = state
    }

    companion object {
        @Topic.AppLevel
        val TOPIC: Topic<TodoVSettingsListener> = Topic.create("TODO V settings", TodoVSettingsListener::class.java)

        fun getInstance(): TodoVSettings = service()
    }
}

fun interface TodoVSettingsListener {
    fun markersChanged()
}

package todov.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.util.messages.Topic
import todov.model.MarkerKind
import todov.model.MarkerSpec

/** Application-wide marker order. Publishes [TOPIC] after a change. */
@Service(Service.Level.APP)
@State(name = "TodoVSettings", storages = [Storage("todov.xml")])
class TodoVSettings : PersistentStateComponent<TodoVSettings.State> {
    class State {
        var markers: MutableList<MarkerSpec> = MarkerSpec.defaults().toMutableList()
    }

    private var state = State()

    /**
     * Copy of the marker order. It always holds exactly one CONFLICT marker.
     * The setter stores a normalized copy and publishes [TOPIC] when the order changes.
     */
    var markers: List<MarkerSpec>
        get() = state.markers.map { it.copy() }
        set(value) {
            replaceMarkers(value)
        }

    override fun getState(): State = state

    override fun loadState(state: State) {
        replaceMarkers(state.markers)
    }

    private fun replaceMarkers(value: List<MarkerSpec>) {
        val normalized = normalize(value)
        if (normalized == state.markers) return
        state = State().apply { markers = normalized.toMutableList() }
        ApplicationManager.getApplication().messageBus.syncPublisher(TOPIC).markersChanged()
    }

    companion object {
        @Topic.AppLevel
        val TOPIC: Topic<TodoVSettingsListener> = Topic.create("TODO V settings", TodoVSettingsListener::class.java)

        fun getInstance(): TodoVSettings = service()

        /**
         * Returns copies of [markers] with exactly one CONFLICT marker.
         * An empty list gives [MarkerSpec.defaults]. A missing CONFLICT marker goes on top. Later duplicates are dropped.
         */
        fun normalize(markers: List<MarkerSpec>): List<MarkerSpec> {
            if (markers.isEmpty()) return MarkerSpec.defaults()
            val result = mutableListOf<MarkerSpec>()
            var hasConflict = false
            for (marker in markers) {
                if (marker.kind == MarkerKind.CONFLICT) {
                    if (hasConflict) continue
                    hasConflict = true
                    result += marker.copy(pattern = "")
                } else {
                    result += marker.copy()
                }
            }
            if (!hasConflict) result.add(0, MarkerSpec.defaults().first { it.kind == MarkerKind.CONFLICT })
            return result
        }
    }
}

fun interface TodoVSettingsListener {
    fun markersChanged()
}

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
import todov.model.PrioStyle
import kotlin.reflect.KMutableProperty0

/** Application-wide marker order and Prio appearance. Publishes [TOPIC] after a change. */
@Service(Service.Level.APP)
@State(name = "TodoVSettings", storages = [Storage("todov.xml")])
class TodoVSettings : PersistentStateComponent<TodoVSettings.State> {
    class State {
        var markers: MutableList<MarkerSpec> = MarkerSpec.defaults().toMutableList()
        var prioStyle: PrioStyle = PrioStyle.TEXT

        /** Opacity of the marker color at the start of the Prio gradient, in percent. */
        var gradientOpacity: Int = DEFAULT_GRADIENT_OPACITY

        /** Length of the Prio gradient, in percent of the Prio column width. */
        var gradientSize: Int = DEFAULT_GRADIENT_SIZE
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

    var prioStyle: PrioStyle
        get() = state.prioStyle
        set(value) = setAppearance(state::prioStyle, value)

    /** In percent. The setter clamps it to 0..[MAX_PERCENT]. */
    var gradientOpacity: Int
        get() = state.gradientOpacity
        set(value) = setAppearance(state::gradientOpacity, value.coerceIn(0, MAX_PERCENT))

    /** In percent of the Prio column width. The setter clamps it to 0..[MAX_PERCENT]. */
    var gradientSize: Int
        get() = state.gradientSize
        set(value) = setAppearance(state::gradientSize, value.coerceIn(0, MAX_PERCENT))

    override fun getState(): State = state

    override fun loadState(state: State) {
        replaceMarkers(state.markers)
        prioStyle = state.prioStyle
        gradientOpacity = state.gradientOpacity
        gradientSize = state.gradientSize
    }

    private fun <T> setAppearance(property: KMutableProperty0<T>, value: T) {
        if (property.get() == value) return
        property.set(value)
        publisher().prioAppearanceChanged()
    }

    private fun replaceMarkers(value: List<MarkerSpec>) {
        val normalized = normalize(value)
        if (normalized == state.markers) return
        state.markers = normalized.toMutableList()
        publisher().markersChanged()
    }

    private fun publisher(): TodoVSettingsListener = ApplicationManager.getApplication().messageBus.syncPublisher(TOPIC)

    companion object {
        @Topic.AppLevel
        val TOPIC: Topic<TodoVSettingsListener> = Topic.create("TODO V settings", TodoVSettingsListener::class.java)

        fun getInstance(): TodoVSettings = service()

        const val DEFAULT_GRADIENT_OPACITY: Int = 50
        const val DEFAULT_GRADIENT_SIZE: Int = 100
        const val MAX_PERCENT: Int = 100

        /** Color of a marker without a stored color and without a default marker of the same kind and pattern. */
        private const val FALLBACK_COLOR = 0x808080

        /**
         * Returns copies of [markers] with exactly one CONFLICT marker and no unset color.
         * An empty list gives [MarkerSpec.defaults]. A missing CONFLICT marker goes on top. Later duplicates are dropped.
         * An unset color comes from the default marker with the same kind and pattern, else from the other color.
         */
        fun normalize(markers: List<MarkerSpec>): List<MarkerSpec> {
            if (markers.isEmpty()) return MarkerSpec.defaults()
            val defaults = MarkerSpec.defaults()
            val result = mutableListOf<MarkerSpec>()
            var hasConflict = false
            for (marker in markers) {
                if (marker.kind == MarkerKind.CONFLICT) {
                    if (hasConflict) continue
                    hasConflict = true
                    result += withColors(marker.copy(pattern = ""), defaults)
                } else {
                    result += withColors(marker.copy(), defaults)
                }
            }
            if (!hasConflict) result.add(0, defaults.first { it.kind == MarkerKind.CONFLICT })
            return result
        }

        private fun withColors(marker: MarkerSpec, defaults: List<MarkerSpec>): MarkerSpec {
            if (marker.lightColor != MarkerSpec.UNSET_COLOR && marker.darkColor != MarkerSpec.UNSET_COLOR) return marker
            val default = defaults.firstOrNull { it.kind == marker.kind && it.pattern == marker.pattern }
            fun fill(own: Int, fromDefault: Int?, other: Int): Int = when {
                own != MarkerSpec.UNSET_COLOR -> own
                fromDefault != null -> fromDefault
                other != MarkerSpec.UNSET_COLOR -> other
                else -> FALLBACK_COLOR
            }
            return marker.copy(
                lightColor = fill(marker.lightColor, default?.lightColor, marker.darkColor),
                darkColor = fill(marker.darkColor, default?.darkColor, marker.lightColor),
            )
        }
    }
}

interface TodoVSettingsListener {
    fun markersChanged() {}

    /** The Prio style, the gradient opacity or the gradient size changed. */
    fun prioAppearanceChanged() {}
}

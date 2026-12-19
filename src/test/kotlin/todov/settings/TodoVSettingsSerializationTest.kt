package todov.settings

import com.intellij.util.xmlb.SkipDefaultsSerializationFilter
import com.intellij.util.xmlb.XmlSerializer
import org.junit.Assert.assertEquals
import org.junit.Test
import todov.model.MarkerKind
import todov.model.MarkerSpec

class TodoVSettingsSerializationTest {
    /** Serializes as the component store does: values equal to a fresh State are skipped. */
    private fun roundTrip(state: TodoVSettings.State): TodoVSettings.State =
        XmlSerializer.deserialize(XmlSerializer.serialize(state, SkipDefaultsSerializationFilter()), TodoVSettings.State::class.java)

    @Test
    fun `custom marker order survives the XML round trip`() {
        val markers = mutableListOf(
            MarkerSpec(MarkerKind.TODO_PATTERN, "!!!", "!", 0xE53935),
            MarkerSpec(MarkerKind.CONFLICT, "", "C", 0x123456),
            MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P1", "P1", 0),
        )
        val state = TodoVSettings.State().apply { this.markers = markers.map { it.copy() }.toMutableList() }
        assertEquals(markers, roundTrip(state).markers)
    }

    @Test
    fun `default marker order survives the XML round trip`() {
        assertEquals(MarkerSpec.defaults(), roundTrip(TodoVSettings.State()).markers)
    }

    @Test
    fun `normalize gives defaults for an empty list`() {
        assertEquals(MarkerSpec.defaults(), TodoVSettings.normalize(emptyList()))
    }

    @Test
    fun `normalize keeps exactly one conflict marker`() {
        val bang = MarkerSpec(MarkerKind.TODO_PATTERN, "!!!", "!", 1)
        val conflict = MarkerSpec(MarkerKind.CONFLICT, "", "X", 2)
        val defaultConflict = MarkerSpec.defaults().first { it.kind == MarkerKind.CONFLICT }

        assertEquals(listOf(defaultConflict, bang), TodoVSettings.normalize(listOf(bang)))
        assertEquals(listOf(bang, conflict), TodoVSettings.normalize(listOf(bang, conflict, conflict.copy(label = "Y"))))
        assertEquals(listOf(conflict), TodoVSettings.normalize(listOf(conflict.copy(pattern = "stray"))))
    }

    @Test
    fun `normalize returns copies`() {
        val bang = MarkerSpec(MarkerKind.TODO_PATTERN, "!!!", "!", 1)
        TodoVSettings.normalize(listOf(bang))[1].label = "changed"
        assertEquals("!", bang.label)
    }
}

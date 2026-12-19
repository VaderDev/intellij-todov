package todov.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import todov.model.MarkerKind
import todov.model.MarkerSpec

class TodoVSettingsTest : BasePlatformTestCase() {
    private val settings get() = TodoVSettings.getInstance()
    private var notifications = 0

    override fun setUp() {
        super.setUp()
        settings.markers = MarkerSpec.defaults()
        ApplicationManager.getApplication().messageBus.connect(testRootDisposable)
            .subscribe(TodoVSettings.TOPIC, TodoVSettingsListener { notifications++ })
    }

    override fun tearDown() {
        try {
            settings.markers = MarkerSpec.defaults()
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    fun `test setter normalizes, publishes once per change and returns copies`() {
        val bang = MarkerSpec(MarkerKind.TODO_PATTERN, "!!!", "!", 1)
        settings.markers = listOf(bang)
        assertEquals(1, notifications)
        assertEquals(MarkerKind.CONFLICT, settings.markers.first().kind)

        settings.markers = settings.markers
        assertEquals(1, notifications)

        settings.markers[1].label = "changed"
        assertEquals("!", settings.markers[1].label)
    }

    fun `test load state normalizes and publishes`() {
        settings.loadState(TodoVSettings.State().apply { markers = mutableListOf() })
        assertEquals(0, notifications)
        assertEquals(MarkerSpec.defaults(), settings.markers)

        val p1 = MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P1", "P1", 2)
        settings.loadState(TodoVSettings.State().apply { markers = mutableListOf(p1) })
        assertEquals(1, notifications)
        assertEquals(listOf(MarkerKind.CONFLICT, MarkerKind.TODO_PATTERN), settings.markers.map { it.kind })
    }
}

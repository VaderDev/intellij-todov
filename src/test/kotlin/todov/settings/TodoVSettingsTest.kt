package todov.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import todov.model.MarkerKind
import todov.model.MarkerSpec
import todov.model.PrioStyle

class TodoVSettingsTest : BasePlatformTestCase() {
    private val settings get() = TodoVSettings.getInstance()
    private var notifications = 0
    private var appearanceNotifications = 0

    override fun setUp() {
        super.setUp()
        settings.markers = MarkerSpec.defaults()
        settings.prioStyle = PrioStyle.TEXT
        settings.gradientOpacity = TodoVSettings.DEFAULT_GRADIENT_OPACITY
        settings.gradientSize = TodoVSettings.DEFAULT_GRADIENT_SIZE
        ApplicationManager.getApplication().messageBus.connect(testRootDisposable)
            .subscribe(TodoVSettings.TOPIC, object : TodoVSettingsListener {
                override fun markersChanged() {
                    notifications++
                }

                override fun prioAppearanceChanged() {
                    appearanceNotifications++
                }
            })
    }

    override fun tearDown() {
        try {
            settings.markers = MarkerSpec.defaults()
            settings.prioStyle = PrioStyle.TEXT
            settings.gradientOpacity = TodoVSettings.DEFAULT_GRADIENT_OPACITY
            settings.gradientSize = TodoVSettings.DEFAULT_GRADIENT_SIZE
        settings.gradientSize = TodoVSettings.DEFAULT_GRADIENT_SIZE
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    fun `test setter normalizes, publishes once per change and returns copies`() {
        val bang = MarkerSpec(MarkerKind.TODO_PATTERN, "!!!", "!", 1, 1)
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

        val p1 = MarkerSpec(MarkerKind.TODO_PATTERN, "TODO P1", "P1", 2, 2)
        settings.loadState(TodoVSettings.State().apply { markers = mutableListOf(p1) })
        assertEquals(1, notifications)
        assertEquals(listOf(MarkerKind.CONFLICT, MarkerKind.TODO_PATTERN), settings.markers.map { it.kind })
    }

    fun `test prio style survives a marker change and publishes its own event`() {
        settings.prioStyle = PrioStyle.GRADIENT
        settings.prioStyle = PrioStyle.GRADIENT
        assertEquals(1, appearanceNotifications)

        settings.markers = listOf(MarkerSpec(MarkerKind.TODO_PATTERN, "!!!", "!!!", 1, 1))
        assertEquals(PrioStyle.GRADIENT, settings.prioStyle)
        assertEquals(1, appearanceNotifications)

        settings.loadState(TodoVSettings.State().apply { prioStyle = PrioStyle.BADGE })
        assertEquals(PrioStyle.BADGE, settings.prioStyle)
    }

    fun `test gradient opacity clamps to percent and publishes once per change`() {
        settings.gradientOpacity = 150
        assertEquals(100, settings.gradientOpacity)
        settings.gradientOpacity = 100
        assertEquals(1, appearanceNotifications)
        settings.gradientOpacity = -5
        assertEquals(0, settings.gradientOpacity)
        assertEquals(2, appearanceNotifications)
    }

    fun `test gradient size clamps to percent, publishes once per change and loads`() {
        settings.gradientSize = 40
        settings.gradientSize = 40
        assertEquals(1, appearanceNotifications)
        settings.gradientSize = 250
        assertEquals(100, settings.gradientSize)

        settings.loadState(TodoVSettings.State().apply { gradientSize = 70 })
        assertEquals(70, settings.gradientSize)
    }

    fun `test defaults are fifty percent opacity and full size`() {
        val defaults = TodoVSettings.State()
        assertEquals(50, defaults.gradientOpacity)
        assertEquals(100, defaults.gradientSize)
    }
}

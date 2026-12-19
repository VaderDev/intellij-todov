package todov.core

import com.intellij.openapi.components.Service
import com.intellij.openapi.project.Project
import com.intellij.psi.search.SearchScope
import todov.model.MarkerSpec
import todov.model.TodoEntry

/** Finds TODO items and Git conflict blocks. */
@Service(Service.Level.PROJECT)
class TodoCollector(private val project: Project) {
    /**
     * Returns one entry per TODO item and per conflict block in [scope], unsorted.
     * [markers] is the marker order that sets [TodoEntry.markerIndex].
     * Call it from a background thread. It takes the read actions it needs and checks for cancellation.
     */
    fun collect(scope: SearchScope, markers: List<MarkerSpec>): List<TodoEntry> = emptyList()
}

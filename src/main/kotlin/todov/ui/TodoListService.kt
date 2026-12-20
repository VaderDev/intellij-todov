package todov.ui

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.ControlFlowException
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.waitForSmartMode
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.PsiTreeAnyChangeAbstractAdapter
import com.intellij.psi.search.IndexPatternProvider
import com.intellij.psi.search.SearchScope
import com.intellij.util.EventDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import todov.core.TodoCollector
import todov.core.TodoSorter
import todov.model.SecondarySort
import todov.model.TodoEntry
import todov.settings.TodoVSettings
import todov.settings.TodoVSettingsListener
import todov.vcs.LineChangeService
import java.beans.PropertyChangeListener
import java.util.EventListener

/**
 * Collects and sorts the TODO V list in the background and publishes it to the tool window.
 * Works only while the tool window is visible. Changes while it is hidden lead to one refresh when it shows again.
 */
@Service(Service.Level.PROJECT)
class TodoListService(private val project: Project, private val cs: CoroutineScope) : Disposable {
    data class Snapshot(
        /** Sorted list. */
        val entries: List<TodoEntry>,
        /** A collection runs or has not run yet. [entries] is the result of the previous one. */
        val collecting: Boolean,
        /** Message of the error that ended the last collection, or null when it succeeded. */
        val failure: String? = null,
    )

    interface Listener : EventListener {
        /** Called on the EDT. */
        fun snapshotChanged(snapshot: Snapshot)

        /** New blame results are available. Called on the EDT. */
        fun lineChangesChanged()
    }

    private val listeners = EventDispatcher.create(Listener::class.java)
    private val lineChanges = LineChangeService.getInstance(project)

    /** Guards the mutable fields below. */
    private val lock = Any()
    private var scope: SearchScope? = null
    private var visible = false
    private var collectStale = true
    private var sortStale = false
    private var collecting = true
    private var failure: String? = null
    private var collectJob: Job? = null
    private var debounceJob: Job? = null

    /** Unsorted result of the last finished collection. */
    @Volatile
    private var collected: List<TodoEntry> = emptyList()

    /** Last published state. */
    @Volatile
    var snapshot: Snapshot = Snapshot(emptyList(), collecting = true)
        private set

    /** Each increment asks for one sort. collectLatest drops a running sort when a newer request arrives. */
    private val sortRequests = MutableStateFlow(0L)

    init {
        cs.launch {
            sortRequests.collectLatest { request -> if (request > 0) sortAndPublish() }
        }

        val appConnection = ApplicationManager.getApplication().messageBus.connect(this)
        appConnection.subscribe(TodoVSettings.TOPIC, object : TodoVSettingsListener {
            override fun markersChanged() = requestCollect()
        })
        appConnection.subscribe(IndexPatternProvider.INDEX_PATTERNS_CHANGED, PropertyChangeListener { requestCollect() })
        project.messageBus.connect(this).subscribe(DumbService.DUMB_MODE, object : DumbService.DumbModeListener {
            override fun exitDumbMode() = requestCollect()
        })
        PsiManager.getInstance(project).addPsiTreeChangeListener(object : PsiTreeAnyChangeAbstractAdapter() {
            override fun onChange(file: PsiFile?) = scheduleCollect()
        }, this)
        lineChanges.addListener({ onLineChangesChanged() }, this)
    }

    fun addListener(listener: Listener, parentDisposable: Disposable) {
        listeners.addListener(listener, parentDisposable)
    }

    fun setVisible(visible: Boolean) {
        synchronized(lock) {
            this.visible = visible
            if (!visible) return
            if (collectStale) {
                startCollectLocked()
            } else if (sortStale) {
                sortStale = false
                sortRequests.value++
            }
        }
    }

    fun setScope(scope: SearchScope) {
        synchronized(lock) { this.scope = scope }
        requestCollect()
    }

    /** Collects again and drops all blame results. */
    fun refresh() {
        lineChanges.clear()
        requestCollect()
    }

    fun requestCollect() {
        synchronized(lock) {
            collectStale = true
            if (visible) startCollectLocked()
        }
    }

    /** Sorts the last collected entries again, for example after a change of the secondary sort. */
    fun requestSort() {
        synchronized(lock) {
            if (visible) sortRequests.value++ else sortStale = true
        }
    }

    override fun dispose() {}

    /** Collects about one second after the last of a burst of changes. */
    private fun scheduleCollect() {
        synchronized(lock) {
            if (!visible) {
                collectStale = true
                return
            }
            debounceJob?.cancel()
            debounceJob = cs.launch {
                delay(COLLECT_DEBOUNCE_MILLIS)
                requestCollect()
            }
        }
    }

    private fun startCollectLocked() {
        val scope = scope ?: return
        collectStale = false
        sortStale = false
        collecting = true
        debounceJob?.cancel()
        collectJob?.cancel()
        val job = cs.launch(start = CoroutineStart.LAZY) { collect(scope) }
        collectJob = job
        job.start()
    }

    /** An error ends the collection with the previous entries, and the list shows its message instead of an empty result. */
    private suspend fun collect(scope: SearchScope) {
        var failureMessage: String? = null
        try {
            publish(snapshot.entries)
            project.waitForSmartMode()
            val markers = TodoVSettings.getInstance().markers
            val entries = withContext(Dispatchers.Default) { project.service<TodoCollector>().collect(scope, markers) }
            collected = entries
            lineChanges.retainFiles(entries.mapTo(HashSet()) { it.file })
        } catch (e: Exception) {
            if (e is CancellationException || e is ControlFlowException) throw e
            LOG.warn("The TODO V search failed", e)
            failureMessage = e.message ?: e.javaClass.name
        } finally {
            val job = currentCoroutineContext().job
            synchronized(lock) {
                if (collectJob === job) {
                    collecting = false
                    failure = failureMessage
                    sortRequests.value++
                }
            }
        }
    }

    private suspend fun sortAndPublish() {
        val viewState = TodoVViewState.getInstance(project)
        val sorted = withContext(Dispatchers.Default) {
            TodoSorter.sort(
                collected,
                viewState.secondarySort,
                lineChanges::get,
                viewState.shuffleSeed,
                System.currentTimeMillis(),
            )
        }
        publish(sorted)
    }

    private suspend fun publish(entries: List<TodoEntry>) {
        val (collecting, failure) = synchronized(lock) { collecting to failure }
        withContext(Dispatchers.EDT) {
            snapshot = Snapshot(entries, collecting, failure)
            listeners.multicaster.snapshotChanged(snapshot)
        }
    }

    private fun onLineChangesChanged() {
        if (TodoVViewState.getInstance(project).secondarySort.usesLastChange) requestSort()
        cs.launch(Dispatchers.EDT) { listeners.multicaster.lineChangesChanged() }
    }

    companion object {
        private val LOG = logger<TodoListService>()
        private const val COLLECT_DEBOUNCE_MILLIS = 1000L

        fun getInstance(project: Project): TodoListService = project.service()
    }
}

val SecondarySort.usesLastChange: Boolean
    get() = this == SecondarySort.EDIT_TIME_NEWEST || this == SecondarySort.EDIT_TIME_OLDEST

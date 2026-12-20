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
import todov.model.LineChange
import todov.model.TodoEntry
import todov.settings.TodoVSettings
import todov.settings.TodoVSettingsListener
import todov.vcs.LineChangeService
import java.beans.PropertyChangeListener
import java.util.EventListener

/**
 * Collects and sorts the TODO V list in the background and publishes it to the tool window.
 * Works only while the tool window is visible. Changes while it is hidden lead to one refresh when it shows again.
 *
 * A snapshot holds the last changes of its entries, so the list and its blame columns change together.
 * Once a published list has last changes, the next one waits for the blame of all its files. So an edit changes the
 * list once, not row by row.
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
        /** Last change per entry. Empty when no column and no sort needs it. */
        val lineChanges: Map<TodoEntry, LineChange> = emptyMap(),
    ) {
        fun lineChange(entry: TodoEntry): LineChange = lineChanges[entry] ?: LineChange.Loading
    }

    fun interface Listener : EventListener {
        /** Called on the EDT. */
        fun snapshotChanged(snapshot: Snapshot)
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

    /** Sorts the last collected entries again, for example after a change of the secondary sort or the columns. */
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
            publish(snapshot.entries, snapshot.lineChanges)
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
        val entries = collected
        val needsLineChanges = viewState.needsLineChanges
        // The first list with last changes shows at once and fills in as blame results arrive.
        if (needsLineChanges && snapshot.lineChanges.isNotEmpty()) lineChanges.awaitCurrent(entries.mapTo(HashSet()) { it.file })
        val (sorted, changes) = withContext(Dispatchers.Default) {
            val changes = if (needsLineChanges) entries.associateWith(lineChanges::get) else emptyMap()
            val sorted = TodoSorter.sort(
                entries,
                viewState.secondarySort,
                { changes[it] ?: LineChange.Loading },
                viewState.shuffleSeed,
                System.currentTimeMillis(),
            )
            sorted to changes
        }
        publish(sorted, changes)
    }

    private suspend fun publish(entries: List<TodoEntry>, lineChanges: Map<TodoEntry, LineChange>) {
        val (collecting, failure) = synchronized(lock) { collecting to failure }
        withContext(Dispatchers.EDT) {
            snapshot = Snapshot(entries, collecting, failure, lineChanges)
            listeners.multicaster.snapshotChanged(snapshot)
        }
    }

    private fun onLineChangesChanged() {
        if (TodoVViewState.getInstance(project).needsLineChanges) requestSort()
    }

    companion object {
        private val LOG = logger<TodoListService>()
        private const val COLLECT_DEBOUNCE_MILLIS = 1000L

        fun getInstance(project: Project): TodoListService = project.service()
    }
}

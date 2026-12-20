package todov.vcs

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.readAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.ControlFlowException
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vcs.FileStatus
import com.intellij.openapi.vcs.ProjectLevelVcsManager
import com.intellij.openapi.vcs.VcsMappingListener
import com.intellij.openapi.vcs.changes.ChangeListListener
import com.intellij.openapi.vcs.changes.ChangeListManager
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.util.EventDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import todov.model.LineChange
import todov.model.TodoEntry
import java.util.EventListener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Last VCS change per TODO line, from blame. Blames a file in the background on the first request for one of its
 * lines and caches the result. A change of the file or of its VCS status makes the result stale: it stays available
 * until the next blame of the file replaces it. All methods are thread-safe.
 */
@Service(Service.Level.PROJECT)
class LineChangeService(private val project: Project, private val cs: CoroutineScope) : Disposable {
    fun interface Listener : EventListener {
        /** Blame results arrived or cached results became stale. Called on a background thread, in batches. */
        fun lineChangesChanged()
    }

    /** [stale]: the file or its VCS status changed after the blame. */
    private class CachedTimes(val times: FileLineChanges, val status: FileStatus, val stale: Boolean = false) {
        fun markedStale(): CachedTimes = if (stale) this else CachedTimes(times, status, stale = true)
    }

    private val cache = ConcurrentHashMap<VirtualFile, CachedTimes>()

    /** Blame jobs that run or wait for a permit. A job stores its result only while it is still in this map. */
    private val pending = ConcurrentHashMap<VirtualFile, Job>()
    private val blamePermits = Semaphore(MAX_PARALLEL_BLAMES)
    private val notifyScheduled = AtomicBoolean()
    private val listeners = EventDispatcher.create(Listener::class.java)

    init {
        EditorFactory.getInstance().eventMulticaster.addDocumentListener(object : DocumentListener {
            override fun documentChanged(event: DocumentEvent) {
                FileDocumentManager.getInstance().getFile(event.document)?.let(::invalidate)
            }
        }, this)
        val connection = project.messageBus.connect(this)
        connection.subscribe(VirtualFileManager.VFS_CHANGES, object : BulkFileListener {
            override fun after(events: List<VFileEvent>) {
                events.forEach { event -> event.file?.let(::invalidate) }
            }
        })
        connection.subscribe(ChangeListListener.TOPIC, object : ChangeListListener {
            override fun changeListUpdateDone() = markFilesWithNewStatus()
        })
        connection.subscribe(ProjectLevelVcsManager.VCS_CONFIGURATION_CHANGED, VcsMappingListener { clear() })
    }

    /**
     * Returns the cached value, also a stale one, or [LineChange.Loading].
     * Schedules blame for the file of [entry] when it has no current result.
     */
    fun get(entry: TodoEntry): LineChange {
        val cached = cache[entry.file]
        if (cached == null || cached.stale) schedule(entry.file)
        return cached?.times?.at(entry.line) ?: LineChange.Loading
    }

    /** Blames each of [files] that has no current result, and returns when all of them have one. */
    suspend fun awaitCurrent(files: Collection<VirtualFile>) {
        while (true) {
            // A change of a file cancels its blame job, so the loop schedules a new one.
            val jobs = files.mapNotNull { file -> if (cache[file]?.stale == false) null else schedule(file) }
            if (jobs.isEmpty()) return
            jobs.joinAll()
        }
    }

    /** Makes all results stale, for example on an explicit refresh. */
    fun clear() {
        cache.replaceAll { _, cached -> cached.markedStale() }
        cancelPending { true }
        scheduleNotify()
    }

    /** Drops the results and blame jobs of files that are not in [files]. */
    fun retainFiles(files: Set<VirtualFile>) {
        cache.keys.retainAll(files)
        cancelPending { it !in files }
    }

    fun addListener(listener: Listener, parentDisposable: Disposable) {
        listeners.addListener(listener, parentDisposable)
    }

    override fun dispose() {}

    /** A changed file needs a new blame. No notification: the TODO list collects again after a file change. */
    private fun invalidate(file: VirtualFile) {
        cache.computeIfPresent(file) { _, cached -> cached.markedStale() }
        pending.remove(file)?.cancel()
    }

    /** A commit, revert or `git add` changes the file status, and with it the blame of an unchanged text. */
    private fun markFilesWithNewStatus() {
        val changeListManager = ChangeListManager.getInstance(project)
        var changed = false
        cache.replaceAll { file, cached ->
            if (cached.stale || changeListManager.getStatus(file) == cached.status) {
                cached
            } else {
                changed = true
                cached.markedStale()
            }
        }
        if (changed) scheduleNotify()
    }

    private fun cancelPending(predicate: (VirtualFile) -> Boolean) {
        val iterator = pending.entries.iterator()
        while (iterator.hasNext()) {
            val (file, job) = iterator.next()
            if (predicate(file)) {
                iterator.remove()
                job.cancel()
            }
        }
    }

    private fun schedule(file: VirtualFile): Job =
        pending.computeIfAbsent(file) {
            cs.launch(start = CoroutineStart.LAZY) { blameAndStore(file) }
        }.also { it.start() }

    private suspend fun blameAndStore(file: VirtualFile) {
        val job = currentCoroutineContext().job
        val status = ChangeListManager.getInstance(project).getStatus(file)
        val times = try {
            blamePermits.withPermit { blame(file, status) }
        } catch (e: Exception) {
            if (e is ControlFlowException || e is CancellationException) throw e
            LOG.info("Blame failed for ${file.presentableUrl}", e)
            FileLineChanges.Uniform(LineChange.Unavailable)
        }
        if (pending.remove(file, job)) {
            cache[file] = CachedTimes(times, status)
            scheduleNotify()
        }
    }

    private suspend fun blame(file: VirtualFile, status: FileStatus): FileLineChanges {
        val vcs = readAction { if (file.isValid) ProjectLevelVcsManager.getInstance(project).getVcsFor(file) else null }
            ?: return FileLineChanges.Uniform(LineChange.Unavailable)
        when (status) {
            FileStatus.UNKNOWN, FileStatus.ADDED -> return FileLineChanges.Uniform(LineChange.Uncommitted)
            FileStatus.IGNORED -> return FileLineChanges.Uniform(LineChange.Unavailable)
        }
        val provider = vcs.annotationProvider ?: return FileLineChanges.Uniform(LineChange.Unavailable)
        val annotation = withContext(Dispatchers.IO) { provider.annotate(file) }
        try {
            val documentText = readAction { FileDocumentManager.getInstance().getDocument(file)?.immutableCharSequence }
                ?: return FileLineChanges.Uniform(LineChange.Unavailable)
            return FileLineChanges.fromAnnotation(documentText, annotation)
        } finally {
            annotation.close()
        }
    }

    private fun scheduleNotify() {
        if (!notifyScheduled.compareAndSet(false, true)) return
        cs.launch {
            delay(NOTIFY_BATCH_MILLIS)
            notifyScheduled.set(false)
            listeners.multicaster.lineChangesChanged()
        }
    }

    companion object {
        private val LOG = logger<LineChangeService>()
        private const val MAX_PARALLEL_BLAMES = 2

        /** Results that arrive within this time go out in one notification. */
        private const val NOTIFY_BATCH_MILLIS = 300L

        fun getInstance(project: Project): LineChangeService = project.service()
    }
}

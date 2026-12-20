package todov.core

import com.intellij.openapi.progress.Cancellation
import com.intellij.openapi.progress.EmptyProgressIndicator
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.util.Computable
import kotlinx.coroutines.ensureActive

/**
 * Runs [action] under a progress indicator that the current job cancels.
 * Use it inside a coroutine read action for a platform call that requires an indicator, because the read action
 * has only a job. A write action that cancels the read action then also cancels the indicator, and the read action
 * restarts. Without a current job, the indicator is never cancelled.
 *
 * The platform bridges `blockingContextToIndicator` and `coroutineToIndicator` do the same, but they are internal
 * or experimental API.
 */
fun <T> runUnderJobIndicator(action: () -> T): T {
    val job = Cancellation.currentJob()
    val indicator = EmptyProgressIndicator()
    val handle = job?.invokeOnCompletion { indicator.cancel() }
    try {
        return ProgressManager.getInstance().runProcess(Computable(action), indicator)
    } catch (e: ProcessCanceledException) {
        // A cancelled job cancelled the indicator. The coroutine machinery expects the CancellationException of the job.
        job?.ensureActive()
        throw e
    } finally {
        handle?.dispose()
    }
}

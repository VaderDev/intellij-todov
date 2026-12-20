package todov.core

import com.intellij.openapi.progress.EmptyProgressIndicator
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.util.Computable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job

/**
 * Runs the blocking [action] on the current thread under a progress indicator that the cancellation of the calling
 * coroutine cancels. Use it for a platform call that requires an indicator.
 * A read action in [action] must be non-blocking (`ReadAction.nonBlocking`), so that a write action can interrupt it.
 *
 * The platform bridges `coroutineToIndicator` and `blockingContextToIndicator` do the same, but they are deprecated or
 * internal API.
 */
suspend fun <T> runUnderJobIndicator(action: () -> T): T {
    val job = currentCoroutineContext().job
    val indicator = EmptyProgressIndicator()
    val handle = job.invokeOnCompletion { indicator.cancel() }
    try {
        return ProgressManager.getInstance().runProcess(Computable(action), indicator)
    } catch (e: ProcessCanceledException) {
        // A cancelled job cancelled the indicator. The coroutine machinery expects the CancellationException of the job.
        job.ensureActive()
        throw e
    } finally {
        handle.dispose()
    }
}

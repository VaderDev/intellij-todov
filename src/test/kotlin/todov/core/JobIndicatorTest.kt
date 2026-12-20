package todov.core

import com.intellij.openapi.progress.ProgressManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class JobIndicatorTest : BasePlatformTestCase() {
    fun testReadActionGetsAnIndicator() = runBlocking {
        val hasIndicator = withContext(Dispatchers.Default) {
            runUnderJobIndicator { ProgressManager.getInstance().progressIndicator != null }
        }
        assertTrue(hasIndicator)
    }

    fun testCancelledJobStopsTheAction() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Default) {
            runUnderJobIndicator {
                started.complete(Unit)
                while (true) ProgressManager.checkCanceled()
            }
        }
        withTimeout(TIMEOUT_MILLIS) {
            started.await()
            job.cancelAndJoin()
        }
        assertTrue(job.isCancelled)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
    }
}

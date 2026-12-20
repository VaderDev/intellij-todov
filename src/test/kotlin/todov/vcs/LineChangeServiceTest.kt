package todov.vcs

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import kotlinx.coroutines.runBlocking
import todov.model.LineChange
import todov.model.TodoEntry
import com.intellij.openapi.vfs.VirtualFile
import java.util.concurrent.TimeUnit

class LineChangeServiceTest : BasePlatformTestCase() {
    private val service get() = LineChangeService.getInstance(project)

    fun testFileNotUnderVcsIsUnavailable() {
        val file = myFixture.addFileToProject("a.cpp", "int x; // TODO P1 check\n").virtualFile
        val entry = TodoEntry(file, 0, 8, 4, null, "check")

        assertEquals(LineChange.Loading, service.get(entry))
        PlatformTestUtil.waitWithEventsDispatching(
            "Blame did not finish",
            { service.get(entry) != LineChange.Loading },
            TIMEOUT_SECONDS,
        )
        assertEquals(LineChange.Unavailable, service.get(entry))
    }

    fun testAwaitCurrentReturnsWithAResult() {
        val file = myFixture.addFileToProject("b.cpp", "// TODO P1 check\n").virtualFile
        awaitCurrent(file)
        assertEquals(LineChange.Unavailable, service.get(TodoEntry(file, 0, 0, 4, null, "check")))
    }

    fun testEditKeepsTheStaleResultUntilTheNextBlame() {
        val file = myFixture.addFileToProject("c.cpp", "// TODO P1 check\n").virtualFile
        val entry = TodoEntry(file, 0, 0, 4, null, "check")
        awaitCurrent(file)

        val document = FileDocumentManager.getInstance().getDocument(file)!!
        WriteCommandAction.runWriteCommandAction(project) { document.insertString(0, "\n") }
        assertEquals(LineChange.Unavailable, service.get(entry))

        awaitCurrent(file)
        assertEquals(LineChange.Unavailable, service.get(entry))
    }

    /** Waits on a pooled thread, so the EDT stays free for the blame. */
    private fun awaitCurrent(file: VirtualFile) {
        val future = ApplicationManager.getApplication().executeOnPooledThread { runBlocking { service.awaitCurrent(listOf(file)) } }
        PlatformTestUtil.waitWithEventsDispatching("Blame did not finish", future::isDone, TIMEOUT_SECONDS)
        future.get(0, TimeUnit.SECONDS)
    }

    private companion object {
        const val TIMEOUT_SECONDS = 10
    }
}

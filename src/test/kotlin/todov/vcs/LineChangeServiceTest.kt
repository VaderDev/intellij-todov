package todov.vcs

import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import todov.model.LineChange
import todov.model.TodoEntry

class LineChangeServiceTest : BasePlatformTestCase() {
    fun testFileNotUnderVcsIsUnavailable() {
        val file = myFixture.addFileToProject("a.cpp", "int x; // TODO P1 check\n").virtualFile
        val entry = TodoEntry(file, 0, 8, 4, null, "check")
        val service = LineChangeService.getInstance(project)

        assertEquals(LineChange.Loading, service.get(entry))
        PlatformTestUtil.waitWithEventsDispatching(
            "Blame did not finish",
            { service.get(entry) != LineChange.Loading },
            TIMEOUT_SECONDS,
        )
        assertEquals(LineChange.Unavailable, service.get(entry))
    }

    private companion object {
        const val TIMEOUT_SECONDS = 10
    }
}

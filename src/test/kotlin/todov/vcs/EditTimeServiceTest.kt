package todov.vcs

import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import todov.model.LineEditTime
import todov.model.TodoEntry

class EditTimeServiceTest : BasePlatformTestCase() {
    fun testFileNotUnderVcsIsUnavailable() {
        val file = myFixture.addFileToProject("a.cpp", "int x; // TODO P1 check\n").virtualFile
        val entry = TodoEntry(file, 0, 8, 4, null, "check")
        val service = EditTimeService.getInstance(project)

        assertEquals(LineEditTime.Loading, service.get(entry))
        PlatformTestUtil.waitWithEventsDispatching(
            "Blame did not finish",
            { service.get(entry) != LineEditTime.Loading },
            TIMEOUT_SECONDS,
        )
        assertEquals(LineEditTime.Unavailable, service.get(entry))
    }

    private companion object {
        const val TIMEOUT_SECONDS = 10
    }
}

package todov.ui

import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import todov.core.ProjectFilesScope

/** Runs the refresh path of the tool window, without the tool window. */
class TodoListServiceTest : BasePlatformTestCase() {
    fun testVisibleServicePublishesTheCollectedEntries() {
        myFixture.addFileToProject("a.cpp", "int x; // TODO P1 fix overflow\n// TODO P2 tidy\n")
        val service = TodoListService.getInstance(project)
        service.setScope(ProjectFilesScope(project))
        service.setVisible(true)
        try {
            PlatformTestUtil.waitWithEventsDispatching(
                "The collection did not finish",
                { !service.snapshot.collecting },
                TIMEOUT_SECONDS,
            )
            assertEquals(listOf("fix overflow", "tidy"), service.snapshot.entries.map { it.text })
        } finally {
            service.setVisible(false)
        }
    }

    private companion object {
        const val TIMEOUT_SECONDS = 20
    }
}

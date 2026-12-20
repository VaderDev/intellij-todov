package todov.core

import com.intellij.openapi.application.ReadAction
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class ProjectFilesScopeTest : BasePlatformTestCase() {
    fun `test drops files under an excluded directory, also inside a nested content root`() {
        val own = myFixture.addFileToProject("main.cpp", "").virtualFile
        val excluded = myFixture.addFileToProject("build/gen.cpp", "").virtualFile
        val fetched = myFixture.addFileToProject("build/_deps/lib/lib.cpp", "").virtualFile
        val buildDir = excluded.parent
        val depsRoot = fetched.parent
        PsiTestUtil.addExcludedRoot(module, buildDir)
        PsiTestUtil.addContentRoot(module, depsRoot)
        try {
            val projectScope = GlobalSearchScope.projectScope(project)
            val scope = ProjectFilesScope(project)
            ReadAction.run<Throwable> {
                assertTrue(projectScope.contains(fetched))
                assertTrue(scope.contains(own))
                assertFalse(scope.contains(excluded))
                assertFalse(scope.contains(fetched))
            }
        } finally {
            PsiTestUtil.removeContentEntry(module, depsRoot)
            PsiTestUtil.removeExcludedRoot(module, buildDir)
        }
    }
}

package todov.core

import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.DelegatingGlobalSearchScope
import com.intellij.psi.search.GlobalSearchScope

/**
 * The project scope without the files under an excluded directory.
 * A directory inside an excluded one can be a content root of its own, for example fetched third-party sources in
 * `cmake-build-debug/_deps`. The platform project scope contains its files, although the user excluded the build directory.
 * Call [contains] in a read action.
 */
class ProjectFilesScope(project: Project) : DelegatingGlobalSearchScope(GlobalSearchScope.projectScope(project)) {
    private val fileIndex = ProjectFileIndex.getInstance(project)

    override fun contains(file: VirtualFile): Boolean = super.contains(file) && !hasExcludedAncestor(file)

    private fun hasExcludedAncestor(file: VirtualFile): Boolean =
        generateSequence(file.parent) { it.parent }.any(fileIndex::isExcluded)
}

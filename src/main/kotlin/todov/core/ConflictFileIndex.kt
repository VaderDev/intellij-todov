package todov.core

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.util.indexing.DataIndexer
import com.intellij.util.indexing.FileBasedIndex
import com.intellij.util.indexing.FileContent
import com.intellij.util.indexing.ID
import com.intellij.util.indexing.ScalarIndexExtension
import com.intellij.util.io.EnumeratorIntegerDescriptor
import com.intellij.util.io.KeyDescriptor

/**
 * Index of the text files that contain a Git conflict start line.
 * The word and trigram indexes skip non-identifier characters, so no platform index knows `<<<<<<<`.
 */
class ConflictFileIndex : ScalarIndexExtension<Int>() {
    override fun getName(): ID<Int, Void> = NAME

    override fun getIndexer(): DataIndexer<Int, Void, FileContent> = DataIndexer { content ->
        if (ConflictMarkers.containsAny(content.contentAsText)) mapOf(HAS_CONFLICT to null) else emptyMap()
    }

    override fun getKeyDescriptor(): KeyDescriptor<Int> = EnumeratorIntegerDescriptor.INSTANCE

    override fun getVersion(): Int = 1

    override fun getInputFilter(): FileBasedIndex.InputFilter = FileBasedIndex.InputFilter { !it.fileType.isBinary }

    override fun dependsOnFileContent(): Boolean = true

    companion object {
        val NAME: ID<Int, Void> = ID.create("todov.conflicts")

        /** The only key. A file is in the index under it when it has at least one conflict start line. */
        private const val HAS_CONFLICT = 0

        /** Files in [scope] with a conflict start line. Call it in a read action in smart mode. */
        fun filesWithConflicts(scope: GlobalSearchScope): Collection<VirtualFile> =
            FileBasedIndex.getInstance().getContainingFiles(NAME, HAS_CONFLICT, scope)
    }
}

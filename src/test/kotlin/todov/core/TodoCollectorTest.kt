package todov.core

import com.intellij.ide.todo.TodoConfiguration
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.SearchScope
import com.intellij.psi.search.TodoAttributes
import com.intellij.psi.search.TodoPattern
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import kotlinx.coroutines.runBlocking
import todov.model.MarkerKind
import todov.model.MarkerSpec
import todov.model.TodoEntry

class TodoCollectorTest : BasePlatformTestCase() {
    private lateinit var savedPatterns: Array<TodoPattern>

    override fun setUp() {
        super.setUp()
        val configuration = TodoConfiguration.getInstance()
        savedPatterns = configuration.todoPatterns
        configuration.todoPatterns = arrayOf(
            pattern("\\!\\!\\!.*"),
            pattern("\\?\\?\\?.*"),
            pattern("\\<\\<\\<.*"),
            pattern("\\bTODO P1\\b.*"),
            pattern("\\bTODO P2\\b.*"),
            pattern("\\btodo\\b.*", caseSensitive = false),
            pattern("\\bfixme\\b.*", caseSensitive = false),
        )
    }

    override fun tearDown() {
        try {
            TodoConfiguration.getInstance().todoPatterns = savedPatterns
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    private fun pattern(patternString: String, caseSensitive: Boolean = true) =
        TodoPattern(patternString, TodoAttributes(TextAttributes()), caseSensitive)

    /** Runs the collector on a pooled thread, as the tool window does. */
    private fun collect(scope: SearchScope = GlobalSearchScope.projectScope(project), markers: List<MarkerSpec> = MarkerSpec.defaults()) =
        PlatformTestUtil.waitForFuture(
            ApplicationManager.getApplication().executeOnPooledThread<List<TodoEntry>> {
                runBlocking { project.service<TodoCollector>().collect(scope, markers) }
            },
            TIMEOUT_MILLIS,
        )

    /** Compact form for assertions: "line:label:text", with "-" as the label of an unmatched entry. */
    private fun List<TodoEntry>.describe(file: VirtualFile): Set<String> =
        filter { it.file == file }.mapTo(HashSet()) { "${it.line}:${it.marker?.label ?: "-"}:${it.text}" }

    fun `test finds TODO items and conflict blocks with markers stripped`() {
        val notes = myFixture.addFileToProject(
            "notes.txt",
            """
            TODO P1: fix overflow
            !!! crash on start
            ??? why is this slow
            <<< refactor later
            TODO P2 - tidy up
            FIXME unmatched thing
            todo lower case
            <<<<<<< HEAD
            ours
            =======
            theirs
            >>>>>>> feature
            """.trimIndent(),
        ).virtualFile

        val entries = collect()

        assertEquals(
            setOf(
                "0:P1:fix overflow",
                "1:!!!:crash on start",
                "2:???:why is this slow",
                "3:<<<:refactor later",
                "4:P2:tidy up",
                "5:-:FIXME unmatched thing",
                "6:-:todo lower case",
                "7:Git:HEAD",
            ),
            entries.describe(notes),
        )
        val markers = MarkerSpec.defaults()
        val p1 = entries.single { it.file == notes && it.line == 0 }
        assertEquals(markers.indexOfFirst { it.pattern == "TODO P1" }, p1.markerIndex)
        assertEquals(0, p1.offset)
        val conflict = entries.single { it.file == notes && it.marker?.kind == MarkerKind.CONFLICT }
        assertEquals(markers.indexOfFirst { it.kind == MarkerKind.CONFLICT }, conflict.markerIndex)
        assertEquals(notes.findDocumentText().indexOf("<<<<<<<"), conflict.offset)
        assertEquals(TodoEntry.UNMATCHED, entries.single { it.file == notes && it.line == 5 }.markerIndex)
    }

    fun `test finds TODO P markers through the plain todo pattern`() {
        TodoConfiguration.getInstance().todoPatterns = arrayOf(pattern("\\btodo\\b.*", caseSensitive = false))
        val file = myFixture.addFileToProject(
            "plain.txt",
            """
            TODO P1: fix overflow
            todo p2 - tidy up
            TODO P10 no such marker
            TODO plain
            """.trimIndent(),
        ).virtualFile

        assertEquals(
            setOf("0:P1:fix overflow", "1:P2:tidy up", "2:-:TODO P10 no such marker", "3:-:TODO plain"),
            collect().describe(file),
        )
    }

    fun `test restricts results to the scope`() {
        val inside = myFixture.addFileToProject("inside.txt", "!!! inside\n<<<<<<< ours\n").virtualFile
        val outside = myFixture.addFileToProject("outside.txt", "!!! outside\n<<<<<<< theirs\n").virtualFile

        val entries = collect(GlobalSearchScope.filesScope(project, listOf(inside)))

        assertEquals(setOf("0:!!!:inside", "1:Git:ours"), entries.describe(inside))
        assertEquals(emptySet<String>(), entries.describe(outside))
    }

    fun `test conflict search is off without a conflict marker`() {
        val file = myFixture.addFileToProject("a.txt", "<<<<<<< HEAD\n!!! x\n").virtualFile
        val markers = MarkerSpec.defaults().filter { it.kind != MarkerKind.CONFLICT }

        // The .txt file is one comment, so the conflict line is a plain `<<<` TODO item here.
        assertEquals(setOf("0:<<<:<<<< HEAD", "1:!!!:x"), collect(markers = markers).describe(file))
    }

    fun `test sees unsaved document changes`() {
        val file = myFixture.addFileToProject("live.txt", "plain\n").virtualFile
        val document = FileDocumentManager.getInstance().getDocument(file)!!
        assertEquals(emptySet<String>(), collect().describe(file))

        WriteCommandAction.runWriteCommandAction(project) { document.insertString(0, "<<<<<<< new\n") }

        assertEquals(setOf("0:Git:new"), collect().describe(file))
    }

    fun `test finds a conflict in a file added after the first search`() {
        assertEquals(emptyList<TodoEntry>(), collect().filter { it.marker?.kind == MarkerKind.CONFLICT })

        val file = myFixture.addFileToProject("late.cpp", "int a;\n<<<<<<< HEAD\nint b;\n").virtualFile

        assertEquals(setOf("1:Git:HEAD"), collect().describe(file))
    }

    private fun VirtualFile.findDocumentText(): String = FileDocumentManager.getInstance().getDocument(this)!!.text

    private companion object {
        const val TIMEOUT_MILLIS = 30_000L
    }
}

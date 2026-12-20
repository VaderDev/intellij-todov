package todov.model

import com.intellij.openapi.vfs.VirtualFile

/** One row of the TODO V list: a TODO item or a Git conflict block. */
data class TodoEntry(
    val file: VirtualFile,
    /** 0-based line of the marker. */
    val line: Int,
    /** Offset of the marker in the file text. */
    val offset: Int,
    /** Position of [marker] in the marker order. [UNMATCHED] when no MarkerSpec matches. */
    val markerIndex: Int,
    /** null when no MarkerSpec matches, for example a FIXME pattern that is not in the order. */
    val marker: MarkerSpec?,
    /**
     * Text without the marker: "TODO P1: fix overflow" -> "fix overflow".
     * The branch label for a conflict: "<<<<<<< HEAD" -> "HEAD". The full TODO text when [marker] is null.
     */
    val text: String,
) {
    /** Identity of the marker that survives changes of its label and colors. Unmatched entries share one key. */
    val markerKey: String get() = "${marker?.kind}|${marker?.pattern}"

    /** Identity that survives line shifts. The stable shuffle hashes it. */
    val stableKey: String get() = "${file.url}|$markerKey|$text"

    companion object {
        const val UNMATCHED: Int = Int.MAX_VALUE
    }
}

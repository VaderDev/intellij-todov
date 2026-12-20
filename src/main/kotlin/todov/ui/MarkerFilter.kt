package todov.ui

/** The markers that the list shows, by [todov.model.TodoEntry.markerKey]. No keys shows all markers. */
data class MarkerFilter(val keys: Set<String> = emptySet()) {
    val isActive: Boolean get() = keys.isNotEmpty()

    fun accepts(markerKey: String): Boolean = keys.isEmpty() || markerKey in keys

    /** Shows only [markerKey]. When it already is the only filter marker, shows all markers. */
    fun only(markerKey: String): MarkerFilter = if (keys == setOf(markerKey)) ALL else MarkerFilter(setOf(markerKey))

    /** Adds [markerKey], or removes it when it is a filter marker. Removing the last one shows all markers. */
    fun toggle(markerKey: String): MarkerFilter = MarkerFilter(if (markerKey in keys) keys - markerKey else keys + markerKey)

    /** Keeps only the filter markers in [markerKeys]: `{P1, P2}.retain([P2, P3]) -> {P2}`. */
    fun retain(markerKeys: Collection<String>): MarkerFilter = MarkerFilter(keys intersect markerKeys.toSet())

    companion object {
        val ALL: MarkerFilter = MarkerFilter()
    }
}

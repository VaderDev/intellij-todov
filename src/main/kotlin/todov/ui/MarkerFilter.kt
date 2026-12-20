package todov.ui

/**
 * The markers that the list shows, by [todov.model.TodoEntry.markerKey]. No keys shows all markers.
 * [anchor] is the marker of the last [only] or [toggle], where a [range] starts. null when there is none.
 */
data class MarkerFilter(val keys: Set<String> = emptySet(), val anchor: String? = null) {
    val isActive: Boolean get() = keys.isNotEmpty()

    fun accepts(markerKey: String): Boolean = keys.isEmpty() || markerKey in keys

    /** Shows only [markerKey]. When it already is the only filter marker, shows all markers. */
    fun only(markerKey: String): MarkerFilter = MarkerFilter(if (keys == setOf(markerKey)) emptySet() else setOf(markerKey), markerKey)

    /** Adds [markerKey], or removes it when it is a filter marker. Removing the last one shows all markers. */
    fun toggle(markerKey: String): MarkerFilter = MarkerFilter(if (markerKey in keys) keys - markerKey else keys + markerKey, markerKey)

    /**
     * Shows the markers of [order] from [anchor] to [markerKey], both included, and keeps the anchor:
     * anchor P1, `range(P3, [P1, P2, P3, P4]) -> {P1, P2, P3}`. Without an anchor in [order], acts as [only].
     */
    fun range(markerKey: String, order: List<String>): MarkerFilter {
        val from = order.indexOf(anchor)
        val to = order.indexOf(markerKey)
        if (from < 0 || to < 0) return only(markerKey)
        return MarkerFilter(order.subList(minOf(from, to), maxOf(from, to) + 1).toSet(), anchor)
    }

    /** Keeps only the filter markers and the anchor in [markerKeys]: `{P1, P2}.retain([P2, P3]) -> {P2}`. */
    fun retain(markerKeys: Collection<String>): MarkerFilter =
        MarkerFilter(keys intersect markerKeys.toSet(), anchor?.takeIf { it in markerKeys })

    companion object {
        val ALL: MarkerFilter = MarkerFilter()
    }
}

package tachiyomi.domain.library.model

/** The indexed string-set format used by Komikku for library tag priorities. */
object SortTagOrder {
    fun encode(tags: List<String>): Set<String> = tags.mapIndexed { index, tag -> "$index|$tag" }.toSet()

    fun decode(values: Set<String>): List<String> = values.mapNotNull { value ->
        val separator = value.indexOf('|')
        if (separator < 0) return@mapNotNull null
        val index = value.substring(0, separator).toIntOrNull() ?: return@mapNotNull null
        index to value.substring(separator + 1)
    }.sortedWith(compareBy<Pair<Int, String>> { it.first }.thenBy { it.second })
        .map { it.second }
        .filter(String::isNotBlank)

    fun fromLegacy(values: Set<String>): List<String> = values.sorted()
        .mapNotNull { it.substringAfter(':', "").takeIf(String::isNotBlank) }
        .distinct()

    fun rank(genres: List<String>, priorities: List<String>): Int =
        priorities.indexOfFirst { it in genres }
}

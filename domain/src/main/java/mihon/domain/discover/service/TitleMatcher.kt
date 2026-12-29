package mihon.domain.discover.service

import mihon.domain.discover.model.CatalogueSeries
import java.text.Normalizer

/**
 * Tells whether a title on a source or tracker is a series in the catalogue.
 */
object TitleMatcher {

    private val bracketedText = Regex("""\([^)]*\)|\[[^]]*]""")
    private val notLetterOrDigit = Regex("""[^\p{L}\p{N}]+""")
    private val combiningMarks = Regex("""\p{Mn}+""")

    // Decompose Latin characters once. Decomposing the whole string would split voiced kana.
    private val latin = Array(0x250) { code ->
        Normalizer.normalize(code.toChar().toString(), Normalizer.Form.NFD).replace(combiningMarks, "")
    }

    fun normalize(title: String): String {
        if (title.all { it.code < 128 }) {
            return buildString(title.length) {
                for (char in title) if (char.isLetterOrDigit()) append(char.lowercaseChar())
            }
        }
        val text = Normalizer.normalize(title, Normalizer.Form.NFKC)
        val folded = buildString(text.length) {
            for (char in text) {
                if (char.code < latin.size) append(latin[char.code]) else append(char)
            }
        }.lowercase()
        if (folded.any { it.isSurrogate() }) return folded.replace(notLetterOrDigit, "")
        return folded.filter {
            it.isLetterOrDigit() || it.category == CharCategory.LETTER_NUMBER ||
                it.category == CharCategory.OTHER_NUMBER
        }
    }

    fun hasTitle(series: CatalogueSeries, title: String): Boolean {
        val candidates = setOf(normalize(title), normalize(title.replace(bracketedText, ""))) - ""
        val known = (series.altTitles + series.title).mapTo(HashSet()) { normalize(it) }
        return candidates.any { it in known }
    }

    /**
     * Names are compared by their words in any order, since the family name comes first on some sites and last on
     * others.
     *
     * @return null when either side doesn't name anyone
     */
    fun hasAuthor(series: CatalogueSeries, author: String?): Boolean? =
        hasAuthor(series.authors + series.artists, author)

    fun hasAuthor(names: List<String>, author: String?): Boolean? {
        val known = names.map(::nameWords).filter { it.isNotEmpty() }
        val words = nameWords(author.orEmpty())
        if (known.isEmpty() || words.isEmpty()) return null
        return known.any { words.containsAll(it) || it.containsAll(words) }
    }

    /** Whether every word in [text] starts one of the words in [name]. */
    fun nameHas(name: String, text: String): Boolean {
        val words = nameWords(name)
        val wanted = nameWords(text)
        return wanted.isNotEmpty() && wanted.all { start -> words.any { it.startsWith(start) } }
    }

    fun nameWords(name: String): Set<String> {
        return name.split(notLetterOrDigit)
            .map { it.lowercase().replace("ou", "o").replace("uu", "u") }
            .filterTo(HashSet()) { it.isNotEmpty() }
    }
}

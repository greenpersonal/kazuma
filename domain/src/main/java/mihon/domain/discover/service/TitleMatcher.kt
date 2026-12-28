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

    fun normalize(title: String): String {
        // Decomposing would also split the voiced marks off kana, so recompose what isn't an accent on a latin letter
        val withoutAccents = Normalizer.normalize(title, Normalizer.Form.NFKC)
            .map { char ->
                if (char.code < 0x250) {
                    Normalizer.normalize(char.toString(), Normalizer.Form.NFD).replace(combiningMarks, "")
                } else {
                    char.toString()
                }
            }
            .joinToString("")
        return withoutAccents.lowercase().replace(notLetterOrDigit, "")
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
    fun hasAuthor(series: CatalogueSeries, author: String?): Boolean? {
        val known = (series.authors + series.artists).map(::nameWords).filter { it.isNotEmpty() }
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

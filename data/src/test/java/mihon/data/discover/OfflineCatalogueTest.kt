package mihon.data.discover

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.CatalogueQuery.Sort
import mihon.domain.discover.model.CatalogueQuery.Tag
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.model.SeriesType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker
import java.io.File

class OfflineCatalogueTest {

    @TempDir
    lateinit var directory: File

    private lateinit var catalogue: SQLiteConnection

    @BeforeEach
    fun import() {
        val raw = File(directory, "raw.sqlite")
        BundledSQLiteDriver().open(raw.path).use { connection ->
            RAW.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach { connection.execSQL(it) }
        }
        catalogue = BundledSQLiteDriver().open(File(directory, "catalogue.db").path)
        catalogue.execSQL("ATTACH DATABASE '${raw.path}' AS raw")
        OfflineCatalogueSchema.IMPORT.forEach { catalogue.execSQL(it) }
        catalogue.execSQL("DETACH DATABASE raw")
    }

    @AfterEach
    fun close() = catalogue.close()

    private fun find(query: CatalogueQuery, limit: Int = 50, offset: Int = 0): List<Long> {
        val request = OfflineCatalogueQuery(query, randomSeed = 0.5f)
        val found = select(request.pageSql(limit, offset), request.arguments)
        if (limit == 50) select(request.countSql(), request.countArguments) shouldBe listOf(found.size.toLong())
        return found
    }

    private fun select(sql: String, arguments: List<Any>): List<Long> = catalogue.prepare(sql).use { statement ->
        arguments.forEachIndexed { index, argument ->
            if (argument is Long) {
                statement.bindLong(index + 1, argument)
            } else {
                statement.bindText(index + 1, argument.toString())
            }
        }
        buildList { while (statement.step()) add(statement.getLong(0)) }
    }

    @Test
    fun `counts only matching titles outside the union of exclusions`() {
        val all = OfflineCatalogueQuery(CatalogueQuery(), 0f)
        select(all.countSql(setOf(1, 3, 9)), all.countArguments) shouldBe listOf(2L)
        val query = OfflineCatalogueQuery(CatalogueQuery(text = "sword sto"), 0f)
        select(query.countSql(setOf(1, 4)), query.countArguments) shouldBe listOf(1L)
        select(query.countSql(setOf(1, 2)), query.countArguments) shouldBe listOf(0L)
    }

    @Test
    fun `novels are left out and the most popular comes first`() {
        find(CatalogueQuery()) shouldContainExactly listOf(1, 2, 3, 4)
        find(CatalogueQuery(sort = Sort(Sort.By.Popularity, isDescending = false))) shouldContainExactly
            listOf(4, 3, 2, 1)
        find(CatalogueQuery(), limit = 2, offset = 2) shouldContainExactly listOf(3, 4)
    }

    @Test
    fun `finds any title by the start of its last word`() {
        find(CatalogueQuery(text = "sword sto")) shouldContainExactly listOf(1, 2)
        find(CatalogueQuery(text = "Sword Story")) shouldContainExactly listOf(2, 1)
        find(CatalogueQuery(text = "kenmono")) shouldContainExactly listOf(1)
        find(CatalogueQuery(text = "Kénmono!")) shouldContainExactly listOf(1)
        find(CatalogueQuery(text = "剣の")) shouldContainExactly listOf(1)
    }

    @Test
    fun `text can't be mistaken for search syntax`() {
        find(CatalogueQuery(text = "\"sword\" OR (cook*")) shouldBe emptyList()
        find(CatalogueQuery(text = "sword AND")) shouldBe emptyList()
        find(CatalogueQuery(text = "?!")) shouldBe emptyList()
    }

    @Test
    fun `combines tags`() {
        val action = Tag(1, "Action")
        val food = Tag(2, "Food")
        find(CatalogueQuery(includedTags = listOf(action))) shouldContainExactly listOf(1, 2, 4)
        find(CatalogueQuery(includedTags = listOf(action, food))) shouldContainExactly listOf(2)
        find(CatalogueQuery(includedTags = listOf(action, food), matchAnyTag = true)) shouldContainExactly
            listOf(1, 2, 3, 4)
        find(CatalogueQuery(includedTags = listOf(action), excludedTags = listOf(food))) shouldContainExactly
            listOf(1, 4)
    }

    @Test
    fun `filters by every other thing`() {
        find(CatalogueQuery(creator = "Aoi Mori")) shouldContainExactly listOf(1, 3)
        find(CatalogueQuery(seriesTypes = setOf(SeriesType.Manhwa))) shouldContainExactly listOf(3)
        find(CatalogueQuery(contentRatings = setOf(SeriesContentRating.Safe))) shouldContainExactly listOf(1, 2, 3)
        find(CatalogueQuery(statuses = setOf(MangaStatus.Ongoing))) shouldContainExactly listOf(1)
        find(CatalogueQuery(yearFrom = 2001, yearTo = 2010)) shouldContainExactly listOf(2)
        find(CatalogueQuery(chaptersFrom = 20, chaptersTo = 100)) shouldContainExactly listOf(1, 2)
        find(CatalogueQuery(minRating = 8)) shouldContainExactly listOf(1)
        find(CatalogueQuery(minTrackerRatings = mapOf(MangaTracker.AniList to 7))) shouldContainExactly listOf(2)
        find(
            CatalogueQuery(minTrackerRatings = mapOf(MangaTracker.AniList to 6, MangaTracker.Kitsu to 5)),
        ) shouldContainExactly listOf(1)
        find(CatalogueQuery(minRatingCount = 100)) shouldContainExactly listOf(1, 2)
        find(CatalogueQuery(rankFrom = 2, rankTo = 30)) shouldContainExactly listOf(2, 3)
    }

    @Test
    fun `sorts with the unknown ones last`() {
        find(CatalogueQuery(sort = Sort(Sort.By.AniListRating))) shouldContainExactly listOf(1, 2, 3, 4)
        find(CatalogueQuery(sort = Sort(Sort.By.AniListRating, isDescending = false))) shouldContainExactly
            listOf(1, 2, 3, 4)
        // Most have too few ratings to tell, which doesn't matter once they said how many they want
        find(CatalogueQuery(sort = Sort(Sort.By.Rating, isDescending = false))) shouldContainExactly listOf(1, 3, 2, 4)
        find(CatalogueQuery(sort = Sort(Sort.By.Rating, isDescending = false), minRatingCount = 1))
            .shouldContainExactly(3, 2, 1)
        find(CatalogueQuery(sort = Sort(Sort.By.Title, isDescending = false))) shouldContainExactly listOf(3, 4, 2, 1)
        Sort.By.entries.forEach { by ->
            find(CatalogueQuery(sort = Sort(by))) shouldContainExactlyInAnyOrder listOf(1, 2, 3, 4)
        }
    }

    @Test
    fun `picks the title to show`() {
        fun title(id: Long) = catalogue.prepare("SELECT title FROM detail WHERE id = $id").use {
            it.step()
            it.getText(0)
        }
        title(1) shouldBe "Sword Story: The Beginning"
        title(3) shouldBe "Amai Pan"
    }

    companion object {
        private const val RAW = """
CREATE TABLE series(id INTEGER PRIMARY KEY, authors TEXT, artists TEXT, description TEXT, published_start_date TEXT,
    published_end_date TEXT, status TEXT, content_rating TEXT, type TEXT, final_volume REAL, total_chapters REAL,
    cover_url_template TEXT, cover_raw TEXT);
CREATE TABLE series_stats(series_id INTEGER, rating REAL, rating_count INTEGER, popularity_global_current INTEGER);
CREATE TABLE series_sources(series_id INTEGER, provider TEXT, id TEXT, rating_normalized REAL);
CREATE TABLE series_titles(series_id INTEGER, position INTEGER, language TEXT, traits TEXT, title TEXT,
    is_primary INTEGER);
CREATE TABLE tags(id INTEGER PRIMARY KEY, name TEXT, name_path TEXT, is_genre INTEGER, content_rating TEXT);
CREATE TABLE series_tags(series_id INTEGER, tag_id INTEGER);
INSERT INTO series VALUES
    (1, '["MORI Aoi"]', '["Someone Else"]', 'About swords', '1999-05-01', NULL, 'releasing', 'safe', 'manga', NULL,
        20, 'https://example.org/{width}/1.{format}', NULL),
    (2, '["Another"]', NULL, NULL, '2010-12-31', '2015', 'completed', 'safe', 'manga', 10, 100, NULL, NULL),
    (3, NULL, '["Mori Aoi"]', NULL, NULL, NULL, 'completed', 'safe', 'manhwa', NULL, NULL, NULL, NULL),
    (4, '["Mori Kei"]', NULL, NULL, '2020', NULL, 'completed', 'erotica', 'manhua', NULL, 5, NULL, NULL),
    (5, NULL, NULL, NULL, '2020', NULL, 'completed', 'safe', 'novel', NULL, 5, NULL, NULL);
INSERT INTO series_stats VALUES (1, 85, 500, 1), (2, 70.5, 100, 2), (3, 60, 3, 30), (5, 99, 9, 3);
INSERT INTO series_sources VALUES
    (1, 'anilist', '11', 65), (1, 'kitsu', '12', 55), (2, 'anilist', '21', 75), (2, 'shikimori', '22', 75);
INSERT INTO series_titles VALUES
    (1, 0, 'ja', '["native"]', '剣の物語', 1),
    (1, 1, 'ja-Latn', '["native"]', 'Ken no Monogatari', 1),
    (1, 2, 'en', '["official"]', 'Sword Story: The Beginning', 1),
    (1, 3, 'en', '["alternative"]', 'Kenmono', 0),
    (2, 0, 'en', '["official"]', 'Sword Story', 1),
    (3, 0, 'ko', '["native"]', '단빵', 1),
    (3, 1, 'ko-Latn', '["native"]', 'Amai Pan', 0),
    (4, 0, 'en', '["official"]', 'fighter', 1),
    (5, 0, 'en', '["official"]', 'Sword Story Novel', 1);
INSERT INTO tags VALUES (1, 'Action', 'Themes > Action', 1, 'safe'), (2, 'Food', 'Themes > Food', 0, 'safe');
INSERT INTO series_tags VALUES (1, 1), (2, 1), (2, 2), (3, 2), (4, 1), (5, 1)
"""
    }
}

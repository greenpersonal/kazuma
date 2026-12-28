package mihon.data.discover

/**
 * Takes what the app shows and filters by out of the published database, which is several times the size.
 *
 * The published one is attached as `raw`. Its tables are described at https://mangabaka.org/developers/dumps.
 */
internal object OfflineCatalogueSchema {

    /** Has to go up when [IMPORT] changes, so that a database made before that isn't used. */
    const val VERSION = 1

    val IMPORT = listOf(
        """
        CREATE TABLE entry(
            id INTEGER PRIMARY KEY,
            type TEXT NOT NULL,
            status TEXT NOT NULL,
            content_rating TEXT NOT NULL,
            start_date TEXT,
            end_date TEXT,
            chapters REAL,
            volumes REAL,
            rating REAL,
            rating_count INTEGER NOT NULL,
            rank INTEGER NOT NULL,
            anilist_rating REAL,
            my_anime_list_rating REAL,
            manga_updates_rating REAL,
            kitsu_rating REAL
        )
        """,
        """
        INSERT INTO entry
        SELECT
            series.id,
            type,
            status,
            content_rating,
            published_start_date,
            published_end_date,
            total_chapters,
            final_volume,
            stats.rating,
            coalesce(stats.rating_count, 0),
            coalesce(stats.popularity_global_current, 1000000000),
            anilist.rating_normalized,
            my_anime_list.rating_normalized,
            manga_updates.rating_normalized,
            kitsu.rating_normalized
        FROM raw.series AS series
        LEFT JOIN raw.series_stats AS stats ON stats.series_id = series.id
        LEFT JOIN raw.series_sources AS anilist ON anilist.series_id = series.id AND anilist.provider = 'anilist'
        LEFT JOIN raw.series_sources AS my_anime_list
            ON my_anime_list.series_id = series.id AND my_anime_list.provider = 'my_anime_list'
        LEFT JOIN raw.series_sources AS manga_updates
            ON manga_updates.series_id = series.id AND manga_updates.provider = 'manga_updates'
        LEFT JOIN raw.series_sources AS kitsu ON kitsu.series_id = series.id AND kitsu.provider = 'kitsu'
        WHERE type IN ('manga', 'manhwa', 'manhua')
        """,
        "CREATE INDEX entry_rank ON entry(rank)",

        "CREATE TABLE title(id INTEGER PRIMARY KEY, entry_id INTEGER NOT NULL, title TEXT NOT NULL)",
        """
        INSERT INTO title(entry_id, title)
        SELECT DISTINCT series_id, titles.title
        FROM raw.series_titles AS titles
        JOIN entry ON entry.id = series_id
        ORDER BY series_id, position
        """,
        "CREATE INDEX title_entry ON title(entry_id)",
        """
        CREATE VIRTUAL TABLE title_search USING fts5(
            title, content = 'title', content_rowid = 'id', detail = 'none', columnsize = 0,
            tokenize = 'unicode61 remove_diacritics 2'
        )
        """,
        "INSERT INTO title_search(title_search) VALUES ('rebuild')",

        """
        CREATE TABLE tag(
            id INTEGER PRIMARY KEY,
            name TEXT NOT NULL,
            path TEXT NOT NULL,
            is_genre INTEGER NOT NULL,
            content_rating TEXT NOT NULL,
            series_count INTEGER NOT NULL
        )
        """,
        """
        CREATE TABLE entry_tag(
            tag_id INTEGER NOT NULL,
            entry_id INTEGER NOT NULL,
            PRIMARY KEY(tag_id, entry_id)
        ) WITHOUT ROWID
        """,
        """
        INSERT INTO entry_tag
        SELECT DISTINCT tag_id, series_id
        FROM raw.series_tags
        JOIN entry ON entry.id = series_id
        ORDER BY tag_id, series_id
        """,
        """
        INSERT INTO tag
        SELECT id, name, name_path, is_genre, content_rating, count
        FROM raw.tags
        JOIN (SELECT tag_id, count(*) AS count FROM entry_tag GROUP BY tag_id) ON tag_id = id
        """,

        "CREATE TABLE creator(id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE)",
        """
        INSERT OR IGNORE INTO creator(name)
        SELECT value FROM raw.series AS series JOIN entry ON entry.id = series.id, json_each(series.authors)
        UNION
        SELECT value FROM raw.series AS series JOIN entry ON entry.id = series.id, json_each(series.artists)
        """,
        """
        CREATE TABLE entry_creator(
            creator_id INTEGER NOT NULL,
            entry_id INTEGER NOT NULL,
            PRIMARY KEY(creator_id, entry_id)
        ) WITHOUT ROWID
        """,
        """
        INSERT OR IGNORE INTO entry_creator
        SELECT creator.id, entry.id
        FROM raw.series AS series JOIN entry ON entry.id = series.id, json_each(series.authors)
        JOIN creator ON creator.name = value
        UNION
        SELECT creator.id, entry.id
        FROM raw.series AS series JOIN entry ON entry.id = series.id, json_each(series.artists)
        JOIN creator ON creator.name = value
        """,
        """
        CREATE VIRTUAL TABLE creator_search USING fts5(
            name, content = 'creator', content_rowid = 'id', detail = 'none', columnsize = 0,
            tokenize = 'unicode61 remove_diacritics 2'
        )
        """,
        "INSERT INTO creator_search(creator_search) VALUES ('rebuild')",

        // Kept apart from what's searched through, which is quicker without it
        """
        CREATE TABLE detail(
            id INTEGER PRIMARY KEY,
            title TEXT NOT NULL,
            authors TEXT,
            artists TEXT,
            cover TEXT,
            anilist_id TEXT,
            my_anime_list_id TEXT,
            manga_updates_id TEXT,
            kitsu_id TEXT,
            description TEXT
        )
        """,
        // Picks the same title as the online catalogue shows
        """
        INSERT INTO detail
        SELECT
            series.id,
            coalesce((
                SELECT title FROM raw.series_titles WHERE series_id = series.id
                ORDER BY
                    CASE
                        WHEN language = 'en' AND is_primary THEN 0
                        WHEN language = 'en' AND traits LIKE '%"official"%' THEN 1
                        WHEN language LIKE '%-Latn' THEN 2
                        WHEN is_primary THEN 3
                        ELSE 4
                    END,
                    position
                LIMIT 1
            ), ''),
            authors,
            artists,
            coalesce(replace(replace(cover_url_template, '{width}', '360'), '{format}', 'jpg'), cover_raw ->> 'url'),
            anilist.id,
            my_anime_list.id,
            manga_updates.id,
            kitsu.id,
            nullif(trim(series.description), '')
        FROM raw.series AS series
        JOIN entry ON entry.id = series.id
        LEFT JOIN raw.series_sources AS anilist ON anilist.series_id = series.id AND anilist.provider = 'anilist'
        LEFT JOIN raw.series_sources AS my_anime_list
            ON my_anime_list.series_id = series.id AND my_anime_list.provider = 'my_anime_list'
        LEFT JOIN raw.series_sources AS manga_updates
            ON manga_updates.series_id = series.id AND manga_updates.provider = 'manga_updates'
        LEFT JOIN raw.series_sources AS kitsu ON kitsu.series_id = series.id AND kitsu.provider = 'kitsu'
        """,
    )
}

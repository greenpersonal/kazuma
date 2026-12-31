package mihon.data.discover

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.network.POST
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import mihon.data.discover.CatalogueClient.Companion.ANILIST_URL
import mihon.data.discover.CatalogueClient.Companion.MANGABAKA_URL
import mihon.data.discover.CatalogueClient.Companion.MANGA_UPDATES_URL
import mihon.data.discover.CatalogueClient.Companion.MY_ANIME_LIST_URL
import mihon.data.discover.CatalogueClient.Companion.myAnimeListHeaders
import mihon.domain.discover.model.CoverProvider
import mihon.domain.discover.model.CoverType
import mihon.domain.discover.model.OnlineCover
import mihon.domain.discover.repository.OnlineCoverRepository
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.domain.manga.model.MangaTracker

@Inject
@ContributesBinding(AppScope::class)
class OnlineCoverRepositoryImpl(private val client: CatalogueClient) : OnlineCoverRepository {
    override suspend fun getCovers(provider: CoverProvider, id: String): List<OnlineCover> = when (provider) {
        CoverProvider.MangaBaka -> mangaBaka(id)
        CoverProvider.MangaDex -> mangaDex(id)
        CoverProvider.AniList -> aniList(id)
        CoverProvider.MyAnimeList -> myAnimeList(id)
        CoverProvider.MangaUpdates -> {
            val data = client.get<MuImage>("$MANGA_UPDATES_URL/series/$id".toHttpUrl())
            single(provider, data.image?.url?.original, data.image?.url?.thumb)
        }
        CoverProvider.Kitsu -> {
            val data = client.get<KitsuResponse>("https://kitsu.app/api/edge/manga/$id".toHttpUrl())
            single(provider, data.data.attributes.posterImage?.original, data.data.attributes.posterImage?.large)
        }
        CoverProvider.Shikimori -> {
            val data = client.get<ShikiImage>("https://shikimori.io/api/mangas/$id".toHttpUrl())
            val base = "https://shikimori.io".toHttpUrl()
            single(
                provider,
                data.image?.original?.let(base::resolve)?.toString(),
                data.image?.preview?.let(base::resolve)?.toString(),
            )
        }
        CoverProvider.Bangumi -> {
            val data = client.get<BangumiImage>("https://api.bgm.tv/v0/subjects/$id".toHttpUrl())
            single(provider, data.images?.large ?: data.images?.common, data.images?.medium)
        }
        CoverProvider.Comick -> emptyList()
        CoverProvider.Hikka -> {
            val data = client.get<HikkaImage>("https://api.hikka.io/manga/$id".toHttpUrl())
            single(provider, data.image)
        }
    }.filter { it.url.startsWith("https://") }.distinctBy { it.url }

    private fun single(provider: CoverProvider, url: String?, thumb: String? = null): List<OnlineCover> =
        url?.let { listOf(OnlineCover(provider, it, thumb ?: it)) }.orEmpty()

    private suspend fun mangaBaka(id: String): List<OnlineCover> = buildList {
        var page = 1
        do {
            val url = "$MANGABAKA_URL/series/$id/images".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("limit", "50")
                .build()
            val response = client.get<BakaImages>(url)
            response.data.forEach { image ->
                val raw = image.image.raw?.url ?: return@forEach
                val thumb = image.image.urlTemplate?.replace("{width}", "360")?.replace("{format}", "jpg")
                    ?: image.image.x350?.x1 ?: raw
                add(
                    OnlineCover(
                        CoverProvider.MangaBaka,
                        raw,
                        thumb,
                        image.language,
                        coverType(image.type),
                        image.index,
                    ),
                )
            }
            page++
        } while (response.data.isNotEmpty() && (response.pagination?.next != null))
    }

    override suspend fun findMangaDexId(titles: List<String>, trackerIds: Map<MangaTracker, Long>): String? {
        fun normalize(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
        val normalized = titles.map(::normalize).toSet()
        for (title in titles.filter { it.isNotBlank() }.distinct().take(3)) {
            val url = "$DEX/manga".toHttpUrl().newBuilder().addQueryParameter("title", title)
                .addQueryParameter("limit", "20").build()
            val results = client.get<DexMangaResponse>(url).data
            val expectedLinks = listOfNotNull(
                trackerIds[MangaTracker.AniList]?.let { "al" to it.toString() },
                trackerIds[MangaTracker.MyAnimeList]?.let { "mal" to it.toString() },
            )
            val compatible = results.filter { manga ->
                val links = manga.attributes.links.orEmpty()
                expectedLinks.none { (key, id) -> links[key]?.let { it != id } == true }
            }
            val linked = compatible.filter { manga ->
                val links = manga.attributes.links.orEmpty()
                expectedLinks.any { (key, id) -> links[key] == id }
            }
            if (linked.size == 1) return linked.single().id
            val matches = compatible.filter { manga ->
                val names = manga.attributes.title.values + manga.attributes.altTitles.flatMap { it.values }
                names.any { normalize(it) in normalized }
            }
            if (matches.size == 1) return matches.single().id
        }
        return null
    }

    private suspend fun mangaDex(id: String): List<OnlineCover> = buildList {
        var offset = 0
        do {
            val url = "$DEX/cover".toHttpUrl().newBuilder().addQueryParameter("manga[]", id)
                .addQueryParameter("limit", "100").addQueryParameter("offset", offset.toString())
                .addQueryParameter("order[volume]", "asc").build()
            val response = client.get<DexCoverResponse>(url)
            response.data.forEach { cover ->
                val attributes = cover.attributes
                val url = "https://uploads.mangadex.org/covers/$id/${attributes.fileName}"
                add(
                    OnlineCover(
                        CoverProvider.MangaDex,
                        url,
                        "$url.512.jpg",
                        attributes.locale,
                        index = attributes.volume,
                    ),
                )
            }
            offset += response.data.size
        } while (response.data.isNotEmpty() && offset < response.total)
    }

    private suspend fun aniList(id: String): List<OnlineCover> {
        val body = buildJsonObject {
            put("query", "query { Media(id: ${id.toLong()}, type: MANGA) { coverImage { extraLarge large medium } } }")
        }.toString().toRequestBody("application/json".toMediaType())
        val response = client.execute<AniCoverResponse>(client.searchClient, POST(ANILIST_URL, body = body))
        val image = response.data?.Media?.coverImage
        return single(CoverProvider.AniList, image?.extraLarge ?: image?.large, image?.medium)
    }

    private suspend fun myAnimeList(id: String): List<OnlineCover> {
        val url = "$MY_ANIME_LIST_URL/manga/$id".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "main_picture,pictures").build()
        val response = client.get<MalPictures>(url, headers = myAnimeListHeaders)
        return (listOfNotNull(response.mainPicture) + response.pictures.orEmpty()).mapNotNull {
            val full = it.large ?: it.medium ?: return@mapNotNull null
            OnlineCover(CoverProvider.MyAnimeList, full, it.medium ?: full)
        }
    }

    @Serializable private data class BakaImages(val data: List<BakaImage>, val pagination: Pagination? = null)

    @Serializable private data class Pagination(val next: String? = null)

    @Serializable
    private data class BakaImage(
        val image: BakaPicture,
        val language: String? = null,
        val type: String,
        val index: String? = null,
    )

    @Serializable private data class BakaPicture(
        @SerialName("url_template") val urlTemplate: String? = null,
        val raw: Raw? = null,
        val x350: Scaled? = null,
    )

    @Serializable private data class Raw(val url: String? = null)

    @Serializable private data class Scaled(val x1: String? = null)

    @Serializable private data class DexMangaResponse(val data: List<DexManga>)

    @Serializable private data class DexManga(val id: String, val attributes: DexMangaAttributes)

    @Serializable private data class DexMangaAttributes(
        val title: Map<String, String>,
        val altTitles: List<Map<String, String>> = emptyList(),
        val links: Map<String, String>? = null,
    )

    @Serializable private data class DexCoverResponse(val data: List<DexCover>, val total: Int)

    @Serializable private data class DexCover(val attributes: DexCoverAttributes)

    @Serializable
    private data class DexCoverAttributes(
        val fileName: String,
        val locale: String? = null,
        val volume: String? = null,
    )

    @Serializable private data class AniCoverResponse(val data: AniData? = null)

    @Serializable private data class AniData(val Media: AniMedia? = null)

    @Serializable private data class AniMedia(val coverImage: Picture? = null)

    @Serializable
    private data class Picture(
        val extraLarge: String? = null,
        val large: String? = null,
        val medium: String? = null,
    )

    @Serializable
    private data class MalPictures(
        @SerialName("main_picture") val mainPicture: Picture? = null,
        val pictures: List<Picture>? = null,
    )

    @Serializable private data class MuImage(val image: MuPicture? = null)

    @Serializable private data class MuPicture(val url: MuUrl? = null)

    @Serializable private data class MuUrl(val original: String? = null, val thumb: String? = null)

    @Serializable private data class KitsuResponse(val data: KitsuData)

    @Serializable private data class KitsuData(val attributes: KitsuAttributes)

    @Serializable private data class KitsuAttributes(val posterImage: KitsuPoster? = null)

    @Serializable private data class KitsuPoster(val original: String? = null, val large: String? = null)

    @Serializable private data class ShikiImage(val image: ShikiPicture? = null)

    @Serializable private data class ShikiPicture(val original: String? = null, val preview: String? = null)

    @Serializable private data class BangumiImage(val images: BangumiPictures? = null)

    @Serializable
    private data class BangumiPictures(
        val large: String? = null,
        val common: String? = null,
        val medium: String? = null,
    )

    @Serializable private data class HikkaImage(val image: String? = null)

    companion object {
        private const val DEX = "https://api.mangadex.org"

        internal fun coverType(value: String): CoverType = when (value) {
            "volume" -> CoverType.Front
            "volume_back" -> CoverType.Back
            "chapter" -> CoverType.Chapter
            "season" -> CoverType.Season
            "audiobook" -> CoverType.Audiobook
            "banner" -> CoverType.Banner
            else -> CoverType.Other
        }
    }
}

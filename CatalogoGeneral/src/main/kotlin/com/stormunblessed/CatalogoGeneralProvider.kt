package com.stormunblessed

import android.widget.Toast
import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.APIHolder.apis
import com.lagradost.cloudstream3.APIHolder.getApiFromNameNull
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.ProviderType
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.amap
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mainPage
import com.lagradost.cloudstream3.metaproviders.TmdbProvider
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import com.lagradost.cloudstream3.toNewSearchResponseList
import com.lagradost.cloudstream3.utils.AppUtils.parseJson
import com.lagradost.cloudstream3.utils.AppUtils.toJson
import com.lagradost.cloudstream3.utils.AppUtils.tryParseJson
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.stormunblessed.settings.CatalogoSourceFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

data class CatalogoGeneralData(
    @JsonProperty("id") val id: Int? = null,
    @JsonProperty("isTv") val isTv: Boolean = false,
    @JsonProperty("title") val title: String? = null,
    @JsonProperty("year") val year: Int? = null,
)

data class TmdbGeneralResult(
    @JsonProperty("id") val id: Int? = null,
    @JsonProperty("title") val title: String? = null,
    @JsonProperty("original_title") val originalTitle: String? = null,
    @JsonProperty("name") val name: String? = null,
    @JsonProperty("original_name") val originalName: String? = null,
    @JsonProperty("poster_path") val posterPath: String? = null,
    @JsonProperty("backdrop_path") val backdropPath: String? = null,
    @JsonProperty("vote_average") val voteAverage: Double? = null,
    @JsonProperty("release_date") val releaseDate: String? = null,
    @JsonProperty("first_air_date") val firstAirDate: String? = null,
    @JsonProperty("media_type") val mediaType: String? = null,
) {
    val isTv get() = name != null || mediaType == "tv"
    val displayTitle get() = title ?: originalTitle ?: name ?: originalName ?: ""
    val year get() = (releaseDate ?: firstAirDate)?.take(4)?.toIntOrNull()
}

data class TmdbGeneralPageResult(
    @JsonProperty("results") val results: List<TmdbGeneralResult>? = null,
)

data class TmdbGeneralDetails(
    @JsonProperty("title") val title: String? = null,
    @JsonProperty("original_title") val originalTitle: String? = null,
    @JsonProperty("name") val name: String? = null,
    @JsonProperty("original_name") val originalName: String? = null,
    @JsonProperty("overview") val overview: String? = null,
    @JsonProperty("poster_path") val posterPath: String? = null,
    @JsonProperty("backdrop_path") val backdropPath: String? = null,
    @JsonProperty("vote_average") val voteAverage: Double? = null,
    @JsonProperty("release_date") val releaseDate: String? = null,
    @JsonProperty("first_air_date") val firstAirDate: String? = null,
    @JsonProperty("runtime") val runtime: Int? = null,
    @JsonProperty("genres") val genres: List<TmdbGeneralGenre>? = null,
    @JsonProperty("seasons") val seasons: List<GeneralSeason>? = null,
) {
    val displayTitle get() = title ?: name ?: originalTitle ?: originalName ?: ""
    val year get() = (releaseDate ?: firstAirDate)?.take(4)?.toIntOrNull()
}

data class TmdbGeneralGenre(
    @JsonProperty("id") val id: Int? = null,
    @JsonProperty("name") val name: String? = null,
)

data class GeneralCrossMetaData(
    @JsonProperty("isSuccess") val isSuccess: Boolean,
    @JsonProperty("sources") val sources: List<GeneralCrossSource>? = null,
)

data class GeneralCrossSource(
    @JsonProperty("apiName") val apiName: String,
    @JsonProperty("dataUrl") val dataUrl: String,
)

data class GeneralDeferredData(
    @JsonProperty("title") val title: String,
    @JsonProperty("year") val year: Int? = null,
    @JsonProperty("isTv") val isTv: Boolean = false,
    @JsonProperty("season") val season: Int? = null,
    @JsonProperty("episode") val episode: Int? = null,
    @JsonProperty("index") val index: Int? = null,
)

data class GeneralSeason(
    @JsonProperty("season_number") val seasonNumber: Int? = null,
    @JsonProperty("episode_count") val episodeCount: Int? = null,
)

data class GeneralSeasonDetails(
    @JsonProperty("episodes") val episodes: List<GeneralTvEpisode>? = null,
)

data class GeneralTvEpisode(
    @JsonProperty("episode_number") val episodeNumber: Int? = null,
    @JsonProperty("name") val name: String? = null,
    @JsonProperty("overview") val overview: String? = null,
    @JsonProperty("air_date") val airDate: String? = null,
    @JsonProperty("still_path") val stillPath: String? = null,
    @JsonProperty("runtime") val runtime: Int? = null,
)

class CatalogoGeneralProvider(
    private val filter: CatalogoSourceFilter,
    private val cacheDir: File? = null,
) : TmdbProvider() {
    override var name = "Catálogo General"
    override var lang = "mx"
    override val apiName = "Catálogo General"
    override val providerType = ProviderType.MetaProvider
    override val useMetaLoadResponse = false
    override val supportedTypes = setOf(
        TvType.Movie,
        TvType.TvSeries,
    )
    override val hasMainPage = true

    override val getMainPageTimeoutMs: Long? = 20_000L

    private fun filterName(name: String): String {
        return Regex("""[^a-zA-Z0-9-]""").replace(name, "")
    }

    private fun comparableName(name: String): String {
        return filterName(Regex("""\s*\(?\d{4}\)?\s*$""").replace(name, ""))
    }

    private val validApis: List<MainAPI>
        get() {
            val blocked = filter.effectiveBlocked()
            return apis.filter {
                it.lang == this.lang &&
                    it.providerType != ProviderType.MetaProvider &&
                    it.name !in blocked
            }
        }

    private val providerSearchTimeoutMs = 5_000L
    private val findMatchesDeadlineMs = 6_000L
    private val maxMatchesForFallback = 4
    private val maxLoadsForFallback = 8

    private val tmdbCacheMs = 15L * 60 * 1000
    private data class TmdbCacheEntry(val timestamp: Long, val body: String)
    private val tmdbCache = Collections.synchronizedMap(HashMap<String, TmdbCacheEntry>())

    private val tmdbDiskCacheMs = 6L * 60 * 60 * 1000

    private fun cacheFile(key: String): File? {
        val dir = cacheDir ?: return null
        val digest = MessageDigest.getInstance("MD5").digest(key.toByteArray())
        val name = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(dir, name)
    }

    private fun readCacheFile(key: String, ttlMs: Long): String? {
        return try {
            val file = cacheFile(key) ?: return null
            if (!file.exists()) return null
            if (System.currentTimeMillis() - file.lastModified() > ttlMs) {
                file.delete()
                return null
            }
            val text = file.readText()
            val newline = text.indexOf('\n')
            if (newline <= 0) return null
            if (text.substring(0, newline) != key) return null
            text.substring(newline + 1)
        } catch (e: Exception) {
            logError(e)
            null
        }
    }

    private fun writeCacheFile(key: String, body: String) {
        try {
            val file = cacheFile(key) ?: return
            file.parentFile?.mkdirs()
            file.writeText("$key\n$body")
        } catch (e: Exception) {
            logError(e)
        }
    }

    private val searchCacheMs = 10L * 60 * 1000
    private data class SearchCacheEntry(val timestamp: Long, val matches: List<SearchMatch>)
    private val searchCache = Collections.synchronizedMap(HashMap<String, SearchCacheEntry>())

    private class SearchMatch(val providerName: String, val loaded: LoadResponse)

    private fun SearchResponse.typeOk(isTv: Boolean): Boolean {
        val t = this.type
        return if (isTv) {
            t?.let { it != TvType.Movie && it != TvType.AnimeMovie } ?: (this is TvSeriesSearchResponse)
        } else {
            t?.let { it == TvType.Movie || it == TvType.AnimeMovie } ?: (this is MovieSearchResponse)
        }
    }

    private fun SearchResponse.yearOk(searchYear: Int?): Boolean {
        val y = when (this) {
            is MovieSearchResponse -> this.year
            is TvSeriesSearchResponse -> this.year
            else -> null
        } ?: return true
        return searchYear == null || y == searchYear
    }

    private class CandidateMatch(val api: MainAPI, val searchResponse: SearchResponse)

    private suspend fun searchMatch(
        api: MainAPI,
        title: String,
        matchName: String,
        searchYear: Int?,
        isTv: Boolean,
    ): CandidateMatch? {
        return try {
            withTimeout(providerSearchTimeoutMs) {
                val searchResult = api.search(title, 1) ?: return@withTimeout null
                val candidates = searchResult.items.filter { it.typeOk(isTv) }
                if (candidates.isEmpty()) return@withTimeout null

                val matched = candidates.firstOrNull {
                    comparableName(it.name).equals(matchName, ignoreCase = true) && it.yearOk(searchYear)
                } ?: candidates.firstOrNull {
                    comparableName(it.name).equals(matchName, ignoreCase = true)
                } ?: return@withTimeout null

                CandidateMatch(api, matched)
            }
        } catch (e: TimeoutCancellationException) {
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(e)
            null
        }
    }

    private suspend fun loadMatch(candidate: CandidateMatch): SearchMatch? {
        return try {
            withTimeout(providerSearchTimeoutMs) {
                val loaded = candidate.api.load(candidate.searchResponse.url) ?: return@withTimeout null
                SearchMatch(candidate.api.name, loaded)
            }
        } catch (e: TimeoutCancellationException) {
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(e)
            null
        }
    }

    private suspend fun findMatches(
        title: String,
        matchName: String,
        searchYear: Int?,
        isTv: Boolean,
    ): List<SearchMatch> {
        val key = "$isTv|$matchName|$searchYear|${filter.signature()}"
        val now = System.currentTimeMillis()
        searchCache[key]?.let { if (now - it.timestamp < searchCacheMs) return it.matches }

        var complete = true
        val loads = AtomicInteger(0)
        val matches = withTimeoutOrNull(findMatchesDeadlineMs) {
            validApis.amap { api ->
                val candidate = searchMatch(api, title, matchName, searchYear, isTv) ?: return@amap null
                if (loads.incrementAndGet() > maxLoadsForFallback) return@amap null
                loadMatch(candidate)
            }.filterNotNull()
        } ?: run {
            complete = false
            emptyList()
        }

        val result = matches.take(maxMatchesForFallback)

        if (complete) {
            searchCache[key] = SearchCacheEntry(now, result)
            if (searchCache.size > 250) {
                searchCache.clear()
            }
        }
        return result
    }

    private val apiKey = "e6333b32409e02a4a6eba6fb7ff866bb"
    private val apiBase = "https://api.themoviedb.org/3"

    private val maxRowItems = 24

    private fun rowResults(raw: List<TmdbGeneralResult>): List<TmdbGeneralResult> =
        raw.distinctBy { "${it.isTv}-${it.id ?: it.displayTitle}" }.take(maxRowItems)

    private fun <T> interleave(first: List<T>, second: List<T>): List<T> {
        val out = ArrayList<T>(first.size + second.size)
        for (i in 0 until maxOf(first.size, second.size)) {
            first.getOrNull(i)?.let { out.add(it) }
            second.getOrNull(i)?.let { out.add(it) }
        }
        return out
    }

    private suspend fun <T> safeRow(block: suspend () -> List<T>): List<T> {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(e)
            emptyList()
        }
    }

    private suspend fun <T> bothRows(
        movies: suspend () -> List<T>,
        series: suspend () -> List<T>,
    ): List<T> = supervisorScope {
        val movieRow = async { safeRow(movies) }
        val seriesRow = async { safeRow(series) }
        interleave(movieRow.await(), seriesRow.await())
    }

    private fun daysAgoIso(days: Int): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -days)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    override val mainPage = listOf(
        mainPage("estrenos_digitales", "Estrenos Digitales", false),
        mainPage("tendencias", "Tendencias de la Semana", false),
        mainPage("netflix", "Netflix", false),
        mainPage("mejor_calificadas", "Mejor Calificadas", false),
        mainPage("accion_scifi_fantasia", "Acción, Sci-Fi y Fantasía", false),
        mainPage("comedia", "Comedia", false),
        mainPage("terror_suspenso", "Terror y Suspenso", false),
        mainPage("crimen_misterio", "Crimen y Misterio", false),
        mainPage("animacion_13", "Animación para Jóvenes y Adultos", false),
        mainPage("espanol", "Series y Novelas en Español", false),
        mainPage("anime_popular", "Anime Popular", false),
        mainPage("peliculas_anime", "Películas de Anime", false),
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val horizontal = false

        val raw = when (request.data) {
            "estrenos_digitales" -> tmdbDiscover(
                "/discover/movie",
                page,
                mapOf(
                    "sort_by" to "popularity.desc",
                    "with_release_type" to "4|5",
                    "watch_region" to "MX",
                    "with_watch_monetization_types" to "flatrate|rent|buy",
                    "release_date.gte" to daysAgoIso(120),
                    "release_date.lte" to daysAgoIso(25),
                    "vote_count.gte" to "30",
                )
            )

            "tendencias" -> bothRows(
                {
                    tmdbDiscover(
                        "/discover/movie",
                        page,
                        mapOf(
                            "sort_by" to "popularity.desc",
                            "watch_region" to "MX",
                            "with_watch_monetization_types" to "flatrate|rent|buy",
                            "release_date.lte" to daysAgoIso(21),
                            "vote_count.gte" to "50",
                        )
                    )
                },
                {
                    tmdbDiscover(
                        "/discover/tv",
                        page,
                        mapOf(
                            "sort_by" to "popularity.desc",
                            "watch_region" to "MX",
                            "with_watch_monetization_types" to "flatrate",
                            "first_air_date.lte" to daysAgoIso(1),
                            "vote_count.gte" to "30",
                        )
                    )
                },
            )

            "netflix" -> bothRows(
                {
                    tmdbDiscover(
                        "/discover/movie",
                        page,
                        mapOf(
                            "sort_by" to "popularity.desc",
                            "with_watch_providers" to "8",
                            "watch_region" to "MX",
                        )
                    )
                },
                {
                    tmdbDiscover(
                        "/discover/tv",
                        page,
                        mapOf(
                            "sort_by" to "popularity.desc",
                            "with_watch_providers" to "8",
                            "watch_region" to "MX",
                        )
                    )
                },
            )
            
            "mejor_calificadas" -> bothRows(
                {
                    tmdbDiscover(
                        "/discover/movie",
                        page,
                        mapOf(
                            "sort_by" to "vote_average.desc",
                            "vote_count.gte" to "300",
                        )
                    )
                },
                {
                    tmdbDiscover(
                        "/discover/tv",
                        page,
                        mapOf(
                            "sort_by" to "vote_average.desc",
                            "vote_count.gte" to "150",
                        )
                    )
                },
            )

            "accion_scifi_fantasia" -> tmdbDiscover(
                "/discover/movie",
                page,
                mapOf(
                    "sort_by" to "popularity.desc",
                    "with_genres" to "28|12|878|14",
                    "vote_average.gte" to "6.0",
                    "vote_count.gte" to "100",
                )
            )

            "comedia" -> tmdbDiscover(
                "/discover/movie",
                page,
                mapOf(
                    "sort_by" to "popularity.desc",
                    "with_genres" to "35",
                    "vote_average.gte" to "6.0",
                    "vote_count.gte" to "100",
                )
            )

            "terror_suspenso" -> tmdbDiscover(
                "/discover/movie",
                page,
                mapOf(
                    "sort_by" to "popularity.desc",
                    "with_genres" to "27|53",
                    "vote_average.gte" to "5.8",
                    "vote_count.gte" to "80",
                )
            )

            "crimen_misterio" -> tmdbDiscover(
                "/discover/movie",
                page,
                mapOf(
                    "sort_by" to "popularity.desc",
                    "with_genres" to "80|9648",
                    "vote_average.gte" to "6.0",
                    "vote_count.gte" to "80",
                )
            )

            "animacion_13" -> bothRows(
                {
                    tmdbDiscover(
                        "/discover/movie",
                        page,
                        mapOf(
                            "sort_by" to "popularity.desc",
                            "with_genres" to "16",
                            "with_original_language" to "en",
                            "certification_country" to "US",
                            "certification.gte" to "PG-13",
                            "vote_count.gte" to "50",
                        )
                    )
                },
                {
                    tmdbDiscover(
                        "/discover/tv",
                        page,
                        mapOf(
                            "sort_by" to "popularity.desc",
                            "with_genres" to "16",
                            "with_original_language" to "en",
                            "without_genres" to "10762,10751",
                            "vote_count.gte" to "50",
                        )
                    )
                },
            )

            "espanol" -> tmdbDiscover(
                "/discover/tv",
                page,
                mapOf(
                    "sort_by" to "popularity.desc",
                    "with_original_language" to "es",
                    "vote_count.gte" to "30",
                )
            )

            "anime_popular" -> tmdbDiscover(
                "/discover/tv",
                page,
                mapOf(
                    "sort_by" to "popularity.desc",
                    "with_genres" to "16",
                    "with_original_language" to "ja",
                    "with_watch_providers" to "8|283",
                    "watch_region" to "MX",
                    "vote_count.gte" to "200",
                )
            )

            "peliculas_anime" -> tmdbDiscover(
                "/discover/movie",
                page,
                mapOf(
                    "sort_by" to "popularity.desc",
                    "with_genres" to "16",
                    "with_original_language" to "ja",
                    "vote_count.gte" to "50",
                )
            )

            else -> emptyList()
        }

        val results = rowResults(raw).mapNotNull { it.toGeneralSearchResponse(horizontal) }

        return newHomePageResponse(
            HomePageList(request.name, results, horizontal),
            hasNext = results.isNotEmpty()
        )
    }

    override suspend fun search(query: String, page: Int): SearchResponseList? {
        val results = parseJson<TmdbGeneralPageResult>(
            tmdbGet(
                "/search/multi",
                buildMap {
                    put("query", query)
                    put("page", "$page")
                }
            )
        ).results.orEmpty()

        return results.mapNotNull { result ->
            if (result.mediaType == "person") null
            else result.toGeneralSearchResponse()
        }.toNewSearchResponseList()
    }

    override suspend fun load(url: String): LoadResponse? {
        val data = tryParseJson<CatalogoGeneralData>(url) ?: return null

        var id = data.id
        var isTv = data.isTv
        if (id == null) {
            val resolved = resolveTmdbId(data.title ?: return null) ?: return null
            id = resolved.id ?: return null
            isTv = resolved.isTv
        }

        val details = if (isTv) {
            parseJson<TmdbGeneralDetails>(tmdbGet("/tv/$id"))
        } else {
            parseJson<TmdbGeneralDetails>(tmdbGet("/movie/$id"))
        }

        val title = details.displayTitle.takeIf { it.isNotBlank() } ?: return null
        val type = if (isTv) TvType.TvSeries else TvType.Movie
        val year = data.year ?: details.year
        val poster = getImageUrl(details.posterPath)
        val backdrop = getImageUrl(details.backdropPath, "w780")
        val score = Score.from10(details.voteAverage)
        val tags = details.genres?.mapNotNull { it.name }

        return if (isTv) {
            val episodes = buildTmdbEpisodes(id, title, year, details.seasons)
            newTvSeriesLoadResponse(title, url, type, episodes = episodes) {
                this.posterUrl = poster
                this.backgroundPosterUrl = backdrop
                this.year = year
                this.plot = details.overview
                this.score = score
                this.tags = tags
            }
        } else {
            val deferred = GeneralDeferredData(title = title, year = year, isTv = false).toJson()
            newMovieLoadResponse(title, url, type, dataUrl = deferred) {
                this.posterUrl = poster
                this.backgroundPosterUrl = backdrop
                this.year = year
                this.plot = details.overview
                this.score = score
                this.tags = tags
                this.duration = details.runtime?.let { it * 60 }
            }
        }
    }

    private suspend fun resolveTmdbId(title: String): TmdbGeneralResult? {
        val results = try {
            parseJson<TmdbGeneralPageResult>(
                tmdbGet("/search/multi", buildMap { put("query", title) })
            ).results.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(e)
            emptyList()
        }
        val candidates = results.filter { it.mediaType != "person" && it.id != null }
        val wanted = comparableName(title)
        fun matches(candidate: TmdbGeneralResult): Boolean =
            comparableName(candidate.displayTitle) == wanted ||
                candidate.originalTitle?.let { comparableName(it) == wanted } == true ||
                candidate.originalName?.let { comparableName(it) == wanted } == true

        return candidates.firstOrNull { matches(it) } ?: candidates.firstOrNull()
    }

    private suspend fun buildTmdbEpisodes(
        id: Int,
        title: String,
        year: Int?,
        seasons: List<GeneralSeason>?,
    ): List<Episode> {
        val validSeasons = seasons.orEmpty()
            .filter { (it.seasonNumber ?: 0) > 0 && (it.episodeCount ?: 0) > 0 }
            .sortedBy { it.seasonNumber }

        val fetched = validSeasons.amap { season ->
            val seasonNumber = season.seasonNumber ?: return@amap emptyList<Pair<Int, List<GeneralTvEpisode>>>()
            val episodes = try {
                parseJson<GeneralSeasonDetails>(
                    tmdbGet("/tv/$id/season/$seasonNumber")
                ).episodes.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(e)
                emptyList()
            }
            listOf(seasonNumber to episodes.sortedBy { it.episodeNumber ?: 0 })
        }.flatten()

        val out = mutableListOf<Episode>()
        var index = 0
        for ((seasonNumber, episodes) in fetched) {
            for (raw in episodes) {
                val episodeNumber = raw.episodeNumber ?: continue
                @Suppress("DEPRECATION_ERROR")
                out.add(
                    Episode(
                        data = GeneralDeferredData(
                            title = title,
                            year = year,
                            isTv = true,
                            season = seasonNumber,
                            episode = episodeNumber,
                            index = index,
                        ).toJson(),
                        name = raw.name?.takeIf { it.isNotBlank() } ?: "Episodio $episodeNumber",
                        season = seasonNumber,
                        episode = episodeNumber,
                        posterUrl = getImageUrl(raw.stillPath, "w300"),
                        description = raw.overview?.takeIf { it.isNotBlank() },
                        date = isoDateToMillis(raw.airDate),
                        runTime = raw.runtime?.let { it * 60 },
                    )
                )
                index++
            }
        }
        return out
    }

    private fun isoDateToMillis(date: String?): Long? {
        if (date.isNullOrBlank()) return null
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)?.time
        }.getOrNull()
    }

    private val latinoRegex = Regex(
        """\b(latino|lat|es-mx|es-419|doblado|doblada)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val nonLatinoRegex = Regex(
        """\b(sub|subtitulado|subtitulada|subbed|vose|castellano|espa[ñn]a|es-es|ingles|ingl[eé]s|english|eng)\b""",
        RegexOption.IGNORE_CASE,
    )

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val collected = Collections.synchronizedList(mutableListOf<ExtractorLink>())
        val collectCallback: (ExtractorLink) -> Unit = { link ->
            collected.add(link)
        }

        suspend fun play(sources: List<GeneralCrossSource>): Boolean {
            val allowed = sources.filter { filter.isAllowed(it.apiName) }
            allowed.amap { source ->
                getApiFromNameNull(source.apiName)?.let {
                    try {
                        it.loadLinks(source.dataUrl, isCasting, subtitleCallback, collectCallback)
                    } catch (e: Exception) {
                        logError(e)
                    }
                }
            }

            if (collected.isEmpty()) {
                notifyNoSources(sources.size - allowed.size, sources.size)
                return false
            }

            val latino = mutableListOf<ExtractorLink>()
            val neutral = mutableListOf<ExtractorLink>()
            val nonLatino = mutableListOf<ExtractorLink>()

            for (link in collected) {
                val label = "${link.name} ${link.source}"
                val isLatino = latinoRegex.containsMatchIn(label)
                val isNonLatino = nonLatinoRegex.containsMatchIn(label)
                when {
                    isLatino -> latino.add(link)
                    isNonLatino -> nonLatino.add(link)
                    else -> neutral.add(link)
                }
            }

            val finalLinks = when {
                latino.isNotEmpty() -> latino + neutral
                neutral.isNotEmpty() -> neutral
                else -> nonLatino
            }

            finalLinks.forEach { callback(it) }
            return true
        }

        tryParseJson<GeneralDeferredData>(data)?.let { deferred ->
            return play(resolveSources(deferred))
        }
        tryParseJson<GeneralCrossMetaData>(data)?.let { metaData ->
            if (!metaData.isSuccess) return false
            return play(metaData.sources.orEmpty())
        }
        tryParseJson<GeneralCrossSource>(data)?.let { source ->
            return play(listOf(source))
        }
        return false
    }
    private suspend fun resolveSources(deferred: GeneralDeferredData): List<GeneralCrossSource> {
        val matches = findMatches(
            deferred.title,
            filterName(deferred.title),
            deferred.year,
            deferred.isTv,
        )

        if (!deferred.isTv) {
            return matches.mapNotNull { match ->
                val movie = match.loaded as? MovieLoadResponse ?: return@mapNotNull null
                GeneralCrossSource(match.providerName, movie.dataUrl)
            }
        }

        val season = deferred.season
        val episode = deferred.episode
        val absolute = deferred.index
        return matches.mapNotNull { match ->
            val series = match.loaded as? TvSeriesLoadResponse ?: return@mapNotNull null
            val exact = if (season != null && episode != null) {
                series.episodes.firstOrNull { it.season == season && it.episode == episode }
            } else {
                null
            }
            val found = exact ?: absolute?.let { position ->
                series.episodes
                    .sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
                    .getOrNull(position)
            }
            found?.let { GeneralCrossSource(match.providerName, it.data) }
        }
    }

    private fun notifyNoSources(blockedSources: Int, totalSources: Int) {
        val message = when {
            totalSources <= 0 -> "$name: no se encontraron fuentes en tus proveedores."
            blockedSources >= totalSources ->
                "$name: todas las fuentes de este título están bloqueadas en los ajustes."
            else -> return
        }
        runCatching {
            CommonActivity.showToast(message, Toast.LENGTH_LONG)
        }
    }

    private suspend fun tmdbGet(path: String, params: Map<String, String> = emptyMap()): String {
        val key = "$path${params.toSortedMap()}"
        val now = System.currentTimeMillis()
        tmdbCache[key]?.let { if (now - it.timestamp < tmdbCacheMs) return it.body }
        readCacheFile(key, tmdbDiskCacheMs)?.let { body ->
            tmdbCache[key] = TmdbCacheEntry(now, body)
            return body
        }

        val body = app.get(
            url = "$apiBase$path",
            params = buildMap {
                put("api_key", apiKey)
                put("language", "es-MX")
                putAll(params)
            },
        ).text
        tmdbCache[key] = TmdbCacheEntry(now, body)
        val page = params["page"]
        if (page == null || page == "1") writeCacheFile(key, body)
        return body
    }

    private suspend fun tmdbDiscover(
        path: String,
        page: Int,
        extraParams: Map<String, String> = emptyMap(),
    ): List<TmdbGeneralResult> {
        return parseJson<TmdbGeneralPageResult>(
            tmdbGet(
                path,
                buildMap {
                    put("page", "$page")
                    putAll(extraParams)
                }
            )
        ).results ?: emptyList()
    }

    private fun TmdbGeneralResult.toGeneralSearchResponse(
        preferLandscape: Boolean = false
    ): SearchResponse? {
        val display = displayTitle
        if (display.isBlank()) return null
        val id = this.id ?: return null

        val data = CatalogoGeneralData(id, isTv, display, year).toJson()

        val poster = if (preferLandscape) {
            getImageUrl(backdropPath ?: posterPath, "w780")
        } else {
            getImageUrl(posterPath)
        }

        return if (isTv) {
            newTvSeriesSearchResponse(display, data, TvType.TvSeries, fix = false) {
                this.posterUrl = poster
                this.year = this@toGeneralSearchResponse.year
                this.score = Score.from10(voteAverage)
            }
        } else {
            newMovieSearchResponse(display, data, TvType.Movie, fix = false) {
                this.posterUrl = poster
                this.year = this@toGeneralSearchResponse.year
                this.score = Score.from10(voteAverage)
            }
        }
    }

    private fun getImageUrl(link: String?, size: String = "w342"): String? {
        link ?: return null
        return if (link.startsWith("/")) "https://image.tmdb.org/t/p/$size$link" else link
    }
}

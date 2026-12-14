package com.stormunblessed

import android.widget.Toast
import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.APIHolder.apis
import com.lagradost.cloudstream3.APIHolder.getApiFromNameNull
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.DubStatus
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
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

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
    @JsonProperty("genre_ids") val genreIds: List<Int>? = null,
) {
    val isTv get() = name != null || mediaType == "tv"
    val displayTitle get() = title ?: originalTitle ?: name ?: originalName ?: ""
    val year get() = (releaseDate ?: firstAirDate)?.take(4)?.toIntOrNull()
}

data class TmdbGeneralPageResult(
    @JsonProperty("results") val results: List<TmdbGeneralResult>? = null,
)

data class TmdbAlternativeTitles(
    @JsonProperty("titles") val titles: List<TmdbAlternativeTitle>? = null,
    @JsonProperty("results") val results: List<TmdbAlternativeTitle>? = null,
)

data class TmdbAlternativeTitle(
    @JsonProperty("iso_3166_1") val country: String? = null,
    @JsonProperty("title") val title: String? = null,
    @JsonProperty("type") val type: String? = null,
)

data class TmdbTranslations(
    @JsonProperty("translations") val translations: List<TmdbTranslation>? = null,
)

data class TmdbTranslation(
    @JsonProperty("iso_639_1") val lang: String? = null,
    @JsonProperty("iso_3166_1") val country: String? = null,
    @JsonProperty("data") val data: TmdbTranslationData? = null,
)

data class TmdbTranslationData(
    @JsonProperty("title") val title: String? = null,
    @JsonProperty("name") val name: String? = null,
)

data class TmdbGeneralDetails(
    @JsonProperty("title") val title: String? = null,
    @JsonProperty("original_title") val originalTitle: String? = null,
    @JsonProperty("name") val name: String? = null,
    @JsonProperty("original_name") val originalName: String? = null,
    @JsonProperty("original_language") val originalLanguage: String? = null,
    @JsonProperty("overview") val overview: String? = null,
    @JsonProperty("poster_path") val posterPath: String? = null,
    @JsonProperty("backdrop_path") val backdropPath: String? = null,
    @JsonProperty("vote_average") val voteAverage: Double? = null,
    @JsonProperty("release_date") val releaseDate: String? = null,
    @JsonProperty("first_air_date") val firstAirDate: String? = null,
    @JsonProperty("runtime") val runtime: Int? = null,
    @JsonProperty("genres") val genres: List<TmdbGeneralGenre>? = null,
    @JsonProperty("seasons") val seasons: List<GeneralSeason>? = null,
    @JsonProperty("alternative_titles") val alternativeTitles: TmdbAlternativeTitles? = null,
    @JsonProperty("translations") val translations: TmdbTranslations? = null,
) {
    val displayTitle get() = title ?: name ?: originalTitle ?: originalName ?: ""
    val year get() = (releaseDate ?: firstAirDate)?.take(4)?.toIntOrNull()
    val isAnime: Boolean
        get() = genres.orEmpty().any { it.id == 16 } &&
            originalLanguage?.lowercase(Locale.US) in setOf("ja", "zh", "ko")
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
    @JsonProperty("altTitles") val altTitles: List<String>? = null,
    @JsonProperty("year") val year: Int? = null,
    @JsonProperty("isTv") val isTv: Boolean = false,
    @JsonProperty("isAnime") val isAnime: Boolean = false,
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

    private val animeTvTypes = setOf(TvType.Anime, TvType.AnimeMovie, TvType.OVA)

    private fun MainAPI.isAnimeOnlyProvider(): Boolean {
        val types = this.supportedTypes
        return types.isNotEmpty() && types.all { it in animeTvTypes }
    }

    private fun stripAccents(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return Regex("""\p{InCombiningDiacriticalMarks}+""").replace(normalized, "")
    }

    private fun isLatinSearchable(text: String): Boolean {
        val stripped = stripAccents(text)
        val letters = stripped.count { it.isLetter() }
        val asciiLetters = stripped.count { it in 'a'..'z' || it in 'A'..'Z' }
        val digits = stripped.count { it.isDigit() }
        return (asciiLetters >= 2 && asciiLetters * 2 >= letters) || (letters == 0 && digits >= 2)
    }

    private fun filterName(name: String): String {
        return Regex("""[^a-zA-Z0-9-]""").replace(stripAccents(name), "")
    }

    private fun comparableName(name: String): String {
        return filterName(Regex("""\s*\(?\d{4}\)?\s*$""").replace(name, ""))
    }

    private fun buildAltTitles(
        details: TmdbGeneralDetails,
        primaryTitle: String,
        isAnime: Boolean,
    ): List<String> {
        val seen = HashSet<String>()
        seen.add(comparableName(primaryTitle).lowercase(Locale.US))
        val out = mutableListOf<String>()

        fun addIfUseful(candidate: String?) {
            val clean = candidate?.trim()?.takeIf { it.length >= 2 } ?: return
            if (!isLatinSearchable(clean)) return
            val comp = comparableName(clean).lowercase(Locale.US)
            if (comp.isBlank() || !seen.add(comp)) return
            out.add(clean)
        }

        val isJapanese = details.originalLanguage.equals("ja", ignoreCase = true)
        val altList = details.alternativeTitles?.results.orEmpty() +
            details.alternativeTitles?.titles.orEmpty()

        if (isAnime && isJapanese) {
            altList.filter { it.type.orEmpty().contains("romaji", ignoreCase = true) }
                .forEach { addIfUseful(it.title) }
            altList.filter { it.country.equals("JP", ignoreCase = true) }
                .forEach { addIfUseful(it.title) }
        }

        addIfUseful(details.originalTitle)
        addIfUseful(details.originalName)

        val enTranslations = details.translations?.translations.orEmpty()
            .filter { it.lang.equals("en", ignoreCase = true) }
            .sortedByDescending { it.country.equals("US", ignoreCase = true) }
        enTranslations.forEach { t ->
            addIfUseful(t.data?.title ?: t.data?.name)
        }

        if (!isAnime) {
            altList.filter { it.country.equals("US", ignoreCase = true) }
                .forEach { addIfUseful(it.title) }
        }

        return out.take(if (isAnime) 3 else 2)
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
    private val animeSearchTimeoutMs = 6_000L
    private val findMatchesDeadlineMs = 6_000L
    private val animeFindMatchesDeadlineMs = 8_000L
    private val maxMatchesForFallback = 6
    private val maxLoadsForFallback = 8

    private val tmdbCacheMs = 15L * 60 * 1000
    private val maxTmdbRamEntries = 50
    private data class TmdbCacheEntry(val timestamp: Long, val body: String)
    private val tmdbCache = Collections.synchronizedMap(HashMap<String, TmdbCacheEntry>())

    private val tmdbDiskCacheMs = 6L * 60 * 60 * 1000
    private val cachePruneIntervalMs = 60L * 60 * 1000
    private val lastCachePruneAt = AtomicLong(0L)
    private val md5FileRegex = Regex("""^[0-9a-f]{32}$""")

    private fun cacheFile(key: String): File? {
        val dir = cacheDir ?: return null
        val digest = MessageDigest.getInstance("MD5").digest(key.toByteArray())
        val name = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(dir, name)
    }

    private fun pruneExpiredCacheFiles(now: Long = System.currentTimeMillis()) {
        val dir = cacheDir ?: return
        val last = lastCachePruneAt.get()
        if (now - last < cachePruneIntervalMs) return
        if (!lastCachePruneAt.compareAndSet(last, now)) return
        try {
            if (!dir.exists() || !dir.isDirectory) return
            dir.listFiles()?.forEach { file ->
                if (file.isFile && md5FileRegex.matches(file.name) && now - file.lastModified() > tmdbDiskCacheMs) {
                    file.delete()
                }
            }
        } catch (e: Exception) {
            logError(e)
        }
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
            pruneExpiredCacheFiles()
        } catch (e: Exception) {
            logError(e)
        }
    }

    private val searchCacheMs = 10L * 60 * 1000
    private val maxSearchRamEntries = 35
    private data class SearchCacheEntry(val timestamp: Long, val matches: List<SearchMatch>)
    private val searchCache = Collections.synchronizedMap(HashMap<String, SearchCacheEntry>())

    private class SearchMatch(
        val providerName: String,
        val loaded: LoadResponse,
        val seasonSpecific: Boolean = false,
    )

    private fun isAnimeCandidate(item: SearchResponse): Boolean {
        return item is AnimeSearchResponse ||
            item.type == TvType.Anime ||
            item.type == TvType.AnimeMovie ||
            item.type == TvType.OVA
    }

    private fun SearchResponse.typeOk(isTv: Boolean): Boolean {
        val t = this.type
        return if (isTv) {
            t?.let { it != TvType.Movie && it != TvType.AnimeMovie }
                ?: (this is TvSeriesSearchResponse || this is AnimeSearchResponse)
        } else {
            t?.let { it == TvType.Movie || it == TvType.AnimeMovie }
                ?: (this is MovieSearchResponse)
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

    private class CandidateMatch(
        val api: MainAPI,
        val searchResponse: SearchResponse,
        val seasonSpecific: Boolean = false,
    )

    private fun searchQueriesFor(
        title: String,
        altTitles: List<String>,
        isAnime: Boolean,
        isAnimeApi: Boolean,
    ): List<String> {
        val out = LinkedHashSet<String>()
        val seenComp = HashSet<String>()

        fun addQuery(raw: String) {
            val clean = raw.trim()
            if (clean.length < 2) return
            val comp = comparableName(clean).lowercase(Locale.US)
            if (comp.isBlank() || !seenComp.add(comp)) return
            out.add(clean)
        }

        fun addWithColonSplit(raw: String) {
            val clean = raw.trim()
            addQuery(clean)
            val colonIdx = clean.indexOf(':')
            if (colonIdx > 0) {
                val before = clean.substring(0, colonIdx).trim()
                if (before.length >= 4) addQuery(before)
            }
        }

        if (isAnime && isAnimeApi) {
            addWithColonSplit(title)
            altTitles.forEach { addWithColonSplit(it) }
            return out.take(5)
        }

        if (isAnime) {
            addWithColonSplit(title)
            altTitles.firstOrNull()?.let { addWithColonSplit(it) }
            return out.take(3)
        }

        addQuery(title)
        altTitles.firstOrNull()?.let { addQuery(it) }
        return out.take(2)
    }

    private fun stripAnimeSuffixes(name: String): String {
        return Regex(
            """\b(?:audio\s+latino|latino|castellano|sub\s+espanol|subtitulado|espanol|sub|dub)\b""",
            RegexOption.IGNORE_CASE,
        ).replace(stripAccents(name), " ")
    }

    private fun normalizedTokens(name: String): List<String> {
        val noYear = Regex("""\s*\(?\d{4}\)?\s*$""").replace(name, "")
        return Regex("""[^a-z0-9]+""")
            .split(stripAccents(noYear).lowercase(Locale.US))
            .filter { it.isNotBlank() }
    }

    private fun detectSeasonNumber(name: String): Int? {
        val clean = stripAccents(name).lowercase(Locale.US)
        Regex("""(?:season|temporada)\s*(\d+)""").find(clean)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        Regex("""(\d+)(?:nd|rd|th)\s+season""").find(clean)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        Regex("""\bs(\d+)\b""").find(clean)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        val roman = Regex("""(?:^|[\s:])(ii|iii|iv|v)(?:[\s:]|$)""").find(clean)?.groupValues?.get(1)
        return when (roman) {
            "ii" -> 2
            "iii" -> 3
            "iv" -> 4
            "v" -> 5
            else -> null
        }
    }

    private suspend fun searchMatches(
        api: MainAPI,
        title: String,
        altTitles: List<String>,
        matchName: String,
        searchYear: Int?,
        isTv: Boolean,
        isAnime: Boolean,
        season: Int?,
    ): List<CandidateMatch> {
        val isAnimeApi = api.isAnimeOnlyProvider()
        val timeoutMs = if (isAnime || isAnimeApi) animeSearchTimeoutMs else providerSearchTimeoutMs
        return try {
            withTimeout(timeoutMs) {
                val queries = searchQueriesFor(title, altTitles, isAnime, isAnimeApi)
                val allMatchNames = queries.map { filterName(it) }.filter { it.isNotBlank() }.toSet()
                val hasColon = title.contains(':') || altTitles.any { it.contains(':') }
                val baseTokens = queries
                    .firstOrNull { it.length < title.length && title.startsWith(it, ignoreCase = true) }
                    ?.let { normalizedTokens(it) }
                    ?: normalizedTokens(title)

                for (query in queries) {
                    val searchResult = api.search(query, 1) ?: continue
                    val candidates = searchResult.items.filter { it.typeOk(isTv) }
                    if (candidates.isEmpty()) continue

                    val queryMatchName = filterName(query)

                    val exact = candidates.firstOrNull {
                        val comp = comparableName(it.name)
                        (comp.equals(matchName, ignoreCase = true) || comp.equals(queryMatchName, ignoreCase = true)) &&
                            it.yearOk(searchYear)
                    } ?: candidates.firstOrNull {
                        val comp = comparableName(it.name)
                        comp.equals(matchName, ignoreCase = true) || comp.equals(queryMatchName, ignoreCase = true)
                    }
                    if (exact != null && (!isAnime || !isAnimeCandidate(exact))) {
                        return@withTimeout listOf(CandidateMatch(api, exact, seasonSpecific = false))
                    }

                    val animeCandidates = if (isAnime) candidates.filter { isAnimeCandidate(it) } else emptyList()
                    val pool = if (animeCandidates.isNotEmpty()) animeCandidates else candidates
                    val queryTokens = normalizedTokens(query)

                    val matched = pool.filter { item ->
                        val cleaned = comparableName(stripAnimeSuffixes(item.name))
                        if (allMatchNames.any { cleaned.equals(it, ignoreCase = true) }) return@filter true
                        val allowPrefix = isAnime && (isAnimeCandidate(item) || isAnimeApi || (isTv && hasColon))
                        if (!allowPrefix) return@filter false
                        val itemTokens = normalizedTokens(stripAnimeSuffixes(item.name))
                        val refTokens = when {
                            queryTokens.size >= 2 || (queryTokens.size == 1 && queryTokens[0].length >= 6) -> queryTokens
                            baseTokens.size >= 2 || (baseTokens.size == 1 && baseTokens[0].length >= 6) -> baseTokens
                            else -> return@filter false
                        }
                        itemTokens.size >= refTokens.size && itemTokens.take(refTokens.size) == refTokens
                    }

                    if (matched.isNotEmpty()) {
                        if (!isTv) {
                            val picked = matched.firstOrNull { it.yearOk(searchYear) } ?: matched.first()
                            return@withTimeout listOf(CandidateMatch(api, picked, seasonSpecific = false))
                        }

                        val nonOva = matched.filterNot {
                            Regex("""\b(?:ova|ovas|especial|especiales|special)\b""", RegexOption.IGNORE_CASE)
                                .containsMatchIn(it.name)
                        }.ifEmpty { matched }

                        val selected: List<Pair<SearchResponse, Boolean>> = if (season != null && season > 1) {
                            val bySeason = nonOva.filter { detectSeasonNumber(it.name) == season }
                            if (bySeason.isNotEmpty()) {
                                bySeason.map { it to true }
                            } else {
                                nonOva.filter { detectSeasonNumber(it.name) == null }
                                    .map { it to false }
                            }
                        } else {
                            nonOva.filter {
                                val s = detectSeasonNumber(it.name)
                                s == null || s == 1
                            }.ifEmpty { nonOva }.map { it to false }
                        }

                        val maxPerProvider = if (isAnime || isAnimeApi) 2 else 1
                        val ranked = selected
                            .sortedWith(
                                compareByDescending<Pair<SearchResponse, Boolean>> { (item, _) ->
                                    Regex("""\blatino\b""", RegexOption.IGNORE_CASE).containsMatchIn(item.name)
                                }.thenBy { (item, _) ->
                                    Regex("""\b(?:part|parte)\s*2\b""", RegexOption.IGNORE_CASE).containsMatchIn(item.name)
                                }.thenByDescending { (item, _) ->
                                    item.yearOk(searchYear)
                                }
                            )
                            .take(maxPerProvider)

                        if (ranked.isNotEmpty()) {
                            return@withTimeout ranked.map { (item, isSeasonMatch) ->
                                CandidateMatch(api, item, seasonSpecific = isSeasonMatch)
                            }
                        }
                    }
                }
                emptyList()
            }
        } catch (e: TimeoutCancellationException) {
            emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(e)
            emptyList()
        }
    }

    private suspend fun loadMatch(candidate: CandidateMatch): SearchMatch? {
        return try {
            withTimeout(providerSearchTimeoutMs) {
                val loaded = candidate.api.load(candidate.searchResponse.url) ?: return@withTimeout null
                SearchMatch(candidate.api.name, loaded, candidate.seasonSpecific)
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
        altTitles: List<String>,
        matchName: String,
        searchYear: Int?,
        isTv: Boolean,
        isAnime: Boolean,
        season: Int? = null,
    ): List<SearchMatch> {
        val key = "$isTv|$isAnime|$matchName|$searchYear|$season|${filter.signature()}"
        val now = System.currentTimeMillis()
        searchCache[key]?.let { if (now - it.timestamp < searchCacheMs) return it.matches }

        val targetApis = if (isAnime) {
            validApis
        } else {
            validApis.filterNot { it.isAnimeOnlyProvider() }
        }
        if (targetApis.isEmpty()) return emptyList()

        var complete = true
        val loads = AtomicInteger(0)
        val deadlineMs = if (isAnime) animeFindMatchesDeadlineMs else findMatchesDeadlineMs
        val matches = withTimeoutOrNull(deadlineMs) {
            targetApis.amap { api ->
                val candidates = searchMatches(api, title, altTitles, matchName, searchYear, isTv, isAnime, season)
                candidates.amap { candidate ->
                    if (loads.incrementAndGet() > maxLoadsForFallback) return@amap null
                    loadMatch(candidate)
                }.filterNotNull()
            }.flatten()
        } ?: run {
            complete = false
            emptyList()
        }

        val result = matches.take(maxMatchesForFallback)

        if (complete) {
            searchCache[key] = SearchCacheEntry(now, result)
            if (searchCache.size > maxSearchRamEntries) {
                synchronized(searchCache) {
                    val it = searchCache.entries.iterator()
                    while (it.hasNext()) {
                        if (now - it.next().value.timestamp >= searchCacheMs) it.remove()
                    }
                    if (searchCache.size > maxSearchRamEntries) {
                        val toDrop = searchCache.entries
                            .sortedBy { it.value.timestamp }
                            .take(searchCache.size - maxSearchRamEntries)
                            .map { it.key }
                        toDrop.forEach { searchCache.remove(it) }
                    }
                }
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

    private fun positiveMod(value: Int, mod: Int): Int {
        val r = value % mod
        return if (r < 0) r + mod else r
    }

    private fun daysAgoIso(days: Int): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -days)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    private fun slotSeed(): Int {
        val cal = Calendar.getInstance()
        val day = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        val half = if (cal.get(Calendar.HOUR_OF_DAY) >= 12) 1 else 0
        return day * 2 + half
    }

    private fun rowMode(rowKey: String): Int = positiveMod(slotSeed() + rowKey.hashCode(), 3)

    private fun rotatedPage(page: Int, rowKey: String, maxCycles: Int = 8): Int {
        if (maxCycles <= 1) return page
        val offset = positiveMod(slotSeed() + rowKey.hashCode(), maxCycles)
        return page + offset
    }

    private fun <T> List<T>.slotShuffle(rowKey: String, page: Int): List<T> {
        if (size <= 1) return this
        val seed = slotSeed().toLong() * 31L + rowKey.hashCode().toLong() * 17L + page.toLong()
        return this.shuffled(Random(seed))
    }

    private suspend fun tmdbDiscoverDaily(
        path: String,
        page: Int,
        rowKey: String,
        extraParams: Map<String, String> = emptyMap(),
        maxCycles: Int = 8,
    ): List<TmdbGeneralResult> {
        val targetPage = rotatedPage(page, rowKey, maxCycles)
        val results = tmdbDiscover(path, targetPage, extraParams, cacheOnDisk = page == 1)
        if (results.isEmpty() && targetPage != page) {
            return tmdbDiscover(path, page, extraParams, cacheOnDisk = page == 1)
        }
        return results
    }

    private data class SpecialTheme(
        val title: String,
        val params: Map<String, String>,
        val maxCycles: Int = 3,
    )

    private fun currentSpecialTheme(preferPopular: Boolean): SpecialTheme {
        val cal = Calendar.getInstance()
        val month = cal.get(Calendar.MONTH)
        val sortBy = if (preferPopular) "popularity.desc" else "vote_average.desc"

        if (month == Calendar.DECEMBER) {
            return SpecialTheme(
                title = "Especial: Navidad",
                params = mapOf(
                    "sort_by" to sortBy,
                    "with_keywords" to "207317",
                    "primary_release_date.lte" to daysAgoIso(21),
                    "vote_average.gte" to if (preferPopular) "5.8" else "6.5",
                    "vote_count.gte" to if (preferPopular) "60" else "250",
                ),
                maxCycles = 3,
            )
        }

        if (month == Calendar.OCTOBER) {
            return SpecialTheme(
                title = "Especial: Halloween y Slashers",
                params = mapOf(
                    "sort_by" to sortBy,
                    "with_genres" to "27|53",
                    "with_keywords" to "3335|12339",
                    "without_genres" to "10751,99",
                    "primary_release_date.lte" to daysAgoIso(45),
                    "vote_average.gte" to "5.8",
                    "vote_count.gte" to "100",
                ),
                maxCycles = 3,
            )
        }

        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> SpecialTheme(
                title = "Especial: Cyberpunk e IA",
                params = mapOf(
                    "sort_by" to sortBy,
                    "with_keywords" to "12190|310",
                    "without_genres" to "10751,99",
                    "primary_release_date.lte" to daysAgoIso(45),
                    "vote_average.gte" to "6.2",
                    "vote_count.gte" to "120",
                ),
            )
            Calendar.TUESDAY -> SpecialTheme(
                title = "Especial: Venganza",
                params = mapOf(
                    "sort_by" to sortBy,
                    "with_keywords" to "9748",
                    "without_genres" to "10751,99,35",
                    "primary_release_date.lte" to daysAgoIso(45),
                    "vote_average.gte" to "6.4",
                    "vote_count.gte" to "180",
                ),
            )
            Calendar.WEDNESDAY -> SpecialTheme(
                title = "Especial: Viajes en el Tiempo",
                params = mapOf(
                    "sort_by" to sortBy,
                    "with_keywords" to "4379",
                    "without_genres" to "10751,99",
                    "primary_release_date.lte" to daysAgoIso(45),
                    "vote_average.gte" to "6.3",
                    "vote_count.gte" to "150",
                ),
            )
            Calendar.THURSDAY -> SpecialTheme(
                title = "Especial: Supervivencia",
                params = mapOf(
                    "sort_by" to sortBy,
                    "with_keywords" to "10349|4458",
                    "without_genres" to "10751,99",
                    "primary_release_date.lte" to daysAgoIso(45),
                    "vote_average.gte" to "6.2",
                    "vote_count.gte" to "150",
                ),
            )
            Calendar.FRIDAY -> SpecialTheme(
                title = "Especial: Artes Marciales",
                params = mapOf(
                    "sort_by" to sortBy,
                    "with_keywords" to "779",
                    "without_genres" to "10751,99",
                    "primary_release_date.lte" to daysAgoIso(45),
                    "vote_average.gte" to "6.3",
                    "vote_count.gte" to "120",
                ),
            )
            Calendar.SATURDAY -> SpecialTheme(
                title = "Especial: Atracos y Detectives",
                params = mapOf(
                    "sort_by" to sortBy,
                    "with_keywords" to "10051|703",
                    "without_genres" to "10751,99",
                    "primary_release_date.lte" to daysAgoIso(45),
                    "vote_average.gte" to "6.5",
                    "vote_count.gte" to "200",
                ),
            )
            else -> SpecialTheme(
                title = "Especial: Clásicos 80s y 90s",
                params = mapOf(
                    "sort_by" to sortBy,
                    "primary_release_date.gte" to "1980-01-01",
                    "primary_release_date.lte" to "1999-12-31",
                    "without_genres" to "10751,16,99",
                    "vote_average.gte" to "7.3",
                    "vote_count.gte" to "800",
                ),
                maxCycles = 5,
            )
        }
    }

    override val mainPage = listOf(
        mainPage("estrenos_digitales", "Estrenos Digitales", false),
        mainPage("tendencias", "Tendencias de la Semana", false),
        mainPage("especial_dinamico", "Especial del Día", false),
        mainPage("mejor_calificadas_curadas", "Mejores Puntuadas", false),
        mainPage("series_adictivas", "Series Adictivas", false),
        mainPage("accion_r", "Acción Sin Censura", false),
        mainPage("scifi_oscuro", "Sci-Fi Oscuro y Distopías", false),
        mainPage("aventura_fantasia", "Aventura y Fantasía", false),
        mainPage("guerreros", "Guerreros, Épicas y Guerras", false),
        mainPage("thrillers_curados", "Thrillers y Giros Mentales", false),
        mainPage("terror_r", "Terror", false),
        mainPage("crimen_curado", "Mafia, Crimen y Bajo Mundo", false),
        mainPage("comedia_r_curada", "Comedia", false),
        mainPage("hechos_reales", "Basado en Hechos Reales", false),
        mainPage("animacion_adulta", "Animación Adulta", false),
        mainPage("anime_seinen", "Anime de Acción y Seinen", false),
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val horizontal = false
        val key = request.data
        val mode = rowMode(key)
        var rowTitle = request.name

        val raw = when (key) {
            "estrenos_digitales" -> tmdbDiscover(
                "/discover/movie",
                page,
                mapOf(
                    "sort_by" to "popularity.desc",
                    "with_release_type" to "4|5",
                    "release_date.gte" to daysAgoIso(102),
                    "release_date.lte" to daysAgoIso(12),
                    "primary_release_date.gte" to daysAgoIso(540),
                    "without_genres" to "10751",
                    "vote_count.gte" to "30",
                )
            )

            "tendencias" -> bothRows(
                {
                    val movieCutoff = daysAgoIso(21)
                    val first = tmdbTrending("/trending/movie/week", page)
                        .filter { item ->
                            val d = item.releaseDate
                            !d.isNullOrBlank() && d <= movieCutoff
                        }
                    if (first.size < 6 && page == 1) {
                        val extra = tmdbTrending("/trending/movie/week", 2, cacheOnDisk = false)
                            .filter { item ->
                                val d = item.releaseDate
                                !d.isNullOrBlank() && d <= movieCutoff
                            }
                        first + extra
                    } else {
                        first
                    }
                },
                {
                    val tvCutoff = daysAgoIso(1)
                    tmdbTrending("/trending/tv/week", page)
                        .filter { item ->
                            val d = item.firstAirDate
                            val kids = item.genreIds.orEmpty().contains(10762)
                            !kids && (d.isNullOrBlank() || d <= tvCutoff)
                        }
                },
            )

            "especial_dinamico" -> {
                val theme = currentSpecialTheme(slotSeed() % 2 == 0)
                rowTitle = theme.title
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_${theme.title}",
                    theme.params,
                    maxCycles = theme.maxCycles,
                )
            }

            "mejor_calificadas_curadas" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "primary_release_date.gte" to daysAgoIso(2555),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "without_genres" to "10751,16,99",
                        "vote_average.gte" to "7.2",
                        "vote_count.gte" to "500",
                    ),
                    maxCycles = 4,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "without_genres" to "10751,16,99",
                        "vote_average.gte" to "7.2",
                        "vote_count.gte" to "120",
                        "vote_count.lte" to "900",
                    ),
                    maxCycles = 6,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "without_genres" to "10751,16,99",
                        "vote_average.gte" to "7.5",
                        "vote_count.gte" to "1500",
                    ),
                    maxCycles = 8,
                )
            }

            "series_adictivas" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/tv",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_genres" to "18|80|10765|10759",
                        "without_genres" to "10762,10766,10751",
                        "watch_region" to "MX",
                        "with_watch_providers" to "8|119|1899|350",
                        "first_air_date.gte" to daysAgoIso(1825),
                        "vote_average.gte" to "7.4",
                        "vote_count.gte" to "200",
                    ),
                    maxCycles = 3,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/tv",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "with_genres" to "18|80|10765|10759",
                        "without_genres" to "10762,10766,10751",
                        "first_air_date.lte" to daysAgoIso(30),
                        "vote_average.gte" to "7.4",
                        "vote_count.gte" to "80",
                        "vote_count.lte" to "500",
                    ),
                    maxCycles = 5,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/tv",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "18|80|10765|10759",
                        "without_genres" to "10762,10766,10751",
                        "watch_region" to "MX",
                        "with_watch_providers" to "8|119|1899|350",
                        "vote_average.gte" to "7.6",
                        "vote_count.gte" to "400",
                    ),
                    maxCycles = 6,
                )
            }

            "accion_r" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_genres" to "28",
                        "without_genres" to "10751",
                        "certification_country" to "US",
                        "certification" to "R",
                        "primary_release_date.gte" to daysAgoIso(2190),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "vote_average.gte" to "6.2",
                        "vote_count.gte" to "150",
                    ),
                    maxCycles = 4,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "with_genres" to "28",
                        "without_genres" to "10751,16,35",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.6",
                        "vote_count.gte" to "80",
                        "vote_count.lte" to "700",
                    ),
                    maxCycles = 5,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "28",
                        "without_genres" to "10751",
                        "certification_country" to "US",
                        "certification" to "R",
                        "primary_release_date.gte" to "1980-01-01",
                        "primary_release_date.lte" to daysAgoIso(2190),
                        "vote_average.gte" to "6.5",
                        "vote_count.gte" to "400",
                    ),
                    maxCycles = 8,
                )
            }

            "scifi_oscuro" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_genres" to "878",
                        "without_genres" to "10751,35,10749",
                        "primary_release_date.gte" to daysAgoIso(2190),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "vote_average.gte" to "6.2",
                        "vote_count.gte" to "150",
                    ),
                    maxCycles = 4,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "with_genres" to "878",
                        "without_genres" to "10751,35,10749",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.5",
                        "vote_count.gte" to "80",
                        "vote_count.lte" to "700",
                    ),
                    maxCycles = 5,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "878",
                        "without_genres" to "10751,35,10749",
                        "primary_release_date.gte" to "1979-01-01",
                        "primary_release_date.lte" to daysAgoIso(2190),
                        "vote_average.gte" to "6.6",
                        "vote_count.gte" to "400",
                    ),
                    maxCycles = 8,
                )
            }

            "aventura_fantasia" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_genres" to "12|14",
                        "without_genres" to "10751,16",
                        "certification_country" to "US",
                        "certification.gte" to "PG-13",
                        "certification.lte" to "R",
                        "primary_release_date.gte" to daysAgoIso(2190),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "vote_average.gte" to "6.2",
                        "vote_count.gte" to "150",
                    ),
                    maxCycles = 4,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "with_genres" to "12|14",
                        "without_genres" to "10751,16",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.6",
                        "vote_count.gte" to "80",
                        "vote_count.lte" to "700",
                    ),
                    maxCycles = 5,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "12|14",
                        "without_genres" to "10751,16",
                        "certification_country" to "US",
                        "certification.gte" to "PG-13",
                        "certification.lte" to "R",
                        "primary_release_date.gte" to "1980-01-01",
                        "primary_release_date.lte" to daysAgoIso(2190),
                        "vote_average.gte" to "6.5",
                        "vote_count.gte" to "400",
                    ),
                    maxCycles = 8,
                )
            }

            "guerreros" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_genres" to "10752|36",
                        "without_genres" to "10751,99,35",
                        "primary_release_date.gte" to daysAgoIso(2555),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "vote_average.gte" to "6.3",
                        "vote_count.gte" to "120",
                    ),
                    maxCycles = 3,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "with_genres" to "10752|36",
                        "without_genres" to "10751,99,35",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.8",
                        "vote_count.gte" to "80",
                        "vote_count.lte" to "700",
                    ),
                    maxCycles = 5,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "10752|36",
                        "without_genres" to "10751,99,35",
                        "certification_country" to "US",
                        "certification" to "R",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.5",
                        "vote_count.gte" to "300",
                    ),
                    maxCycles = 6,
                )
            }

            "thrillers_curados" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_genres" to "53,9648",
                        "without_genres" to "35,10751",
                        "primary_release_date.gte" to daysAgoIso(2190),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "vote_average.gte" to "6.4",
                        "vote_count.gte" to "150",
                    ),
                    maxCycles = 4,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "with_genres" to "53,9648",
                        "without_genres" to "35,10751",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.7",
                        "vote_count.gte" to "80",
                        "vote_count.lte" to "700",
                    ),
                    maxCycles = 5,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "53,9648",
                        "without_genres" to "35,10751",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.7",
                        "vote_count.gte" to "400",
                    ),
                    maxCycles = 8,
                )
            }

            "terror_r" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_genres" to "27",
                        "without_genres" to "10751",
                        "certification_country" to "US",
                        "certification" to "R",
                        "primary_release_date.gte" to daysAgoIso(2190),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "vote_average.gte" to "6.0",
                        "vote_count.gte" to "150",
                    ),
                    maxCycles = 4,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "with_genres" to "27",
                        "without_genres" to "10751,35",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.3",
                        "vote_count.gte" to "80",
                        "vote_count.lte" to "700",
                    ),
                    maxCycles = 5,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "27",
                        "without_genres" to "10751",
                        "certification_country" to "US",
                        "certification" to "R",
                        "primary_release_date.gte" to "1975-01-01",
                        "primary_release_date.lte" to daysAgoIso(2190),
                        "vote_average.gte" to "6.3",
                        "vote_count.gte" to "400",
                    ),
                    maxCycles = 8,
                )
            }

            "crimen_curado" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_genres" to "80,18",
                        "without_genres" to "35,10751",
                        "primary_release_date.gte" to daysAgoIso(2190),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "vote_average.gte" to "6.5",
                        "vote_count.gte" to "150",
                    ),
                    maxCycles = 4,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "with_genres" to "80,18",
                        "without_genres" to "35,10751",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.8",
                        "vote_count.gte" to "80",
                        "vote_count.lte" to "700",
                    ),
                    maxCycles = 5,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "80,18",
                        "without_genres" to "35,10751",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.8",
                        "vote_count.gte" to "500",
                    ),
                    maxCycles = 8,
                )
            }

            "comedia_r_curada" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_genres" to "35",
                        "without_genres" to "10751,10749",
                        "certification_country" to "US",
                        "certification.gte" to "PG-13",
                        "certification.lte" to "R",
                        "primary_release_date.gte" to daysAgoIso(2190),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "vote_average.gte" to "6.0",
                        "vote_count.gte" to "150",
                    ),
                    maxCycles = 4,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "with_genres" to "35",
                        "without_genres" to "10751,10749",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.6",
                        "vote_count.gte" to "80",
                        "vote_count.lte" to "700",
                    ),
                    maxCycles = 5,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "35",
                        "without_genres" to "10751,10749",
                        "certification_country" to "US",
                        "certification.gte" to "PG-13",
                        "certification.lte" to "R",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.2",
                        "vote_count.gte" to "400",
                    ),
                    maxCycles = 8,
                )
            }

            "hechos_reales" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_keywords" to "9672",
                        "without_genres" to "10751,16,99",
                        "primary_release_date.gte" to daysAgoIso(2555),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "vote_average.gte" to "6.5",
                        "vote_count.gte" to "100",
                    ),
                    maxCycles = 3,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "with_keywords" to "9672",
                        "without_genres" to "10751,16,99",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.8",
                        "vote_count.gte" to "80",
                        "vote_count.lte" to "600",
                    ),
                    maxCycles = 4,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_keywords" to "9672",
                        "without_genres" to "10751,16,99",
                        "primary_release_date.lte" to daysAgoIso(60),
                        "vote_average.gte" to "6.8",
                        "vote_count.gte" to "300",
                    ),
                    maxCycles = 6,
                )
            }

            "animacion_adulta" -> bothRows(
                {
                    val movieParams = when (mode) {
                        0 -> mapOf(
                            "sort_by" to "popularity.desc",
                            "with_genres" to "16",
                            "with_original_language" to "en",
                            "without_genres" to "10751",
                            "certification_country" to "US",
                            "certification" to "R",
                            "primary_release_date.lte" to daysAgoIso(60),
                            "vote_count.gte" to "50",
                        )
                        2 -> mapOf(
                            "sort_by" to "vote_average.desc",
                            "with_genres" to "16",
                            "with_original_language" to "en",
                            "without_genres" to "10751",
                            "certification_country" to "US",
                            "certification" to "R",
                            "primary_release_date.lte" to daysAgoIso(60),
                            "vote_average.gte" to "6.5",
                            "vote_count.gte" to "40",
                            "vote_count.lte" to "350",
                        )
                        else -> mapOf(
                            "sort_by" to "vote_average.desc",
                            "with_genres" to "16",
                            "with_original_language" to "en",
                            "without_genres" to "10751",
                            "certification_country" to "US",
                            "certification" to "R",
                            "primary_release_date.lte" to daysAgoIso(60),
                            "vote_count.gte" to "150",
                        )
                    }
                    tmdbDiscoverDaily(
                        "/discover/movie",
                        page,
                        "${key}_movie_$mode",
                        movieParams,
                        maxCycles = if (mode == 1) 5 else 3,
                    )
                },
                {
                    val tvParams = when (mode) {
                        0 -> mapOf(
                            "sort_by" to "popularity.desc",
                            "with_genres" to "16",
                            "with_original_language" to "en",
                            "without_genres" to "10762,10751",
                            "vote_count.gte" to "50",
                        )
                        2 -> mapOf(
                            "sort_by" to "vote_average.desc",
                            "with_genres" to "16",
                            "with_original_language" to "en",
                            "without_genres" to "10762,10751",
                            "vote_average.gte" to "7.0",
                            "vote_count.gte" to "40",
                            "vote_count.lte" to "350",
                        )
                        else -> mapOf(
                            "sort_by" to "vote_average.desc",
                            "with_genres" to "16",
                            "with_original_language" to "en",
                            "without_genres" to "10762,10751",
                            "vote_count.gte" to "150",
                        )
                    }
                    tmdbDiscoverDaily(
                        "/discover/tv",
                        page,
                        "${key}_tv_$mode",
                        tvParams,
                        maxCycles = if (mode == 1) 5 else 3,
                    )
                },
            )

            "anime_seinen" -> when (mode) {
                0 -> tmdbDiscoverDaily(
                    "/discover/tv",
                    page,
                    "${key}_pop",
                    mapOf(
                        "sort_by" to "popularity.desc",
                        "with_genres" to "16",
                        "with_original_language" to "ja",
                        "without_genres" to "10762",
                        "watch_region" to "MX",
                        "with_watch_providers" to "8|283",
                        "vote_average.gte" to "7.2",
                        "vote_count.gte" to "200",
                    ),
                    maxCycles = 3,
                )
                2 -> tmdbDiscoverDaily(
                    "/discover/tv",
                    page,
                    "${key}_gems",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "16",
                        "with_original_language" to "ja",
                        "without_genres" to "10762",
                        "vote_average.gte" to "7.4",
                        "vote_count.gte" to "60",
                        "vote_count.lte" to "400",
                    ),
                    maxCycles = 4,
                )
                else -> tmdbDiscoverDaily(
                    "/discover/tv",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "16",
                        "with_original_language" to "ja",
                        "without_genres" to "10762",
                        "watch_region" to "MX",
                        "with_watch_providers" to "8|283",
                        "vote_average.gte" to "7.2",
                        "vote_count.gte" to "200",
                    ),
                    maxCycles = 5,
                )
            }

            else -> emptyList()
        }

        val shouldShuffle = key != "estrenos_digitales" && key != "tendencias"
        val ordered = rowResults(raw).let { if (shouldShuffle) it.slotShuffle(key, page) else it }
        val results = ordered.mapNotNull { it.toGeneralSearchResponse(horizontal) }

        return newHomePageResponse(
            HomePageList(rowTitle, results, horizontal),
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

        val detailsParams = mapOf("append_to_response" to "alternative_titles,translations")
        val details = if (isTv) {
            parseJson<TmdbGeneralDetails>(tmdbGet("/tv/$id", detailsParams))
        } else {
            parseJson<TmdbGeneralDetails>(tmdbGet("/movie/$id", detailsParams))
        }

        val title = details.displayTitle.takeIf { it.isNotBlank() } ?: return null
        val isAnime = details.isAnime
        val altTitles = buildAltTitles(details, title, isAnime)
        val type = if (isTv) TvType.TvSeries else TvType.Movie
        val year = data.year ?: details.year
        val poster = getImageUrl(details.posterPath)
        val backdrop = getImageUrl(details.backdropPath, "w780")
        val score = Score.from10(details.voteAverage)
        val tags = details.genres?.mapNotNull { it.name }

        return if (isTv) {
            val episodes = buildTmdbEpisodes(id, title, altTitles, year, isAnime, details.seasons)
            newTvSeriesLoadResponse(title, url, type, episodes = episodes) {
                this.posterUrl = poster
                this.backgroundPosterUrl = backdrop
                this.year = year
                this.plot = details.overview
                this.score = score
                this.tags = tags
            }
        } else {
            val deferred = GeneralDeferredData(
                title = title,
                altTitles = altTitles.takeIf { it.isNotEmpty() },
                year = year,
                isTv = false,
                isAnime = isAnime,
            ).toJson()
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
        altTitles: List<String>,
        year: Int?,
        isAnime: Boolean,
        seasons: List<GeneralSeason>?,
    ): List<Episode> {
        val validSeasons = seasons.orEmpty()
            .filter { (it.seasonNumber ?: 0) > 0 && (it.episodeCount ?: 0) > 0 }
            .sortedBy { it.seasonNumber }

        val fetched = mutableListOf<Pair<Int, List<GeneralTvEpisode>>>()
        for (chunk in validSeasons.chunked(4)) {
            val part = chunk.amap { season ->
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
            fetched.addAll(part)
        }

        val storedAlts = altTitles.takeIf { it.isNotEmpty() }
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
                            altTitles = storedAlts,
                            year = year,
                            isTv = true,
                            isAnime = isAnime,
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

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        var linksFound = false
        val wrappedCallback: (ExtractorLink) -> Unit = { link ->
            linksFound = true
            callback(link)
        }

        suspend fun play(sources: List<GeneralCrossSource>): Boolean {
            val allowed = sources.filter { filter.isAllowed(it.apiName) }
            allowed.amap { source ->
                getApiFromNameNull(source.apiName)?.let {
                    try {
                        it.loadLinks(source.dataUrl, isCasting, subtitleCallback, wrappedCallback)
                    } catch (e: Exception) {
                        logError(e)
                    }
                }
            }
            if (!linksFound) notifyNoSources(sources.size - allowed.size, sources.size)
            return linksFound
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

    private fun extractAnimeEpisodes(anime: AnimeLoadResponse): List<List<Episode>> {
        val out = mutableListOf<List<Episode>>()
        anime.episodes[DubStatus.Dubbed]?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        anime.episodes[DubStatus.Subbed]?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        anime.episodes.forEach { (status, eps) ->
            if (status != DubStatus.Dubbed && status != DubStatus.Subbed && eps.isNotEmpty()) {
                out.add(eps)
            }
        }
        return out
    }

    private fun pickEpisode(
        episodes: List<Episode>,
        season: Int?,
        episode: Int?,
        absolute: Int?,
        seasonSpecific: Boolean,
    ): Episode? {
        if (episodes.isEmpty()) return null
        if (season != null && episode != null) {
            episodes.firstOrNull { it.season == season && it.episode == episode }?.let { return it }
            if (seasonSpecific || season == 1) {
                episodes.firstOrNull { it.season == null && it.episode == episode }?.let { return it }
                if (episodes.all { it.season == null && it.episode == null }) {
                    episodes.getOrNull(episode - 1)?.let { return it }
                }
            }
        }
        return absolute?.let { position ->
            episodes
                .sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
                .getOrNull(position)
        }
    }

    private suspend fun resolveSources(deferred: GeneralDeferredData): List<GeneralCrossSource> {
        val matches = findMatches(
            deferred.title,
            deferred.altTitles.orEmpty(),
            filterName(deferred.title),
            deferred.year,
            deferred.isTv,
            deferred.isAnime,
            deferred.season,
        )

        if (!deferred.isTv) {
            return matches.flatMap { match ->
                when (val loaded = match.loaded) {
                    is MovieLoadResponse -> listOf(GeneralCrossSource(match.providerName, loaded.dataUrl))
                    is AnimeLoadResponse -> extractAnimeEpisodes(loaded)
                        .mapNotNull { it.firstOrNull() }
                        .distinctBy { it.data }
                        .map { GeneralCrossSource(match.providerName, it.data) }
                    else -> emptyList()
                }
            }
        }

        val season = deferred.season
        val episode = deferred.episode
        val absolute = deferred.index
        return matches.flatMap { match ->
            when (val loaded = match.loaded) {
                is TvSeriesLoadResponse -> {
                    pickEpisode(loaded.episodes, season, episode, absolute, match.seasonSpecific)
                        ?.let { listOf(GeneralCrossSource(match.providerName, it.data)) }
                        ?: emptyList()
                }
                is AnimeLoadResponse -> {
                    extractAnimeEpisodes(loaded)
                        .mapNotNull { eps ->
                            pickEpisode(eps, season, episode, absolute, match.seasonSpecific)
                        }
                        .distinctBy { it.data }
                        .map { GeneralCrossSource(match.providerName, it.data) }
                }
                else -> emptyList()
            }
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

    private suspend fun tmdbGet(
        path: String,
        params: Map<String, String> = emptyMap(),
        cacheOnDisk: Boolean = params["page"].let { it == null || it == "1" },
    ): String {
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
        if (tmdbCache.size > maxTmdbRamEntries) {
            synchronized(tmdbCache) {
                val it = tmdbCache.entries.iterator()
                while (it.hasNext()) {
                    if (now - it.next().value.timestamp >= tmdbCacheMs) it.remove()
                }
                if (tmdbCache.size > maxTmdbRamEntries) {
                    val toDrop = tmdbCache.entries
                        .sortedBy { it.value.timestamp }
                        .take(tmdbCache.size - maxTmdbRamEntries)
                        .map { it.key }
                    toDrop.forEach { tmdbCache.remove(it) }
                }
            }
        }
        if (cacheOnDisk) writeCacheFile(key, body)
        return body
    }

    private suspend fun tmdbDiscover(
        path: String,
        page: Int,
        extraParams: Map<String, String> = emptyMap(),
        cacheOnDisk: Boolean = page == 1,
    ): List<TmdbGeneralResult> {
        return parseJson<TmdbGeneralPageResult>(
            tmdbGet(
                path,
                buildMap {
                    put("page", "$page")
                    putAll(extraParams)
                },
                cacheOnDisk = cacheOnDisk,
            )
        ).results ?: emptyList()
    }

    private suspend fun tmdbTrending(
        path: String,
        page: Int,
        cacheOnDisk: Boolean = page == 1,
    ): List<TmdbGeneralResult> {
        return parseJson<TmdbGeneralPageResult>(
            tmdbGet(
                path,
                mapOf("page" to "$page"),
                cacheOnDisk = cacheOnDisk,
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

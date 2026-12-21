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
import kotlinx.coroutines.awaitAll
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
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.random.Random

data class CatalogoGeneralData(
    @JsonProperty("id") val id: Int? = null,
    @JsonProperty("isTv") val isTv: Boolean = false,
    @JsonProperty("title") val title: String? = null,
    @JsonProperty("year") val year: Int? = null,
    @JsonProperty("source") val source: String? = null,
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
    @JsonProperty("vote_count") val voteCount: Int? = null,
    @JsonProperty("popularity") val popularity: Double? = null,
    @JsonProperty("release_date") val releaseDate: String? = null,
    @JsonProperty("first_air_date") val firstAirDate: String? = null,
    @JsonProperty("media_type") val mediaType: String? = null,
    @JsonProperty("genre_ids") val genreIds: List<Int>? = null,
    @JsonProperty("original_language") val originalLanguage: String? = null,
) {
    val isTv get() = name != null || mediaType == "tv"
    val displayTitle get() = title ?: originalTitle ?: name ?: originalName ?: ""
    val year get() = (releaseDate ?: firstAirDate)?.take(4)?.toIntOrNull()
    val isAnime: Boolean
        get() = genreIds.orEmpty().contains(16) &&
            originalLanguage?.lowercase(Locale.US) in setOf("ja", "zh", "ko")
}

data class TmdbGeneralPageResult(
    @JsonProperty("results") val results: List<TmdbGeneralResult>? = null,
)

data class TmdbPersonSearchResult(
    @JsonProperty("results") val results: List<TmdbPerson>? = null,
)

data class TmdbPerson(
    @JsonProperty("id") val id: Int? = null,
    @JsonProperty("name") val name: String? = null,
    @JsonProperty("known_for_department") val knownForDepartment: String? = null,
)

data class TmdbKeywordSearchResult(
    @JsonProperty("results") val results: List<TmdbKeyword>? = null,
)

data class TmdbKeyword(
    @JsonProperty("id") val id: Int? = null,
    @JsonProperty("name") val name: String? = null,
)

data class TmdbTvCreditsResult(
    @JsonProperty("cast") val cast: List<TmdbGeneralResult>? = null,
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
    @JsonProperty("originalTitle") val originalTitle: String? = null,
    @JsonProperty("originalLanguage") val originalLanguage: String? = null,
    @JsonProperty("altTitles") val altTitles: List<String>? = null,
    @JsonProperty("esAltTitles") val esAltTitles: List<String>? = null,
    @JsonProperty("spainAltTitles") val spainAltTitles: List<String>? = null,
    @JsonProperty("year") val year: Int? = null,
    @JsonProperty("isTv") val isTv: Boolean = false,
    @JsonProperty("isAnime") val isAnime: Boolean = false,
    @JsonProperty("season") val season: Int? = null,
    @JsonProperty("episode") val episode: Int? = null,
    @JsonProperty("index") val index: Int? = null,
    @JsonProperty("exactEntry") val exactEntry: Boolean = false,
    @JsonProperty("runtimeMinutes") val runtimeMinutes: Int? = null,
    @JsonProperty("releaseDate") val releaseDate: String? = null,
)

data class AniListPageEnvelope(
    @JsonProperty("data") val data: AniListPageData? = null,
)

data class AniListPageData(
    @JsonProperty("Page") val page: AniListPage? = null,
)

data class AniListPage(
    @JsonProperty("pageInfo") val pageInfo: AniListPageInfo? = null,
    @JsonProperty("media") val media: List<AniListMedia>? = null,
)

data class AniListPageInfo(
    @JsonProperty("hasNextPage") val hasNextPage: Boolean? = null,
)

data class AniListMediaEnvelope(
    @JsonProperty("data") val data: AniListMediaData? = null,
)

data class AniListMediaData(
    @JsonProperty("Media") val media: AniListMedia? = null,
)

data class AniListTitle(
    @JsonProperty("romaji") val romaji: String? = null,
    @JsonProperty("english") val english: String? = null,
    @JsonProperty("native") val native: String? = null,
)

data class AniListCoverImage(
    @JsonProperty("large") val large: String? = null,
    @JsonProperty("extraLarge") val extraLarge: String? = null,
)

data class AniListFuzzyDate(
    @JsonProperty("year") val year: Int? = null,
)

data class AniListNextAiring(
    @JsonProperty("episode") val episode: Int? = null,
)

data class AniListMedia(
    @JsonProperty("id") val id: Int? = null,
    @JsonProperty("title") val title: AniListTitle? = null,
    @JsonProperty("synonyms") val synonyms: List<String>? = null,
    @JsonProperty("format") val format: String? = null,
    @JsonProperty("status") val status: String? = null,
    @JsonProperty("episodes") val episodes: Int? = null,
    @JsonProperty("nextAiringEpisode") val nextAiringEpisode: AniListNextAiring? = null,
    @JsonProperty("seasonYear") val seasonYear: Int? = null,
    @JsonProperty("startDate") val startDate: AniListFuzzyDate? = null,
    @JsonProperty("duration") val duration: Int? = null,
    @JsonProperty("averageScore") val averageScore: Int? = null,
    @JsonProperty("genres") val genres: List<String>? = null,
    @JsonProperty("description") val description: String? = null,
    @JsonProperty("coverImage") val coverImage: AniListCoverImage? = null,
    @JsonProperty("bannerImage") val bannerImage: String? = null,
) {
    val isMovie get() = format.equals("MOVIE", ignoreCase = true)
    val displayTitle: String
        get() = title?.english?.takeIf { it.isNotBlank() }
            ?: title?.romaji?.takeIf { it.isNotBlank() }
            ?: title?.native?.takeIf { it.isNotBlank() }
            ?: ""
    val year get() = seasonYear ?: startDate?.year
}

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
    companion object {
        private const val HELP_CARD_ID = -1
        private const val HELP_DATA_TOKEN = "__catalogo_general_help__"
        private const val SOURCE_ANILIST = "anilist"
        private const val ANILIST_API_URL = "https://graphql.anilist.co"

        private val ANILIST_DISCOVER_QUERY = """
            query (
                ${'$'}page: Int,
                ${'$'}perPage: Int,
                ${'$'}sort: [MediaSort],
                ${'$'}formatIn: [MediaFormat],
                ${'$'}statusIn: [MediaStatus],
                ${'$'}genreIn: [String],
                ${'$'}genreNotIn: [String],
                ${'$'}tagIn: [String],
                ${'$'}search: String,
                ${'$'}startDateGreater: FuzzyDateInt,
                ${'$'}startDateLesser: FuzzyDateInt,
                ${'$'}averageScoreGreater: Int,
                ${'$'}popularityGreater: Int,
                ${'$'}countryOfOrigin: CountryCode
            ) {
                Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                    pageInfo { hasNextPage }
                    media(
                        type: ANIME,
                        isAdult: false,
                        sort: ${'$'}sort,
                        format_in: ${'$'}formatIn,
                        status_in: ${'$'}statusIn,
                        genre_in: ${'$'}genreIn,
                        genre_not_in: ${'$'}genreNotIn,
                        tag_in: ${'$'}tagIn,
                        search: ${'$'}search,
                        startDate_greater: ${'$'}startDateGreater,
                        startDate_lesser: ${'$'}startDateLesser,
                        averageScore_greater: ${'$'}averageScoreGreater,
                        popularity_greater: ${'$'}popularityGreater,
                        countryOfOrigin: ${'$'}countryOfOrigin
                    ) {
                        id
                        title { romaji english native }
                        format
                        status
                        seasonYear
                        startDate { year }
                        averageScore
                        coverImage { large extraLarge }
                        bannerImage
                    }
                }
            }
        """.trimIndent()

        private val ANILIST_DETAIL_QUERY = """
            query (${'$'}id: Int) {
                Media(id: ${'$'}id, type: ANIME) {
                    id
                    title { romaji english native }
                    synonyms
                    format
                    status
                    episodes
                    nextAiringEpisode { episode }
                    seasonYear
                    startDate { year }
                    duration
                    averageScore
                    genres
                    description(asHtml: false)
                    coverImage { large extraLarge }
                    bannerImage
                }
            }
        """.trimIndent()

        val SEARCH_HELP_TEXT = """
            Empieza con / en el buscador y combina los filtros en cualquier orden. Sin tipo, busca solo películas.

            • Tipos (TMDB): peli, serie (combinables: /peli serie terror)
            • Anime (solo AniList): /anime mezcla series y películas; /serie anime solo series; /peli anime solo películas
            • Etiquetas anime: shonen, seinen, isekai, mecha y título directo (/anime solo leveling)
            • Orden: popularidad por defecto; agrega top para mejor nota
            • Años: 2024, 2015-2020, 80s, 90s, 2000s
            • Actores (TMDB): escribe el nombre junto a los filtros (/keanu reeves accion)
            • Géneros: accion, aventura, animacion, comedia, crimen, documental, drama, familia, infantil, fantasia, historia, terror, musica, misterio, romance, scifi, thriller, guerra, western, reality, telenovela

            Ejemplos:
            /accion scifi
            /terror 2024
            /comedia 90s top
            /peli serie crimen
            /serie anime accion
            /peli anime fantasia
            /shonen 2024
            /seinen top
            /anime jujutsu kaisen
            /leonardo dicaprio drama 2010-2020
        """.trimIndent()
    }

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
    private val mixedProviderHints = listOf("peli", "cine", "serie", "dorama", "novela")

    private fun MainAPI.isAnimeOnlyProvider(): Boolean {
        val types = this.supportedTypes
        if (types.isNotEmpty() && types.all { it in animeTvTypes }) return true

        val lowerName = stripAccents(this.name).lowercase(Locale.US)
        val looksMixed = mixedProviderHints.any { it in lowerName }
        return "anime" in lowerName && !looksMixed
    }

    private fun MainAPI.isOkRuProvider(): Boolean {
        val cleanName = stripAccents(this.name)
            .lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9]"""), "")
        return cleanName == "okru" ||
            cleanName == "ok" ||
            this.mainUrl.contains("ok.ru", ignoreCase = true)
    }

    private fun MainAPI.isAllowedSpanishLang(): Boolean {
        val l = this.lang.lowercase(Locale.US)
        return l == "mx" || l == "es" || l.startsWith("es-")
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

    private val latAmCountries = setOf("MX", "AR", "CO", "CL", "PE", "EC", "VE", "UY", "BO", "PY", "CR", "PA", "GT", "DO")

    private fun buildLatAmAltTitles(
        details: TmdbGeneralDetails,
        primaryTitle: String,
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

        val altList = details.alternativeTitles?.results.orEmpty() +
            details.alternativeTitles?.titles.orEmpty()

        // Priorizar Latinoamérica (MX primero, luego resto de LatAm), excluyendo títulos exclusivos de España
        altList.filter { it.country.equals("MX", ignoreCase = true) }
            .forEach { addIfUseful(it.title) }
        altList.filter { it.country?.uppercase(Locale.US) in latAmCountries && !it.country.equals("MX", ignoreCase = true) }
            .forEach { addIfUseful(it.title) }

        val latAmTranslations = details.translations?.translations.orEmpty()
            .filter { it.lang.equals("es", ignoreCase = true) && !it.country.equals("ES", ignoreCase = true) }
            .sortedByDescending {
                when (it.country?.uppercase(Locale.US)) {
                    "MX" -> 2
                    in latAmCountries -> 1
                    else -> 0
                }
            }
        latAmTranslations.forEach { t ->
            addIfUseful(t.data?.title ?: t.data?.name)
        }

        return out.take(3)
    }

    private fun buildSpainAltTitles(
        details: TmdbGeneralDetails,
        primaryTitle: String,
        latAmAltTitles: List<String>,
    ): List<String> {
        val seen = HashSet<String>()
        (listOf(primaryTitle) + latAmAltTitles).forEach {
            seen.add(comparableName(it).lowercase(Locale.US))
        }
        val out = mutableListOf<String>()

        fun addIfUseful(candidate: String?) {
            val clean = candidate?.trim()?.takeIf { it.length >= 2 } ?: return
            if (!isLatinSearchable(clean)) return
            val comp = comparableName(clean).lowercase(Locale.US)
            if (comp.isBlank() || !seen.add(comp)) return
            out.add(clean)
        }

        details.translations?.translations.orEmpty()
            .filter { it.lang.equals("es", ignoreCase = true) && it.country.equals("ES", ignoreCase = true) }
            .forEach { t -> addIfUseful(t.data?.title ?: t.data?.name) }

        val altList = details.alternativeTitles?.results.orEmpty() +
            details.alternativeTitles?.titles.orEmpty()
        altList.filter { it.country.equals("ES", ignoreCase = true) }
            .forEach { addIfUseful(it.title) }

        return out.take(2)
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

    private fun buildAniListAltTitles(
        media: AniListMedia,
        primaryTitle: String,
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

        addIfUseful(media.title?.romaji)
        addIfUseful(media.title?.english)
        media.synonyms.orEmpty().forEach { addIfUseful(it) }
        return out.take(4)
    }

    private val validApis: List<MainAPI>
        get() {
            val blocked = filter.effectiveBlocked()
            return apis.filter {
                (it.isAllowedSpanishLang() || it.isOkRuProvider()) &&
                    it.providerType != ProviderType.MetaProvider &&
                    it.name !in blocked
            }
        }

    private val providerSearchTimeoutMs = 3_500L
    private val animeSearchTimeoutMs = 6_000L
    private val animeLoadTimeoutMs = 7_000L
    private val findMatchesDeadlineMs = 4_500L
    private val fallbackLoadLinksTimeoutMs = 6_000L
    private val animeFindMatchesDeadlineMs = 9_000L
    private val maxMatchesForFallback = 8
    private val maxLoadsForFallback = 10
    private val maxGeneralLoadsForAnime = 4
    private val maxCandidatesPerProvider = 2

    private val okRuSearchTimeoutMs = 3_500L
    private val okRuPassSearchDeadlineMs = 7_500L
    private val okRuLoadTimeoutMs = 3_500L
    private val okRuLoadLinksTimeoutMs = 4_500L
    private val okRuMaxCandidatesToLoad = 6
    private val okRuMaxMatches = 3
    private val okRuMinSatisfactoryQuality = 720
    private val okRuRecentReleaseDays = 180L

    private val okRuCyrillicRegex = Regex("""[\u0400-\u04FF]""")
    private val okRuFileExtRegex = Regex("""\.(?:mp4|mkv|avi|mov|wmv|flv|webm)\b""", RegexOption.IGNORE_CASE)
    private val okRuTrailingTsExtRegex = Regex("""\.ts\s*$""", RegexOption.IGNORE_CASE)
    private val okRuInvisibleCharsRegex = Regex("""[\u200B-\u200F\u202A-\u202E\u2060\uFEFF]""")
    private val okRuUnicodeSpaceRegex = Regex("""[\u00A0\u2000-\u200A\u202F\u205F\u3000]+""")
    private val okRuSepClass = "|┊│┃¦║❘❙❚｜￨┆┇┋╎╏⋮⁞⸽⦀╽╿⏐∣⫶•▪▸»・"
    private val okRuUploaderSepRegex = Regex("""[$okRuSepClass]""")
    private val okRuNormalizeSepRegex = Regex("""[_\-./$okRuSepClass()\[\]:–—]+""")
    private val okRuRejectWords = setOf(
        "trailer", "teaser", "resumen", "clip", "escena", "escenas", "short", "shorts",
        "reaccion", "reacciones", "reaction", "react",
        "castellano", "espana", "vose", "subtitulada", "subtitulado", "subbed", "sub", "subs", "subt",
        "cam", "hdcam", "ts", "telesync", "hdts", "screener",
        "dual", "multi",
        "rus", "russian", "ruso", "rusa", "ita", "italiano", "italian",
        "dublado", "legendado", "portugues", "ptbr",
        "vf", "vff", "vostfr", "french", "frances",
        "deutsch", "german", "aleman",
        "turkce", "dublaj", "altyazili", "lektor", "polski",
        "hindi", "tamil", "telugu",
        "ingles", "english", "eng",
    )
    private val okRuRejectPhraseRegex = Regex("""\b(?:sub\s*esp|pt\s*br|tri\s*audio)\b""", RegexOption.IGNORE_CASE)
    private val okRuPartOneRegex = Regex("""\b(?:parte|part)\s*1\b""", RegexOption.IGNORE_CASE)
    private val okRuYearRegex = Regex("""\b(19[3-9]\d|20[0-2]\d)\b""")
    private val okRuStartsWithYearRegex = Regex("""^(19[3-9]\d|20[0-2]\d)\b""")
    private val okRuLeadingFillerRegex = Regex(
        """^(?:ver\s+online|pelicula\s+completa|pelicula|ver|online|estreno|full\s*hd|hd|uhd|4k|2160p|1080p|720p|480p|audio\s+latino|latino|audio\s+espanol|espanol)\s+""",
        RegexOption.IGNORE_CASE,
    )
    private val okRuRightCutRegex = Regex(
        """\b(?:19[3-9]\d|20[0-2]\d|2160p|1080p|720p|480p|360p|4k|uhd|full\s*hd|hd|60fps|30fps|bluray|bdrip|brrip|dvdrip|webrip|web\s*dl|hdrip|x264|x265|hevc|audio\s+latino|espanol\s+latino|latino|lat|audio\s+espanol|espanol|pelicula\s+completa|ver\s+online|completa|remasterizada|extendida|extended|uncut|sin\s+censura|mp4|mkv|avi)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val okRuTrailingFillerWords = setOf(
        "en", "con", "de", "del", "por", "para", "audio", "espanol",
        "latino", "lat", "pelicula", "completa", "ver", "online", "hd", "full",
    )
    private val okRuLeadingArticles = setOf("el", "la", "los", "las", "the")
    private val okRuTrailingPartNoiseRegex = Regex("""\s+(?:parte|part)\s*\d+(?:\s+\d+)?$""", RegexOption.IGNORE_CASE)
    private val okRuSequelDigitRegex = Regex("""^(?:[2-9]|1\d)$""")
    private val okRuHdTagRegex = Regex("""\b(?:2160p|4k|uhd|1080p|full\s*hd|720p)\b""", RegexOption.IGNORE_CASE)
    private val okRu60FpsRegex = Regex("""\b60\s*fps\b""", RegexOption.IGNORE_CASE)
    private val okRuVhsWordRegex = Regex("""\bvhs\b""", RegexOption.IGNORE_CASE)
    private val okRuSpanishStopwords = setOf(
        "el", "la", "los", "las", "al", "del", "de", "en", "a", "y", "e", "o", "con", "sin", "por", "para", "un", "una",
    )
    private val okRuSpanishVerbEndingRegex = Regex("""^[a-z]{3,}(?:ando|iendo|ar|er|ir)$""")

    private val tmdbCacheMs = 15L * 60 * 1000
    private val maxTmdbRamEntries = 50
    private val maxTmdbRamBodyChars = 65_536
    private data class TmdbCacheEntry(val timestamp: Long, val body: String)
    private val tmdbCache = Collections.synchronizedMap(HashMap<String, TmdbCacheEntry>())

    private val tmdbDiskCacheMs = 6L * 60 * 60 * 1000
    private val maxDiskCacheFiles = 150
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
            val validFiles = mutableListOf<File>()
            dir.listFiles()?.forEach { file ->
                if (file.isFile && md5FileRegex.matches(file.name)) {
                    if (now - file.lastModified() > tmdbDiskCacheMs) {
                        file.delete()
                    } else {
                        validFiles.add(file)
                    }
                }
            }
            if (validFiles.size > maxDiskCacheFiles) {
                validFiles
                    .sortedBy { it.lastModified() }
                    .take(validFiles.size - maxDiskCacheFiles)
                    .forEach { it.delete() }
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
    private val partialSearchCacheMs = 3L * 60 * 1000
    private val maxSearchRamEntries = 35
    private data class SearchCacheEntry(
        val timestamp: Long,
        val ttlMs: Long,
        val matches: List<SearchMatch>,
    )
    private val searchCache = Collections.synchronizedMap(HashMap<String, SearchCacheEntry>())

    private fun putSearchRamCache(key: String, entry: SearchCacheEntry, now: Long) {
        searchCache[key] = entry
        if (searchCache.size > maxSearchRamEntries) {
            synchronized(searchCache) {
                val it = searchCache.entries.iterator()
                while (it.hasNext()) {
                    val current = it.next().value
                    if (now - current.timestamp >= current.ttlMs) it.remove()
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

    private class SearchMatch(
        val providerName: String,
        val loaded: LoadResponse,
        val seasonSpecific: Boolean = false,
        val fromAnimeProvider: Boolean = false,
        val languageRank: Int = 1,
        val hasHdTag: Boolean = false,
        val hasTrailingTsExt: Boolean = false,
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
        val fromAnimeProvider: Boolean = false,
        val languageRank: Int = 1,
    )

    private fun stripSeasonMarker(name: String): String {
        val stripped = Regex(
            """(?:[\s:–-]+)?(?:\b(?:season|temporada)\s*\d+\b|\b\d+(?:st|nd|rd|th)\s+season\b|\bs\d+\b|\b(?:ii|iii|iv|v|vi)\b).*$""",
            RegexOption.IGNORE_CASE,
        ).replace(name, "").trim()
        return stripped.trimEnd(':', '-', '–', ' ')
    }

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

        fun addFallbackBases(raw: String) {
            val clean = raw.trim()
            val noSeason = stripSeasonMarker(clean)
            if (noSeason.length >= 4 && !noSeason.equals(clean, ignoreCase = true)) {
                addQuery(noSeason)
            }
            val colonIdx = clean.indexOf(':')
            if (colonIdx > 0) {
                val before = clean.substring(0, colonIdx).trim()
                if (before.length >= 4) addQuery(before)
            }
        }

        if (isAnime && isAnimeApi) {
            addQuery(title)
            altTitles.forEach { addQuery(it) }
            addFallbackBases(title)
            altTitles.forEach { addFallbackBases(it) }
            return out.take(6)
        }

        if (isAnime) {
            addQuery(title)
            altTitles.firstOrNull()?.let { addQuery(it) }
            addFallbackBases(title)
            altTitles.firstOrNull()?.let { addFallbackBases(it) }
            return out.take(4)
        }

        addQuery(title)
        altTitles.forEach { addQuery(it) }
        return out.take(3)
    }

    private val latinoTagRegex = Regex("""\b(?:audio\s+latino|latino|lat)\b""", RegexOption.IGNORE_CASE)
    private val dubbedTagRegex = Regex("""\b(?:doblado|doblada|doblaje|dub|dubbed|castellano)\b""", RegexOption.IGNORE_CASE)
    private val subbedTagRegex = Regex("""\b(?:sub\s+espanol|subtitulado|subtitulada|subbed|sub)\b""", RegexOption.IGNORE_CASE)
    private val primaryNonLatinoRegex = Regex(
        """\b(?:sub\s*espanol|sub\s*esp|subtitulado|subtitulada|subbed|vose|legendado|castellano|espana|ingles|english|sub)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val primaryFlakyMirrorRegex = Regex("""\bdood(?:stream)?\b""", RegexOption.IGNORE_CASE)

    private fun hasSolidPrimaryLatinoLinks(links: List<ExtractorLink>): Boolean {
        val nonSubLatino = links.filter { link ->
            val clean = stripAccents(link.name).replace('_', ' ')
            !primaryNonLatinoRegex.containsMatchIn(clean) && link.quality !in 1..359
        }
        if (nonSubLatino.isEmpty()) return false
        return nonSubLatino.any { link ->
            !primaryFlakyMirrorRegex.containsMatchIn(stripAccents(link.name).replace('_', ' '))
        }
    }

    private fun languageRank(name: String): Int {
        val clean = stripAccents(name)
        return when {
            latinoTagRegex.containsMatchIn(clean) -> 3
            dubbedTagRegex.containsMatchIn(clean) -> 2
            subbedTagRegex.containsMatchIn(clean) -> 0
            else -> 1
        }
    }

    private fun stripVariantSuffixes(name: String): String {
        return Regex(
            """\b(?:audio\s+latino|latino|lat|castellano|doblado|doblada|doblaje|sub\s+espanol|subtitulado|subtitulada|espanol|dubbed|subbed|sub|dub|4k|2160p|1080p|720p|480p|full\s*hd|hd|uhd)\b""",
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
        Regex("""(\d+)(?:st|nd|rd|th)\s+season""").find(clean)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        Regex("""\bs(\d+)\b""").find(clean)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        val roman = Regex("""(?:^|[\s:])(ii|iii|iv|v|vi)(?:[\s:]|$)""").find(clean)?.groupValues?.get(1)
        return when (roman) {
            "ii" -> 2
            "iii" -> 3
            "iv" -> 4
            "v" -> 5
            "vi" -> 6
            else -> null
        }
    }

    private fun selectDiverseVariants(
        ranked: List<Pair<SearchResponse, Boolean>>,
        maxCount: Int,
        preferDubAndAlt: Boolean,
    ): List<Pair<SearchResponse, Boolean>> {
        val unique = ranked.distinctBy { it.first.url }
        if (unique.size <= maxCount) return unique
        if (maxCount <= 1) return unique.take(1)

        val picked = mutableListOf(unique.first())
        val firstRank = languageRank(unique.first().first.name)

        val alternate = if (preferDubAndAlt && firstRank >= 2) {
            unique.drop(1).firstOrNull { languageRank(it.first.name) <= 1 }
        } else {
            unique.drop(1).firstOrNull { languageRank(it.first.name) != firstRank }
        } ?: unique[1]

        picked.add(alternate)
        return picked.take(maxCount)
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
        exactEntry: Boolean = false,
    ): List<CandidateMatch> {
        val isAnimeApi = api.isAnimeOnlyProvider()
        val timeoutMs = if (isAnime || isAnimeApi) animeSearchTimeoutMs else providerSearchTimeoutMs
        return try {
            withTimeout(timeoutMs) {
                val queries = searchQueriesFor(title, altTitles, isAnime, isAnimeApi)
                val fullMatchNames = (listOf(title) + altTitles)
                    .map { filterName(it) }
                    .filter { it.isNotBlank() }
                    .toSet()
                val allMatchNames = (queries.map { filterName(it) } + fullMatchNames + matchName)
                    .filter { it.isNotBlank() }
                    .toSet()
                val hasColon = title.contains(':') || altTitles.any { it.contains(':') }
                val baseTokens = queries
                    .firstOrNull { it.length < title.length && title.startsWith(it, ignoreCase = true) }
                    ?.let { normalizedTokens(it) }
                    ?: normalizedTokens(title)

                for (query in queries) {
                    val searchResult = api.search(query, 1) ?: continue
                    val candidates = searchResult.items.filter { it.typeOk(isTv) }
                    if (candidates.isEmpty()) continue

                    val animeCandidates = if (isAnime) candidates.filter { isAnimeCandidate(it) } else emptyList()
                    val pool = if (animeCandidates.isNotEmpty()) animeCandidates else candidates
                    val queryTokens = normalizedTokens(query)

                    val matched = pool.filter { item ->
                        val rawComp = comparableName(item.name)
                        if (allMatchNames.any { rawComp.equals(it, ignoreCase = true) }) return@filter true
                        val cleaned = comparableName(stripVariantSuffixes(item.name))
                        if (allMatchNames.any { cleaned.equals(it, ignoreCase = true) }) return@filter true
                        val allowPrefix = isAnime && (isAnimeCandidate(item) || isAnimeApi || (isTv && hasColon))
                        if (!allowPrefix) return@filter false
                        val itemTokens = normalizedTokens(stripVariantSuffixes(item.name))
                        val refTokens = when {
                            queryTokens.size >= 2 || (queryTokens.size == 1 && queryTokens[0].length >= 6) -> queryTokens
                            baseTokens.size >= 2 || (baseTokens.size == 1 && baseTokens[0].length >= 6) -> baseTokens
                            else -> return@filter false
                        }
                        itemTokens.size >= refTokens.size && itemTokens.take(refTokens.size) == refTokens
                    }.distinctBy { it.url }

                    if (matched.isNotEmpty()) {
                        if (!isTv) {
                            val yearFiltered = if (searchYear != null) {
                                matched.filter { it.yearOk(searchYear) }.ifEmpty { matched }
                            } else {
                                matched
                            }
                            val ranked = yearFiltered
                                .sortedWith(
                                    compareByDescending<SearchResponse> { languageRank(it.name) }
                                        .thenByDescending { it.yearOk(searchYear) }
                                )
                                .map { it to false }

                            val picked = selectDiverseVariants(
                                ranked = ranked,
                                maxCount = maxCandidatesPerProvider,
                                preferDubAndAlt = isAnime || isAnimeApi,
                            )
                            return@withTimeout picked.map { (item, isSeasonMatch) ->
                                CandidateMatch(
                                    api = api,
                                    searchResponse = item,
                                    seasonSpecific = isSeasonMatch,
                                    fromAnimeProvider = isAnimeApi,
                                    languageRank = languageRank(item.name),
                                )
                            }
                        }

                        val nonOva = matched.filterNot {
                            Regex("""\b(?:ova|ovas|especial|especiales|special)\b""", RegexOption.IGNORE_CASE)
                                .containsMatchIn(it.name)
                        }.ifEmpty { matched }

                        fun matchesExactTitle(item: SearchResponse): Boolean {
                            val rawComp = comparableName(item.name)
                            val cleanComp = comparableName(stripVariantSuffixes(item.name))
                            return fullMatchNames.any {
                                rawComp.equals(it, ignoreCase = true) || cleanComp.equals(it, ignoreCase = true)
                            }
                        }

                        val selected: List<Pair<SearchResponse, Boolean>> = if (season != null && season > 1) {
                            val bySeason = nonOva.filter {
                                detectSeasonNumber(it.name) == season || (exactEntry && matchesExactTitle(it))
                            }
                            if (bySeason.isNotEmpty()) {
                                bySeason.map { it to true }
                            } else {
                                nonOva.filter { detectSeasonNumber(it.name) == null }
                                    .map { it to false }
                            }
                        } else {
                            val exactArc = if (exactEntry) nonOva.filter { matchesExactTitle(it) } else emptyList()
                            if (exactArc.isNotEmpty()) {
                                exactArc.map { it to (detectSeasonNumber(it.name) != null || hasColon) }
                            } else {
                                nonOva.filter {
                                    val s = detectSeasonNumber(it.name)
                                    s == null || s == 1
                                }.ifEmpty { nonOva }.map { it to false }
                            }
                        }

                        val yearFiltered = if (searchYear != null) {
                            selected.filter { (item, _) -> item.yearOk(searchYear) }.ifEmpty { selected }
                        } else {
                            selected
                        }

                        val ranked = yearFiltered
                            .sortedWith(
                                compareByDescending<Pair<SearchResponse, Boolean>> { (item, _) ->
                                    languageRank(item.name)
                                }.thenBy { (item, _) ->
                                    Regex("""\b(?:part|parte)\s*2\b""", RegexOption.IGNORE_CASE).containsMatchIn(item.name)
                                }.thenByDescending { (item, _) ->
                                    item.yearOk(searchYear)
                                }
                            )

                        val picked = selectDiverseVariants(
                            ranked = ranked,
                            maxCount = maxCandidatesPerProvider,
                            preferDubAndAlt = isAnime || isAnimeApi,
                        )

                        if (picked.isNotEmpty()) {
                            return@withTimeout picked.map { (item, isSeasonMatch) ->
                                CandidateMatch(
                                    api = api,
                                    searchResponse = item,
                                    seasonSpecific = isSeasonMatch,
                                    fromAnimeProvider = isAnimeApi,
                                    languageRank = languageRank(item.name),
                                )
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

    private suspend fun loadMatch(candidate: CandidateMatch, isAnime: Boolean): SearchMatch? {
        val timeoutMs = if (isAnime || candidate.fromAnimeProvider) animeLoadTimeoutMs else providerSearchTimeoutMs
        return try {
            withTimeout(timeoutMs) {
                val loaded = candidate.api.load(candidate.searchResponse.url) ?: return@withTimeout null
                SearchMatch(
                    providerName = candidate.api.name,
                    loaded = loaded,
                    seasonSpecific = candidate.seasonSpecific,
                    fromAnimeProvider = candidate.fromAnimeProvider,
                    languageRank = candidate.languageRank,
                )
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

    private fun sanitizeOkRuQuery(raw: String): String {
        return Regex("""[^\p{L}\p{N}\s]""")
            .replace(raw, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun cleanOkRuRawText(raw: String): String {
        val noInvisible = okRuInvisibleCharsRegex.replace(raw, "")
        return okRuUnicodeSpaceRegex.replace(noInvisible, " ")
    }

    private fun countUnicodeLetters(text: String): Int {
        var count = 0
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            if (Character.isLetter(cp)) count++
            i += Character.charCount(cp)
        }
        return count
    }

    private fun splitOkRuUploaderPrefix(rawTitle: String): Pair<String?, String> {
        val cleaned = cleanOkRuRawText(rawTitle)
        val sepMatches = okRuUploaderSepRegex.findAll(cleaned)
            .filter { it.range.first in 1..32 }
            .toList()
        if (sepMatches.isEmpty()) return null to cleaned
        for (match in sepMatches.asReversed()) {
            val prefix = cleaned.substring(0, match.range.first).trim()
            val body = cleaned.substring(match.range.last + 1).trim()
            val bodyAsciiLetters = body.count { it in 'a'..'z' || it in 'A'..'Z' }
            if (prefix.isNotEmpty() && body.length >= 5 && bodyAsciiLetters >= 2) {
                return prefix to body
            }
        }
        return null to cleaned
    }

    private fun isOkRuCyrillicAcceptable(prefix: String?, body: String): Boolean {
        if (okRuCyrillicRegex.containsMatchIn(body)) return false
        if (prefix.isNullOrEmpty()) return true
        val cyrillicCount = okRuCyrillicRegex.findAll(prefix).count()
        if (cyrillicCount == 0) return true
        val letterCount = countUnicodeLetters(prefix).coerceAtLeast(1)
        // Tolera hasta 3 glifos cirílicos decorativos dentro de un apodo mixto (ej. 𝔖ωрнïα┊),
        // pero sigue rechazando prefijos mayoritariamente cirílicos (ej. Кино┊, Топ HD┊)
        return cyrillicCount <= 3 && cyrillicCount * 2 <= letterCount
    }

    private fun isRecentRelease(releaseDate: String?): Boolean {
        val releaseMs = isoDateToMillis(releaseDate) ?: return false
        val ageDays = (System.currentTimeMillis() - releaseMs) / (24L * 60L * 60L * 1000L)
        return ageDays < okRuRecentReleaseDays
    }

    private fun normalizeOkRuToken(token: String): String = when (token) {
        "ii" -> "2"
        "iii" -> "3"
        "iv" -> "4"
        "v" -> "5"
        "vi" -> "6"
        else -> token
    }

    private fun okRuTokens(text: String): List<String> {
        val cleaned = okRuFileExtRegex.replace(stripAccents(text).lowercase(Locale.US), " ")
        return Regex("""[^a-z0-9]+""")
            .split(cleaned)
            .filter { it.isNotBlank() }
            .map { normalizeOkRuToken(it) }
    }

    private fun dropLeadingArticle(tokens: List<String>): List<String> {
        return if (tokens.size >= 2 && tokens.first() in okRuLeadingArticles) tokens.drop(1) else tokens
    }

    private fun dropOptionalParte(tokens: List<String>): List<String> {
        if (tokens.size < 3) return tokens
        val out = ArrayList<String>(tokens.size)
        var i = 0
        while (i < tokens.size) {
            val cur = tokens[i]
            val next = tokens.getOrNull(i + 1)
            if ((cur == "parte" || cur == "part") && next != null && next.all { it.isDigit() }) {
                i++
                continue
            }
            out.add(cur)
            i++
        }
        return out
    }

    private fun deriveSpanishVerbVariants(titles: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        val existing = titles.map { comparableName(it).lowercase(Locale.US) }.toMutableSet()
        for (raw in titles) {
            val clean = raw.trim()
            val words = clean.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (words.size < 3) continue
            val firstOrig = words.first()
            val firstNorm = stripAccents(firstOrig).lowercase(Locale.US)
            if (firstNorm.length < 5 || !firstNorm.all { it in 'a'..'z' }) continue
            val derivedFirst = when {
                firstNorm.endsWith("ar") -> firstNorm.dropLast(2) + "ando"
                firstNorm.endsWith("er") || firstNorm.endsWith("ir") -> firstNorm.dropLast(2) + "iendo"
                firstNorm.endsWith("ando") && firstNorm.length >= 6 -> firstNorm.dropLast(4) + "ar"
                else -> null
            } ?: continue
            val rebuilt = (listOf(derivedFirst) + words.drop(1)).joinToString(" ")
            val comp = comparableName(rebuilt).lowercase(Locale.US)
            if (comp.isNotBlank() && existing.add(comp)) {
                out.add(rebuilt)
            }
        }
        return out.toList()
    }

    private fun matchesOkRuVerbVariant(itemTokens: List<String>, targetTokens: List<String>): Boolean {
        if (targetTokens.size < 4 || itemTokens.size != targetTokens.size) return false
        val itemTail = itemTokens.drop(1)
        if (itemTail != targetTokens.drop(1)) return false
        val contentTailCount = itemTail.count { it.length >= 3 && it !in okRuSpanishStopwords }
        if (contentTailCount < 2) return false
        val itemVerb = itemTokens.first()
        val targetVerb = targetTokens.first()
        if (itemVerb == targetVerb) return false
        return okRuSpanishVerbEndingRegex.matches(itemVerb) && okRuSpanishVerbEndingRegex.matches(targetVerb)
    }

    private fun matchesOkRuTarget(itemTokens: List<String>, targetTokens: List<String>): Boolean {
        if (itemTokens.isEmpty() || targetTokens.isEmpty()) return false
        if (itemTokens == targetTokens) return true

        val itemNoArt = dropLeadingArticle(itemTokens)
        val targetNoArt = dropLeadingArticle(targetTokens)
        if (itemNoArt == targetNoArt) return true

        val itemNoParte = dropOptionalParte(itemNoArt)
        val targetNoParte = dropOptionalParte(targetNoArt)
        if (itemNoParte == targetNoParte) return true

        // Permite prefijo de franquicia de 1 palabra (ej. "Batman El Caballero de la Noche")
        // o franquicia + número (ej. "Batman 2 El Caballero de la Noche") en títulos de >= 3 palabras.
        if (targetTokens.size >= 3) {
            if (itemTokens.size == targetTokens.size + 1) {
                val prefix = itemTokens.first()
                if (prefix.none { it.isDigit() } && itemTokens.drop(1) == targetTokens) {
                    return true
                }
            } else if (itemTokens.size == targetTokens.size + 2) {
                val first = itemTokens[0]
                val second = itemTokens[1]
                if (first.none { it.isDigit() } && second.all { it.isDigit() } && itemTokens.drop(2) == targetTokens) {
                    return true
                }
            }
        }
        return false
    }

    private data class OkRuTitleEval(
        val score: Int,
        val hasYearInTitle: Boolean,
        val hasHdTag: Boolean,
        val hasLatino: Boolean,
        val hasTrailingTsExt: Boolean,
    )

    private data class ScoredOkRuCandidate(
        val item: SearchResponse,
        val score: Int,
        val hasYearInTitle: Boolean,
        val hasHdTag: Boolean,
        val hasLatino: Boolean,
        val hasTrailingTsExt: Boolean,
    )

    private data class OkRuMovieResolution(
        val strictSources: List<GeneralCrossSource>,
        val flexibleSources: List<GeneralCrossSource>,
        val lastResortSources: List<GeneralCrossSource> = emptyList(),
    )

    private data class BufferedOkSource(
        val isStrict: Boolean,
        val isLastResort: Boolean,
        val subs: List<SubtitleFile>,
        val links: List<ExtractorLink>,
        val maxQuality: Int,
    )

    private fun evaluateOkRuTitle(
        rawTitle: String,
        primaryTitle: String,
        originalTitle: String?,
        originalLanguage: String?,
        esAltTitles: List<String>,
        strictOnlyAltTitles: List<String> = emptyList(),
        enAltTitles: List<String>,
        searchYear: Int?,
        requireLanguageTag: Boolean,
        allowTrailingTsExt: Boolean = false,
    ): OkRuTitleEval? {
        val cleanedRaw = cleanOkRuRawText(rawTitle)
        val (uploaderPrefix, bodyAfterSep) = splitOkRuUploaderPrefix(cleanedRaw)
        if (!isOkRuCyrillicAcceptable(uploaderPrefix, bodyAfterSep)) return null

        fun normalizeOkRuText(input: String, stripTrailingTs: Boolean): String {
            val noTs = if (stripTrailingTs) okRuTrailingTsExtRegex.replaceFirst(input.trim(), " ") else input
            val withoutExt = okRuFileExtRegex.replace(noTs, " ")
            return stripAccents(withoutExt)
                .lowercase(Locale.US)
                .replace(okRuNormalizeSepRegex, " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        val hasTrailingTsExt = okRuTrailingTsExtRegex.containsMatchIn(bodyAfterSep.trim())
        val stripTs = allowTrailingTsExt && hasTrailingTsExt

        // Validar palabras prohibidas, frases, parte 1 y años sobre todo el título (incluido prefijo)
        val fullNormalized = normalizeOkRuText(cleanedRaw, stripTs)
        val bodyNormalized = if (uploaderPrefix != null) normalizeOkRuText(bodyAfterSep, stripTs) else fullNormalized
        if (fullNormalized.isBlank() || bodyNormalized.isBlank()) return null

        val effectiveStrictAlts = if (requireLanguageTag) strictOnlyAltTitles else emptyList()
        val allTargetTitles = (listOfNotNull(primaryTitle, originalTitle) + esAltTitles + effectiveStrictAlts + enAltTitles).distinct()
        val allowedTitleWords = allTargetTitles.flatMap { okRuTokens(it) }.toSet()

        if (okRuRejectPhraseRegex.containsMatchIn(fullNormalized)) return null
        val allNormalizedTokens = fullNormalized.split(' ').filter { it.isNotBlank() }
        if (allNormalizedTokens.any { it in okRuRejectWords && it !in allowedTitleWords }) return null

        val targetAllowsPartOne = allTargetTitles.any { okRuPartOneRegex.containsMatchIn(stripAccents(it)) }
        if (!targetAllowsPartOne && okRuPartOneRegex.containsMatchIn(fullNormalized)) return null

        // Años embebidos en el propio título (ej. 1917, 2012, Blade Runner 2049) no cuentan como año de estreno
        val titleEmbeddedYears = allTargetTitles
            .flatMap { okRuYearRegex.findAll(it).mapNotNull { m -> m.groupValues[1].toIntOrNull() }.toList() }
            .toSet()
        val foundYears = okRuYearRegex.findAll(fullNormalized)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { it !in titleEmbeddedYears }
            .toList()

        val hasYearInTitle = foundYears.isNotEmpty()
        var yearBonus = 0
        if (searchYear != null && hasYearInTitle) {
            val exactYear = foundYears.any { it == searchYear }
            val nearYear = foundYears.any { abs(it - searchYear) <= 1 }
            if (!nearYear) return null
            yearBonus = if (exactYear) 15 else 5
        }

        // Pasada 1 exige estrictamente "latino" (evita castellano etiquetado solo como "español")
        val hasLatino = latinoTagRegex.containsMatchIn(fullNormalized)
        if (requireLanguageTag && !hasLatino) return null

        val titleStartsWithYear = allTargetTitles.any { okRuStartsWithYearRegex.containsMatchIn(it.trim()) }

        fun extractTitleTokens(candidateNorm: String): Pair<List<String>, List<String>?>? {
            var working = candidateNorm
            while (true) {
                var next = okRuLeadingFillerRegex.replaceFirst(working, "").trim()
                if (!titleStartsWithYear) {
                    next = Regex("""^(?:19[3-9]\d|20[0-2]\d)\s+""").replaceFirst(next, "").trim()
                }
                if (next == working || next.isBlank()) break
                working = next
            }

            val searchStart = if (titleStartsWithYear && working.length > 4) 4 else 0
            val cutIdx = okRuRightCutRegex.find(working, searchStart)?.range?.first
            var titlePart = (if (cutIdx != null && cutIdx > 0) working.substring(0, cutIdx) else working).trim()

            val partWords = titlePart.split(' ').filter { it.isNotBlank() }.toMutableList()
            while (
                partWords.size > 1 &&
                (
                    partWords.last() in okRuTrailingFillerWords ||
                        (partWords.last() == "ano" && "ano" !in allowedTitleWords && hasYearInTitle)
                    )
            ) {
                partWords.removeAt(partWords.lastIndex)
            }
            titlePart = partWords.joinToString(" ")

            val itemTokens = okRuTokens(titlePart)
            if (itemTokens.isEmpty()) return null

            val targetAllowsParte = allowedTitleWords.contains("parte") || allowedTitleWords.contains("part")
            val targetSequelDigits = allTargetTitles
                .flatMap { okRuTokens(it) }
                .filter { okRuSequelDigitRegex.matches(it) }
                .toSet()

            val altItemTokens: List<String>? = if (!targetAllowsParte && okRuTrailingPartNoiseRegex.containsMatchIn(titlePart)) {
                val withoutNoise = okRuTrailingPartNoiseRegex.replace(titlePart, "").trim()
                val candidateTokens = okRuTokens(withoutNoise)
                val extraDigits = itemTokens.filter { okRuSequelDigitRegex.matches(it) && it !in targetSequelDigits }
                if (candidateTokens.size >= 3 && extraDigits.isEmpty()) candidateTokens else null
            } else {
                null
            }
            return itemTokens to altItemTokens
        }

        fun buildTargetVariants(titles: List<String>): List<List<String>> {
            val out = LinkedHashSet<List<String>>()
            for (t in titles) {
                val full = okRuTokens(t)
                if (full.isNotEmpty()) out.add(full)
                val colonIdx = t.indexOf(':')
                if (colonIdx > 0) {
                    val before = okRuTokens(t.substring(0, colonIdx))
                    if (before.size >= 2) out.add(before)
                    val after = okRuTokens(t.substring(colonIdx + 1))
                    if (before.isNotEmpty() && after.size >= 2 && after.first() in okRuLeadingArticles) {
                        out.add(before + after.drop(1))
                    }
                }
            }
            return out.toList()
        }

        val isOriginallySpanish = originalLanguage.equals("es", ignoreCase = true)
        val rawEsTargets = buildTargetVariants(listOf(primaryTitle) + esAltTitles + effectiveStrictAlts)
        val enTargets = buildTargetVariants(
            (if (isOriginallySpanish) enAltTitles else listOfNotNull(originalTitle) + enAltTitles).distinct()
        )

        val esTargets = if (requireLanguageTag) {
            rawEsTargets
        } else {
            // En Pasada 2 (sin etiqueta de idioma), prohibir coincidir con títulos iguales al original/inglés
            val nonSpanishKeys = enTargets
                .map { dropOptionalParte(dropLeadingArticle(it)) }
                .toSet()
            rawEsTargets.filter { t ->
                t.size >= 2 && dropOptionalParte(dropLeadingArticle(t)) !in nonSpanishKeys
            }
        }

        val hasExactYear = searchYear != null && foundYears.any { it == searchYear }

        fun checkTokens(candidateNorm: String): Pair<Int, Boolean>? {
            val (itemTokens, altItemTokens) = extractTitleTokens(candidateNorm) ?: return null
            fun matchesAny(targets: List<List<String>>): Boolean {
                return targets.any { t ->
                    matchesOkRuTarget(itemTokens, t) ||
                        (altItemTokens != null && matchesOkRuTarget(altItemTokens, t))
                }
            }
            val matchedSpanish = matchesAny(esTargets)
            val matchedEnglish = requireLanguageTag && matchesAny(enTargets)
            val matchedDouble = esTargets.any { es ->
                enTargets.any { en ->
                    val pair1 = es + en
                    val pair2 = en + es
                    matchesOkRuTarget(itemTokens, pair1) || matchesOkRuTarget(itemTokens, pair2)
                }
            }
            // Solo en Pasada 1 (latino + año exacto): aceptar variante verbal inicial en títulos de >= 4 palabras
            // (ej. "Salvando al soldado Ryan 1998 LATINO" cuando TMDB solo devuelve "Rescatando al soldado Ryan")
            val matchedVerbVariant = !matchedSpanish && !matchedDouble && requireLanguageTag && hasLatino && hasExactYear &&
                esTargets.any { t -> matchesOkRuVerbVariant(itemTokens, t) }

            if (!matchedSpanish && !matchedEnglish && !matchedDouble && !matchedVerbVariant) return null
            if (matchedEnglish && !matchedSpanish && !matchedDouble && !matchedVerbVariant && !hasLatino) return null
            val baseScore = when {
                matchedSpanish || matchedDouble -> 60
                matchedVerbVariant -> 55
                else -> 45
            }
            return baseScore to matchedEnglish
        }

        // Primero intentar título completo; solo si no coincide y hay prefijo de subidor (ej. Sωpнïα┊), probar el cuerpo
        val matchInfo = checkTokens(fullNormalized)
            ?: if (uploaderPrefix != null && bodyNormalized != fullNormalized) {
                checkTokens(bodyNormalized)
            } else {
                null
            }
            ?: return null

        var score = matchInfo.first
        if (hasLatino) score += 45
        score += yearBonus

        val hasHdTag = okRuHdTagRegex.containsMatchIn(fullNormalized)
        if (Regex("""\b(?:2160p|4k|uhd|1080p|full\s*hd)\b""", RegexOption.IGNORE_CASE).containsMatchIn(fullNormalized)) {
            score += 30
        } else if (Regex("""\b720p\b""", RegexOption.IGNORE_CASE).containsMatchIn(fullNormalized)) {
            score += 18
        }
        if (okRu60FpsRegex.containsMatchIn(fullNormalized)) score += 8
        if ("vhs" !in allowedTitleWords && okRuVhsWordRegex.containsMatchIn(fullNormalized)) score -= 20
        if (stripTs) score -= 25

        return OkRuTitleEval(
            score = score,
            hasYearInTitle = hasYearInTitle,
            hasHdTag = hasHdTag,
            hasLatino = hasLatino,
            hasTrailingTsExt = stripTs,
        )
    }

    private fun isOkRuLoadedMetadataValid(
        loadedName: String,
        loadedYear: Int?,
        primaryTitle: String,
        originalTitle: String?,
        esAltTitles: List<String>,
        enAltTitles: List<String>,
        searchYear: Int?,
        allowTrailingTsExt: Boolean = false,
    ): Boolean {
        if (searchYear != null && loadedYear != null && abs(loadedYear - searchYear) > 1) {
            return false
        }
        if (loadedName.isBlank()) return true
        val cleanedLoaded = cleanOkRuRawText(loadedName)
        val (uploaderPrefix, bodyAfterSep) = splitOkRuUploaderPrefix(cleanedLoaded)
        if (!isOkRuCyrillicAcceptable(uploaderPrefix, bodyAfterSep)) return false

        val noTs = if (allowTrailingTsExt) okRuTrailingTsExtRegex.replaceFirst(cleanedLoaded.trim(), " ") else cleanedLoaded
        val withoutExt = okRuFileExtRegex.replace(noTs, " ")
        val normalized = stripAccents(withoutExt)
            .lowercase(Locale.US)
            .replace(okRuNormalizeSepRegex, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (normalized.isBlank()) return true

        val allTargetTitles = (listOfNotNull(primaryTitle, originalTitle) + esAltTitles + enAltTitles).distinct()
        val allowedTitleWords = allTargetTitles.flatMap { okRuTokens(it) }.toSet()

        if (okRuRejectPhraseRegex.containsMatchIn(normalized)) return false
        val tokens = normalized.split(' ').filter { it.isNotBlank() }
        if (tokens.any { it in okRuRejectWords && it !in allowedTitleWords }) return false

        val targetAllowsPartOne = allTargetTitles.any { okRuPartOneRegex.containsMatchIn(stripAccents(it)) }
        if (!targetAllowsPartOne && okRuPartOneRegex.containsMatchIn(normalized)) return false

        val titleEmbeddedYears = allTargetTitles
            .flatMap { okRuYearRegex.findAll(it).mapNotNull { m -> m.groupValues[1].toIntOrNull() }.toList() }
            .toSet()
        val foundYears = okRuYearRegex.findAll(normalized)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { it !in titleEmbeddedYears }
            .toList()
        if (searchYear != null && foundYears.isNotEmpty() && foundYears.none { abs(it - searchYear) <= 1 }) {
            return false
        }

        return true
    }

    private fun isOkRuDurationValid(
        durationMin: Int?,
        expectedRuntimeMin: Int?,
        hasYearInTitle: Boolean,
    ): Boolean {
        if (durationMin == null) return true
        if (expectedRuntimeMin != null && expectedRuntimeMin >= 30) {
            val minFactor = if (hasYearInTitle) 0.80 else 0.90
            val maxFactor = if (hasYearInTitle) 1.25 else 1.12
            val minAllowed = (expectedRuntimeMin * minFactor).toInt()
            val maxAllowed = (expectedRuntimeMin * maxFactor).toInt()
            return durationMin in minAllowed..maxAllowed
        }
        return durationMin >= 55
    }

    private suspend fun runOkRuSearchPass(
        okApi: MainAPI,
        queries: Collection<String>,
        title: String,
        originalTitle: String?,
        originalLanguage: String?,
        esAltTitles: List<String>,
        strictOnlyAltTitles: List<String> = emptyList(),
        enAltTitles: List<String>,
        searchYear: Int?,
        runtimeMinutes: Int?,
        requireLanguageTag: Boolean,
        allowTrailingTsExt: Boolean = false,
    ): List<SearchMatch> {
        val scoredByUrl = LinkedHashMap<String, ScoredOkRuCandidate>()
        withTimeoutOrNull(okRuPassSearchDeadlineMs) {
            for (batch in queries.toList().chunked(3)) {
                val batchResults = batch.amap { q ->
                    try {
                        withTimeoutOrNull(okRuSearchTimeoutMs) { okApi.search(q, 1) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logError(e)
                        null
                    }
                }
                for (result in batchResults) {
                    if (result == null) continue
                    for (item in result.items) {
                        val evaluated = evaluateOkRuTitle(
                            rawTitle = item.name,
                            primaryTitle = title,
                            originalTitle = originalTitle,
                            originalLanguage = originalLanguage,
                            esAltTitles = esAltTitles,
                            strictOnlyAltTitles = strictOnlyAltTitles,
                            enAltTitles = enAltTitles,
                            searchYear = searchYear,
                            requireLanguageTag = requireLanguageTag,
                            allowTrailingTsExt = allowTrailingTsExt,
                        ) ?: continue
                        val existing = scoredByUrl[item.url]
                        if (existing == null || evaluated.score > existing.score) {
                            scoredByUrl[item.url] = ScoredOkRuCandidate(
                                item = item,
                                score = evaluated.score,
                                hasYearInTitle = evaluated.hasYearInTitle,
                                hasHdTag = evaluated.hasHdTag,
                                hasLatino = evaluated.hasLatino,
                                hasTrailingTsExt = evaluated.hasTrailingTsExt,
                            )
                        }
                    }
                }
                // No frenar temprano a menos que ya tengamos candidatos fuertes etiquetados como HD (720p/1080p)
                val strongHdMatches = scoredByUrl.values.count { it.score >= 120 && it.hasHdTag }
                if (strongHdMatches >= okRuMaxMatches) break
            }
        }

        val sortedCandidates = scoredByUrl.values.sortedByDescending { it.score }
        val bestCandidates = if (allowTrailingTsExt) {
            val cleanPool = sortedCandidates.filterNot { it.hasTrailingTsExt }.take(okRuMaxCandidatesToLoad)
            val tsReserve = sortedCandidates.filter { it.hasTrailingTsExt }.take(1)
            cleanPool + tsReserve
        } else {
            sortedCandidates.take(okRuMaxCandidatesToLoad)
        }

        if (bestCandidates.isEmpty()) return emptyList()

        val loadedList = bestCandidates.amap { candidate ->
            val loaded = try {
                withTimeoutOrNull(okRuLoadTimeoutMs) { okApi.load(candidate.item.url) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(e)
                null
            } ?: return@amap null

            if (loaded !is MovieLoadResponse) return@amap null
            if (!isOkRuLoadedMetadataValid(
                    loadedName = loaded.name,
                    loadedYear = loaded.year,
                    primaryTitle = title,
                    originalTitle = originalTitle,
                    esAltTitles = if (requireLanguageTag) esAltTitles + strictOnlyAltTitles else esAltTitles,
                    enAltTitles = enAltTitles,
                    searchYear = searchYear,
                    allowTrailingTsExt = allowTrailingTsExt,
                )
            ) {
                return@amap null
            }
            if (!isOkRuDurationValid(loaded.duration, runtimeMinutes, candidate.hasYearInTitle)) {
                return@amap null
            }

            candidate.score to SearchMatch(
                providerName = okApi.name,
                loaded = loaded,
                seasonSpecific = false,
                fromAnimeProvider = false,
                languageRank = if (requireLanguageTag || candidate.hasLatino) 3 else 2,
                hasHdTag = candidate.hasHdTag,
                hasTrailingTsExt = candidate.hasTrailingTsExt,
            )
        }.filterNotNull()

        val dedupedLoaded = loadedList
            .sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { (it.loaded as MovieLoadResponse).dataUrl }
        return if (allowTrailingTsExt) {
            val cleanMatches = dedupedLoaded.filterNot { it.hasTrailingTsExt }.take(okRuMaxMatches)
            val tsMatches = dedupedLoaded.filter { it.hasTrailingTsExt }.take(1)
            cleanMatches + tsMatches
        } else {
            dedupedLoaded.take(okRuMaxMatches)
        }
    }

    private suspend fun findOkRuMovieMatches(
        okApi: MainAPI,
        title: String,
        originalTitle: String?,
        originalLanguage: String?,
        esAltTitles: List<String>,
        spainAltTitles: List<String> = emptyList(),
        enAltTitles: List<String>,
        searchYear: Int?,
        runtimeMinutes: Int?,
        allowTrailingTsExt: Boolean = false,
        strictOnly: Boolean = false,
    ): List<SearchMatch> {
        val cacheKey = "okru|${filterName(title)}|$searchYear|$allowTrailingTsExt|$strictOnly|${filter.signature()}"
        val now = System.currentTimeMillis()
        searchCache[cacheKey]?.let { if (now - it.timestamp < it.ttlMs) return it.matches }

        // En Pasada 1 (latino obligatorio) también incluimos títulos de España y variantes verbales
        // (ej. "Salvar al soldado Ryan" -> "Salvando al soldado Ryan"). Pasada 2 nunca las recibe.
        val knownComps = (listOfNotNull(title, originalTitle) + esAltTitles + enAltTitles)
            .map { comparableName(it).lowercase(Locale.US) }
            .toSet()
        val spainVerbVariants = deriveSpanishVerbVariants(spainAltTitles)
        val otherVerbVariants = deriveSpanishVerbVariants(listOf(title) + esAltTitles)
        val strictOnlyAltTitles = (spainVerbVariants + spainAltTitles + otherVerbVariants)
            .distinctBy { comparableName(it).lowercase(Locale.US) }
            .filter { comparableName(it).lowercase(Locale.US) !in knownComps }
            .take(4)

        val strictQueries = LinkedHashSet<String>()
        val cleanPrimary = sanitizeOkRuQuery(title)
        if (cleanPrimary.length >= 2) {
            if (searchYear != null) strictQueries.add("$cleanPrimary $searchYear latino")
            strictQueries.add("$cleanPrimary latino")
        }
        esAltTitles.take(2).forEach { esAlt ->
            val cleanEs = sanitizeOkRuQuery(esAlt)
            if (cleanEs.length >= 2 && !cleanEs.equals(cleanPrimary, ignoreCase = true)) {
                strictQueries.add("$cleanEs latino")
            }
        }
        (spainVerbVariants.take(1) + spainAltTitles.take(1)).forEach { alt ->
            val cleanAlt = sanitizeOkRuQuery(alt)
            if (cleanAlt.length >= 2 && !cleanAlt.equals(cleanPrimary, ignoreCase = true)) {
                strictQueries.add("$cleanAlt latino")
            }
        }
        enAltTitles.firstOrNull()?.let { enAlt ->
            val cleanEn = sanitizeOkRuQuery(enAlt)
            if (cleanEn.length >= 2 && !cleanEn.equals(cleanPrimary, ignoreCase = true)) {
                strictQueries.add("$cleanEn latino")
            }
        }
        val cappedStrictQueries = strictQueries.take(6)

        // Pasada 1 (estricta): exige "latino"
        val strictMatches = runOkRuSearchPass(
            okApi = okApi,
            queries = cappedStrictQueries,
            title = title,
            originalTitle = originalTitle,
            originalLanguage = originalLanguage,
            esAltTitles = esAltTitles,
            strictOnlyAltTitles = strictOnlyAltTitles,
            enAltTitles = enAltTitles,
            searchYear = searchYear,
            runtimeMinutes = runtimeMinutes,
            requireLanguageTag = true,
            allowTrailingTsExt = allowTrailingTsExt,
        )

        // Pasada 2 (respaldo sin "latino"): también corre si Pasada 1 no consiguió copias limpias con tag HD,
        // solo para títulos en español distintos al original (salvo cine originalmente en español)
        val shouldRunPass2 = !strictOnly && (
            strictMatches.isEmpty() || strictMatches.none { it.hasHdTag && !it.hasTrailingTsExt }
            )
        var pass2Matches = emptyList<SearchMatch>()
        if (shouldRunPass2) {
            val isOriginallySpanish = originalLanguage.equals("es", ignoreCase = true)
            val nonSpanishComps = (if (isOriginallySpanish) enAltTitles else listOfNotNull(originalTitle) + enAltTitles)
                .map { comparableName(it).lowercase(Locale.US) }
                .toSet()
            val spanishCandidates = (listOf(title) + esAltTitles)
                .map { sanitizeOkRuQuery(it) }
                .filter { clean ->
                    val tokens = okRuTokens(clean)
                    val comp = comparableName(clean).lowercase(Locale.US)
                    tokens.size >= 2 && comp.isNotBlank() && comp !in nonSpanishComps
                }
                .distinct()
                .take(2)

            val pass2Queries = LinkedHashSet<String>()
            spanishCandidates.firstOrNull()?.let { primaryEs ->
                if (searchYear != null) pass2Queries.add("$primaryEs $searchYear")
                pass2Queries.add(primaryEs)
            }
            spanishCandidates.drop(1).forEach { altEs ->
                pass2Queries.add(altEs)
            }

            if (pass2Queries.isNotEmpty()) {
                pass2Matches = runOkRuSearchPass(
                    okApi = okApi,
                    queries = pass2Queries,
                    title = title,
                    originalTitle = originalTitle,
                    originalLanguage = originalLanguage,
                    esAltTitles = esAltTitles,
                    enAltTitles = enAltTitles,
                    searchYear = searchYear,
                    runtimeMinutes = runtimeMinutes,
                    requireLanguageTag = false,
                    allowTrailingTsExt = allowTrailingTsExt,
                )
            }
        }

        val matches = when {
            strictMatches.isEmpty() -> pass2Matches
            pass2Matches.isEmpty() -> strictMatches
            else -> {
                val cleanMerged = (
                    strictMatches.filterNot { it.hasTrailingTsExt }.take(2) +
                        pass2Matches.filterNot { it.hasTrailingTsExt }
                    )
                    .distinctBy { (it.loaded as MovieLoadResponse).dataUrl }
                    .take(okRuMaxMatches + 1)
                val tsReserve = (strictMatches + pass2Matches)
                    .filter { it.hasTrailingTsExt }
                    .distinctBy { (it.loaded as MovieLoadResponse).dataUrl }
                    .take(1)
                cleanMerged + tsReserve
            }
        }

        val ttl = if (matches.isNotEmpty()) searchCacheMs else partialSearchCacheMs
        putSearchRamCache(cacheKey, SearchCacheEntry(now, ttl, matches), now)
        return matches
    }

    private fun episodeListCoversRequest(
        episodes: List<Episode>,
        season: Int?,
        episode: Int?,
        absolute: Int?,
    ): Boolean {
        if (episodes.isEmpty()) return false
        if (season != null && episodes.any { it.season == season }) return true
        val distinctSeasons = episodes.mapNotNull { it.season }.distinct()
        if (distinctSeasons.size <= 1) {
            val absEp = absolute?.plus(1)
            if (absEp != null) {
                if (episodes.any { it.episode == absEp } || episodes.size >= absEp) return true
                if (season != null && season > 1 && episode != null && episode >= absEp && episode - absEp <= 20) {
                    if (episodes.any { it.episode == episode }) return true
                }
            }
            if (season == 1 && episode != null && (episodes.any { it.episode == episode } || episodes.size >= episode)) {
                return true
            }
        }
        return false
    }

    private fun SearchMatch.canServeTvEpisode(
        season: Int?,
        episode: Int?,
        absolute: Int?,
    ): Boolean {
        if (seasonSpecific) return false
        return when (val resp = loaded) {
            is TvSeriesLoadResponse -> episodeListCoversRequest(resp.episodes, season, episode, absolute)
            is AnimeLoadResponse -> extractAnimeEpisodes(resp).any {
                episodeListCoversRequest(it, season, episode, absolute)
            }
            else -> false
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
        episode: Int? = null,
        absolute: Int? = null,
        exactEntry: Boolean = false,
    ): List<SearchMatch> {
        val seasonKey = "$isTv|$isAnime|$exactEntry|$matchName|$searchYear|$season|${filter.signature()}"
        val baseKey = "$isTv|$isAnime|$matchName|$searchYear|all|${filter.signature()}"
        val now = System.currentTimeMillis()
        searchCache[seasonKey]?.let { if (now - it.timestamp < it.ttlMs) return it.matches }
        if (isTv && season != null && !exactEntry) {
            searchCache[baseKey]?.let { entry ->
                if (now - entry.timestamp < entry.ttlMs &&
                    entry.matches.any { it.canServeTvEpisode(season, episode, absolute) }
                ) {
                    return entry.matches
                }
            }
        }

        val nonOkApis = validApis.filterNot { it.isOkRuProvider() }
        val targetApis = if (isAnime) {
            nonOkApis.sortedByDescending { it.isAnimeOnlyProvider() }
        } else {
            nonOkApis.filterNot { it.isAnimeOnlyProvider() }
        }
        if (targetApis.isEmpty()) return emptyList()

        val hasAnimeProviders = isAnime && targetApis.any { it.isAnimeOnlyProvider() }
        val collected = Collections.synchronizedList(mutableListOf<SearchMatch>())
        val loads = AtomicInteger(0)
        val generalLoads = AtomicInteger(0)
        val deadlineMs = if (isAnime) animeFindMatchesDeadlineMs else findMatchesDeadlineMs

        val completed = withTimeoutOrNull(deadlineMs) {
            targetApis.amap { api ->
                val isAnimeApi = api.isAnimeOnlyProvider()
                val candidates = searchMatches(
                    api = api,
                    title = title,
                    altTitles = altTitles,
                    matchName = matchName,
                    searchYear = searchYear,
                    isTv = isTv,
                    isAnime = isAnime,
                    season = season,
                    exactEntry = exactEntry,
                )
                candidates.amap { candidate ->
                    if (hasAnimeProviders && !isAnimeApi) {
                        if (generalLoads.incrementAndGet() > maxGeneralLoadsForAnime) return@amap
                    }
                    if (loads.incrementAndGet() > maxLoadsForFallback) return@amap
                    val loaded = loadMatch(candidate, isAnime)
                    if (loaded != null) {
                        collected.add(loaded)
                    }
                }
            }
            true
        } ?: false

        val snapshot = synchronized(collected) { collected.toList() }
        val ordered = if (isAnime) {
            snapshot.sortedWith(
                compareByDescending<SearchMatch> { it.fromAnimeProvider }
                    .thenByDescending { it.languageRank }
            )
        } else {
            snapshot.sortedByDescending { it.languageRank }
        }
        val result = ordered.take(maxMatchesForFallback)

        if (completed || result.isNotEmpty()) {
            val ttl = if (completed) searchCacheMs else partialSearchCacheMs
            val storeAsBase = isTv &&
                !exactEntry &&
                season != null &&
                result.isNotEmpty() &&
                result.none { it.seasonSpecific } &&
                result.any { it.canServeTvEpisode(season, episode, absolute) }
            val cacheKey = if (storeAsBase) baseKey else seasonKey
            putSearchRamCache(cacheKey, SearchCacheEntry(now, ttl, result), now)
        }
        return result
    }

    private val apiKey = "e6333b32409e02a4a6eba6fb7ff866bb"
    private val apiBase = "https://api.themoviedb.org/3"

    private val maxRowItems = 24

    private val mxDigitalMovieParams = mapOf(
        "watch_region" to "MX",
        "with_watch_monetization_types" to "flatrate|rent|buy",
    )

    private fun hasAtLeastTwoWords(title: String): Boolean {
        val cleaned = stripAccents(title)
            .replace(Regex("""\s*\(?\d{4}\)?\s*$"""), "")
            .lowercase(Locale.US)
        val words = Regex("""[a-z0-9]+""").findAll(cleaned).map { it.value }.toList()
        return words.size >= 2
    }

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

    private fun <T> interleaveMany(lists: List<List<T>>): List<T> {
        val nonEmpty = lists.filter { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return emptyList()
        if (nonEmpty.size == 1) return nonEmpty[0]
        val maxSize = nonEmpty.maxOf { it.size }
        val out = ArrayList<T>(nonEmpty.sumOf { it.size })
        for (i in 0 until maxSize) {
            for (list in nonEmpty) {
                list.getOrNull(i)?.let { out.add(it) }
            }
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
        val now = System.currentTimeMillis()
        val localMs = now + TimeZone.getDefault().getOffset(now)
        return (localMs / (8L * 60 * 60 * 1000)).toInt()
    }

    private fun isRecentMode(rowKey: String): Boolean =
        positiveMod(slotSeed() + rowKey.hashCode(), 2) == 0

    private fun rotatedPage(page: Int, rowKey: String, maxCycles: Int = 8): Int {
        if (maxCycles <= 1) return page
        val offset = positiveMod((slotSeed() / 2) + rowKey.hashCode(), maxCycles)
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

    private suspend fun aniListPost(
        cacheKey: String,
        query: String,
        variables: Map<String, Any?>,
        cacheOnDisk: Boolean,
    ): String? {
        val fullKey = "anilist|$cacheKey"
        val now = System.currentTimeMillis()
        tmdbCache[fullKey]?.let { if (now - it.timestamp < tmdbCacheMs) return it.body }
        readCacheFile(fullKey, tmdbDiskCacheMs)?.let { body ->
            putTmdbRamCache(fullKey, body, now)
            return body
        }

        val cleanVars = variables.filterValues { it != null }
        val payload = mapOf(
            "query" to query,
            "variables" to cleanVars,
        ).toJson()

        val response = app.post(
            url = ANILIST_API_URL,
            headers = mapOf(
                "Content-Type" to "application/json",
                "Accept" to "application/json",
            ),
            json = payload,
        )
        if (response.code !in 200..299) return null
        val body = response.text
        if (!body.contains("\"data\"")) return null
        if (!body.contains("\"errors\"")) {
            putTmdbRamCache(fullKey, body, now)
            if (cacheOnDisk) writeCacheFile(fullKey, body)
        }
        return body
    }

    private suspend fun aniListDiscover(
        page: Int,
        perPage: Int,
        variables: Map<String, Any?>,
        cacheOnDisk: Boolean = page == 1,
    ): List<AniListMedia> {
        val fullVars = LinkedHashMap<String, Any?>()
        fullVars["page"] = page
        fullVars["perPage"] = perPage
        variables.forEach { (k, v) -> if (v != null) fullVars[k] = v }
        val cacheKey = "discover|${fullVars.toSortedMap()}"
        val body = aniListPost(cacheKey, ANILIST_DISCOVER_QUERY, fullVars, cacheOnDisk) ?: return emptyList()
        return parseJson<AniListPageEnvelope>(body).data?.page?.media.orEmpty()
    }

    private suspend fun aniListSearchByTitle(
        query: String,
        page: Int,
        perPage: Int = 20,
    ): List<AniListMedia> {
        return aniListDiscover(
            page = page,
            perPage = perPage,
            variables = mapOf(
                "sort" to listOf("SEARCH_MATCH", "POPULARITY_DESC"),
                "formatIn" to listOf("TV", "ONA", "MOVIE"),
                "statusIn" to listOf("FINISHED", "RELEASING"),
                "genreNotIn" to listOf("Hentai"),
                "search" to query,
            ),
            cacheOnDisk = false,
        )
    }

    private suspend fun aniListDiscoverDaily(
        page: Int,
        rowKey: String,
        variables: Map<String, Any?>,
        maxCycles: Int = 5,
        perPage: Int = 16,
    ): List<AniListMedia> {
        val targetPage = rotatedPage(page, rowKey, maxCycles)
        val results = aniListDiscover(targetPage, perPage, variables, cacheOnDisk = page == 1)
        if (results.isEmpty() && targetPage != page) {
            return aniListDiscover(page, perPage, variables, cacheOnDisk = page == 1)
        }
        return results
    }

    private suspend fun aniListMediaDetails(id: Int): AniListMedia? {
        val body = aniListPost(
            cacheKey = "media|$id",
            query = ANILIST_DETAIL_QUERY,
            variables = mapOf("id" to id),
            cacheOnDisk = true,
        ) ?: return null
        return parseJson<AniListMediaEnvelope>(body).data?.media
    }

    private fun cleanAniListDescription(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return raw
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
            .takeIf { it.isNotBlank() }
    }

    private fun AniListMedia.toGeneralSearchResponse(
        preferLandscape: Boolean = false,
    ): SearchResponse? {
        val display = displayTitle
        if (display.isBlank()) return null
        val id = this.id ?: return null

        val isTv = !isMovie
        val data = CatalogoGeneralData(
            id = id,
            isTv = isTv,
            title = display,
            year = year,
            source = SOURCE_ANILIST,
        ).toJson()

        val poster = if (preferLandscape) {
            bannerImage ?: coverImage?.extraLarge ?: coverImage?.large
        } else {
            coverImage?.large ?: coverImage?.extraLarge
        }
        val score = Score.from10(averageScore?.div(10.0))

        return if (isTv) {
            newTvSeriesSearchResponse(display, data, TvType.TvSeries, fix = false) {
                this.posterUrl = poster
                this.year = this@toGeneralSearchResponse.year
                this.score = score
            }
        } else {
            newMovieSearchResponse(display, data, TvType.Movie, fix = false) {
                this.posterUrl = poster
                this.year = this@toGeneralSearchResponse.year
                this.score = score
            }
        }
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
                params = mxDigitalMovieParams + mapOf(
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
                params = mxDigitalMovieParams + mapOf(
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
                params = mxDigitalMovieParams + mapOf(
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
                params = mxDigitalMovieParams + mapOf(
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
                params = mxDigitalMovieParams + mapOf(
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
                params = mxDigitalMovieParams + mapOf(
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
                params = mxDigitalMovieParams + mapOf(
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
                params = mxDigitalMovieParams + mapOf(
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
        mainPage("joyas_ocultas", "Joyas Ocultas", false),
        mainPage("animacion_adulta", "Animación Adulta", false),
        mainPage("anime_seinen", "Anime: Shonen, Acción y Seinen", false),
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val horizontal = false
        val key = request.data
        val recentMode = isRecentMode(key)
        var rowTitle = request.name

        if (key == "anime_seinen") {
            val sort = listOf(if (recentMode) "POPULARITY_DESC" else "SCORE_DESC")
            val cycles = if (recentMode) 4 else 5
            val aniListRaw = bothRows(
                {
                    aniListDiscoverDaily(
                        page = page,
                        rowKey = "${key}_al_shonen_${if (recentMode) "pop" else "top"}",
                        variables = mapOf(
                            "sort" to sort,
                            "formatIn" to listOf("TV", "ONA"),
                            "statusIn" to listOf("FINISHED", "RELEASING"),
                            "tagIn" to listOf("Shounen"),
                            "genreIn" to listOf("Action", "Adventure", "Fantasy"),
                            "genreNotIn" to listOf("Hentai"),
                            "countryOfOrigin" to "JP",
                            "averageScoreGreater" to 70,
                            "popularityGreater" to 20_000,
                        ),
                        maxCycles = cycles,
                        perPage = 16,
                    )
                },
                {
                    aniListDiscoverDaily(
                        page = page,
                        rowKey = "${key}_al_seinen_${if (recentMode) "pop" else "top"}",
                        variables = mapOf(
                            "sort" to sort,
                            "formatIn" to listOf("TV", "ONA"),
                            "statusIn" to listOf("FINISHED", "RELEASING"),
                            "tagIn" to listOf("Seinen"),
                            "genreNotIn" to listOf("Hentai", "Slice of Life"),
                            "countryOfOrigin" to "JP",
                            "averageScoreGreater" to 72,
                            "popularityGreater" to 15_000,
                        ),
                        maxCycles = cycles,
                        perPage = 16,
                    )
                },
            )
            if (aniListRaw.isNotEmpty()) {
                val ordered = aniListRaw
                    .distinctBy { it.id ?: it.displayTitle }
                    .take(maxRowItems)
                    .slotShuffle(key, page)
                val results = ordered.mapNotNull { media ->
                    if (media.isMovie && !hasAtLeastTwoWords(media.displayTitle)) return@mapNotNull null
                    media.toGeneralSearchResponse(horizontal)
                }
                return newHomePageResponse(
                    HomePageList(rowTitle, results, horizontal),
                    hasNext = results.isNotEmpty() && aniListRaw.size >= 16,
                )
            }
        }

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
                    tmdbDiscover(
                        "/discover/movie",
                        page,
                        mxDigitalMovieParams + mapOf(
                            "sort_by" to "popularity.desc",
                            "release_date.lte" to daysAgoIso(15),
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
                            "without_genres" to "10762",
                            "vote_count.gte" to "30",
                        )
                    )
                },
            )

            "especial_dinamico" -> {
                val theme = currentSpecialTheme(recentMode)
                rowTitle = theme.title
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_${theme.title}",
                    theme.params,
                    maxCycles = theme.maxCycles,
                )
            }

            "mejor_calificadas_curadas" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mxDigitalMovieParams + mapOf(
                        "sort_by" to "popularity.desc",
                        "primary_release_date.gte" to daysAgoIso(2555),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "without_genres" to "10751,16,99",
                        "vote_average.gte" to "7.2",
                        "vote_count.gte" to "500",
                    ),
                    maxCycles = 4,
                )
            } else {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "primary_release_date.lte" to daysAgoIso(95),
                        "without_genres" to "10751,16,99",
                        "vote_average.gte" to "7.5",
                        "vote_count.gte" to "1500",
                    ),
                    maxCycles = 8,
                )
            }

            "series_adictivas" -> if (recentMode) {
                tmdbDiscoverDaily(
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
            } else {
                tmdbDiscoverDaily(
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

            "accion_r" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mxDigitalMovieParams + mapOf(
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
            } else {
                tmdbDiscoverDaily(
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

            "scifi_oscuro" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mxDigitalMovieParams + mapOf(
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
            } else {
                tmdbDiscoverDaily(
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

            "aventura_fantasia" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mxDigitalMovieParams + mapOf(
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
            } else {
                tmdbDiscoverDaily(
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

            "guerreros" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mxDigitalMovieParams + mapOf(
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
            } else {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "10752|36",
                        "without_genres" to "10751,99,35",
                        "certification_country" to "US",
                        "certification" to "R",
                        "primary_release_date.lte" to daysAgoIso(95),
                        "vote_average.gte" to "6.5",
                        "vote_count.gte" to "300",
                    ),
                    maxCycles = 6,
                )
            }

            "thrillers_curados" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mxDigitalMovieParams + mapOf(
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
            } else {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "53,9648",
                        "without_genres" to "35,10751",
                        "primary_release_date.lte" to daysAgoIso(95),
                        "vote_average.gte" to "6.7",
                        "vote_count.gte" to "400",
                    ),
                    maxCycles = 8,
                )
            }

            "terror_r" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mxDigitalMovieParams + mapOf(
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
            } else {
                tmdbDiscoverDaily(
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

            "crimen_curado" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mxDigitalMovieParams + mapOf(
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
            } else {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_genres" to "80,18",
                        "without_genres" to "35,10751",
                        "primary_release_date.lte" to daysAgoIso(95),
                        "vote_average.gte" to "6.8",
                        "vote_count.gte" to "500",
                    ),
                    maxCycles = 8,
                )
            }

            "comedia_r_curada" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mxDigitalMovieParams + mapOf(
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
            } else {
                tmdbDiscoverDaily(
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
                        "primary_release_date.lte" to daysAgoIso(95),
                        "vote_average.gte" to "6.2",
                        "vote_count.gte" to "400",
                    ),
                    maxCycles = 8,
                )
            }

            "hechos_reales" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_pop",
                    mxDigitalMovieParams + mapOf(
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
            } else {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    key,
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_keywords" to "9672",
                        "without_genres" to "10751,16,99",
                        "primary_release_date.lte" to daysAgoIso(95),
                        "vote_average.gte" to "6.8",
                        "vote_count.gte" to "300",
                    ),
                    maxCycles = 6,
                )
            }

            "joyas_ocultas" -> if (recentMode) {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_recent",
                    mxDigitalMovieParams + mapOf(
                        "sort_by" to "popularity.desc",
                        "with_original_language" to "en",
                        "without_genres" to "10751,16,99,10402,10770",
                        "primary_release_date.gte" to daysAgoIso(2920),
                        "primary_release_date.lte" to daysAgoIso(45),
                        "vote_average.gte" to "7.0",
                        "vote_count.gte" to "150",
                        "vote_count.lte" to "1200",
                    ),
                    maxCycles = 4,
                )
            } else {
                tmdbDiscoverDaily(
                    "/discover/movie",
                    page,
                    "${key}_cult",
                    mapOf(
                        "sort_by" to "vote_average.desc",
                        "with_original_language" to "en",
                        "without_genres" to "10751,16,99,10402,10770",
                        "primary_release_date.gte" to "1985-01-01",
                        "primary_release_date.lte" to daysAgoIso(2920),
                        "vote_average.gte" to "7.1",
                        "vote_count.gte" to "180",
                        "vote_count.lte" to "1400",
                    ),
                    maxCycles = 6,
                )
            }

            "animacion_adulta" -> bothRows(
                {
                    tmdbDiscoverDaily(
                        "/discover/movie",
                        page,
                        "${key}_movie_${if (recentMode) "pop" else "top"}",
                        mapOf(
                            "sort_by" to if (recentMode) "popularity.desc" else "vote_average.desc",
                            "with_genres" to "16",
                            "with_original_language" to "en",
                            "without_genres" to "10751",
                            "certification_country" to "US",
                            "certification" to "R",
                            "primary_release_date.lte" to daysAgoIso(95),
                            "vote_count.gte" to if (recentMode) "50" else "150",
                        ),
                        maxCycles = if (recentMode) 3 else 5,
                    )
                },
                {
                    tmdbDiscoverDaily(
                        "/discover/tv",
                        page,
                        "${key}_tv_${if (recentMode) "pop" else "top"}",
                        mapOf(
                            "sort_by" to if (recentMode) "popularity.desc" else "vote_average.desc",
                            "with_genres" to "16",
                            "with_original_language" to "en",
                            "without_genres" to "10762,10751",
                            "vote_count.gte" to if (recentMode) "50" else "150",
                        ),
                        maxCycles = if (recentMode) 3 else 5,
                    )
                },
            )

            "anime_seinen" -> bothRows(
                {
                    tmdbDiscoverDaily(
                        "/discover/tv",
                        page,
                        "${key}_shonen_${if (recentMode) "pop" else "top"}",
                        mapOf(
                            "sort_by" to if (recentMode) "popularity.desc" else "vote_average.desc",
                            "with_genres" to "16,10759",
                            "with_original_language" to "ja",
                            "without_genres" to "10762",
                            "watch_region" to "MX",
                            "with_watch_providers" to "8|283|119|337",
                            "vote_average.gte" to "7.2",
                            "vote_count.gte" to "200",
                        ),
                        maxCycles = if (recentMode) 3 else 5,
                    )
                },
                {
                    tmdbDiscoverDaily(
                        "/discover/tv",
                        page,
                        "${key}_seinen_${if (recentMode) "pop" else "top"}",
                        mapOf(
                            "sort_by" to if (recentMode) "popularity.desc" else "vote_average.desc",
                            "with_genres" to "16",
                            "with_original_language" to "ja",
                            "without_genres" to "10762,35,10751",
                            "watch_region" to "MX",
                            "with_watch_providers" to "8|283|119|337",
                            "vote_average.gte" to "7.4",
                            "vote_count.gte" to "200",
                        ),
                        maxCycles = if (recentMode) 3 else 5,
                    )
                },
            )

            else -> emptyList()
        }

        val shouldShuffle = key != "estrenos_digitales" && key != "tendencias"
        val filteredRaw = raw.filter { item ->
            item.isTv || hasAtLeastTwoWords(item.displayTitle)
        }
        val ordered = rowResults(filteredRaw).let { if (shouldShuffle) it.slotShuffle(key, page) else it }
        val results = ordered.mapNotNull { it.toGeneralSearchResponse(horizontal) }

        return newHomePageResponse(
            HomePageList(rowTitle, results, horizontal),
            hasNext = results.isNotEmpty() && raw.size >= 20
        )
    }

    private enum class SearchGenre(
        val movieId: Int?,
        val tvIds: List<Int>,
        val aniListGenre: String? = null,
        val aniListTag: String? = null,
    ) {
        ACTION(28, listOf(10759), aniListGenre = "Action"),
        ADVENTURE(12, listOf(10759), aniListGenre = "Adventure"),
        ANIMATION(16, listOf(16)),
        COMEDY(35, listOf(35), aniListGenre = "Comedy"),
        CRIME(80, listOf(80), aniListTag = "Crime"),
        DOCUMENTARY(99, listOf(99)),
        DRAMA(18, listOf(18), aniListGenre = "Drama"),
        FAMILY(10751, listOf(10751)),
        KIDS(10751, listOf(10762), aniListTag = "Kids"),
        FANTASY(14, listOf(10765), aniListGenre = "Fantasy"),
        HISTORY(36, listOf(10768), aniListTag = "Historical"),
        HORROR(27, emptyList(), aniListGenre = "Horror"),
        MUSIC(10402, listOf(18), aniListGenre = "Music"),
        MYSTERY(9648, listOf(9648), aniListGenre = "Mystery"),
        ROMANCE(10749, listOf(18), aniListGenre = "Romance"),
        SCIFI(878, listOf(10765), aniListGenre = "Sci-Fi"),
        THRILLER(53, listOf(9648), aniListGenre = "Thriller"),
        WAR(10752, listOf(10768), aniListTag = "War"),
        WESTERN(37, listOf(37)),
        REALITY(null, listOf(10764)),
        SOAP(null, listOf(10766)),
    }

    private val searchGenreAliases = mapOf(
        "accion" to SearchGenre.ACTION,
        "action" to SearchGenre.ACTION,
        "aventura" to SearchGenre.ADVENTURE,
        "aventuras" to SearchGenre.ADVENTURE,
        "adventure" to SearchGenre.ADVENTURE,
        "animacion" to SearchGenre.ANIMATION,
        "animada" to SearchGenre.ANIMATION,
        "animadas" to SearchGenre.ANIMATION,
        "animado" to SearchGenre.ANIMATION,
        "animados" to SearchGenre.ANIMATION,
        "animation" to SearchGenre.ANIMATION,
        "dibujos" to SearchGenre.ANIMATION,
        "comedia" to SearchGenre.COMEDY,
        "comedias" to SearchGenre.COMEDY,
        "comedy" to SearchGenre.COMEDY,
        "humor" to SearchGenre.COMEDY,
        "crimen" to SearchGenre.CRIME,
        "crimenes" to SearchGenre.CRIME,
        "crime" to SearchGenre.CRIME,
        "mafia" to SearchGenre.CRIME,
        "policial" to SearchGenre.CRIME,
        "policiales" to SearchGenre.CRIME,
        "policiaca" to SearchGenre.CRIME,
        "policiacas" to SearchGenre.CRIME,
        "policiaco" to SearchGenre.CRIME,
        "policiacos" to SearchGenre.CRIME,
        "documental" to SearchGenre.DOCUMENTARY,
        "documentales" to SearchGenre.DOCUMENTARY,
        "documentary" to SearchGenre.DOCUMENTARY,
        "docu" to SearchGenre.DOCUMENTARY,
        "docus" to SearchGenre.DOCUMENTARY,
        "drama" to SearchGenre.DRAMA,
        "dramas" to SearchGenre.DRAMA,
        "dramatica" to SearchGenre.DRAMA,
        "dramaticas" to SearchGenre.DRAMA,
        "dramatico" to SearchGenre.DRAMA,
        "dramaticos" to SearchGenre.DRAMA,
        "familia" to SearchGenre.FAMILY,
        "familiar" to SearchGenre.FAMILY,
        "familiares" to SearchGenre.FAMILY,
        "family" to SearchGenre.FAMILY,
        "infantil" to SearchGenre.KIDS,
        "infantiles" to SearchGenre.KIDS,
        "ninos" to SearchGenre.KIDS,
        "kids" to SearchGenre.KIDS,
        "fantasia" to SearchGenre.FANTASY,
        "fantasias" to SearchGenre.FANTASY,
        "fantastica" to SearchGenre.FANTASY,
        "fantasticas" to SearchGenre.FANTASY,
        "fantastico" to SearchGenre.FANTASY,
        "fantasticos" to SearchGenre.FANTASY,
        "fantasy" to SearchGenre.FANTASY,
        "historia" to SearchGenre.HISTORY,
        "historica" to SearchGenre.HISTORY,
        "historicas" to SearchGenre.HISTORY,
        "historico" to SearchGenre.HISTORY,
        "historicos" to SearchGenre.HISTORY,
        "history" to SearchGenre.HISTORY,
        "epica" to SearchGenre.HISTORY,
        "epicas" to SearchGenre.HISTORY,
        "epico" to SearchGenre.HISTORY,
        "epicos" to SearchGenre.HISTORY,
        "terror" to SearchGenre.HORROR,
        "horror" to SearchGenre.HORROR,
        "miedo" to SearchGenre.HORROR,
        "slasher" to SearchGenre.HORROR,
        "slashers" to SearchGenre.HORROR,
        "musica" to SearchGenre.MUSIC,
        "musical" to SearchGenre.MUSIC,
        "musicales" to SearchGenre.MUSIC,
        "music" to SearchGenre.MUSIC,
        "misterio" to SearchGenre.MYSTERY,
        "misterios" to SearchGenre.MYSTERY,
        "mystery" to SearchGenre.MYSTERY,
        "detective" to SearchGenre.MYSTERY,
        "detectives" to SearchGenre.MYSTERY,
        "romance" to SearchGenre.ROMANCE,
        "romances" to SearchGenre.ROMANCE,
        "romantica" to SearchGenre.ROMANCE,
        "romanticas" to SearchGenre.ROMANCE,
        "romantico" to SearchGenre.ROMANCE,
        "romanticos" to SearchGenre.ROMANCE,
        "amor" to SearchGenre.ROMANCE,
        "scifi" to SearchGenre.SCIFI,
        "ficcion" to SearchGenre.SCIFI,
        "futurista" to SearchGenre.SCIFI,
        "futuristas" to SearchGenre.SCIFI,
        "thriller" to SearchGenre.THRILLER,
        "thrillers" to SearchGenre.THRILLER,
        "suspenso" to SearchGenre.THRILLER,
        "suspense" to SearchGenre.THRILLER,
        "guerra" to SearchGenre.WAR,
        "guerras" to SearchGenre.WAR,
        "belica" to SearchGenre.WAR,
        "belicas" to SearchGenre.WAR,
        "belico" to SearchGenre.WAR,
        "belicos" to SearchGenre.WAR,
        "war" to SearchGenre.WAR,
        "western" to SearchGenre.WESTERN,
        "westerns" to SearchGenre.WESTERN,
        "vaquero" to SearchGenre.WESTERN,
        "vaqueros" to SearchGenre.WESTERN,
        "oeste" to SearchGenre.WESTERN,
        "reality" to SearchGenre.REALITY,
        "realities" to SearchGenre.REALITY,
        "novela" to SearchGenre.SOAP,
        "novelas" to SearchGenre.SOAP,
        "telenovela" to SearchGenre.SOAP,
        "telenovelas" to SearchGenre.SOAP,
    )

    private val aniListTagAliases = mapOf(
        "shonen" to "Shounen",
        "shounen" to "Shounen",
        "seinen" to "Seinen",
        "isekai" to "Isekai",
        "mecha" to "Mecha",
    )

    private val movieTypeWords = setOf("peli", "pelis", "pelicula", "peliculas", "cine", "movie", "movies")
    private val tvTypeWords = setOf("serie", "series", "tv")
    private val animeTypeWords = setOf("anime", "animes")
    private val sortTopWords = setOf("top", "mejor", "mejores")
    private val actorHintWords = setOf("actor", "actriz", "actores")
    private val helpTriggerWords = setOf("ayuda", "help", "?", "guia", "comandos")
    private val edgeConnectors = setOf("y", "e", "con", "en", "por", "para")
    private val fillerOnlyWords = edgeConnectors + setOf("de", "del", "el", "la", "los", "las")

    private val yearRangeRegex = Regex("""^(\d{4})-(\d{4})$""")
    private val decadeRegex = Regex("""^(\d{2}|\d{4})s$""")
    private val yearRegex = Regex("""^(\d{4})$""")

    private data class ParsedSearch(
        val wantMovie: Boolean,
        val wantTv: Boolean,
        val wantAnime: Boolean,
        val genres: Set<SearchGenre>,
        val aniListTags: Set<String>,
        val startYear: Int?,
        val endYear: Int?,
        val topMode: Boolean,
        val actorQuery: String?,
    )

    private fun buildSearchHelpCard(): SearchResponse {
        val data = CatalogoGeneralData(
            id = HELP_CARD_ID,
            isTv = false,
            title = "Guía de búsqueda con /",
        ).toJson()
        return newMovieSearchResponse("Guía de búsqueda con /", data, TvType.Movie, fix = false)
    }

    private suspend fun buildSearchHelpLoadResponse(url: String): LoadResponse {
        return newMovieLoadResponse(
            name = "Guía de búsqueda con /",
            url = url,
            type = TvType.Movie,
            dataUrl = HELP_DATA_TOKEN,
        ) {
            this.comingSoon = true
            this.plot = SEARCH_HELP_TEXT
            this.tags = listOf("Tipos", "Géneros", "AniList", "Años", "Top", "Actores")
        }
    }

    private fun parseFilteredSearch(rawBody: String): ParsedSearch? {
        val prepared = stripAccents(rawBody).lowercase(Locale.US)
            .replace(Regex("""\bciencia\s+ficcion\b"""), "scifi")
            .replace(Regex("""\bsci[\s-]+fi\b"""), "scifi")
            .replace(Regex("""[,+&/]+"""), " ")
            .trim()
        if (prepared.isBlank()) return null

        var wantMovie = false
        var wantTv = false
        var wantAnime = false
        var topMode = false
        val genres = LinkedHashSet<SearchGenre>()
        val aniListTags = LinkedHashSet<String>()
        var startYear: Int? = null
        var endYear: Int? = null
        val leftover = mutableListOf<String>()

        fun addYearBounds(from: Int, to: Int) {
            val lo = minOf(from, to)
            val hi = maxOf(from, to)
            startYear = startYear?.let { minOf(it, lo) } ?: lo
            endYear = endYear?.let { maxOf(it, hi) } ?: hi
        }

        for (token in prepared.split(Regex("""\s+""")).filter { it.isNotBlank() }) {
            when {
                token in movieTypeWords -> wantMovie = true
                token in tvTypeWords -> wantTv = true
                token in animeTypeWords -> wantAnime = true
                token in sortTopWords -> topMode = true
                token in actorHintWords -> Unit
                aniListTagAliases.containsKey(token) -> aniListTags.add(aniListTagAliases.getValue(token))
                searchGenreAliases.containsKey(token) -> genres.add(searchGenreAliases.getValue(token))
                else -> {
                    val rangeMatch = yearRangeRegex.matchEntire(token)
                    val decadeMatch = decadeRegex.matchEntire(token)
                    val yearMatch = yearRegex.matchEntire(token)
                    when {
                        rangeMatch != null -> {
                            val y1 = rangeMatch.groupValues[1].toIntOrNull()
                            val y2 = rangeMatch.groupValues[2].toIntOrNull()
                            if (y1 != null && y2 != null && y1 in 1900..2100 && y2 in 1900..2100) {
                                addYearBounds(y1, y2)
                            } else {
                                leftover.add(token)
                            }
                        }
                        decadeMatch != null -> {
                            val raw = decadeMatch.groupValues[1]
                            val num = raw.toIntOrNull()
                            val base = when {
                                num == null -> null
                                raw.length == 2 -> if (num >= 30) 1900 + num else 2000 + num
                                num in 1900..2099 -> (num / 10) * 10
                                else -> null
                            }
                            if (base != null) addYearBounds(base, base + 9) else leftover.add(token)
                        }
                        yearMatch != null -> {
                            val y = yearMatch.groupValues[1].toIntOrNull()
                            if (y != null && y in 1900..2100) addYearBounds(y, y) else leftover.add(token)
                        }
                        else -> leftover.add(token)
                    }
                }
            }
        }

        while (leftover.isNotEmpty() && leftover.first() in edgeConnectors) leftover.removeAt(0)
        while (leftover.isNotEmpty() && leftover.last() in edgeConnectors) leftover.removeAt(leftover.lastIndex)
        if (leftover.size >= 3 && leftover.first() in setOf("de", "del")) leftover.removeAt(0)
        if (leftover.all { it in fillerOnlyWords }) leftover.clear()

        val actorQuery = leftover.joinToString(" ").takeIf { it.length >= 2 }

        if (aniListTags.isNotEmpty()) {
            wantAnime = true
        } else if (!wantMovie && !wantTv && !wantAnime) {
            if (genres.isNotEmpty() && genres.all { it.movieId == null }) {
                wantTv = true
            } else {
                wantMovie = true
            }
        }

        return ParsedSearch(
            wantMovie = wantMovie,
            wantTv = wantTv,
            wantAnime = wantAnime,
            genres = genres,
            aniListTags = aniListTags,
            startYear = startYear,
            endYear = endYear,
            topMode = topMode,
            actorQuery = actorQuery,
        )
    }

    private suspend fun discoverAniListForSearch(
        parsed: ParsedSearch,
        page: Int,
        titleQuery: String?,
        formats: List<String>,
    ): List<AniListMedia> {
        val aniGenres = parsed.genres.mapNotNull { it.aniListGenre }.distinct()
        val aniTags = LinkedHashSet<String>().apply {
            addAll(parsed.aniListTags)
            parsed.genres.mapNotNullTo(this) { it.aniListTag }
        }.toList()

        val sort = when {
            !titleQuery.isNullOrBlank() -> listOf("SEARCH_MATCH", "POPULARITY_DESC")
            parsed.topMode -> listOf("SCORE_DESC")
            else -> listOf("POPULARITY_DESC")
        }

        val variables = LinkedHashMap<String, Any?>()
        variables["sort"] = sort
        variables["formatIn"] = formats
        variables["statusIn"] = listOf("FINISHED", "RELEASING")
        variables["genreNotIn"] = listOf("Hentai")
        if (titleQuery.isNullOrBlank()) {
            variables["countryOfOrigin"] = "JP"
            if (parsed.topMode && aniGenres.isEmpty() && aniTags.isEmpty() && parsed.startYear == null) {
                variables["popularityGreater"] = 15_000
            }
        } else {
            variables["search"] = titleQuery
        }
        if (aniGenres.isNotEmpty()) variables["genreIn"] = aniGenres
        if (aniTags.isNotEmpty()) variables["tagIn"] = aniTags
        parsed.startYear?.let { variables["startDateGreater"] = it * 10_000 }
        parsed.endYear?.let { variables["startDateLesser"] = (it + 1) * 10_000 }

        return aniListDiscover(
            page = page,
            perPage = 20,
            variables = variables,
            cacheOnDisk = false,
        )
    }

    private suspend fun resolvePersonId(actorQuery: String): Int? {
        return try {
            val people = parseJson<TmdbPersonSearchResult>(
                tmdbGet(
                    "/search/person",
                    mapOf("query" to actorQuery, "page" to "1"),
                    cacheOnDisk = false,
                )
            ).results.orEmpty()
            people.take(5)
                .firstOrNull { it.knownForDepartment.equals("Acting", ignoreCase = true) && it.id != null }
                ?.id
                ?: people.firstOrNull { it.id != null }?.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(e)
            null
        }
    }

    private suspend fun discoverMoviesForSearch(
        parsed: ParsedSearch,
        page: Int,
        personId: Int?,
    ): List<TmdbGeneralResult> {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val genreIds = LinkedHashSet<Int>()
        parsed.genres.mapNotNullTo(genreIds) { it.movieId }

        val startDate = parsed.startYear?.let { "$it-01-01" }
        val rawEndDate = when {
            parsed.endYear == null -> daysAgoIso(
                when {
                    personId != null -> 45
                    parsed.topMode -> 95
                    else -> 21
                }
            )
            parsed.endYear >= currentYear -> daysAgoIso(if (personId != null) 45 else 21)
            else -> "${parsed.endYear}-12-31"
        }
        val endDate = if (startDate != null && rawEndDate < startDate) daysAgoIso(0) else rawEndDate

        val useMxDigital = personId == null && (
            (parsed.endYear != null && parsed.endYear >= currentYear - 1) ||
                (parsed.endYear == null && !parsed.topMode)
            )

        val defaultVoteMin = when {
            personId != null -> if (parsed.topMode) 50 else 0
            parsed.topMode -> if (parsed.genres.size >= 2 || parsed.startYear != null) 60 else 300
            else -> if (parsed.genres.size >= 2 || parsed.startYear != null) 20 else 50
        }

        fun buildParams(withMx: Boolean, voteMin: Int): Map<String, String> = buildMap {
            if (withMx) putAll(mxDigitalMovieParams)
            put("sort_by", if (parsed.topMode) "vote_average.desc" else "popularity.desc")
            if (genreIds.isNotEmpty()) put("with_genres", genreIds.joinToString(","))
            if (personId != null) {
                put("with_cast", "$personId")
                if (SearchGenre.DOCUMENTARY !in parsed.genres) put("without_genres", "99")
            }
            if (startDate != null) put("primary_release_date.gte", startDate)
            put("primary_release_date.lte", endDate)
            if (voteMin > 0) put("vote_count.gte", "$voteMin")
        }

        var results = tmdbDiscover("/discover/movie", page, buildParams(useMxDigital, defaultVoteMin), cacheOnDisk = false)
        if (results.isEmpty() && page == 1 && (useMxDigital || defaultVoteMin > 10)) {
            val fallbackVote = if (personId != null) 0 else 10
            results = tmdbDiscover("/discover/movie", page, buildParams(false, fallbackVote), cacheOnDisk = false)
        }
        return results
    }

    private val tvHorrorKeywordNames = setOf(
        "horror",
        "slasher",
        "slasher horror",
        "teen slasher",
        "supernatural horror",
        "psychological horror",
        "survival horror",
        "body horror",
        "folk horror",
        "gothic horror",
        "cosmic horror",
        "horror anthology",
        "paranormal horror",
    )

    @Volatile
    private var cachedTvHorrorKeywords: String? = null

    private suspend fun resolveTvHorrorKeywords(): String {
        cachedTvHorrorKeywords?.let { return it }
        val ids = LinkedHashSet<Int>()
        ids.add(12339) // slasher
        val resolved = supervisorScope {
            listOf("horror", "slasher", "supernatural horror", "psychological horror").map { term ->
                async {
                    try {
                        parseJson<TmdbKeywordSearchResult>(
                            tmdbGet(
                                "/search/keyword",
                                mapOf("query" to term, "page" to "1"),
                                cacheOnDisk = true,
                            )
                        ).results.orEmpty()
                            .filter { it.name?.trim()?.lowercase(Locale.US) in tvHorrorKeywordNames }
                            .mapNotNull { it.id }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logError(e)
                        emptyList()
                    }
                }
            }.awaitAll().flatten()
        }
        ids.addAll(resolved)
        val joined = ids.joinToString("|")
        if (ids.size > 1) {
            cachedTvHorrorKeywords = joined
        }
        return joined
    }

    private suspend fun discoverTvForSearch(
        parsed: ParsedSearch,
        page: Int,
    ): List<TmdbGeneralResult> {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val wantHorror = SearchGenre.HORROR in parsed.genres
        val genreIds = LinkedHashSet<Int>()
        parsed.genres.forEach { genreIds.addAll(it.tvIds) }
        val horrorKeywords = if (wantHorror) resolveTvHorrorKeywords() else null

        val startDate = parsed.startYear?.let { "$it-01-01" }
        val rawEndDate = when {
            parsed.endYear == null || parsed.endYear >= currentYear -> daysAgoIso(1)
            else -> "${parsed.endYear}-12-31"
        }
        val endDate = if (startDate != null && rawEndDate < startDate) daysAgoIso(0) else rawEndDate

        val defaultVoteMin = when {
            parsed.topMode -> if (parsed.genres.size >= 2 || parsed.startYear != null || wantHorror) 40 else 150
            else -> if (parsed.genres.size >= 2 || parsed.startYear != null || wantHorror) 15 else 30
        }

        val excludedGenres = LinkedHashSet<Int>()
        if (SearchGenre.KIDS !in parsed.genres && SearchGenre.FAMILY !in parsed.genres) {
            excludedGenres.add(10762)
        }
        if (wantHorror) {
            if (SearchGenre.FAMILY !in parsed.genres && SearchGenre.KIDS !in parsed.genres) {
                excludedGenres.add(10751)
            }
            if (SearchGenre.DOCUMENTARY !in parsed.genres) excludedGenres.add(99)
            if (SearchGenre.REALITY !in parsed.genres) excludedGenres.add(10764)
            excludedGenres.add(10767)
            excludedGenres.add(10763)
        }

        fun buildParams(voteMin: Int): Map<String, String> = buildMap {
            put("sort_by", if (parsed.topMode) "vote_average.desc" else "popularity.desc")
            if (genreIds.isNotEmpty()) put("with_genres", genreIds.joinToString(","))
            if (!horrorKeywords.isNullOrBlank()) put("with_keywords", horrorKeywords)
            if (excludedGenres.isNotEmpty()) put("without_genres", excludedGenres.joinToString(","))
            if (startDate != null) put("first_air_date.gte", startDate)
            put("first_air_date.lte", endDate)
            if (voteMin > 0) put("vote_count.gte", "$voteMin")
        }

        var results = tmdbDiscover("/discover/tv", page, buildParams(defaultVoteMin), cacheOnDisk = false)
        if (results.isEmpty() && page == 1 && defaultVoteMin > 5) {
            results = tmdbDiscover("/discover/tv", page, buildParams(5), cacheOnDisk = false)
        }
        if (results.isEmpty() && page == 1 && wantHorror) {
            results = tmdbDiscover("/discover/tv", page, buildParams(0), cacheOnDisk = false)
        }
        return results
    }

    private suspend fun searchActorTvCredits(
        parsed: ParsedSearch,
        page: Int,
        personId: Int,
    ): List<TmdbGeneralResult> {
        val credits = parseJson<TmdbTvCreditsResult>(
            tmdbGet("/person/$personId/tv_credits", cacheOnDisk = false)
        ).cast.orEmpty()

        val wantHorror = SearchGenre.HORROR in parsed.genres
        val requiredGenres = LinkedHashSet<Int>()
        parsed.genres.forEach { requiredGenres.addAll(it.tvIds) }

        val excluded = buildSet {
            add(10767)
            add(10763)
            if (SearchGenre.DOCUMENTARY !in parsed.genres) add(99)
            if (SearchGenre.REALITY !in parsed.genres) add(10764)
        }
        val tvCutoff = daysAgoIso(1)

        val filtered = credits
            .distinctBy { it.id ?: it.displayTitle }
            .filter { item ->
                val g = item.genreIds.orEmpty()
                if (g.any { it in excluded }) return@filter false
                if (requiredGenres.isNotEmpty() && !requiredGenres.all { it in g }) return@filter false
                if (wantHorror && g.none { it == 10765 || it == 9648 }) return@filter false
                val airDate = item.firstAirDate
                if (!airDate.isNullOrBlank() && airDate > tvCutoff) return@filter false
                val y = item.year
                if (parsed.startYear != null && (y == null || y < parsed.startYear)) return@filter false
                if (parsed.endYear != null && (y == null || y > parsed.endYear)) return@filter false
                true
            }
            .let { list ->
                if (parsed.topMode) {
                    list.sortedWith(
                        compareByDescending<TmdbGeneralResult> { (it.voteCount ?: 0) >= 30 }
                            .thenByDescending { it.voteAverage ?: 0.0 }
                            .thenByDescending { it.popularity ?: 0.0 }
                    )
                } else {
                    list.sortedByDescending { it.popularity ?: 0.0 }
                }
            }

        val start = (page - 1) * 20
        if (start >= filtered.size) return emptyList()
        return filtered.subList(start, minOf(start + 20, filtered.size))
    }

    private suspend fun executeFilteredSearch(rawBody: String, page: Int): SearchResponseList? {
        val parsed = parseFilteredSearch(rawBody) ?: return emptyList<SearchResponse>().toNewSearchResponseList()

        if (parsed.wantAnime) {
            val formats = when {
                parsed.wantTv && !parsed.wantMovie -> listOf("TV", "ONA")
                parsed.wantMovie && !parsed.wantTv -> listOf("MOVIE")
                else -> listOf("TV", "ONA", "MOVIE")
            }
            val aniResults = safeRow {
                discoverAniListForSearch(
                    parsed = parsed,
                    page = page,
                    titleQuery = parsed.actorQuery,
                    formats = formats,
                ).mapNotNull { it.toGeneralSearchResponse() }
            }
            return aniResults.distinctBy { it.url }.toNewSearchResponseList()
        }

        val personId = parsed.actorQuery?.let { query ->
            resolvePersonId(query) ?: return emptyList<SearchResponse>().toNewSearchResponseList()
        }

        val combined = supervisorScope {
            val tasks = mutableListOf<kotlinx.coroutines.Deferred<List<SearchResponse>>>()
            if (parsed.wantMovie) {
                tasks.add(
                    async {
                        safeRow {
                            discoverMoviesForSearch(parsed, page, personId)
                                .mapNotNull { it.toGeneralSearchResponse() }
                        }
                    }
                )
            }
            if (parsed.wantTv) {
                tasks.add(
                    async {
                        safeRow {
                            val raw = if (personId != null) {
                                searchActorTvCredits(parsed, page, personId)
                            } else {
                                discoverTvForSearch(parsed, page)
                            }
                            raw.mapNotNull { it.toGeneralSearchResponse() }
                        }
                    }
                )
            }
            interleaveMany(tasks.awaitAll())
        }

        return combined
            .distinctBy { it.url }
            .toNewSearchResponseList()
    }

    private val maxRecentAniListQueries = 20
    private val recentAniListQueries = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
                return size > maxRecentAniListQueries
            }
        }
    )

    override suspend fun search(query: String, page: Int): SearchResponseList? {
        val trimmed = query.trim()
        if (trimmed.startsWith("/")) {
            val body = trimmed.drop(1).trim()
            val normalizedBody = stripAccents(body).lowercase(Locale.US)
            if (normalizedBody.isBlank() || normalizedBody in helpTriggerWords) {
                val items = if (page == 1) listOf(buildSearchHelpCard()) else emptyList()
                return items.toNewSearchResponseList()
            }
            return executeFilteredSearch(body, page)
        }

        val tmdbRaw = parseJson<TmdbGeneralPageResult>(
            tmdbGet(
                "/search/multi",
                buildMap {
                    put("query", trimmed)
                    put("page", "$page")
                }
            )
        ).results.orEmpty()

        val nonPerson = tmdbRaw.filter { it.mediaType != "person" }
        val normalizedKey = stripAccents(trimmed).lowercase(Locale.US)
        val rememberedAniQuery = if (page > 1) recentAniListQueries[normalizedKey] else null
        val firstAnimeIdx = nonPerson.indexOfFirst { it.isAnime }
        val hasTopAnime = firstAnimeIdx in 0..2 ||
            (nonPerson.isNotEmpty() && nonPerson.count { it.isAnime } * 2 >= nonPerson.size)
        val shouldQueryAniList = trimmed.length >= 2 && (
            hasTopAnime ||
                (page == 1 && nonPerson.isEmpty()) ||
                rememberedAniQuery != null
            )

        if (shouldQueryAniList) {
            val effectiveQuery = rememberedAniQuery ?: trimmed
            var matchedAniQuery = effectiveQuery
            val aniMedia = withTimeoutOrNull(4_500L) {
                safeRow {
                    val primary = aniListSearchByTitle(effectiveQuery, page)
                    if (primary.isNotEmpty() || rememberedAniQuery != null || firstAnimeIdx < 0) {
                        primary
                    } else {
                        val altQuery = nonPerson[firstAnimeIdx]
                            .let { it.originalName ?: it.originalTitle }
                            ?.trim()
                            ?.takeIf { it.isNotBlank() && !it.equals(trimmed, ignoreCase = true) }
                        if (altQuery != null) {
                            matchedAniQuery = altQuery
                            aniListSearchByTitle(altQuery, page)
                        } else {
                            emptyList()
                        }
                    }
                }
            }.orEmpty()

            val aniResponses = aniMedia.mapNotNull { it.toGeneralSearchResponse() }
            if (aniResponses.isNotEmpty()) {
                recentAniListQueries[normalizedKey] = matchedAniQuery
                val out = mutableListOf<SearchResponse>()
                if (firstAnimeIdx > 0) {
                    nonPerson.take(firstAnimeIdx)
                        .filterNot { it.isAnime }
                        .mapNotNullTo(out) { it.toGeneralSearchResponse() }
                }
                out.addAll(aniResponses)
                if (firstAnimeIdx >= 0) {
                    nonPerson.drop(firstAnimeIdx)
                        .filterNot { it.isAnime }
                        .mapNotNullTo(out) { it.toGeneralSearchResponse() }
                } else {
                    nonPerson.filterNot { it.isAnime }
                        .mapNotNullTo(out) { it.toGeneralSearchResponse() }
                }
                return out.distinctBy { it.url }.toNewSearchResponseList()
            }
        }

        return nonPerson.mapNotNull { it.toGeneralSearchResponse() }.toNewSearchResponseList()
    }

    private suspend fun loadAniList(
        id: Int,
        url: String,
        fallback: CatalogoGeneralData,
    ): LoadResponse? {
        val media = aniListMediaDetails(id) ?: return null
        val title = media.displayTitle.takeIf { it.isNotBlank() } ?: fallback.title ?: return null
        val altTitles = buildAniListAltTitles(media, title)
        val year = fallback.year ?: media.year
        val poster = media.coverImage?.extraLarge ?: media.coverImage?.large
        val backdrop = media.bannerImage ?: poster
        val score = Score.from10(media.averageScore?.div(10.0))
        val plot = cleanAniListDescription(media.description)
        val tags = media.genres
        val durationSec = media.duration?.let { it * 60 }

        if (media.isMovie) {
            val deferred = GeneralDeferredData(
                title = title,
                altTitles = altTitles.takeIf { it.isNotEmpty() },
                year = year,
                isTv = false,
                isAnime = true,
                exactEntry = true,
            ).toJson()
            return newMovieLoadResponse(title, url, TvType.Movie, dataUrl = deferred) {
                this.posterUrl = poster
                this.backgroundPosterUrl = backdrop
                this.year = year
                this.plot = plot
                this.score = score
                this.tags = tags
                this.duration = media.duration
            }
        }

        val aired = media.nextAiringEpisode?.episode?.let { (it - 1).coerceAtLeast(0) }
        val totalEpisodes = when {
            media.episodes != null && aired != null -> minOf(media.episodes, aired)
            media.episodes != null -> media.episodes
            aired != null -> aired
            else -> 0
        }
        val detectedSeason = listOfNotNull(media.title?.english, media.title?.romaji, title)
            .firstNotNullOfOrNull { detectSeasonNumber(it) }
            ?: 1
        val storedAlts = altTitles.takeIf { it.isNotEmpty() }

        val episodes = ArrayList<Episode>(totalEpisodes)
        for (epNum in 1..totalEpisodes) {
            @Suppress("DEPRECATION_ERROR")
            episodes.add(
                Episode(
                    data = GeneralDeferredData(
                        title = title,
                        altTitles = storedAlts,
                        year = year,
                        isTv = true,
                        isAnime = true,
                        season = detectedSeason,
                        episode = epNum,
                        index = epNum - 1,
                        exactEntry = true,
                    ).toJson(),
                    name = "Episodio $epNum",
                    season = detectedSeason,
                    episode = epNum,
                    runTime = durationSec,
                )
            )
        }

        return newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes = episodes) {
            this.posterUrl = poster
            this.backgroundPosterUrl = backdrop
            this.year = year
            this.plot = plot
            this.score = score
            this.tags = tags
            this.comingSoon = totalEpisodes == 0
        }
    }

    override suspend fun load(url: String): LoadResponse? {
        val data = tryParseJson<CatalogoGeneralData>(url) ?: return null
        if (data.id == HELP_CARD_ID) {
            return buildSearchHelpLoadResponse(url)
        }
        if (data.source == SOURCE_ANILIST && data.id != null) {
            return loadAniList(data.id, url, data)
        }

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
        val esAltTitles = if (!isTv && !isAnime) buildLatAmAltTitles(details, title) else emptyList()
        val spainAltTitles = if (!isTv && !isAnime) buildSpainAltTitles(details, title, esAltTitles) else emptyList()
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
                originalTitle = (details.originalTitle ?: details.originalName)?.takeIf { it.isNotBlank() },
                originalLanguage = details.originalLanguage?.takeIf { it.isNotBlank() },
                altTitles = altTitles.takeIf { it.isNotEmpty() },
                esAltTitles = esAltTitles.takeIf { it.isNotEmpty() },
                spainAltTitles = spainAltTitles.takeIf { it.isNotEmpty() },
                year = year,
                isTv = false,
                isAnime = isAnime,
                runtimeMinutes = details.runtime,
                releaseDate = details.releaseDate,
            ).toJson()
            newMovieLoadResponse(title, url, type, dataUrl = deferred) {
                this.posterUrl = poster
                this.backgroundPosterUrl = backdrop
                this.year = year
                this.plot = details.overview
                this.score = score
                this.tags = tags
                this.duration = details.runtime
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

        val cacheSeasonsInRam = validSeasons.size <= 6
        val fetched = mutableListOf<Pair<Int, List<GeneralTvEpisode>>>()
        for (chunk in validSeasons.chunked(4)) {
            val part = chunk.amap { season ->
                val seasonNumber = season.seasonNumber ?: return@amap emptyList<Pair<Int, List<GeneralTvEpisode>>>()
                val episodes = try {
                    parseJson<GeneralSeasonDetails>(
                        tmdbGet(
                            "/tv/$id/season/$seasonNumber",
                            cacheOnDisk = true,
                            cacheInRam = cacheSeasonsInRam,
                        )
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

    private suspend fun resolveOkRuMovieSources(
        okApi: MainAPI,
        deferred: GeneralDeferredData,
        allowTrailingTsExt: Boolean = false,
        strictOnly: Boolean = false,
    ): OkRuMovieResolution {
        val matches = findOkRuMovieMatches(
            okApi = okApi,
            title = deferred.title,
            originalTitle = deferred.originalTitle,
            originalLanguage = deferred.originalLanguage,
            esAltTitles = deferred.esAltTitles.orEmpty(),
            spainAltTitles = deferred.spainAltTitles.orEmpty(),
            enAltTitles = deferred.altTitles.orEmpty(),
            searchYear = deferred.year,
            runtimeMinutes = deferred.runtimeMinutes,
            allowTrailingTsExt = allowTrailingTsExt,
            strictOnly = strictOnly,
        )
        val strictSources = matches
            .filter { !it.hasTrailingTsExt && it.languageRank >= 3 }
            .mapNotNull { match ->
                val loaded = match.loaded as? MovieLoadResponse ?: return@mapNotNull null
                GeneralCrossSource(match.providerName, loaded.dataUrl)
            }
        val flexibleSources = matches
            .filter { !it.hasTrailingTsExt && it.languageRank < 3 }
            .mapNotNull { match ->
                val loaded = match.loaded as? MovieLoadResponse ?: return@mapNotNull null
                GeneralCrossSource(match.providerName, loaded.dataUrl)
            }
        val lastResortSources = matches
            .filter { it.hasTrailingTsExt }
            .mapNotNull { match ->
                val loaded = match.loaded as? MovieLoadResponse ?: return@mapNotNull null
                GeneralCrossSource(match.providerName, loaded.dataUrl)
            }
        return OkRuMovieResolution(
            strictSources = strictSources,
            flexibleSources = flexibleSources,
            lastResortSources = lastResortSources,
        )
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        if (data == HELP_DATA_TOKEN) return false

        val linksFound = AtomicBoolean(false)
        val wrappedCallback: (ExtractorLink) -> Unit = { link ->
            linksFound.set(true)
            callback(link)
        }

        suspend fun playBatch(
            sources: List<GeneralCrossSource>,
            linkCallback: (ExtractorLink) -> Unit,
        ): Pair<Int, Int> {
            val uniqueSources = sources.distinctBy { "${it.apiName}|${it.dataUrl}" }
            val allowed = uniqueSources.filter { filter.isAllowed(it.apiName) }
            allowed.amap { source ->
                getApiFromNameNull(source.apiName)?.let {
                    try {
                        withTimeoutOrNull(fallbackLoadLinksTimeoutMs) {
                            it.loadLinks(source.dataUrl, isCasting, subtitleCallback, linkCallback)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logError(e)
                    }
                }
            }
            return (uniqueSources.size - allowed.size) to uniqueSources.size
        }

        suspend fun play(sources: List<GeneralCrossSource>): Boolean {
            val (blocked, total) = playBatch(sources, wrappedCallback)
            val found = linksFound.get()
            if (!found) notifyNoSources(blocked, total)
            return found
        }

        tryParseJson<GeneralDeferredData>(data)?.let { deferred ->
            if (!deferred.isTv && !deferred.isAnime) {
                val okApi = validApis.firstOrNull { it.isOkRuProvider() }
                if (okApi != null) {
                    val recentRelease = isRecentRelease(deferred.releaseDate)
                    var totalBlocked = 0
                    var totalSources = 0

                    suspend fun bufferOkRuSources(
                        okResult: OkRuMovieResolution,
                        includeLastResort: Boolean = false,
                    ): Triple<List<BufferedOkSource>, Int, Int> {
                        val baseTagged = okResult.strictSources.map { Triple(it, true, false) } +
                            okResult.flexibleSources.map { Triple(it, false, false) }
                        val taggedOk = (
                            if (includeLastResort) {
                                baseTagged + okResult.lastResortSources.map { Triple(it, false, true) }
                            } else {
                                baseTagged
                            }
                            ).distinctBy { (src, _, _) -> "${src.apiName}|${src.dataUrl}" }
                        if (taggedOk.isEmpty()) return Triple(emptyList(), 0, 0)

                        val buffered = Collections.synchronizedList(mutableListOf<BufferedOkSource>())
                        val allowedOk = taggedOk.filter { (src, _, _) -> filter.isAllowed(src.apiName) }
                        allowedOk.amap { (src, isStrict, isLastResort) ->
                            getApiFromNameNull(src.apiName)?.let { api ->
                                val srcLinks = Collections.synchronizedList(mutableListOf<ExtractorLink>())
                                val srcSubs = Collections.synchronizedList(mutableListOf<SubtitleFile>())
                                try {
                                    withTimeoutOrNull(okRuLoadLinksTimeoutMs) {
                                        api.loadLinks(
                                            src.dataUrl,
                                            isCasting,
                                            { sub -> srcSubs.add(sub) },
                                            { link -> srcLinks.add(link) },
                                        )
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    logError(e)
                                }
                                val linksSnap = synchronized(srcLinks) { srcLinks.toList() }
                                val subsSnap = synchronized(srcSubs) { srcSubs.toList() }
                                if (linksSnap.isNotEmpty()) {
                                    buffered.add(
                                        BufferedOkSource(
                                            isStrict = isStrict,
                                            isLastResort = isLastResort,
                                            subs = subsSnap,
                                            links = linksSnap,
                                            maxQuality = linksSnap.maxOf { it.quality },
                                        )
                                    )
                                }
                            }
                        }
                        val snap = synchronized(buffered) { buffered.toList() }
                        return Triple(snap, taggedOk.size - allowedOk.size, taggedOk.size)
                    }

                    if (!recentRelease) {
                        val okResult = resolveOkRuMovieSources(okApi, deferred, allowTrailingTsExt = true)
                        val (okSnap, okBlocked, okTotal) = bufferOkRuSources(okResult)
                        totalBlocked += okBlocked
                        totalSources += okTotal

                        val strictHdSources = okSnap.filter {
                            it.isStrict && !it.isLastResort && it.maxQuality >= okRuMinSatisfactoryQuality
                        }

                        // Pasada 1 (latino confirmado, sin .ts) con 720p+: emitir y terminar en modo cascada
                        if (strictHdSources.isNotEmpty()) {
                            strictHdSources.forEach { entry ->
                                entry.subs.forEach(subtitleCallback)
                                entry.links.forEach(wrappedCallback)
                            }
                            return true
                        }

                        // Sin 720p+ confirmado en Pasada 1: consultar siempre plugins tradicionales
                        val fallbackFound = AtomicBoolean(false)
                        val fallbackCb: (ExtractorLink) -> Unit = { link ->
                            fallbackFound.set(true)
                            linksFound.set(true)
                            callback(link)
                        }
                        val fallbackSources = resolveSources(deferred)
                        if (fallbackSources.isNotEmpty()) {
                            val (b, t) = playBatch(fallbackSources, fallbackCb)
                            totalBlocked += b
                            totalSources += t
                        }

                        // Si los otros plugins fallaron, liberar OKRu limpio; si también está vacío,
                        // recién entonces extraer y probar la copia .ts de último recurso.
                        val okToEmit = if (!fallbackFound.get()) {
                            okSnap.sortedWith(
                                compareBy<BufferedOkSource> { it.isLastResort }
                                    .thenByDescending { it.isStrict }
                                    .thenByDescending { it.maxQuality }
                            )
                        } else {
                            okSnap.filter {
                                !it.isStrict && !it.isLastResort && it.maxQuality >= okRuMinSatisfactoryQuality
                            }
                        }
                        okToEmit.forEach { entry ->
                            entry.subs.forEach(subtitleCallback)
                            entry.links.forEach(wrappedCallback)
                        }
                        if (!fallbackFound.get() && okToEmit.isEmpty() && okResult.lastResortSources.isNotEmpty()) {
                            val lastResortOnly = OkRuMovieResolution(
                                strictSources = emptyList(),
                                flexibleSources = emptyList(),
                                lastResortSources = okResult.lastResortSources,
                            )
                            val (tsSnap, tsBlocked, tsTotal) = bufferOkRuSources(lastResortOnly, includeLastResort = true)
                            totalBlocked += tsBlocked
                            totalSources += tsTotal
                            tsSnap.sortedByDescending { it.maxQuality }.forEach { entry ->
                                entry.subs.forEach(subtitleCallback)
                                entry.links.forEach(wrappedCallback)
                            }
                        }
                    } else {
                        // Estrenos recientes (< 180 días): priorizar tradicionales; OKRu solo entra
                        // si los tradicionales no entregaron enlaces latinos sólidos (ej. solo subtitulado o DoodStream).
                        val primaryLinks = Collections.synchronizedList(mutableListOf<ExtractorLink>())
                        val primaryCb: (ExtractorLink) -> Unit = { link ->
                            primaryLinks.add(link)
                            wrappedCallback(link)
                        }
                        val (primaryStats, strictOkStats) = supervisorScope {
                            val okStrictJob = async {
                                val res = resolveOkRuMovieSources(
                                    okApi,
                                    deferred,
                                    allowTrailingTsExt = false,
                                    strictOnly = true,
                                )
                                bufferOkRuSources(res)
                            }
                            val primarySources = resolveSources(deferred)
                            val pStats = if (primarySources.isNotEmpty()) {
                                playBatch(primarySources, primaryCb)
                            } else {
                                0 to 0
                            }
                            val pSnap = synchronized(primaryLinks) { primaryLinks.toList() }
                            if (hasSolidPrimaryLatinoLinks(pSnap)) {
                                // Ya hay buenos enlaces latinos en los plugins de respaldo: cancelar OKRu y omitirlo
                                okStrictJob.cancel()
                                pStats to Triple(emptyList<BufferedOkSource>(), 0, 0)
                            } else {
                                pStats to okStrictJob.await()
                            }
                        }
                        totalBlocked += primaryStats.first + strictOkStats.second
                        totalSources += primaryStats.second + strictOkStats.third

                        val primaryLinksSnap = synchronized(primaryLinks) { primaryLinks.toList() }
                        val primarySolid = hasSolidPrimaryLatinoLinks(primaryLinksSnap)
                        if (!primarySolid) {
                            val strictOkSnap = strictOkStats.first
                            val strictHdRecent = strictOkSnap.filter {
                                it.isStrict && !it.isLastResort && it.maxQuality >= okRuMinSatisfactoryQuality
                            }
                            if (linksFound.get()) {
                                // Tradicionales solo dieron subtitulado/castellano/<360p/DoodStream: sumar OKRu Latino 720p+
                                strictHdRecent.forEach { entry ->
                                    entry.subs.forEach(subtitleCallback)
                                    entry.links.forEach(wrappedCallback)
                                }
                            } else if (strictOkSnap.isNotEmpty()) {
                                strictOkSnap.sortedByDescending { it.maxQuality }.forEach { entry ->
                                    entry.subs.forEach(subtitleCallback)
                                    entry.links.forEach(wrappedCallback)
                                }
                            } else {
                                // Último recurso si ni tradicionales ni Pasada 1 de OKRu entregaron enlaces
                                val okFallback = resolveOkRuMovieSources(okApi, deferred, allowTrailingTsExt = false)
                                val fallbackOkList = okFallback.strictSources + okFallback.flexibleSources
                                if (fallbackOkList.isNotEmpty()) {
                                    val (b, t) = playBatch(fallbackOkList, wrappedCallback)
                                    totalBlocked += b
                                    totalSources += t
                                }
                            }
                        }
                    }

                    val found = linksFound.get()
                    if (!found) notifyNoSources(totalBlocked, totalSources)
                    return found
                }
            }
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
        val distinctSeasons = episodes.mapNotNull { it.season }.distinct()
        val isFlatList = distinctSeasons.size <= 1

        if (season != null && episode != null) {
            episodes.firstOrNull { it.season == season && it.episode == episode }?.let { return it }
            if (seasonSpecific || season == 1) {
                episodes.firstOrNull { it.season == null && it.episode == episode }?.let { return it }
                if (seasonSpecific && isFlatList) {
                    episodes.firstOrNull { it.episode == episode }?.let { return it }
                    episodes.getOrNull(episode - 1)?.let { return it }
                }
                if (episodes.all { it.season == null && it.episode == null }) {
                    episodes.getOrNull(episode - 1)?.let { return it }
                }
            }
        }

        if (isFlatList) {
            val absEp = absolute?.plus(1)
            if (season != null && season > 1 && episode != null && absEp != null &&
                episode >= absEp && episode - absEp <= 20
            ) {
                episodes.firstOrNull { it.episode == episode }?.let { return it }
            }
            if (absEp != null) {
                episodes.firstOrNull { it.episode == absEp }?.let { return it }
            }
        }

        return absolute?.let { position ->
            episodes
                .sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
                .getOrNull(position)
        }
    }

    private suspend fun resolveSources(deferred: GeneralDeferredData): List<GeneralCrossSource> {
        val esAlts = deferred.esAltTitles.orEmpty()
        val spainAlts = deferred.spainAltTitles.orEmpty()
        val enAlts = deferred.altTitles.orEmpty()
        val combinedAlts = if (!deferred.isTv && !deferred.isAnime) {
            (esAlts.take(1) + spainAlts.take(1) + enAlts.take(1) + esAlts.drop(1) + spainAlts.drop(1) + enAlts.drop(1)).distinct()
        } else {
            enAlts
        }

        val matches = findMatches(
            title = deferred.title,
            altTitles = combinedAlts,
            matchName = filterName(deferred.title),
            searchYear = deferred.year,
            isTv = deferred.isTv,
            isAnime = deferred.isAnime,
            season = deferred.season,
            episode = deferred.episode,
            absolute = deferred.index,
            exactEntry = deferred.exactEntry,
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

    private fun putTmdbRamCache(key: String, body: String, now: Long) {
        if (body.length > maxTmdbRamBodyChars) return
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
    }

    private suspend fun tmdbGet(
        path: String,
        params: Map<String, String> = emptyMap(),
        cacheOnDisk: Boolean = params["page"].let { it == null || it == "1" },
        cacheInRam: Boolean = true,
    ): String {
        val key = "$path${params.toSortedMap()}"
        val now = System.currentTimeMillis()
        tmdbCache[key]?.let { if (now - it.timestamp < tmdbCacheMs) return it.body }
        readCacheFile(key, tmdbDiskCacheMs)?.let { body ->
            if (cacheInRam) putTmdbRamCache(key, body, now)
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
        if (cacheInRam) putTmdbRamCache(key, body, now)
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

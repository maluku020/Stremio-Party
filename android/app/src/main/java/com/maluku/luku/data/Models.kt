package com.maluku.luku.data

import org.json.JSONArray
import org.json.JSONObject

/** Eén resource uit een add-on-manifest, bijv. "stream" voor ["movie","series"] met idPrefixes ["tt"]. */
data class Resource(val name: String, val types: List<String>?, val idPrefixes: List<String>?)

/** Een filter van een catalogus, bijv. genre met opties ["Action","Comedy",...]. */
data class ExtraDef(val name: String, val options: List<String>, val required: Boolean)

/** Een catalogus die de app als rij kan tonen. */
data class CatalogDef(
    val addonName: String,
    val base: String,
    val type: String,
    val id: String,
    val name: String,
    val needsExtra: Boolean,
    val supportsSearch: Boolean,
    val extras: List<ExtraDef> = emptyList(),
) {
    val genreExtra: ExtraDef? get() = extras.firstOrNull { it.name == "genre" && it.options.isNotEmpty() }
    val supportsSkip: Boolean get() = extras.any { it.name == "skip" }

    val title: String get() = if (name.isNotBlank()) "$name · ${typeLabel(type)}" else typeLabel(type)
}

data class Addon(
    val id: String,
    val name: String,
    val transportUrl: String,
    val types: List<String>,
    val idPrefixes: List<String>?,
    val resources: List<Resource>,
    val catalogs: List<CatalogDef>,
) {
    val base: String get() = transportUrl.removeSuffix("/manifest.json").removeSuffix("/")

    fun supports(resource: String, type: String, id: String): Boolean {
        val r = resources.firstOrNull { it.name == resource } ?: return false
        val rTypes = r.types ?: types
        if (rTypes.isNotEmpty() && type !in rTypes) return false
        val prefixes = r.idPrefixes ?: idPrefixes
        if (prefixes != null && prefixes.isNotEmpty() && prefixes.none { id.startsWith(it) }) return false
        return true
    }
}

data class MetaPreview(
    val id: String,
    val type: String,
    val name: String,
    val poster: String?,
    val year: String?,
    val background: String? = null,
    val logo: String? = null,
)

data class Video(
    val id: String,
    val title: String,
    val season: Int,
    val episode: Int,
    val thumbnail: String?,
    val released: String? = null,
    val description: String? = null,
    val rating: String? = null,
) {
    val label: String get() = if (season > 0) "S${season}E$episode · $title" else title
}

/** Een ondertitel van een add-on (bijv. OpenSubtitles). */
data class SubtitleItem(val url: String, val lang: String, val addonName: String)

/**
 * Alles wat de speler moet weten over wat er speelt:
 * welke film/serie, welke aflevering, en welke afleveringen daarna komen.
 */
data class PlayInfo(
    val type: String,
    val metaId: String,
    val videoId: String,
    val name: String,
    val poster: String?,
    val label: String,
    val episodes: List<Pair<String, String>> = emptyList(), // (videoId, label) op volgorde
) {
    val next: Pair<String, String>?
        get() {
            val i = episodes.indexOfFirst { it.first == videoId }
            return if (i >= 0 && i + 1 < episodes.size) episodes[i + 1] else null
        }
}

data class Meta(
    val id: String,
    val type: String,
    val name: String,
    val poster: String?,
    val background: String?,
    val logo: String? = null,
    val description: String?,
    val year: String?,
    val runtime: String?,
    val genres: List<String>,
    val cast: List<String>,
    val imdbRating: String?,
    val videos: List<Video>,
    val country: String? = null,
    val status: String? = null,
    val director: List<String> = emptyList(),
    val writer: List<String> = emptyList(),
    val trailers: List<Pair<String, String>> = emptyList(), // (youtube-id, titel)
    val released: String? = null,
    val language: String? = null,
) {
    val seasons: List<Int> get() = videos.map { it.season }.distinct().sortedWith(compareBy({ it == 0 }, { it }))
}

data class StreamItem(
    val addonName: String,
    val name: String,
    val title: String,
    val url: String?,
    val infoHash: String?,
    val fileIdx: Int?,
    val trackers: List<String>,
    val fileName: String?,
) {
    val isTorrent: Boolean get() = url == null && infoHash != null
    val sizeText: String? get() = Regex("""💾\s*([\d.,]+\s*[KMGT]B)""").find(title)?.groupValues?.get(1)
    val sizeBytes: Long?
        get() {
            val m = Regex("""([\d.,]+)\s*([KMGT])B""").find(sizeText ?: return null) ?: return null
            val n = m.groupValues[1].replace(",", ".").toDoubleOrNull() ?: return null
            val mult = when (m.groupValues[2]) { "K" -> 1e3; "M" -> 1e6; "G" -> 1e9; else -> 1e12 }
            return (n * mult).toLong()
        }
    /** Aantal delers (Torrentio zet dit als "👤 123" in de titel). */
    val seeders: Int? get() = Regex("""👤\s*(\d+)""").find(title)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * Kwaliteit: eerst uit het label van de add-on (bijv. "Torrentio\n1080p"), anders uit de bestandsnaam.
     * Regels met 👤 (delers), 💾 (grootte) en ⚙️ (site) tellen niet mee: "💾 720 MB" of "👤 1080"
     * zette een bron anders in het verkeerde kwaliteit-tabje.
     */
    val quality: String
        get() = qualityIn(name) ?: qualityIn(
            title.lines().filterNot { "👤" in it || "💾" in it || "⚙" in it }.joinToString(" ")
        ) ?: ""

    private fun qualityIn(text: String): String? {
        val t = text.uppercase()
        return when {
            Regex("""(?<![0-9A-Z])(2160[PI]?|4K|UHD)(?![0-9A-Z])""").containsMatchIn(t) -> "4K"
            Regex("""(?<![0-9])1080[PI]?(?![0-9])""").containsMatchIn(t) -> "1080p"
            Regex("""(?<![0-9])720[PI]?(?![0-9])""").containsMatchIn(t) -> "720p"
            Regex("""(?<![0-9])(480|576)[PI]?(?![0-9])""").containsMatchIn(t) -> "480p"
            else -> null
        }
    }
}

fun typeLabel(type: String) = when (type) {
    "movie" -> "Films"
    "series" -> "Series"
    "channel" -> "Kanalen"
    "tv" -> "TV"
    else -> type.replaceFirstChar { it.uppercase() }
}

/**
 * De dag waarop iets uitkomt, op de klok van dit apparaat. Staat er alleen een dag (of 00:00 UTC), dan is het gewoon die dag:
 * anders stond een film in Amerika een dag te vroeg, en zei de kalender soms een andere dag dan de infopagina.
 */
fun dagVan(iso: String?): java.time.LocalDate? {
    if (iso == null || iso.length < 10) return null
    return runCatching {
        val dag = java.time.LocalDate.parse(iso.take(10))
        val tijd = iso.drop(11).take(5)
        if (tijd.length < 5 || tijd == "00:00") dag
        else java.time.LocalDateTime.of(dag, java.time.LocalTime.parse(tijd)).atOffset(java.time.ZoneOffset.UTC)
            .atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDate()
    }.getOrNull()
}

// ---------- JSON-hulpjes ----------

fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { i -> opt(i)?.let(::kaal) }
}

fun JSONObject.str(key: String): String? =
    opt(key)?.let(::kaal)

/** Alleen echte tekst of een getal. Android maakt van een leeg veld (null) anders de tekst "null", en dat kwam in beeld. */
private fun kaal(v: Any): String? =
    if (v === JSONObject.NULL || v is JSONObject || v is JSONArray) null else v.toString().takeIf { it.isNotBlank() }

fun parseManifest(transportUrl: String, m: JSONObject): Addon {
    val types = m.optJSONArray("types").strings()
    val idPrefixes = if (m.has("idPrefixes")) m.optJSONArray("idPrefixes").strings() else null
    val resources = mutableListOf<Resource>()
    m.optJSONArray("resources")?.let { arr ->
        for (i in 0 until arr.length()) {
            val r = arr.get(i)
            if (r is String) resources += Resource(r, null, null)
            else if (r is JSONObject) resources += Resource(
                r.str("name").orEmpty(),
                if (r.has("types")) r.optJSONArray("types").strings() else null,
                if (r.has("idPrefixes")) r.optJSONArray("idPrefixes").strings() else null,
            )
        }
    }
    val name = m.str("name") ?: "Add-on"
    val base = transportUrl.removeSuffix("/manifest.json").removeSuffix("/")
    val catalogs = mutableListOf<CatalogDef>()
    m.optJSONArray("catalogs")?.let { arr ->
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val requiredNames = c.optJSONArray("extraRequired").strings().toMutableSet()
            var search = c.optJSONArray("extraSupported").strings().contains("search")
            val extras = mutableListOf<ExtraDef>()
            c.optJSONArray("extra")?.let { ex ->
                for (j in 0 until ex.length()) {
                    val e = ex.optJSONObject(j) ?: continue
                    val en = e.str("name").orEmpty()
                    if (en == "search") search = true
                    if (e.optBoolean("isRequired", false)) requiredNames += en
                    extras += ExtraDef(en, e.optJSONArray("options").strings(), e.optBoolean("isRequired", false))
                }
            }
            for (en in c.optJSONArray("extraSupported").strings()) {
                if (extras.none { it.name == en }) extras += ExtraDef(en, emptyList(), en in requiredNames)
            }
            val needsExtra = requiredNames.isNotEmpty()
            catalogs += CatalogDef(
                addonName = name,
                base = base,
                type = c.str("type").orEmpty(),
                id = c.str("id").orEmpty(),
                name = c.str("name") ?: "",
                needsExtra = needsExtra,
                supportsSearch = search,
                extras = extras,
            )
        }
    }
    return Addon(m.str("id").orEmpty(), name, transportUrl, types, idPrefixes, resources, catalogs)
}

fun parsePreview(o: JSONObject): MetaPreview? {
    val id = o.str("id") ?: o.str("imdb_id") ?: return null
    return MetaPreview(
        id = id,
        type = o.str("type") ?: "movie",
        name = o.str("name") ?: "?",
        poster = o.str("poster"),
        year = o.str("releaseInfo") ?: o.str("year"),
        background = o.str("background"),
        logo = o.str("logo"),
    )
}

fun parseMeta(o: JSONObject): Meta {
    val videos = mutableListOf<Video>()
    o.optJSONArray("videos")?.let { arr ->
        for (i in 0 until arr.length()) {
            val v = arr.optJSONObject(i) ?: continue
            val id = v.str("id") ?: continue
            videos += Video(
                id = id,
                title = v.str("title") ?: v.str("name") ?: "Aflevering ${v.optInt("episode")}",
                season = v.optInt("season", 0),
                episode = v.optInt("episode", v.optInt("number", 0)),
                thumbnail = v.str("thumbnail"),
                released = v.str("released") ?: v.str("firstAired"),
                description = v.str("overview") ?: v.str("description"),
                rating = v.str("rating"),
            )
        }
    }
    return Meta(
        id = o.str("id").orEmpty(),
        type = o.str("type") ?: "movie",
        name = o.str("name") ?: "?",
        poster = o.str("poster"),
        background = o.str("background"),
        logo = o.str("logo"),
        description = o.str("description"),
        year = o.str("releaseInfo") ?: o.str("year"),
        runtime = o.str("runtime"),
        genres = o.optJSONArray("genres").strings().ifEmpty { o.optJSONArray("genre").strings() },
        cast = o.optJSONArray("cast").strings(),
        imdbRating = o.str("imdbRating"),
        videos = videos.sortedWith(compareBy({ it.season }, { it.episode })),
        country = o.str("country"),
        status = o.str("status"),
        director = o.optJSONArray("director").strings(),
        writer = o.optJSONArray("writer").strings(),
        trailers = trailersOf(o),
        released = o.str("released"),
        language = o.str("language"),
    )
}

private fun trailersOf(o: JSONObject): List<Pair<String, String>> {
    val out = mutableListOf<Pair<String, String>>()
    o.optJSONArray("trailerStreams")?.let { arr ->
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val yt = t.str("ytId") ?: continue
            out += yt to (t.str("title") ?: "Trailer")
        }
    }
    if (out.isEmpty()) o.optJSONArray("trailers")?.let { arr ->
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val yt = t.str("source") ?: continue
            out += yt to (t.str("type") ?: "Trailer")
        }
    }
    return out.distinctBy { it.first }
}

/** Plaatje van een aflevering of film (liggend, 16:9), van de Stremio-plaatjesserver. */
fun stillFor(type: String, metaId: String, videoId: String?): String? {
    if (!metaId.startsWith("tt")) return null
    val parts = videoId?.split(":")
    return if (type == "series" && parts != null && parts.size >= 3) {
        "https://episodes.metahub.space/${parts[0]}/${parts[1]}/${parts[2]}/w780.jpg"
    } else {
        "https://images.metahub.space/background/medium/$metaId/img"
    }
}

fun parseStream(addonName: String, o: JSONObject): StreamItem? {
    val url = o.str("url")
    val hash = o.str("infoHash")
    if (url == null && hash == null) return null
    val trackers = o.optJSONArray("sources").strings()
        .filter { it.startsWith("tracker:") }
        .map { it.removePrefix("tracker:") }
    val hints = o.optJSONObject("behaviorHints")
    return StreamItem(
        addonName = addonName,
        name = (o.str("name") ?: addonName).replace("\n", " "),
        title = (o.str("title") ?: o.str("description") ?: "").trim(),
        url = url,
        infoHash = hash?.lowercase(),
        fileIdx = if (o.has("fileIdx") && !o.isNull("fileIdx")) o.optInt("fileIdx") else null,
        trackers = trackers,
        fileName = hints?.str("filename"),
    )
}

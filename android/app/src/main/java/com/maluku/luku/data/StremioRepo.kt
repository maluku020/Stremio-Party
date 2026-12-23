package com.maluku.luku.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/**
 * Praat met het Stremio-account (api.strem.io) en met de add-ons zelf.
 * Het add-on-protocol van Stremio is openbaar: elke add-on is gewoon een webadres met JSON.
 */
class StremioRepo(private val prefs: Prefs) {

    companion object {
        // (De testrobot zet hier zijn nep-adressen in.)
        @Volatile var API = "https://api.strem.io/api"
        @Volatile var CINEMETA = "https://v3-cinemeta.strem.io/manifest.json"
    }

    @Volatile
    var addons: List<Addon> = emptyList()
        private set

    /** Vraag aan een add-on: mislukt of te traag = null, en het komt in het foutenboekje. */
    private suspend fun <T> vraag(wat: String, ms: Long, block: suspend () -> T): T? = try {
        withTimeout(ms) { block() }
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive() // zelf weggegaan van het scherm: geen fout
        ErrorLog.add(wat, e)
        null
    }

    // ---------- Account ----------

    suspend fun login(email: String, password: String) {
        val body = JSONObject()
            .put("type", "Login")
            .put("email", email)
            .put("password", password)
            .put("facebook", false)
        val res = Net.postJson("$API/login", body)
        res.optJSONObject("error")?.let { throw IOException((it.str("message") ?: "Inloggen mislukt")) }
        val key = res.optJSONObject("result")?.str("authKey")
            ?: throw IOException("Inloggen mislukt (geen sleutel ontvangen)")
        prefs.authKey = key
        prefs.email = email
        prefs.guest = false
    }

    fun useGuest() {
        prefs.guest = true
        prefs.authKey = null
    }

    // ---------- Add-ons ----------

    /** Laadt eerst snel uit de cache; [refresh] haalt de nieuwste lijst op. */
    fun loadCached() {
        val cached = prefs.addonCache ?: return
        runCatching { addons = parseCollection(JSONArray(cached)) }
    }

    suspend fun refreshAddons() {
        val list = JSONArray()
        val key = prefs.authKey
        if (key != null) {
            val body = JSONObject()
                .put("type", "AddonCollectionGet")
                .put("authKey", key)
                .put("update", true)
            val res = Net.postJson("$API/addonCollectionGet", body)
            res.optJSONObject("error")?.let { throw IOException((it.str("message") ?: "Add-ons ophalen mislukt")) }
            val arr = res.optJSONObject("result")?.optJSONArray("addons") ?: JSONArray()
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { list.put(it) }
        } else {
            // Zonder account: Cinemeta (catalogus + info)
            list.put(JSONObject().put("transportUrl", CINEMETA).put("manifest", Net.getJson(CINEMETA)))
        }
        // Zelf toegevoegde add-ons. Even geen antwoord? Dan de vorige versie houden
        // (anders was bijv. Torrentio weg, en dus alle bronnen, tot de volgende keer vernieuwen).
        val before = runCatching { JSONArray(prefs.addonCache ?: "[]") }.getOrDefault(JSONArray())
        for (url in prefs.extraAddons) {
            if ((0 until list.length()).any { list.getJSONObject(it).str("transportUrl") == url }) continue
            val fresh = vraag("Eigen add-on ophalen", 10_000) { Net.getJson(url) }
            if (fresh != null) list.put(JSONObject().put("transportUrl", url).put("manifest", fresh))
            else (0 until before.length()).mapNotNull { before.optJSONObject(it) }
                .firstOrNull { it.str("transportUrl").orEmpty() == url }?.let { list.put(it) }
        }
        prefs.addonCache = list.toString()
        addons = parseCollection(list)
    }

    private fun parseCollection(arr: JSONArray): List<Addon> {
        val out = mutableListOf<Addon>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.str("transportUrl") ?: continue
            val m = o.optJSONObject("manifest") ?: continue
            runCatching { out += parseManifest(url, m) }
        }
        return out
    }

    suspend fun addAddon(url: String) {
        val typed = url.trim().replace("stremio://", "https://")
        val clean = if ("://" in typed) typed else "https://$typed"
        if (!Regex("""https?://[^/\s]+\S*""", RegexOption.IGNORE_CASE).matches(clean) || typed.isEmpty()) throw IOException("dit is geen goede link")
        val full = if (clean.endsWith("manifest.json")) clean else clean.trimEnd('/') + "/manifest.json"
        val m = Net.getJson(full) // controleren of hij bestaat, en of het echt een add-on is
        if (m.optJSONArray("resources") == null && m.optJSONArray("catalogs") == null) throw IOException("dit is geen add-on")
        prefs.extraAddons = (prefs.extraAddons + full).distinct()
        refreshAddons()
    }

    fun removeExtraAddon(url: String) {
        prefs.extraAddons = prefs.extraAddons - url
    }

    // ---------- Catalogi ----------

    fun homeCatalogs(): List<CatalogDef> =
        addons.flatMap { it.catalogs }
            .filter { !it.needsExtra && it.type in listOf("movie", "series") }
            .take(12)

    fun searchCatalogs(): List<CatalogDef> =
        addons.flatMap { it.catalogs }.filter { it.supportsSearch && it.type in listOf("movie", "series") }

    /** Catalogi voor Ontdekken: ook die een filter nodig hebben, als er keuzes voor zijn. */
    fun discoverCatalogs(type: String): List<CatalogDef> =
        addons.flatMap { it.catalogs }.filter { c ->
            c.type == type && c.extras.filter { it.required }.all { it.name != "search" && it.options.isNotEmpty() }
        }

    suspend fun catalog(
        c: CatalogDef,
        search: String? = null,
        filters: Map<String, String> = emptyMap(),
        skip: Int = 0,
    ): List<MetaPreview> {
        val parts = mutableListOf<String>()
        if (search != null) parts += "search=" + enc(search)
        // Verplichte filters zonder keuze: eerste optie
        val all = filters.toMutableMap()
        for (e in c.extras) if (e.required && e.name !in all && e.name != "search" && e.options.isNotEmpty()) all[e.name] = e.options.first()
        for ((k, v) in all) parts += k + "=" + enc(v)
        if (skip > 0) parts += "skip=$skip"
        val extra = if (parts.isEmpty()) "" else "/" + parts.joinToString("&")
        val url = "${c.base}/catalog/${c.type}/${c.id}$extra.json"
        // Zoekresultaten niet onthouden, gewone catalogi wel even (sneller Home)
        val json = if (search != null) Net.getJson(url) else Net.getJsonCached(url)
        val arr = json.optJSONArray("metas") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::parsePreview) }
    }

    /** Zoeken bij alle add-ons; elke add-on geeft zijn resultaten door zodra hij antwoordt (niet wachten op de traagste). */
    suspend fun searchProgressive(query: String, onChunk: (List<MetaPreview>) -> Unit) = coroutineScope {
        searchCatalogs().map { c ->
            async {
                val r = vraag("Zoeken bij ${c.addonName}", 15_000) { catalog(c, query) } ?: emptyList()
                if (r.isNotEmpty()) onChunk(r)
            }
        }.awaitAll()
        Unit
    }

    suspend fun search(query: String): List<MetaPreview> = coroutineScope {
        searchCatalogs().map { c ->
            async { withTimeoutOrNull(15_000) { runCatching { catalog(c, query) }.getOrNull() } ?: emptyList() }
        }.awaitAll().flatten().distinctBy { it.id }
    }

    // ---------- Info en bronnen ----------

    /** Info in het geheugen, met tijdstip. Max 6 uur oud: anders zag je nieuwe afleveringen pas na herstarten
     *  (op de Chromecast draait de app soms dagen achter elkaar). */
    private val metaCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Meta>>()
    private val metaMaxAge = 6 * 3_600_000L

    /** Info uit het geheugen, als die er al is (voor snel tonen, ook als hij wat ouder is). */
    fun cachedMeta(type: String, id: String): Meta? = metaCache["$type/$id"]?.second

    suspend fun meta(type: String, id: String): Meta {
        metaCache["$type/$id"]?.let { (t, m) -> if (System.currentTimeMillis() - t < metaMaxAge) return m }
        return loadMeta(type, id).also {
            // Niet eindeloos laten groeien (Chromecast draait soms dagen, met weinig geheugen):
            // te oude eruit, en anders de oudste helft
            if (metaCache.size > 300) {
                val nowT = System.currentTimeMillis()
                metaCache.entries.removeIf { e -> nowT - e.value.first > metaMaxAge }
                if (metaCache.size > 300) metaCache.entries.sortedBy { e -> e.value.first }.take(150).forEach { e -> metaCache.remove(e.key) }
            }
            // Een half antwoord (zonder naam of jaar) maar 10 minuten onthouden: anders bleef het uren kapot, ook als de add-on het weer deed
            val half = it.name == "?" || it.year == null
            metaCache["$type/$id"] = (System.currentTimeMillis() - if (half) metaMaxAge - 600_000L else 0L) to it
        }
    }

    /** Altijd opnieuw vragen, niet uit het geheugen (voor Test alles). */
    suspend fun metaNieuw(type: String, id: String): Meta = loadMeta(type, id)

    private suspend fun loadMeta(type: String, id: String): Meta {
        val candidates = addons.filter { it.supports("meta", type, id) }
            .ifEmpty { listOf(parseManifest(CINEMETA, JSONObject().put("name", "Cinemeta").put("types", JSONArray().put(type)).put("resources", JSONArray().put("meta")))) }
        var last: Exception? = null
        for (a in candidates) {
            try {
                val json = Net.getJson("${a.base}/meta/$type/${id}.json")
                val m = json.optJSONObject("meta") ?: continue
                return parseMeta(m).let { if (it.id.isBlank()) it.copy(id = id) else it } // zonder nummer raakte je plek in de film kwijt
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("Geen informatie gevonden")
    }

    /** Vraagt alle add-ons met "stream" om bronnen, tegelijk, en voegt alles samen. */
    suspend fun streams(type: String, id: String): List<StreamItem> = coroutineScope {
        addons.filter { it.supports("stream", type, id) }.map { a ->
            async {
                vraag("Bronnen van ${a.name}", 25_000) {
                    val json = Net.getJson("${a.base}/stream/$type/${id}.json")
                    val arr = json.optJSONArray("streams") ?: JSONArray()
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { o -> parseStream(a.name, o) } }
                } ?: emptyList()
            }
        }.awaitAll().flatten()
    }

    /**
     * Zoals [streams], maar geeft de bronnen van elke add-on door zodra die antwoordt
     * (zoals Stremio), in plaats van te wachten op de traagste.
     */
    suspend fun streamsProgressive(type: String, id: String, onChunk: (List<StreamItem>) -> Unit) = coroutineScope {
        addons.filter { it.supports("stream", type, id) }.forEach { a ->
            launch {
                val list = vraag("Bronnen van ${a.name}", 25_000) {
                    val json = Net.getJson("${a.base}/stream/$type/${id}.json")
                    val arr = json.optJSONArray("streams") ?: JSONArray()
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { o -> parseStream(a.name, o) } }
                }
                if (!list.isNullOrEmpty()) onChunk(list)
            }
        }
    }

    /** Ondertitels van alle add-ons die "subtitles" aanbieden (bijv. OpenSubtitles). Nederlands eerst. */
    suspend fun subtitles(type: String, id: String): List<SubtitleItem> = coroutineScope {
        addons.filter { it.supports("subtitles", type, id) }.map { a ->
            async {
                vraag("Ondertitels van ${a.name}", 8_000) {
                    run {
                        val json = Net.getJson("${a.base}/subtitles/$type/${id}.json")
                        val arr = json.optJSONArray("subtitles") ?: JSONArray()
                        (0 until arr.length()).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            val url = o.str("url") ?: return@mapNotNull null
                            SubtitleItem(url, normLang((o.str("lang") ?: "und")), a.name)
                        }
                    }
                } ?: emptyList()
            }
        }.awaitAll().flatten()
            .let { list -> list.filter { it.lang == "nl" }.take(3) + list.filter { it.lang == "en" }.take(2) + list.filter { it.lang == "es" }.take(2) }
    }

    val authKey: String? get() = prefs.authKey

    private fun normLang(l: String): String = when (l.lowercase()) {
        "dut", "nld", "nl", "dutch", "nederlands" -> "nl"
        "eng", "en", "english" -> "en"
        "spa", "es", "spanish", "español", "espanol", "spn", "ea" -> "es"
        else -> l.lowercase()
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}

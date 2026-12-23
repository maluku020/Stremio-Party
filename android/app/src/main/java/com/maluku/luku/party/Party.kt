package com.maluku.luku.party

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.maluku.luku.data.Net
import com.maluku.luku.data.PlayInfo
import com.maluku.luku.data.StreamItem
import com.maluku.luku.data.strings
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class PartyMember(val id: String, val name: String, val host: Boolean)

/** Een gedeelde plek in de app (wat iedereen in de party ziet). */
sealed class PartyPlace {
    data class Detail(val type: String, val id: String) : PartyPlace()
    data class Streams(val info: PlayInfo) : PartyPlace()
    data class Player(val stream: StreamItem, val info: PlayInfo, val race: List<StreamItem>) : PartyPlace()

    /** Kort kenmerk: dezelfde plek = hetzelfde kenmerk (om dubbel sturen te voorkomen). */
    val key: String
        get() = when (this) {
            is Detail -> "d|$type|$id"
            is Streams -> "s|${info.videoId}"
            is Player -> "p|${info.videoId}"
        }
}

/**
 * Samen kijken: verbinding met de party-server (dezelfde als de pc-versie).
 * Iedereen kan bladeren, kiezen, pauzeren en spoelen; dat gebeurt dan bij iedereen.
 */
class Party {
    var serverUrl = "wss://party-server-cvcz.onrender.com"

    var code by mutableStateOf<String?>(null); private set
    var connected by mutableStateOf(false); private set
    var connecting by mutableStateOf(false); private set
    var myId by mutableStateOf<String?>(null); private set
    var hostOnly by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)
    var notice by mutableStateOf<String?>(null)
    val members = mutableStateListOf<PartyMember>()
    val chat = mutableStateListOf<String>()

    val active: Boolean get() = code != null
    val amHost: Boolean get() = members.any { it.id == myId && it.host }
    val canControl: Boolean get() = !hostOnly || amHost

    /** Afspeelstatus van de groep (tijd in seconden). */
    var playback: JSONObject? = null; private set

    /** Wordt gezet door het scherm dat de navigatie regelt. */
    var onPlace: ((PartyPlace) -> Unit)? = null
    /** Wordt gezet door de speler. */
    var onPlayback: ((paused: Boolean, time: Double, action: String, by: String?) -> Unit)? = null

    var lastPlaceKey: String? = null
    /** Laatste plek van de party als tekst: nodig om de party opnieuw te maken als de server herstart is. */
    private var lastPath: String? = null
    private var rejoining = false      // bezig met terugkomen in dezelfde party na een storing
    private var rejoinTries = 0
    private var restoring = false      // wij maken de verdwenen party opnieuw
    private var restoreHostOnly = false
    /** Eigen chatberichten die nog terug moeten komen van de server (die stuurt ze naar iedereen, ook naar onszelf). */
    private val ownChats = mutableListOf<String>()

    private val main = Handler(Looper.getMainLooper())
    private val client = Net.client.newBuilder().pingInterval(20, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build()
    private var ws: WebSocket? = null
    private var wantRoom = false
    private var name = "Gast"
    private var retry = 0
    private val queue = mutableListOf<JSONObject>()

    /** Vaste "naamkaart" van deze app (zolang hij draait): bij opnieuw verbinden herkent de server ons. */
    private val clientId: String = java.util.UUID.randomUUID().toString()

    /** Even aankloppen: de gratis server valt na 15 min in slaap en heeft ±30 s nodig om wakker te worden. */
    fun wake() {
        val url = serverUrl.replaceFirst("wss://", "https://").replaceFirst("ws://", "http://")
        runCatching {
            Net.client.newCall(Request.Builder().url(url).build()).enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {}
                override fun onResponse(call: okhttp3.Call, response: Response) { response.close() }
            })
        }
    }

    /** Voor "Test alles": hoe lang duurt het tot de party-server antwoord geeft (ms)? */
    suspend fun ping(): Long {
        val t0 = System.currentTimeMillis()
        val klaar = kotlinx.coroutines.CompletableDeferred<Unit>()
        val w = client.newWebSocket(Request.Builder().url(serverUrl).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(JSONObject().put("type", "ping").put("t", t0).toString()) }
            override fun onMessage(webSocket: WebSocket, text: String) { if ("pong" in text) klaar.complete(Unit) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { klaar.completeExceptionally(t) }
        })
        try { klaar.await() } finally { runCatching { w.close(1000, "klaar") } }
        return System.currentTimeMillis() - t0
    }

    fun create(myName: String, ownCode: String = "") {
        name = myName.ifBlank { "Gast" }
        wantRoom = true
        error = null
        val msg = JSONObject().put("type", "create").put("name", name).put("cid", clientId)
        val own = ownCode.uppercase().filter { it.isLetterOrDigit() }
        if (own.isNotEmpty()) msg.put("code", own)
        send(msg)
    }

    fun join(joinCode: String, myName: String) {
        name = myName.ifBlank { "Gast" }
        wantRoom = true
        error = null
        code = null
        // Streepje en "MLK" mogen weg: "b4qd", "mlkb4qd" en "MLK-B4QD" werken allemaal
        val raw = joinCode.uppercase().filter { it.isLetterOrDigit() }
        // Niet zelf "MLK" eraf halen: de server probeert beide. Anders kon je niet meedoen met een eigen code
        // die toevallig met MLK begint (bijv. "MLKFAMS" werd "FAMS").
        pendingCode = raw
        send(JSONObject().put("type", "join").put("code", pendingCode).put("name", name).put("cid", clientId))
    }

    private var pendingCode: String? = null

    fun leave() {
        wantRoom = false
        queue.clear() // niets van deze party meer naar een volgende party sturen
        runCatching { ws?.send(JSONObject().put("type", "leave").toString()) }
        code = null
        members.clear()
        playback = null
        lastPlaceKey = null
        forget()
        chat.clear() // de chat hoort bij deze party, niet bij de volgende
        runCatching { ws?.close(1000, "bye") }
        ws = null
        connected = false
    }

    private fun forget() {
        lastPath = null
        rejoining = false
        rejoinTries = 0
        restoring = false
        ownChats.clear()
    }

    fun changeHostOnly(v: Boolean) = send(JSONObject().put("type", "hostOnly").put("value", v))

    /** Host: iemand uit de party zetten. [ban] = nooit meer terug in deze party; anders mag hij later terugkomen. */
    fun kick(memberId: String, ban: Boolean) = send(JSONObject().put("type", "kick").put("id", memberId).put("ban", ban))

    fun sendChat(text: String) {
        if (text.isBlank()) return
        // Niet zelf al in de lijst zetten: de server stuurt hem ook naar onszelf terug (stond er eerst dubbel in)
        val t = text.trim().take(300)
        ownChats.add(t)
        while (ownChats.size > 20) ownChats.removeAt(0)
        send(JSONObject().put("type", "chat").put("text", t))
    }

    /** Eigen navigatie doorgeven. */
    fun sendPlace(p: PartyPlace) {
        if (!active || !canControl) return
        if (p.key == lastPlaceKey) return
        lastPlaceKey = p.key
        playback = null
        val path = encode(p)
        lastPath = path
        send(JSONObject().put("type", "nav").put("path", path))
    }

    fun sendPlayback(paused: Boolean, timeSec: Double, action: String) {
        if (!active) return
        playback = JSONObject().put("paused", paused).put("time", timeSec).put("updatedAt", System.currentTimeMillis())
        send(JSONObject().put("type", "playback").put("paused", paused).put("time", timeSec).put("action", action))
    }

    /** Verwachte tijd van de groep nu (seconden), of null. */
    fun groupTime(): Pair<Boolean, Double>? {
        val pb = playback ?: return null
        val paused = pb.optBoolean("paused", true)
        var t = pb.optDouble("time", Double.NaN)
        if (t.isNaN()) return null
        if (!paused) t += (System.currentTimeMillis() - pb.optLong("updatedAt", System.currentTimeMillis())) / 1000.0
        return paused to t
    }

    // ---------------- verbinding ----------------

    private fun send(msg: JSONObject) {
        val w = ws
        // Verbinding is terug maar we zitten nog niet weer in de party? Dan bewaren: de server zou het weggooien
        if (w != null && connected && !rejoining) {
            w.send(msg.toString())
        } else {
            // Tijd-berichten (pauze/spoelen/sync) niet bewaren: na herverbinden zijn ze oud en
            // trokken ze iedereen terug naar een eerdere plek. Het volgende verse bericht regelt het.
            val type = msg.optString("type")
            // Van bladeren alleen de laatste plek bewaren (anders kregen de anderen na herverbinden alle tussenstappen)
            if (type == "nav" || type == "stateRequest") queue.removeAll { it.optString("type") == type }
            // Een paar keer op de knop getikt terwijl de server wakker wordt: alleen de laatste telt
            // (anders maakte hij de party 2x en kreeg je "code is al in gebruik")
            if (type == "create" || type == "join") queue.removeAll { it.optString("type") == "create" || it.optString("type") == "join" }
            if (type != "playback" && queue.size < 30) queue.add(msg)
            connect()
        }
    }

    private fun connect() {
        if (ws != null && (connected || connecting)) return
        connecting = true
        val req = Request.Builder().url(serverUrl).build()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = main.post {
                if (ws !== webSocket) return@post
                connected = true
                connecting = false
                retry = 0
                // Na herverbinden: terug in dezelfde party
                val c = code
                if (wantRoom && c != null) { rejoining = true; sendRejoin() } // wat bewaard is gaat pas mee als we weer binnen zijn
                else flushQueue()
            }.let { }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
                main.post { if (ws === webSocket) handle(msg) }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = main.post { dropped(webSocket) }.let { }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = main.post {
                if (ws === webSocket && wantRoom) com.maluku.luku.data.ErrorLog.add("Party-verbinding", t)
                if (ws === webSocket && !connected && retry == 0 && wantRoom) {
                    notice = "Verbinden met de party-server… (kan bij de eerste keer ±30 s duren)"
                }
                dropped(webSocket)
            }.let { }
        })
    }

    private fun flushQueue() {
        val q = queue.toList()
        queue.clear()
        q.forEach { ws?.send(it.toString()) }
    }

    private fun sendRejoin() {
        val c = code ?: return
        ws?.send(JSONObject().put("type", "join").put("code", c).put("name", name).put("cid", clientId).toString())
    }

    /**
     * Terugkomen in de party lukte niet. Is de server herstart, dan kent hij de party niet meer: de host maakt hem
     * opnieuw met dezelfde code, de anderen proberen het even later weer. Eerst bleef iedereen in een "spookparty"
     * zitten: de code stond nog op het scherm, maar er kwam niets meer aan.
     */
    private fun rejoinFailed(text: String) {
        val c = code ?: return
        val gone = text.startsWith("Party niet gevonden")
        val taken = text.startsWith("Deze code is al in gebruik") // een ander was net iets eerder met opnieuw maken
        val wait = text.startsWith("Even ")
        if ((!gone && !taken && !wait) || ++rejoinTries > 8) {
            leave()
            error = text
            notice = text
            return
        }
        restoring = false
        if (gone && (amHost || rejoinTries >= 3)) {
            restoring = true
            restoreHostOnly = hostOnly && amHost // alleen als wij zelf de host waren
            ws?.send(JSONObject().put("type", "create").put("name", name).put("cid", clientId).put("code", c).toString())
            return
        }
        main.postDelayed({ if (wantRoom && connected && rejoining) sendRejoin() }, if (wait) 15_000L else 5_000L)
    }

    private fun dropped(w: WebSocket) {
        if (ws !== w) return
        ws = null
        connected = false
        connecting = false
        if (wantRoom) {
            val delay = minOf(10_000L, 500L shl minOf(retry++, 5))
            main.postDelayed({ if (wantRoom && ws == null) connect() }, delay)
        }
    }

    private fun handle(msg: JSONObject) {
        when (msg.optString("type")) {
            "joined" -> {
                myId = msg.optString("you")
                val st = msg.optJSONObject("state") ?: return
                code = st.optString("code")
                pendingCode = null
                val restored = restoring
                rejoining = false
                rejoinTries = 0
                restoring = false
                applyMembers(st.optJSONArray("members"), st.optBoolean("hostOnly"))
                playback = st.optJSONObject("playback")?.also { it.put("updatedAt", System.currentTimeMillis()) }
                val path = st.optString("path", "")
                if (path.isNotBlank() && path != "null") {
                    lastPath = path
                    decode(path)?.let { p -> lastPlaceKey = p.key; onPlace?.invoke(p) }
                } else if (restored) {
                    // Party opnieuw gemaakt: de server weer vertellen waar we waren
                    lastPath?.let { send(JSONObject().put("type", "nav").put("path", it)) }
                    if (restoreHostOnly) changeHostOnly(true)
                }
                flushQueue()
            }
            "members" -> applyMembers(msg.optJSONArray("members"), msg.optBoolean("hostOnly"))
            "notice" -> notice = msg.optString("text")
            "error" -> {
                val text = msg.optString("text")
                com.maluku.luku.data.ErrorLog.add("Party", text)
                if (rejoining && code != null) { rejoinFailed(text); return }
                error = text
                if (code == null) {
                    wantRoom = false
                    queue.clear()
                    // Verbinding sluiten: de volgende poging maakt een verse verbinding (handig na een server-update)
                    val w = ws
                    ws = null
                    connected = false
                    connecting = false
                    runCatching { w?.close(1000, "retry") }
                }
            }
            // Weg uit de party (zelf, of door de host verwijderd): niet automatisch opnieuw meedoen
            "left" -> { wantRoom = false; code = null; members.clear(); playback = null; lastPlaceKey = null; forget(); chat.clear(); error?.let { notice = it } }
            "nav" -> {
                val p = decode(msg.optString("path")) ?: return
                playback = null
                lastPlaceKey = p.key
                lastPath = msg.optString("path")
                notice = "${msg.optString("by", "Iemand")} koos: " + label(p)
                onPlace?.invoke(p)
            }
            "playback" -> {
                playback = JSONObject().put("paused", msg.optBoolean("paused")).put("time", msg.optDouble("time"))
                    .put("updatedAt", System.currentTimeMillis())
                val by = msg.optString("by").takeIf { it.isNotBlank() && it != "null" }
                onPlayback?.invoke(msg.optBoolean("paused"), msg.optDouble("time"), msg.optString("action", "sync"), by)
            }
            "state" -> {
                val st = msg.optJSONObject("state") ?: return
                playback = st.optJSONObject("playback")?.also { it.put("updatedAt", System.currentTimeMillis()) }
                playback?.let { onPlayback?.invoke(it.optBoolean("paused"), it.optDouble("time"), "join", null) }
            }
            "chat" -> {
                val mine = msg.optString("by") == name.trim().take(24) && ownChats.remove(msg.optString("text"))
                chat.add((if (mine) "Jij" else msg.optString("by").take(24)) + ": " + msg.optString("text").take(300))
                while (chat.size > 200) chat.removeAt(0) // niet eindeloos bewaren
                if (!mine) notice = "💬 ${msg.optString("by")}: ${msg.optString("text")}"
            }
        }
    }

    fun requestState() = send(JSONObject().put("type", "stateRequest"))

    private fun applyMembers(arr: JSONArray?, ho: Boolean) {
        hostOnly = ho
        members.clear()
        if (arr != null) for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            members.add(PartyMember(o.optString("id"), o.optString("name"), o.optBoolean("host")))
        }
    }

    private fun label(p: PartyPlace) = when (p) {
        is PartyPlace.Detail -> "een titel"
        is PartyPlace.Streams -> p.info.label
        is PartyPlace.Player -> "▶ " + p.info.label
    }

    // ---------------- plek <-> tekst ----------------
    // De server accepteert max. 4000 tekens, dus geen afleveringenlijst en weinig trackers.

    private fun streamJson(s: StreamItem, trackers: Int = 0, title: Int = 300) = JSONObject()
        .put("a", s.addonName).put("n", s.name.take(120)).put("t", s.title.take(title))
        .put("u", s.url ?: JSONObject.NULL).put("h", s.infoHash ?: JSONObject.NULL)
        .put("f", s.fileIdx ?: JSONObject.NULL).put("fn", (s.fileName ?: "").take(150))
        // Een paar trackers van de add-on mee: anders zochten de anderen alleen via openbare trackers (trager starten)
        .apply { if (trackers > 0 && s.trackers.isNotEmpty()) put("tr", JSONArray(s.trackers.filter { it.length < 120 }.take(trackers))) }

    private fun streamFrom(o: JSONObject) = StreamItem(
        addonName = o.optString("a"), name = o.optString("n"), title = o.optString("t"),
        url = o.optString("u").takeIf { !o.isNull("u") && it.isNotBlank() },
        infoHash = o.optString("h").takeIf { !o.isNull("h") && it.isNotBlank() },
        fileIdx = if (o.isNull("f") || !o.has("f")) null else o.optInt("f"),
        trackers = o.optJSONArray("tr").strings().filter { it.length < 200 }.take(8),
        fileName = o.optString("fn").ifBlank { null },
    )

    private fun infoJson(i: PlayInfo) = JSONObject().put("ty", i.type).put("m", i.metaId).put("v", i.videoId)
        .put("n", i.name.take(120)).put("p", i.poster ?: "").put("l", i.label.take(200))

    private fun infoFrom(o: JSONObject) = PlayInfo(
        type = o.optString("ty"), metaId = o.optString("m"), videoId = o.optString("v"), name = o.optString("n"),
        poster = o.optString("p").ifBlank { null }, label = o.optString("l"),
    )

    private fun encode(p: PartyPlace): String {
        if (p !is PartyPlace.Player) return encodePlain(p)
        // De server weigert alles boven 4000 tekens (dan volgde niemand). Te lang? Stap voor stap kleiner maken.
        for ((tr, title, race) in listOf(Triple(6, 300, true), Triple(3, 120, true), Triple(3, 120, false), Triple(0, 60, false))) {
            val o = JSONObject().put("s", "player").put("i", infoJson(p.info)).put("st", streamJson(p.stream, tr, title))
            if (race) o.put("r", JSONArray().apply { p.race.take(3).forEach { put(streamJson(it, 0, title)) } })
            val text = o.toString()
            if (text.length <= 3900) return text
        }
        return JSONObject().put("s", "player").put("i", infoJson(p.info)).put("st", streamJson(p.stream.copy(url = p.stream.url?.take(1500)), 0, 60)).toString()
    }

    private fun encodePlain(p: PartyPlace): String = when (p) {
        is PartyPlace.Detail -> JSONObject().put("s", "detail").put("type", p.type).put("id", p.id)
        is PartyPlace.Streams -> JSONObject().put("s", "streams").put("i", infoJson(p.info))
        is PartyPlace.Player -> JSONObject().put("s", "player").put("i", infoJson(p.info)).put("st", streamJson(p.stream))
    }.toString()

    private fun decode(path: String): PartyPlace? = runCatching {
        val o = JSONObject(path)
        when (o.optString("s")) {
            "detail" -> PartyPlace.Detail(o.getString("type"), o.getString("id"))
            "streams" -> PartyPlace.Streams(infoFrom(o.getJSONObject("i")))
            "player" -> {
                val r = o.optJSONArray("r")
                PartyPlace.Player(
                    streamFrom(o.getJSONObject("st")),
                    infoFrom(o.getJSONObject("i")),
                    // Hooguit 3 bronnen in een race (anders kon iemand iedereen 100 torrents tegelijk laten openen)
                    if (r == null) emptyList() else (0 until minOf(r.length(), 3)).map { streamFrom(r.getJSONObject(it)) },
                )
            }
            else -> null
        }
    }.getOrNull()
}

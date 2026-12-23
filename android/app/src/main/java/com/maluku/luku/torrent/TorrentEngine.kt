package com.maluku.luku.torrent

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.swig.settings_pack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URLEncoder

/**
 * Ingebouwde torrent-motor (libtorrent). Haalt één bestand uit een torrent op,
 * met voorrang voor het stuk dat de speler nu nodig heeft.
 */
class TorrentEngine(ctx: Context) {
    private val isTv = ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)

    val dir: File = File(ctx.cacheDir, "torrents")
    private var session: SessionManager? = null
    private var current: TorrentStream? = null

    /** Telt op bij elke stop(): een start die nog bezig was als je wegging, weet dan dat hij moet ophouden. */
    @Volatile private var generation = 0

    init {
        // Oude films van vorige keer opruimen: de Chromecast heeft weinig opslag
        dir.deleteRecursively()
        dir.mkdirs()
    }

    @Synchronized
    private fun session(): SessionManager {
        session?.let { return it }
        val s = try {
            SessionManager(false)
        } catch (e: LinkageError) {
            // Het ingebouwde torrent-deel past niet of is weg: nette melding in plaats van een crash
            com.maluku.luku.data.ErrorLog.add("Torrent-motor starten", e)
            throw IOException("De torrent-motor kon niet starten. Installeer de app opnieuw.")
        }
        // Instellingen voor snel streamen (standaard is libtorrent voorzichtig)
        val sp = SettingsPack()
        runCatching {
            sp.connectionsLimit(if (isTv) 150 else 300)
            // DHT-"adresboek": hiermee vindt de motor andere delers (anders vaak maar een paar)
            sp.setBoolean(settings_pack.bool_types.enable_dht.swigValue(), true)
            sp.setBoolean(settings_pack.bool_types.enable_lsd.swigValue(), true)
            sp.setString(
                settings_pack.string_types.dht_bootstrap_nodes.swigValue(),
                "dht.libtorrent.org:25401,router.bittorrent.com:6881,router.utorrent.com:6881," +
                    "dht.transmissionbt.com:6881,router.silotis.us:6881,dht.aelitis.com:6881",
            )
            sp.setInteger(settings_pack.int_types.active_downloads.swigValue(), 8)
            sp.setInteger(settings_pack.int_types.active_limit.swigValue(), 16)
            sp.setBoolean(settings_pack.bool_types.announce_to_all_trackers.swigValue(), true)
            sp.setBoolean(settings_pack.bool_types.announce_to_all_tiers.swigValue(), true)
            sp.setInteger(settings_pack.int_types.connection_speed.swigValue(), 200)
            sp.setInteger(settings_pack.int_types.torrent_connect_boost.swigValue(), 80)
            // Korte wachtrij per deelnemer: een nieuw "dit stuk eerst" is dan meteen aan de beurt
            sp.setInteger(settings_pack.int_types.max_out_request_queue.swigValue(), 1500)
            sp.setInteger(settings_pack.int_types.request_timeout.swigValue(), 10)
            sp.setInteger(settings_pack.int_types.peer_connect_timeout.swigValue(), 7)
        }
        s.start(SessionParams(sp))
        session = s
        return s
    }

    /** Motor alvast starten bij het openen van de app, zodat hij het netwerk al kent als je op een bron drukt. */
    fun warmUp() {
        Thread { runCatching { session() } }.start()
    }

    /** Is er een film bezig (of net aan het starten)? */
    val inGebruik: Boolean get() = current != null

    /** Met hoeveel andere computers de motor contact heeft om deelnemers te vinden. */
    fun adressen(): Long = runCatching { session().dhtNodes() }.getOrDefault(0L)

    /** Proeffilm van "Test alles" stoppen, maar nooit een film die intussen gestart is. */
    fun stopProef(proef: String) {
        if (current?.handle?.let { h -> runCatching { h.infoHash().toHex() }.getOrNull() }.equals(proef, ignoreCase = true)) stop()
    }

    /** Hoe lang het zoeken naar de torrent-info duurde (voor de meetbalk). */
    @Volatile var metaSeconds = 0.0

    fun freeBytes(): Long = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(0L)

    /**
     * Zoekt de torrent op, kiest het juiste bestand en start het downloaden.
     * [status] krijgt korte Nederlandse statusberichten voor op het scherm.
     */
    suspend fun open(
        infoHash: String,
        fileIdx: Int?,
        trackers: List<String>,
        status: (String) -> Unit,
    ): TorrentStream = withContext(Dispatchers.IO) {
        stop()
        val gen = generation
        val s = session()
        val st = prepare(s, infoHash, fileIdx, trackers, File(dir, infoHash).apply { mkdirs() }, status, true, gen, emptySet())
        // Intussen weggegaan uit de speler? Dan niet alsnog op de achtergrond doorgaan met downloaden.
        if (gen != generation) {
            dropStream(s, st, infoHash)
            throw IOException("Gestopt")
        }
        current = st
        st
    }

    /**
     * Race: start meerdere bronnen tegelijk. De bron die als eerste het begin van de film binnen heeft, wint;
     * de andere worden meteen gestopt en hun bestanden verwijderd.
     * Geeft (index van de winnaar, stream) terug.
     */
    suspend fun openRace(
        cands: List<Triple<String, Int?, List<String>>>,
        status: (String) -> Unit,
    ): Pair<Int, TorrentStream> = withContext(Dispatchers.IO) {
        stop()
        val gen = generation
        val s = session()
        // Bronnen waarvan DEZE race al verloren is: hun voorbereiding stopt meteen. Per race een eigen lijst:
        // met één lijst voor de hele app gaf een afgebroken race daarna "Race verloren" bij een los gekozen bron.
        val aborted: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        // Gedeeld tussen threads: met een slot, anders zag de race een klaar bron soms niet (of bleef een verliezer doorladen)
        val lock = Any()
        val streams = arrayOfNulls<TorrentStream>(cands.size)
        val failed = BooleanArray(cands.size)
        val threads = cands.mapIndexed { i, c ->
            // Zelfde torrent twee keer in de race (bijv. van twee add-ons)? Maar één keer starten:
            // anders haalde het opruimen van de "verliezer" ook de winnaar weg.
            if (cands.subList(0, i).any { it.first.equals(c.first, ignoreCase = true) }) {
                failed[i] = true
                return@mapIndexed null
            }
            Thread {
                try {
                    val st = prepare(s, c.first, c.second, c.third, File(dir, c.first).apply { mkdirs() }, {}, i == 0, gen, aborted)
                    val drop = synchronized(lock) { if (c.first in aborted || gen != generation) true else { streams[i] = st; false } }
                    if (drop) dropStream(s, st, c.first)
                } catch (e: Exception) {
                    synchronized(lock) { failed[i] = true }
                }
            }.apply { start() }
        }.filterNotNull()
        var winner = -1
        var waited = 0
        while (winner < 0) {
            for (i in cands.indices) {
                val st = synchronized(lock) { streams[i] } ?: continue
                if (st.startReady()) { winner = i; break }
            }
            if (winner >= 0) break
            if (gen != generation) {
                // Weggegaan uit de speler tijdens de race: alles stoppen
                cands.forEachIndexed { i, c -> synchronized(lock) { aborted += c.first; streams[i] }?.let { dropStream(s, it, c.first) } }
                throw IOException("Gestopt")
            }
            if (synchronized(lock) { failed.all { it } }) throw IOException("Geen van de bronnen kwam op gang. Probeer een andere bron.")
            if (waited > 120_000) {
                // Opgeven: ook echt stoppen, anders bleven alle bronnen op de achtergrond doorladen
                cands.forEachIndexed { i, c -> synchronized(lock) { aborted += c.first; streams[i] }?.let { dropStream(s, it, c.first) } }
                throw IOException("Na 2 minuten had geen enkele bron het begin van de film binnen.")
            }
            status("🏁 Race: " + cands.indices.joinToString(" · ") { i ->
                val (f, st) = synchronized(lock) { failed[i] to streams[i] }
                when {
                    f -> "${i + 1}: ✗"
                    st == null -> "${i + 1}: zoeken…"
                    else -> "${i + 1}: " + st.shortStats()
                }
            })
            Thread.sleep(250)
            waited += 250
        }
        // Verliezers stoppen en opruimen
        for (i in cands.indices) {
            if (i == winner || cands[i].first.equals(cands[winner].first, ignoreCase = true)) continue
            synchronized(lock) { aborted += cands[i].first; streams[i] }?.let { dropStream(s, it, cands[i].first) }
        }
        threads.forEach { runCatching { it.join(50) } }
        status("🏁 Bron ${winner + 1} won!")
        val win = synchronized(lock) { streams[winner] }!!
        current = win
        winner to win
    }

    /** Hoe vaak elke bron gestart is (om bij het opruimen te zien of hij opnieuw in gebruik is). */
    private val uses = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private fun dropStream(s: SessionManager, st: TorrentStream, hash: String) {
        st.closed = true
        runCatching { s.remove(st.handle) }
        runCatching { st.close() }
        // Alleen weggooien als dezelfde bron intussen niet opnieuw gestart is (anders verdween het bestand van de nieuwe film)
        Thread { Thread.sleep(1500); if (uses[hash] == st.useNo) runCatching { File(dir, hash).deleteRecursively() } }.start()
    }

    /** Eén bron voorbereiden: info ophalen, bestand kiezen, prioriteiten zetten en starten. Blokkeert. */
    private fun prepare(
        s: SessionManager,
        infoHash: String,
        fileIdx: Int?,
        trackers: List<String>,
        saveDir: File,
        status: (String) -> Unit,
        recordMeta: Boolean,
        gen: Int,
        aborted: Set<String>,
    ): TorrentStream {
        val dir = saveDir
        val useNo = synchronized(uses) { ((uses[infoHash] ?: 0) + 1).also { uses[infoHash] = it } }
        val magnet = buildString {
            append("magnet:?xt=urn:btih:").append(infoHash)
            // Trackers van de add-on + bekende openbare trackers: sneller deelnemers vinden
            for (t in (trackers + PUBLIC_TRACKERS).distinct().take(30)) append("&tr=").append(URLEncoder.encode(t, "UTF-8"))
        }
        val t0 = System.currentTimeMillis()
        status("Torrent zoeken…")
        // Zelfde torrent net gestopt (bijv. volgende aflevering uit hetzelfde seizoenspakket, of dezelfde bron opnieuw)?
        // Het weghalen gaat op de achtergrond; eerst even wachten tot hij echt weg is, anders werd hij niet opnieuw
        // toegevoegd en bleef het 60 s "Torrent zoeken…" en dan "Geen mensen gevonden".
        run {
            var w = 0
            while (w < 4000 && runCatching { s.find(Sha1Hash.parseHex(infoHash))?.isValid == true }.getOrDefault(false)) {
                Thread.sleep(100); w += 100
            }
        }
        // Magnet direct toevoegen: de gevonden deelnemers blijven verbonden (sneller dan eerst los de info ophalen)
        // Eerst snel proberen: torrent-info uit een openbaar archief (scheelt soms 10+ s zoeken)
        val cached = fetchCachedTorrent(infoHash)
        var handle: TorrentHandle? = null
        if (cached != null) {
            status("Torrent-info gevonden…")
            s.download(cached, dir)
            handle = s.find(cached.infoHash())
            // Ook de trackers van de add-on + openbare trackers toevoegen (meer deelnemers)
            runCatching { for (t in (trackers + PUBLIC_TRACKERS).distinct().take(30)) handle?.addTracker(org.libtorrent4j.AnnounceEntry(t)) }
        } else {
            // Niet "op volgorde" downloaden: dan negeert de motor onze voorrang (bijv. voor het eind van het bestand)
            s.download(magnet, dir, org.libtorrent4j.swig.torrent_flags_t())
        }
        var waited = 0
        while (true) {
            if (handle == null || !handle.isValid) handle = s.find(Sha1Hash.parseHex(infoHash))
            val h = handle
            if (h != null && h.isValid && h.status().hasMetadata()) break
            if (infoHash in aborted || gen != generation) {
                runCatching { if (h != null) s.remove(h) }
                throw IOException("Race verloren")
            }
            if (waited >= 60_000) {
                runCatching { if (h != null) s.remove(h) }
                throw IOException("Geen mensen gevonden die deze film delen. Kies een andere bron.")
            }
            if (waited % 1000 == 0 && h != null && h.isValid) {
                status("Torrent zoeken… (" + h.status().numPeers() + " deelnemers)")
            }
            Thread.sleep(100)
            waited += 100
        }
        if (recordMeta) metaSeconds = (System.currentTimeMillis() - t0) / 1000.0
        val th: TorrentHandle = handle!!
        val ti: TorrentInfo = th.torrentFile()
        val fs = ti.files()
        val n = fs.numFiles()
        val idx = fileIdx?.takeIf { it in 0 until n } ?: (0 until n).maxByOrNull { fs.fileSize(it) } ?: 0
        val size = fs.fileSize(idx)

        val free = freeBytes()
        if (size > free - 200L * 1024 * 1024) {
            runCatching { s.remove(th) }
            throw IOException(
                "Dit bestand is te groot voor de opslag van dit apparaat (" +
                    gb(size) + " nodig, " + gb(free) + " vrij). Kies een kleinere bron."
            )
        }

        status("Verbinden met deelnemers…")
        val prios = Array(n) { if (it == idx) Priority.DEFAULT else Priority.IGNORE }
        th.prioritizeFiles(prios)
        // Stukken van ons bestand: LAAG. Alleen wat de speler nu nodig heeft gaat omhoog (zie prioritize).
        runCatching {
            val firstP = (fs.fileOffset(idx) / ti.pieceLength()).toInt()
            val lastP = ((fs.fileOffset(idx) + size - 1) / ti.pieceLength()).toInt()
            val pp = Array(ti.numPieces()) { if (it in firstP..lastP) Priority.LOW else Priority.IGNORE }
            th.prioritizePieces(pp)
        }
        th.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)

        val stream = TorrentStream(
            handle = th,
            file = File(dir, fs.filePath(idx)),
            size = size,
            fileOffset = fs.fileOffset(idx),
            pieceLength = ti.pieceLength().toLong(),
            numPieces = ti.numPieces(),
            name = fs.fileName(idx),
        )
        stream.useNo = useNo
        // Begin en eind van het bestand eerst (daar staat de info die de speler nodig heeft)
        stream.prioritize(0)
        th.resume() // pas nu starten: de prioriteiten staan goed, dus de rij vult zich meteen met de juiste stukken
        return stream
    }

    @Synchronized
    fun stop() {
        generation++
        val c = current ?: return
        current = null
        c.closed = true
        runCatching { session?.remove(c.handle) }
        runCatching { c.close() }
        // Bestanden weggooien, anders loopt de opslag vol
        runCatching { dir.listFiles()?.forEach { it.deleteRecursively() } }
    }

    /** Probeert de .torrent op te halen uit een openbaar archief, maximaal ±2,5 s. */
    private fun fetchCachedTorrent(infoHash: String): TorrentInfo? {
        val client = com.maluku.luku.data.Net.client.newBuilder()
            .callTimeout(2500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        val url = "https://itorrents.org/torrent/${infoHash.uppercase()}.torrent"
        return runCatching {
            val req = okhttp3.Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val bytes = res.body?.bytes() ?: return null
                if (bytes.size < 50 || bytes[0] != 'd'.code.toByte()) return null
                val ti = TorrentInfo.bdecode(bytes)
                if (!ti.infoHash().toHex().equals(infoHash, ignoreCase = true)) return null
                ti
            }
        }.getOrNull()
    }

    private fun gb(b: Long) = String.format("%.1f GB", b / 1e9)
}

private val PUBLIC_TRACKERS = listOf(
    "udp://tracker.opentrackr.org:1337/announce",
    "udp://open.demonii.com:1337/announce",
    "udp://open.stealth.si:80/announce",
    "udp://tracker.torrent.eu.org:451/announce",
    "udp://exodus.desync.com:6969/announce",
    "udp://explodie.org:6969/announce",
    "udp://tracker.openbittorrent.com:6969/announce",
    "udp://tracker.dler.org:6969/announce",
    "udp://open.tracker.cl:1337/announce",
    "https://tracker.tamersunion.org:443/announce",
)

class TorrentStream(
    val handle: TorrentHandle,
    val file: File,
    val size: Long,
    val fileOffset: Long,
    val pieceLength: Long,
    val numPieces: Int,
    val name: String,
) {
    @Volatile var closed = false
    @Volatile var useNo = 0
    private var raf: RandomAccessFile? = null
    private var lastPiece = -1

    // Meetgegevens voor op het scherm (om problemen te vinden)
    @Volatile var dbgReads = 0
    @Volatile var dbgPos = -1L
    @Volatile var dbgWaitPiece = -1
    @Volatile var dbgLast = "nog niet gelezen"
    @Volatile var dbgFills = 0
    val dbgStart = System.currentTimeMillis()
    @Volatile var dbgFirstPieceMs = -1L

    private fun pieceAt(pos: Long): Int = ((fileOffset + pos) / pieceLength).toInt().coerceIn(0, numPieces - 1)

    // Eerste en laatste stuk van ONS bestand. In een seizoenspakket is dat maar een klein deel van de torrent:
    // eerst haalde hij aan het eind ook stukken van de volgende aflevering binnen, en telde het lezen van de
    // inhoudsopgave (eind van het bestand) als spoelen.
    private val firstOfFile = pieceAt(0)
    private val lastOfFile = pieceAt(size - 1)

    /** Aantal keer dat de speler al iets gelezen heeft: in het begin kleine vensters (snel eerste beeld), daarna ruim. */
    @Volatile private var started = false

    /**
     * Geeft de stukken vanaf [pos] voorrang, STRIKT op volgorde: het stuk dat de speler nu nodig heeft
     * krijgt deadline 0, de volgende pas veel later. Zo haalt de motor één stuk helemaal binnen
     * in plaats van vier stukken half. Vóór het eerste beeld: alleen dit stuk + 1 reserve.
     * Daarna (als het beeld loopt): ±32 MB vooruit.
     */
    /** Na het spoelen: eerst ALLEEN dit stuk (volle snelheid), daarna pas het venster erachter. */
    @Volatile private var focusPiece = -1

    private fun window(): Int = (32L * 1024 * 1024 / pieceLength).toInt().coerceIn(4, 80)

    /** De oude plek (van vóór het spoelen) verliest zijn voorrang, anders deelde hij de snelheid met de nieuwe plek. */
    private fun dropOldWindow(oldFirst: Int, newFirst: Int) {
        if (oldFirst < 0) return
        val w = window()
        for (i in 0 until w) {
            val p = oldFirst + i
            if (p > lastOfFile) break
            if (p in newFirst until newFirst + w) continue
            if (!handle.havePiece(p)) handle.piecePriority(p, Priority.LOW)
        }
    }

    fun prioritize(pos: Long) {
        val first = pieceAt(pos)
        if (!started || first == focusPiece) {
            // Vóór het eerste beeld: ALLEEN het stuk dat de speler nu nodig heeft krijgt topprioriteit + deadline,
            // het volgende alleen topprioriteit. Al het andere staat op LAAG. Zo gaat alle snelheid naar dit stuk.
            if (!handle.havePiece(first)) {
                handle.piecePriority(first, Priority.TOP_PRIORITY)
                handle.setPieceDeadline(first, 0)
            }
            if (first + 1 <= lastOfFile && !handle.havePiece(first + 1)) handle.piecePriority(first + 1, Priority.TOP_PRIORITY)
            return
        }
        // Beeld loopt: ruim vooruit, met deadlines die ver genoeg uit elkaar liggen
        val window = window()
        for (i in 0 until window) {
            val p = first + i
            if (p > lastOfFile) break
            if (!handle.havePiece(p)) {
                handle.piecePriority(p, Priority.TOP_PRIORITY)
                handle.setPieceDeadline(p, if (i == 0) 0 else 1000 + i * 700)
            }
        }
    }

    /** Alleen het laatste beetje van het bestand (±1,5 MB): daar kijkt de speler bij MKV/MP4 even naar. */
    fun prioritizeTail() {
        val last = pieceAt(size - 1)
        val tail = (1_500_000L / pieceLength).toInt().coerceIn(1, 4)
        for (p in (last - tail + 1).coerceAtLeast(0)..last) handle.setPieceDeadline(p, 400)
    }

    // Leesbuffer: de speler leest vaak in kruimels van een paar bytes (bijv. de inhoudsopgave aan het eind
    // van een MKV). Elke kruimel los uit de opslag halen is heel traag; daarom halen we halve MB's tegelijk.
    private val cache = ByteArray(512 * 1024)
    private var cacheStart = -1L
    private var cacheLen = 0
    private val havePieces = java.util.BitSet() // stukken die al binnen zijn (blijven binnen)

    private fun have(p: Int): Boolean {
        synchronized(havePieces) { if (havePieces.get(p)) return true }
        val h = handle.havePiece(p)
        if (h) synchronized(havePieces) { havePieces.set(p) }
        return h
    }

    /**
     * Leest bytes; wacht tot het benodigde stuk binnen is. Geeft -1 aan het eind.
     * Het wachten gebeurt BUITEN het slot: anders hield een oude leesopdracht (van vóór het spoelen)
     * de deur dicht en moest de nieuwe plek wachten tot dat oude stuk binnen was → beeld liep vast.
     */
    fun read(pos: Long, buf: ByteArray, off: Int, len: Int): Int {
        dbgReads++
        dbgPos = pos
        if (pos >= size) { dbgLast = "einde bestand"; return -1 }
        val piece = pieceAt(pos)

        synchronized(this) {
            if (closed) throw IOException("Gestopt") // niets meer vragen aan een torrent die al weg is
            // 1) Snel: uit de leesbuffer in het geheugen
            if (cacheStart >= 0 && pos >= cacheStart && pos < cacheStart + cacheLen) {
                val n = minOf(len.toLong(), cacheStart + cacheLen - pos).toInt()
                System.arraycopy(cache, (pos - cacheStart).toInt(), buf, off, n)
                return n
            }

            // 2) Stuk nodig dat nog niet in de buffer zit
            if (piece != lastPiece) {
                // Echt gesprongen (spoelen)? Oude voorrang wissen. Begin/eind van het bestand lezen is geen spoelen.
                val nearEdge = piece < firstOfFile + 8 || piece > lastOfFile - 13
                if (!nearEdge && lastPiece >= 0 && (piece < lastPiece || piece > lastPiece + 2)) {
                    handle.clearPieceDeadlines()
                    dropOldWindow(lastPiece, piece)
                    if (started) focusPiece = piece // eerst alleen het stuk voor het beeld, dan de rest
                }
                prioritize(pos)
                lastPiece = piece
            }
        }

        var waited = 0
        dbgWaitPiece = piece
        while (!have(piece)) {
            if (closed) throw IOException("Gestopt")
            if (waited > 180_000) throw IOException("Te traag: na 3 minuten nog niets binnen")
            Thread.sleep(50)
            waited += 50
            // Alleen opnieuw voorrang vragen als dit nog steeds de nieuwste plek is (niet vechten met de plek na het spoelen)
            if (waited % 3000 == 0) synchronized(this) { if (lastPiece == piece) prioritize(pos) }
        }
        // Het stuk na het spoelen is binnen: nu het venster erachter ophalen (zodat het daarna soepel doorloopt)
        if (piece == focusPiece) synchronized(this) {
            focusPiece = -1
            if (lastPiece == piece) prioritize(pos)
        }

        synchronized(this) {
            // Intussen gestopt? Niet het (al weggegooide) bestand opnieuw openen
            if (closed) throw IOException("Gestopt")
            // 3) Buffer vullen: vanaf pos, zo ver als de stukken aaneengesloten binnen zijn (max. 512 KB)
            val want = minOf(size, pos + cache.size)
            var availEnd = minOf((piece + 1L) * pieceLength - fileOffset, size)
            var p = piece + 1
            while (availEnd < want && p < numPieces && have(p)) {
                availEnd = minOf((p + 1L) * pieceLength - fileOffset, size)
                p++
            }
            val toRead = (minOf(want, availEnd) - pos).toInt()
            if (toRead <= 0) return -1
            val r = raf ?: run {
                var tries = 0
                while (!file.exists() && tries < 100) { Thread.sleep(50); tries++ }
                RandomAccessFile(file, "r").also { raf = it }
            }
            if (dbgFirstPieceMs < 0) dbgFirstPieceMs = System.currentTimeMillis() - dbgStart
            r.seek(pos)
            var got = 0
            while (got < toRead) {
                val k = r.read(cache, got, toRead - got)
                if (k < 0) break
                got += k
            }
            if (got <= 0) return -1
            cacheStart = pos
            cacheLen = got
            if (!started && pos > 3L * 1024 * 1024) { started = true; prioritize(pos) }
            dbgWaitPiece = -1
            dbgFills++
            dbgLast = "buffer ${dbgFills}× gevuld (${got / 1024} KB)"
            val n = minOf(len, got)
            System.arraycopy(cache, 0, buf, off, n)
            return n
        }
    }

    fun debug(): String {
        val w = dbgWaitPiece
        val wait = if (w >= 0) "wacht op stuk $w (heb: ${runCatching { handle.havePiece(w) }.getOrDefault(false)})" else "niet aan het wachten"
        val t = (System.currentTimeMillis() - dbgStart) / 1000
        val first = if (dbgFirstPieceMs >= 0) "eerste stuk na ${dbgFirstPieceMs / 100 / 10.0}s" else "eerste stuk nog niet"
        val extra = runCatching {
            val st = handle.status()
            "dubbel ${st.totalRedundantBytes() / 1_000_000} MB · fout ${st.totalFailedBytes() / 1_000_000} MB · stukken binnen ${havePieces.cardinality()} · "
        }.getOrDefault("")
        return "${t}s sinds info binnen · $first · $extra" + "Lezen: ${dbgReads}× · plek ${dbgPos / 1_000_000} MB van ${size / 1_000_000} MB · $wait · $dbgLast · " +
            "stuk ${pieceLength / 1024} KB, eerste stuk ${pieceAt(0)}, laatste ${pieceAt(size - 1)}"
    }

    /** Heeft deze bron het begin van de film binnen? (voor de race) */
    fun startReady(): Boolean = runCatching { handle.havePiece(pieceAt(0)) }.getOrDefault(false)

    fun shortStats(): String = runCatching {
        val st = handle.status()
        val kb = st.downloadPayloadRate() / 1024
        "${st.numPeers()}👥 " + if (kb > 1024) String.format("%.1fMB/s", kb / 1024.0) else "${kb}KB/s"
    }.getOrDefault("…")

    /** Totaal binnengehaalde bytes (om vastgelopen bronnen te herkennen). */
    fun downloaded(): Long = runCatching { handle.status().totalDone() }.getOrDefault(0L)

    fun stats(): String = runCatching {
        val st = handle.status()
        val kb = st.downloadPayloadRate() / 1024
        val speed = if (kb > 1024) String.format("%.1f MB/s", kb / 1024.0) else "$kb KB/s"
        val mb = st.totalDone() / (1024 * 1024)
        "${st.numPeers()} deelnemers · $speed · $mb MB binnen"
    }.getOrDefault("")

    fun close() {
        runCatching { raf?.close() }
        raf = null
    }
}

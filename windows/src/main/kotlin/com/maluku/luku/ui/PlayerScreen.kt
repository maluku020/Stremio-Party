package com.maluku.luku.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maluku.luku.App
import com.maluku.luku.data.AppDirs
import com.maluku.luku.data.PlayInfo
import com.maluku.luku.data.StreamItem
import com.maluku.luku.data.SubtitleItem
import com.maluku.luku.party.MainHandler
import com.maluku.luku.player.StreamServer
import com.maluku.luku.player.Track
import com.maluku.luku.torrent.TorrentStream
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerScreen(nav: Nav, startStream: StreamItem, info: PlayInfo, race: List<StreamItem> = emptyList()) {
    var stream by remember { mutableStateOf(startStream) }
    val app = App.instance
    val vlc = app.vlc
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("Starten…") }
    var error by remember { mutableStateOf<String?>(null) }
    var torrent by remember { mutableStateOf<TorrentStream?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var showNext by remember { mutableStateOf(false) }
    var stalled by remember { mutableStateOf(false) }
    var nextBusy by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    val next = info.next
    val party = app.party
    val suppressUntil = remember { longArrayOf(0L) }
    val loadedOnce = remember { booleanArrayOf(false) }
    val lastOwnAction = remember { longArrayOf(0L) }
    val lastGroupCommand = remember { longArrayOf(0L) }

    // Bediening: zichtbaar bij muisbeweging of toets, na 3,5 s weer weg
    var controlsTick by remember { mutableIntStateOf(0) }
    var controls by remember { mutableStateOf(true) }
    fun poke() { controls = true; controlsTick++ }
    LaunchedEffect(controlsTick) { delay(3_500); controls = false }

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var seeking by remember { mutableStateOf(false) }
    var seekValue by remember { mutableFloatStateOf(0f) }

    /** Opdracht van de groep uitvoeren (pauze/play/spoelen). */
    fun applyGroup(paused: Boolean, time: Double, action: String, by: String?) {
        if (!loadedOnce[0] || vlc.duration() <= 0) return
        val nowT = System.currentTimeMillis()
        if (action == "sync") {
            if (nowT - lastOwnAction[0] < 8000) return
            if (vlc.buffering) return
        } else {
            lastGroupCommand[0] = nowT
        }
        val diff = kotlin.math.abs(vlc.position() / 1000.0 - time)
        val needPause = vlc.isPaused() != paused
        val needSeek = (action == "sync" && diff > 3) || (action != "sync" && diff > 1.5)
        if (needPause || needSeek) suppressUntil[0] = nowT + 1500
        if (needPause) vlc.setPaused(paused)
        if (needSeek) vlc.seekTo((time * 1000).toLong())
        if (by != null) {
            val label = when (action) { "pause" -> "heeft gepauzeerd ⏸"; "play" -> "drukte op play ▶️"; "seek" -> "heeft gespoeld ⏩"; else -> null }
            if (label != null) party.notice = "$by $label"
        }
    }

    /** Eigen actie (pauze/play/spoelen) doorgeven aan de party. [paused] = de nieuwe stand. */
    fun sendOwn(action: String, paused: Boolean, timeMs: Long) {
        if (!party.active || System.currentTimeMillis() < suppressUntil[0]) return
        if (!party.canControl) {
            party.groupTime()?.let { (p, t) -> applyGroup(p, t, "join", null) }
            party.notice = "Alleen de host bedient nu"
            return
        }
        lastOwnAction[0] = System.currentTimeMillis()
        party.sendPlayback(paused, timeMs / 1000.0, action)
    }

    fun togglePause() {
        val nowPaused = !vlc.isPaused()
        vlc.setPaused(nowPaused)
        sendOwn(if (nowPaused) "pause" else "play", nowPaused, vlc.position())
        poke()
    }

    fun seek(ms: Long) {
        val t = ms.coerceAtLeast(0)
        vlc.seekTo(t)
        position = t
        sendOwn("seek", vlc.isPaused(), t)
        poke()
    }

    // Voortgang bijhouden (voor Verder kijken)
    val lastSave = remember { longArrayOf(0L, System.currentTimeMillis()) }
    fun saveProgress(pushNow: Boolean) {
        val pos = vlc.position()
        val dur = vlc.duration()
        if (dur <= 0 || pos <= 0) return
        val nowT = System.currentTimeMillis()
        val watched = if (!vlc.isPaused()) (nowT - lastSave[1]).coerceIn(0, 60_000) else 0
        lastSave[1] = nowT
        app.library.updateProgress(info, pos, dur, watched, pushNow)
    }

    fun playNext() {
        val n = next ?: return
        if (nextBusy) return
        nextBusy = true
        notice = "Volgende aflevering zoeken…"
        scope.launch {
            val list = runCatching { app.stremio.streams(info.type, n.first) }.getOrDefault(emptyList())
            val pick = list.firstOrNull { it.addonName == stream.addonName && it.quality == stream.quality }
                ?: list.firstOrNull { it.quality == stream.quality }
                ?: list.firstOrNull()
            val nextInfo = info.copy(videoId = n.first, label = n.second)
            if (pick != null) nav.replace(Screen.Player(pick, nextInfo)) else nav.replace(Screen.Streams(nextInfo))
        }
    }

    DisposableEffect(Unit) {
        vlc.onFirstPlay = {
            MainHandler.post {
                loadedOnce[0] = true
                started = true
                if (party.active) {
                    val g = party.groupTime()
                    if (g != null) applyGroup(g.first, g.second, "join", null)
                    else if (party.canControl) party.sendPlayback(false, vlc.position() / 1000.0, "sync")
                    else party.requestState()
                }
            }
        }
        party.onPlayback = { p, t, a, by -> applyGroup(p, t, a, by) }
        val wasFull = WindowCtl.isFullscreen
        if (!vlc.external) WindowCtl.setFullscreen(true)
        onDispose {
            party.onPlayback = null
            vlc.onFirstPlay = null
            saveProgress(true)
            // Eerst de film-stroom afsluiten, zodat VLC niet blijft wachten op stukjes die nooit komen
            // (daardoor liep de app vast bij het weggaan uit de speler), daarna VLC stoppen (op een eigen thread).
            StreamServer.stream = null
            app.torrents.stop()
            vlc.stop()
            if (!wasFull) WindowCtl.setFullscreen(false)
        }
    }

    LaunchedEffect(startStream) {
        try {
            if (!vlc.available) { error = "De videospeler (VLC) kon niet starten. Installeer Teyfey Luku opnieuw."; return@LaunchedEffect }
            val resume = app.library.resumeFor(info.metaId, info.videoId).let { if (it < 5_000) 0L else it }
            val subsJob = async(kotlinx.coroutines.Dispatchers.IO) {
                withTimeoutOrNull(10_000) {
                    val list = runCatching { app.stremio.subtitles(info.type, info.videoId) }.getOrNull() ?: emptyList()
                    downloadSubs(list)
                } ?: emptyList<Pair<SubtitleItem, File>>()
            }
            var url: String? = stream.url
            if (race.size > 1) {
                val (wi, won) = app.torrents.openRace(race.map { Triple(it.infoHash!!, it.fileIdx, it.trackers) }) { status = it }
                stream = race[wi]
                torrent = won
                url = StreamServer.urlFor(won)
                notice = "🏁 Bron ${wi + 1} was het snelst"
            } else if (stream.isTorrent) {
                val t = app.torrents.open(stream.infoHash!!, stream.fileIdx, stream.trackers) { status = it }
                torrent = t
                url = StreamServer.urlFor(t)
            }
            status = "Bufferen…"
            val subs = withTimeoutOrNull(1_500) { subsJob.await() } ?: emptyList()
            if (!subsJob.isCompleted) subsJob.cancel()
            if (url == null) { error = "Deze bron heeft geen link."; return@LaunchedEffect }
            vlc.play(url, resume, subs.map { it.second }, info.label)
            if (resume > 0) notice = "Verder vanaf " + formatTime(resume)
            val langs = listOf("nl" to "NL", "en" to "EN", "es" to "ES").filter { (c, _) -> subs.any { it.first.lang == c } }.joinToString(", ") { it.second }
            notice = (notice?.let { "$it · " } ?: "") + if (langs.isEmpty()) "Geen losse ondertitels gevonden" else "Ondertitels gevonden: $langs"
            poke()
        } catch (e: Exception) {
            error = e.message ?: "Starten mislukt"
        }
    }

    // Elke halve seconde: tijd, status, volgende-aflevering-knop, party-sync en voortgang opslaan
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            if (!seeking) position = vlc.position()
            duration = vlc.duration()
            if (tick % 2 == 0) {
                val sec = tick / 2
                torrent?.let { status = it.stats() }
                stalled = torrent != null && sec >= 20 && torrent!!.downloaded() == 0L && !started
                showNext = next != null && duration > 0 && duration - position in 1L..90_000L
                if (party.active && party.amHost && sec % 5 == 4 && loadedOnce[0] && !vlc.buffering &&
                    System.currentTimeMillis() > suppressUntil[0] && System.currentTimeMillis() - lastGroupCommand[0] > 8000 &&
                    System.currentTimeMillis() - lastOwnAction[0] > 3000
                ) party.sendPlayback(vlc.isPaused(), vlc.position() / 1000.0, "sync")
                if (sec % 15 == 14) {
                    val nowT = System.currentTimeMillis()
                    val push = nowT - lastSave[0] > 60_000
                    if (push) lastSave[0] = nowT
                    saveProgress(push)
                }
            }
            tick++
            delay(500)
        }
    }

    // Einde van de video: volgende aflevering
    val startEnded = remember { vlc.ended }
    LaunchedEffect(vlc.ended) {
        if (vlc.ended > startEnded) {
            saveProgress(true)
            if (next != null) playNext()
        }
    }
    LaunchedEffect(vlc.error) { vlc.error?.let { if (started || torrent == null) error = it } }
    // Mac: VLC-venster zelf gesloten → terug naar de app
    val startClosed = remember { vlc.closedByUser }
    LaunchedEffect(vlc.closedByUser) { if (vlc.closedByUser > startClosed) nav.back() }

    val loading = !started || (vlc.buffering && !vlc.playing)
    LaunchedEffect(notice, loading) {
        if (notice != null && !loading) { delay(6000); notice = null }
    }

    BackHandler { nav.back() }

    var muted by remember { mutableStateOf(false) }
    LaunchedEffect(muted) { vlc.setMuted(muted) }
    fun toggleMute() { muted = !muted; Toaster.show(tr(if (muted) "Geluid uit" else "Geluid aan")); poke() }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                poke()
                when (e.key) {
                    Key.Spacebar, Key.K, Key.Enter -> { togglePause(); true }
                    Key.DirectionLeft, Key.J -> { seek(vlc.position() - 10_000); true }
                    Key.DirectionRight, Key.L -> { seek(vlc.position() + 10_000); true }
                    Key.F -> { WindowCtl.toggleFullscreen(); true }
                    Key.M -> { toggleMute(); true }
                    Key.N -> { if (next != null) playNext(); true }
                    Key.DirectionUp -> { vlc.setVolume(vlc.volume() + 10); Toaster.show("Volume ${vlc.volume()}%"); true }
                    Key.DirectionDown -> { vlc.setVolume(vlc.volume() - 10); Toaster.show("Volume ${vlc.volume()}%"); true }
                    else -> false
                }
            }
            .onPointerEvent(PointerEventType.Move) { poke() }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { togglePause() }, onDoubleTap = { WindowCtl.toggleFullscreen() })
            },
    ) {
        vlc.frame?.let {
            Image(it, null, contentScale = ContentScale.Fit, filterQuality = FilterQuality.Medium, modifier = Modifier.fillMaxSize())
        }
        if (vlc.external && started && error == null) {
            Column(Modifier.align(Alignment.Center).padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("De film speelt in het VLC-venster", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Bedien hem daar (spatie = pauze, ←/→ = spoelen, ondertitels via het menu). Sluit het VLC-venster of druk hier op Terug om te stoppen.",
                    color = Z.dim, fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp),
                )
            }
        }

        if (loading && error == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Z.focus)
                Spacer(Modifier.padding(6.dp))
                Text(status, color = Z.dim, fontSize = 14.sp)
            }
        }

        // ---------- boven: titel + melding
        if (controls || loading || notice != null) {
            Row(
                Modifier.fillMaxWidth().align(Alignment.TopStart)
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .padding(start = 12.dp, end = 24.dp, top = 12.dp, bottom = 30.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Terug", tint = Color.White) }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(info.label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    notice?.let { Text(it, color = Z.dim, fontSize = 14.sp, maxLines = 2) }
                }
            }
        }

        // ---------- volgende aflevering
        if (showNext && error == null && next != null) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 70.dp, end = 24.dp)) {
                LukuButton(if (nextBusy) "Laden…" else "Volgende aflevering ▶") { playNext() }
            }
        }

        // ---------- onder: bediening
        if ((controls || vlc.external) && started) {
            Column(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                    .padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatTime(if (seeking) seekValue.toLong() else position), color = Color.White, fontSize = 13.sp)
                    Slider(
                        value = if (seeking) seekValue else position.toFloat().coerceAtMost(duration.toFloat().coerceAtLeast(1f)),
                        onValueChange = { seeking = true; seekValue = it; poke() },
                        onValueChangeFinished = { seek(seekValue.toLong()); seeking = false },
                        valueRange = 0f..duration.toFloat().coerceAtLeast(1f),
                        colors = SliderDefaults.colors(thumbColor = Z.focus, activeTrackColor = Z.accent),
                        modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                    )
                    Text(formatTime(duration), color = Color.White, fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { seek(vlc.position() - 10_000) }) { Icon(Icons.Filled.Replay10, "10 s terug", tint = Color.White) }
                    IconButton(onClick = { togglePause() }) {
                        Icon(if (vlc.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Pauze", tint = Color.White)
                    }
                    IconButton(onClick = { seek(vlc.position() + 10_000) }) { Icon(Icons.Filled.Forward10, "10 s verder", tint = Color.White) }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { toggleMute() }) {
                        Icon(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, "Geluid", tint = Color.White)
                    }
                    TrackMenu(Icons.Filled.Audiotrack, "Audio", { vlc.audioTracks() }, { vlc.audioTrack() }, { vlc.setAudioTrack(it) }, ::poke)
                    TrackMenu(Icons.Filled.Subtitles, "Ondertitels", { vlc.subtitleTracks() }, { vlc.subtitleTrack() }, { vlc.setSubtitleTrack(it) }, ::poke)
                    IconButton(onClick = { WindowCtl.toggleFullscreen(); poke() }) {
                        Icon(if (WindowCtl.isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, "Volledig scherm", tint = Color.White)
                    }
                }
                Text("Spatie = pauze · ←/→ = 10 s · ↑/↓ = volume · F = volledig scherm · M = geluid · Esc = terug", color = Z.dim, fontSize = 11.sp)
            }
        }

        if (error != null) {
            Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(40.dp)) {
                    Text(error!!, color = Color.White, fontSize = 18.sp)
                    Spacer(Modifier.padding(8.dp))
                    LukuButton("Andere bron kiezen") { nav.back() }
                }
            }
        } else if (stalled) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(40.dp)) {
                    Text("Deze bron komt niet op gang", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Na 20 seconden is er nog niets binnen. Er delen te weinig mensen deze bron. Kies een bron met meer 👤.",
                        color = Z.dim, fontSize = 15.sp, modifier = Modifier.padding(vertical = 14.dp),
                    )
                    LukuButton("Andere bron kiezen") { nav.back() }
                }
            }
        }
    }
}

@Composable
private fun TrackMenu(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tracks: () -> List<Track>,
    current: () -> Int,
    select: (Int) -> Unit,
    poke: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf(emptyList<Track>()) }
    var cur by remember { mutableIntStateOf(-1) }
    Box {
        IconButton(onClick = { list = tracks(); cur = current(); open = true; poke() }) { Icon(icon, label, tint = Color.White) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (list.isEmpty()) DropdownMenuItem(text = { Text("Geen keuze beschikbaar") }, onClick = { open = false })
            list.forEach { t ->
                DropdownMenuItem(text = { Text((if (t.id == cur) "✓  " else "     ") + t.name) }, onClick = { select(t.id); open = false; poke() })
            }
        }
    }
}

/** Ondertitels vooraf zelf ophalen (max. 6 s per stuk) en als lokale bestanden bewaren. */
private suspend fun downloadSubs(list: List<SubtitleItem>): List<Pair<SubtitleItem, File>> =
    kotlinx.coroutines.coroutineScope {
        val dir = File(AppDirs.cache, "subs").apply { deleteRecursively(); mkdirs() }
        val client = com.maluku.luku.data.Net.client.newBuilder().callTimeout(6, java.util.concurrent.TimeUnit.SECONDS).build()
        list.mapIndexed { i, s ->
            async {
                runCatching {
                    val req = okhttp3.Request.Builder().url(s.url).header("User-Agent", "TeyfeyLuku/0.1").build()
                    client.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return@runCatching null
                        val bytes = res.body?.bytes() ?: return@runCatching null
                        if (bytes.size < 50) return@runCatching null
                        val head = String(bytes, 0, minOf(bytes.size, 16))
                        val f = File(dir, "sub$i." + if (head.contains("WEBVTT")) "vtt" else "srt")
                        f.writeBytes(bytes)
                        s to f
                    }
                }.getOrNull()
            }
        }.map { it.await() }.filterNotNull()
    }

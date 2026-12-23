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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import com.maluku.luku.data.Meta
import com.maluku.luku.data.Video
import com.maluku.luku.data.stillFor
import com.maluku.luku.party.PartyPlace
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
    var playAsked by remember { mutableStateOf(false) }
    val next = info.next
    val party = app.party
    val suppressUntil = remember { longArrayOf(0L) }
    val loadedOnce = remember { booleanArrayOf(false) }
    val lastOwnAction = remember { longArrayOf(0L) }
    val lastGroupCommand = remember { longArrayOf(0L) }

    // Bediening: zichtbaar bij muisbeweging of toets, na 3,5 s weer weg
    var controlsTick by remember { mutableIntStateOf(0) }
    var controls by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<String?>(null) }
    var lastPanel by remember { mutableStateOf("subs") }
    fun poke() { controls = true; controlsTick++ }
    LaunchedEffect(controlsTick, panel) { delay(3_500); if (panel == null) controls = false }
    LaunchedEffect(panel) { panel?.let { lastPanel = it } }
    LaunchedEffect(error) { error?.let { com.maluku.luku.data.ErrorLog.add("Speler", it) } }
    LaunchedEffect(stalled) { if (stalled) com.maluku.luku.data.ErrorLog.add("Speler", "bron komt niet op gang (20 s niets binnen)") }
    var meta by remember(info.metaId) { mutableStateOf(app.stremio.cachedMeta(info.type, info.metaId)) }
    LaunchedEffect(info.metaId) { meta = runCatching { app.stremio.meta(info.type, info.metaId) }.getOrNull() ?: meta }
    val video = meta?.videos?.firstOrNull { it.id == info.videoId }

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var seeking by remember { mutableStateOf(false) }
    var seekValue by remember { mutableFloatStateOf(0f) }

    /** Opdracht van de groep uitvoeren (pauze/play/spoelen). */
    fun applyGroup(paused: Boolean, time: Double, action: String, by: String?) {
        if (!loadedOnce[0] || vlc.duration() <= 0) return
        // Onmogelijke tijd (NaN of voorbij het einde) negeren: anders sprong iedereen naar het einde / volgende aflevering
        if (time.isNaN() || time < 0 || time * 1000 > vlc.duration() + 5_000) return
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

    // Waar we het laatst naartoe sprongen: VLC geeft na een sprong heel even nog de oude tijd terug,
    // dus bij snel 2x drukken telt elke druk nu echt 10 s extra.
    val lastSeek = remember { longArrayOf(0L, 0L) }
    fun nowPos(): Long = if (System.currentTimeMillis() - lastSeek[0] < 1500) lastSeek[1] else vlc.position()

    fun seek(ms: Long) {
        val d = vlc.duration()
        val t = (if (d > 0) ms.coerceAtMost(d - 1000) else ms).coerceAtLeast(0)
        lastSeek[0] = System.currentTimeMillis()
        lastSeek[1] = t
        vlc.seekTo(t)
        position = t
        sendOwn("seek", vlc.isPaused(), t)
        poke()
    }

    /** 10 s (of [delta]) verder of terug vanaf de echte plek. */
    fun skip(delta: Long) {
        seek(nowPos() + delta)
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

    /** Een andere aflevering spelen: dezelfde add-on en kwaliteit als nu, als die er is. */
    fun playEpisode(videoId: String, label: String) {
        if (nextBusy) return
        nextBusy = true
        notice = "Aflevering zoeken…"
        scope.launch {
            saveProgress(true)
            val list = runCatching { app.stremio.streams(info.type, videoId) }.getOrDefault(emptyList())
            val pick = list.firstOrNull { it.addonName == stream.addonName && it.quality == stream.quality }
                ?: list.firstOrNull { it.quality == stream.quality }
                ?: list.firstOrNull()
            val nextInfo = info.copy(videoId = videoId, label = label)
            nav.updateStreamsBelow(nextInfo)
            if (pick != null) nav.replace(Screen.Player(pick, nextInfo)) else nav.replace(Screen.Streams(nextInfo))
        }
    }

    fun playNext() {
        val n = next ?: return
        playEpisode(n.first, n.second)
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
        // App sluiten tijdens het kijken: eerst de plek opslaan (daarna is VLC al gestopt en weet hij de tijd niet meer)
        PlayerHooks.beforeClose = { saveProgress(true) }
        // Onthouden hoe het venster was vóór de speler (niet opnieuw bij wisselen van bron/aflevering)
        if (PlayerWindow.fullBefore == null) PlayerWindow.fullBefore = WindowCtl.isFullscreen
        if (!vlc.external) WindowCtl.setFullscreen(true)
        onDispose {
            party.onPlayback = null
            vlc.onFirstPlay = null
            PlayerHooks.beforeClose = null
            saveProgress(true)
            // Eerst de film-stroom afsluiten, zodat VLC niet blijft wachten op stukjes die nooit komen
            // (daardoor liep de app vast bij het weggaan uit de speler), daarna VLC stoppen (op een eigen thread).
            StreamServer.stream = null
            app.torrents.stop()
            vlc.stop()
            // Alleen terug naar een gewoon venster als je de speler echt verlaat
            // (bij een andere bron of aflevering knipperde het venster anders even)
            if (nav.current !is Screen.Player) {
                if (PlayerWindow.fullBefore == false) WindowCtl.setFullscreen(false)
                PlayerWindow.fullBefore = null
            }
        }
    }

    LaunchedEffect(startStream) {
        val startedAt = System.currentTimeMillis()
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
            // Minstens 1,5 s en tot ±5 s na het begin op ondertitels wachten (bron die meteen klaar is: anders vaak geen)
            val subs = withTimeoutOrNull(maxOf(1_500L, 5_000L - (System.currentTimeMillis() - startedAt))) { subsJob.await() } ?: emptyList()
            if (!subsJob.isCompleted) subsJob.cancel()
            if (url == null) { error = "Deze bron heeft geen link."; return@LaunchedEffect }
            vlc.play(url, resume, subs.map { it.second }, info.label)
            playAsked = true
            if (resume > 0) notice = "Verder vanaf " + formatTime(resume)
            val langs = listOf("nl" to "NL", "en" to "EN", "es" to "ES").filter { (c, _) -> subs.any { it.first.lang == c } }.joinToString(", ") { it.second }
            notice = (notice?.let { "$it · " } ?: "") + if (langs.isEmpty()) "Geen losse ondertitels gevonden" else "Ondertitels gevonden: $langs"
            poke()
        } catch (e: Exception) {
            error = foutTekst(e)
        }
    }

    // Elke halve seconde: tijd, status, volgende-aflevering-knop, party-sync en voortgang opslaan
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            if (!seeking) position = nowPos() // na een sprong niet even terugspringen naar de oude tijd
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
            // Nog nooit beeld gehad: de bron is stuk, niet "afgelopen". Eerst sprong hij dan naar de volgende aflevering,
            // die ook stuk was, en zo door tot de allerlaatste.
            if (!started) {
                error = "Deze bron speelt niet af. Kies een andere bron."
                return@LaunchedEffect
            }
            // Echt het einde? Of hield de bron midden in de film op met sturen (VLC zegt dan ook "klaar")?
            // Dan niet naar de volgende aflevering springen, maar zeggen wat er is.
            val nearEnd = duration <= 0 || position >= duration - 180_000 || position >= duration * 0.9
            if (!nearEnd) {
                error = "De bron hield op met sturen (bij ${formatTime(position)}). Kies een andere bron; je plek is bewaard."
                return@LaunchedEffect
            }
            saveProgress(true)
            if (next != null) playNext()
        }
    }
    // Pas naar VLC-fouten kijken als DEZE film aan VLC gegeven is: eerst gaf de fout van de vorige bron
    // meteen weer een foutmelding bij de nieuwe bron, en een fout vóór het eerste beeld liet hem eeuwig laden.
    LaunchedEffect(vlc.error, playAsked) { if (playAsked) vlc.error?.let { error = it } }
    // Mac: VLC-venster zelf gesloten → terug naar de app
    val startClosed = remember { vlc.closedByUser }
    LaunchedEffect(vlc.closedByUser) { if (vlc.closedByUser > startClosed) nav.back() }

    val loading = !started || (vlc.buffering && !vlc.playing)
    LaunchedEffect(loading, started) { if (started && loading && error == null) { delay(8_000); if (error == null) com.maluku.luku.data.ErrorLog.add("Speler", "film stond langer dan 8 tellen stil om te laden") } }
    LaunchedEffect(notice, loading) {
        if (notice != null && !loading) { delay(6000); notice = null }
    }

    BackHandler { nav.back() }
    BackHandler(enabled = panel != null) { panel = null }

    var muted by remember { mutableStateOf(false) }
    LaunchedEffect(muted) { vlc.setMuted(muted) }
    fun toggleMute() { muted = !muted; Toaster.show(tr(if (muted) "Geluid uit" else "Geluid aan")); poke() }

    // Party gestart vanuit de speler: deze film meteen aan de anderen doorgeven
    LaunchedEffect(party.code, party.connected) {
        if (party.active && party.connected && party.canControl) {
            party.sendPlace(PartyPlace.Player(stream, info, emptyList()))
            // Alleen als de groep nog geen tijd heeft: na een korte storing trok je anders iedereen naar jouw (oude) plek
            if (started && party.groupTime() == null) party.sendPlayback(vlc.isPaused(), vlc.position() / 1000.0, "sync")
        }
    }

    val focus = remember { FocusRequester() }
    // Ook na het sluiten van een paneel of het verdwijnen van de knoppen: anders deden spatie en de pijltjes niets meer
    LaunchedEffect(panel, controls) {
        if (panel == null) {
            if (started) delay(50)
            runCatching { focus.requestFocus() }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).testTag("speler") // naamplaatje voor de controle-robot
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                poke()
                if (panel != null) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.Spacebar, Key.K, Key.Enter -> { togglePause(); true }
                    Key.DirectionLeft, Key.J -> { skip(-10_000); true }
                    Key.DirectionRight, Key.L -> { skip(10_000); true }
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

        if (!started && error == null) {
            LoadingCover(info, video, meta, status)
        } else if (loading && error == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(54.dp))
                if (torrent != null) Text(status, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp).background(Color(0x99000000), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 6.dp))
            }
        }

        // ---------- Bediening (Nuvio-stijl) ----------
        if ((controls || vlc.external) && started && error == null) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xB0000000), 0.25f to Color(0x30000000), 0.6f to Color(0x30000000), 1f to Color(0xD0000000))))
            // Rechtsboven: bron wisselen, party, volledig scherm, terug
            Row(Modifier.align(Alignment.TopEnd).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlainIcon(Icons.Filled.SwapHoriz, "Andere bron") { panel = "sources" }
                PlainIcon(Icons.Filled.Groups, "Samen kijken", tint = if (party.active) Color(0xFF7CFFB2) else Color.White) { panel = "party" }
                PlainIcon(if (WindowCtl.isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, "Volledig scherm") { WindowCtl.toggleFullscreen(); poke() }
                PlainIcon(Icons.AutoMirrored.Filled.ArrowBack, "Terug") { nav.back() }
            }
            // Midden: 10 s terug, play/pauze, 10 s verder
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(56.dp)) {
                PlainIcon(Icons.Filled.Replay10, "10 seconden terug", size = 60.dp) { skip(-10_000) }
                PlainIcon(if (vlc.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Pauze", size = 90.dp) { togglePause() }
                PlainIcon(Icons.Filled.Forward10, "10 seconden verder", size = 60.dp) { skip(10_000) }
            }
            // Onder: titel, tijdbalk, knoppen
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 40.dp, vertical = 22.dp)) {
                Text(info.name, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = if (video != null) "S${video.season} E${video.episode} • ${video.title}" else info.label.removePrefix(info.name).removePrefix(" · ").ifBlank { null }
                if (sub != null) Text(sub, color = Color(0xFFCCCCCC), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                SeekBar(position, duration, onTouch = { poke() }) { seek(it) }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (next != null) PlainIcon(Icons.Filled.SkipNext, "Volgende aflevering") { playNext() }
                        PlainIcon(Icons.Filled.ClosedCaption, "Ondertitels") { panel = "subs" }
                        PlainIcon(Icons.Filled.Audiotrack, "Geluid") { panel = "audio" }
                        PlainIcon(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, "Geluid aan/uit") { toggleMute() }
                        if (info.type == "series") PlainIcon(Icons.Filled.VideoLibrary, "Afleveringen") { panel = "episodes" }
                        Spacer(Modifier.width(14.dp))
                        Text("Spatie = pauze · ←/→ = 10 s · ↑/↓ = volume · F = volledig scherm · M = geluid · Esc = terug", color = Color(0xFF8A8A8A), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("${formatTime(position)} / ${formatTime(duration)}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Melding bovenin (Verder vanaf…, Ondertitels gevonden…)
        notice?.let { n ->
            Text(
                n,
                color = Color.White,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 26.dp, start = 260.dp, end = 260.dp)
                    .background(Color(0xE0262626), RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }

        // ---------- volgende aflevering
        if (showNext && error == null && next != null) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 40.dp, bottom = if (controls) 170.dp else 40.dp)) {
                LukuButton(if (nextBusy) "Laden…" else "Volgende aflevering", icon = Icons.Filled.SkipNext) { playNext() }
            }
        }

        if (error != null) {
            Problem(error!!) { panel = "sources" }
        } else if (stalled) {
            Problem("Deze bron komt niet op gang", "Na 20 seconden is er nog niets binnen. Er delen te weinig mensen deze bron. Kies een bron met meer 👤.") { panel = "sources" }
        }

        // ---------- Panelen die van rechts inschuiven ----------
        if (panel != null) {
            Box(Modifier.fillMaxSize().background(Color(0x88000000)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { panel = null })
        }
        AnimatedVisibility(
            visible = panel != null,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            val p = panel ?: lastPanel
            Column(
                Modifier.fillMaxHeight().fillMaxWidth(if (p == "sources" || p == "episodes") 0.42f else 0.36f)
                    .background(Color(0xF71C1C1C), RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(start = 24.dp, end = 24.dp, top = 22.dp),
            ) {
                val title = when (p) {
                    "episodes" -> "Afleveringen"; "sources" -> "Bronnen"; "subs" -> "Ondertitels"; "audio" -> "Geluid"; else -> "Samen kijken"
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 14.dp)) {
                    Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                    Chip("Sluiten", false) { panel = null }
                }
                when (p) {
                    "episodes" -> EpisodesPanel(meta, info.videoId) { v -> panel = null; playEpisode(v.id, "${info.name} · ${v.label}") }
                    "sources" -> SourcesPanel(info, video, stream) { s -> panel = null; if (s != stream || error != null || stalled) nav.replace(Screen.Player(s, info, attempt = System.nanoTime())) }
                    "subs" -> TrackPanel("Kies ondertitels", { vlc.subtitleTracks() }, { vlc.subtitleTrack() }) { vlc.setSubtitleTrack(it) }
                    "audio" -> {
                        TrackPanel("Geluidssporen", { vlc.audioTracks() }, { vlc.audioTrack() }) { vlc.setAudioTrack(it) }
                    }
                    else -> PartyPanel()
                }
            }
        }
    }
}

/** Hoe het venster was vóór de speler opende. */
private object PlayerWindow {
    var fullBefore: Boolean? = null
}

/** Icoon zonder achtergrond (dun en wit, zoals Nuvio). */
@Composable
private fun PlainIcon(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(modifier.size(size).tv(CircleShape, onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = tr(label), tint = tint, modifier = Modifier.size(size * 0.62f))
    }
}

/** Dunne afgeronde tijdbalk: klikken of slepen om te spoelen. */
@Composable
private fun SeekBar(pos: Long, dur: Long, onTouch: () -> Unit, onSeek: (Long) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(26.dp)
            .pointerInput(dur) {
                detectTapGestures { o -> if (dur > 0) onSeek((o.x / size.width * dur).toLong().coerceIn(0, dur)) }
            }
            .pointerInput(dur) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f); onTouch() },
                    onDragEnd = { drag?.let { f -> if (dur > 0) onSeek((f * dur).toLong()) }; drag = null },
                    onDragCancel = { drag = null },
                ) { change, amount ->
                    change.consume()
                    drag = ((drag ?: 0f) + amount / size.width).coerceIn(0f, 1f)
                    onTouch()
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val f = drag ?: if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
        val h = if (drag != null) 7.dp else 4.dp
        Box(Modifier.fillMaxWidth().height(h).background(Color(0x55FFFFFF), RoundedCornerShape(h)))
        Box(Modifier.fillMaxWidth(f).height(h).background(Color.White, RoundedCornerShape(h)))
        if (drag != null && dur > 0) {
            Text(
                formatTime((f * dur).toLong()),
                color = Color.Black,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = (maxWidth * f - 24.dp).coerceAtLeast(0.dp)).background(Color.White, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** Laadscherm: beeld van de aflevering, titel, en hoe snel de bron binnenkomt. */
@Composable
private fun LoadingCover(info: PlayInfo, video: Video?, meta: Meta?, status: String) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val img = video?.thumbnail ?: meta?.background ?: stillFor(info.type, info.metaId, info.videoId)
        AsyncImage(model = img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)))
        Column(Modifier.align(Alignment.Center).padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            LogoOrTitle(info.metaId + "p", meta?.logo ?: logoFor(info.metaId), info.name, 110.dp, Alignment.Center)
            if (video != null) Text("S${video.season} E${video.episode} • ${video.title}", color = Color(0xFFDDDDDD), fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(18.dp))
            Text(
                status,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.background(Color(0x99262626), RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Problem(title: String, text: String? = null, onPick: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(40.dp)) {
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (text != null) Text(text, color = Z.dim, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 14.dp))
            Spacer(Modifier.height(12.dp))
            LukuButton("Andere bron kiezen", onClick = onPick)
        }
    }
}

@Composable
private fun EpisodesPanel(meta: Meta?, currentId: String, onPick: (Video) -> Unit) {
    if (meta == null) { Loading(); return }
    val cur = meta.videos.firstOrNull { it.id == currentId }
    var season by remember { mutableIntStateOf(cur?.season ?: meta.seasons.firstOrNull { it > 0 } ?: 1) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        items(meta.seasons.size) { i ->
            val s = meta.seasons[i]
            Chip(if (s == 0) "Extra's" else "Seizoen $s", s == season) { season = s }
        }
    }
    val eps = meta.videos.filter { it.season == season }
    val start = eps.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    LazyColumn(
        state = rememberLazyListState(start),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        items(eps.size) { i ->
            val v = eps[i]
            val on = v.id == currentId
            Row(
                Modifier.fillMaxWidth()
                    .tv(RoundedCornerShape(16.dp)) { onPick(v) }
                    .border(if (on) 2.dp else 0.dp, if (on) Color.White else Color.Transparent, RoundedCornerShape(16.dp))
                    .background(Color(0xFF262626), RoundedCornerShape(16.dp))
                    .padding(8.dp),
            ) {
                Box(Modifier.width(150.dp).height(84.dp).clip(RoundedCornerShape(10.dp)).background(Z.panel)) {
                    if (v.thumbnail != null) AsyncImage(model = v.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    EpBadge("S${v.season} E${v.episode}", Modifier.padding(5.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(v.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    niceDate(v.released)?.let { Text(it, color = Z.dim, fontSize = 12.sp) }
                    if (v.description != null) Text(v.description, color = Z.dim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun SourcesPanel(info: PlayInfo, video: Video?, playing: StreamItem, onPick: (StreamItem) -> Unit) {
    val app = App.instance
    var retry by remember { mutableIntStateOf(0) }
    val (found, done) = rememberStreams(info.type, info.videoId, retry)
    var addon by remember { mutableStateOf<String?>(null) }
    val free = remember { app.torrents.freeBytes() }
    val addons = remember(found.size) { found.map { it.addonName }.distinct() }
    val shown = if (addon == null) found else found.filter { it.addonName == addon }
    val groups = remember(shown.size, addon) { qualityGroups(shown) }
    if (video != null) Text("S${video.season} E${video.episode} • ${video.title}", color = Z.dim, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        item { RoundIcon(Icons.Filled.Refresh, "Opnieuw zoeken", size = 38.dp) { addon = null; retry++ } }
        item { Chip("Alle", addon == null) { addon = null } }
        items(addons.size) { i -> Chip(addons[i], addon == addons[i]) { addon = addons[i] } }
    }
    var quality by remember { mutableStateOf<String?>(qualityOf(playing)) }
    val sel = pickQuality(groups, quality, shown)
    QualityTabs(groups, sel?.first, 0.dp) { quality = it }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        streamGroups(listOfNotNull(sel), 0.dp, free, playing, headers = false, onPick = onPick)
        if (!done) item { Text(if (found.isEmpty()) "Bronnen zoeken bij je add-ons…" else "Meer bronnen laden…", color = Z.dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 14.dp)) }
        else if (found.isEmpty()) item { Text("Geen bronnen gevonden.", color = Z.dim, modifier = Modifier.padding(vertical = 14.dp)) }
    }
}

/** Lijst met sporen van VLC (ondertitels of geluid); de huidige is een witte kaart met ✓. */
@Composable
private fun TrackPanel(label: String, tracks: () -> List<Track>, current: () -> Int, select: (Int) -> Unit) {
    var list by remember { mutableStateOf(tracks()) }
    var cur by remember { mutableIntStateOf(current()) }
    // VLC kent nieuwe sporen soms pas na een paar seconden: even opnieuw kijken
    LaunchedEffect(Unit) { repeat(5) { delay(1000); list = tracks(); cur = current() } }
    Text(label, color = Z.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
    if (list.isEmpty()) Text("Geen keuze beschikbaar", color = Z.dim, fontSize = 14.sp)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(list.size) { i ->
            val t = list[i]
            val on = t.id == cur
            Row(
                Modifier.fillMaxWidth()
                    .tv(RoundedCornerShape(16.dp)) { select(t.id); cur = t.id }
                    .background(if (on) Color.White else Color(0xFF262626), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t.name, color = if (on) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (on) Text("✓", color = Color.Black, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Samen kijken vanuit de speler: party starten of zien wie er meekijkt. */
@Composable
private fun PartyPanel() {
    val app = App.instance
    val party = app.party
    if (!party.active) {
        Text(
            "Start een party en stuur de code naar je vrienden. Dan kijken jullie deze film samen: pauze en spoelen gaan bij iedereen.",
            color = Z.dim,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(16.dp))
        LukuButton(if (party.connecting) "Verbinden…" else "Party starten", icon = Icons.Filled.Groups) {
            party.create(app.prefs.partyName.ifBlank { "MALUKU" })
        }
        party.error?.let { Text(it, color = Z.bad, modifier = Modifier.padding(top = 10.dp)) }
        Spacer(Modifier.height(12.dp))
        Text("Meedoen met een code? Ga naar het tabblad Samen.", color = Z.dim, fontSize = 13.sp)
        return
    }
    Column(
        Modifier.fillMaxWidth().background(Color(0xFF262626), RoundedCornerShape(18.dp)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Party-code", color = Z.dim, fontSize = 13.sp)
        Text(party.code ?: "", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
        Text(if (party.connected) "Stuur deze code naar je vrienden" else "Opnieuw verbinden…", color = Z.dim, fontSize = 12.sp)
    }
    Spacer(Modifier.height(12.dp))
    Text("In de party (${party.members.size})", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        items(party.members.size) { i ->
            val m = party.members[i]
            Text((if (m.host) "👑 " else "👤 ") + m.name + (if (m.id == party.myId) " (jij)" else ""), color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(vertical = 4.dp))
        }
        if (party.amHost) item {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Iedereen bedient", !party.hostOnly) { party.changeHostOnly(false) }
                Chip("Alleen ik", party.hostOnly) { party.changeHostOnly(true) }
            }
        }
        if (party.chat.isNotEmpty()) {
            item { Text("Chat", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)) }
            val last = party.chat.takeLast(6)
            items(last.size) { i -> Text(last[i], color = Color(0xFFDDDDDD), fontSize = 14.sp) }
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

/** Voor Main.kt: wat de speler nog moet doen vlak voordat de app sluit. */
object PlayerHooks {
    @Volatile var beforeClose: (() -> Unit)? = null
}

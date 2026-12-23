package com.maluku.luku.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.media.audiofx.LoudnessEnhancer
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.maluku.luku.App
import com.maluku.luku.data.Meta
import com.maluku.luku.data.PlayInfo
import com.maluku.luku.data.StreamItem
import com.maluku.luku.data.SubtitleItem
import com.maluku.luku.data.Video
import com.maluku.luku.data.stillFor
import com.maluku.luku.party.PartyPlace
import com.maluku.luku.player.Players
import com.maluku.luku.torrent.TorrentStream
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

@Composable
fun PlayerScreen(nav: Nav, startStream: StreamItem, info: PlayInfo, race: List<StreamItem> = emptyList()) {
    // Bij een race weten we pas na het starten welke bron gewonnen heeft
    var stream by remember { mutableStateOf(startStream) }
    val ctx = LocalContext.current
    val app = App.instance
    val tv = isTv()
    val scope = rememberCoroutineScope()
    val player = remember { Players.create(ctx) }
    var status by remember { mutableStateOf("Starten…") }
    var error by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    var torrent by remember { mutableStateOf<TorrentStream?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var showNext by remember { mutableStateOf(false) }
    var debug by remember { mutableStateOf("") }
    var stalled by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("start") }
    var nextBusy by remember { mutableStateOf(false) }
    val next = info.next
    val party = app.party
    // Na een opdracht van een ander: eigen veranderingen even niet terugsturen
    val suppressUntil = remember { longArrayOf(0L) }
    val loadedOnce = remember { booleanArrayOf(false) }
    val lastOwnAction = remember { longArrayOf(0L) }
    val lastGroupCommand = remember { longArrayOf(0L) }
    // App niet in beeld (Home-knop)? Dan niet spelen, niets van de party uitvoeren en niets doorsturen.
    val away = remember { booleanArrayOf(false) }
    val playOnReturn = remember { booleanArrayOf(false) }

    // ---- Bediening (Nuvio-stijl) ----
    var controls by remember { mutableStateOf(true) }
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var panel by remember { mutableStateOf<String?>(null) }
    var lastPanel by remember { mutableStateOf("subs") }
    var locked by remember { mutableStateOf(false) }
    var lockHint by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var resize by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var speed by remember { mutableFloatStateOf(1f) }
    var boost by remember { mutableIntStateOf(0) }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }
    val playFocus = remember { FocusRequester() }
    val enhancer = remember { arrayOfNulls<LoudnessEnhancer>(1) }

    var meta by remember(info.metaId) { mutableStateOf(app.stremio.cachedMeta(info.type, info.metaId)) }
    LaunchedEffect(info.metaId) { meta = runCatching { app.stremio.meta(info.type, info.metaId) }.getOrNull() ?: meta }
    val video = meta?.videos?.firstOrNull { it.id == info.videoId }

    fun poke() {
        lastTouch = System.currentTimeMillis()
        controls = true
    }

    /** Opdracht van de groep uitvoeren (pauze/play/spoelen). */
    fun applyGroup(paused: Boolean, time: Double, action: String, by: String?) {
        if (away[0]) return // bij terugkomen halen we de groep weer in
        if (player.duration == C.TIME_UNSET) return // video nog niet geladen; gebeurt zodra hij klaar is
        // Onmogelijke tijd (NaN of voorbij het einde) negeren: anders sprong iedereen naar het einde / volgende aflevering
        if (time.isNaN() || time < 0 || time * 1000 > player.duration + 5_000) return
        val nowT = System.currentTimeMillis()
        if (action == "sync") {
            // Het regelmatige "hier ben ik" van de host niet gebruiken vlak na een eigen actie
            // (anders trekt een oud bericht je terug naar waar je net vandaan spoelde), en niet tijdens laden.
            if (nowT - lastOwnAction[0] < 8000) return
            if (player.playbackState == Player.STATE_BUFFERING) return
        } else {
            lastGroupCommand[0] = nowT
        }
        val diff = kotlin.math.abs(player.currentPosition / 1000.0 - time)
        val needPause = player.playWhenReady == paused
        val needSeek = (action == "sync" && diff > 3) || (action != "sync" && diff > 1.5)
        if (needPause || needSeek) suppressUntil[0] = nowT + 1500
        if (needPause) player.playWhenReady = !paused
        if (needSeek) player.seekTo((time * 1000).toLong())
        if (by != null) {
            val label = when (action) { "pause" -> "heeft gepauzeerd ⏸"; "play" -> "drukte op play ▶️"; "seek" -> "heeft gespoeld ⏩"; else -> null }
            if (label != null) party.notice = "$by $label"
        }
    }

    fun sendOwn(action: String) {
        if (!party.active || System.currentTimeMillis() < suppressUntil[0]) return
        if (!party.canControl) {
            party.groupTime()?.let { (p, t) -> applyGroup(p, t, "join", null) }
            party.notice = "Alleen de host bedient nu"
            return
        }
        lastOwnAction[0] = System.currentTimeMillis()
        party.sendPlayback(!player.playWhenReady, player.currentPosition / 1000.0, action)
    }

    // Voortgang bijhouden (voor Verder kijken)
    val lastSave = remember { longArrayOf(0L, System.currentTimeMillis()) } // [laatste push-tijd, laatste meting]
    fun saveProgress(pushNow: Boolean) {
        val p = player.currentPosition
        val d = player.duration
        if (d == C.TIME_UNSET || d <= 0 || p <= 0) return
        val nowT = System.currentTimeMillis()
        val watched = if (player.isPlaying) (nowT - lastSave[1]).coerceIn(0, 60_000) else 0
        lastSave[1] = nowT
        app.library.updateProgress(info, p, d, watched, pushNow)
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
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) sendOwn(if (playWhenReady) "play" else "pause")
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK && loadedOnce[0]) sendOwn("seek")
            }

            override fun onTracksChanged(t: Tracks) {
                tracks = t
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && !loadedOnce[0]) {
                    loadedOnce[0] = true
                    ready = true
                    // Samen kijken: meteen naar de plek van de groep, of als eerste de plek doorgeven
                    if (party.active && !away[0]) {
                        val g = party.groupTime()
                        if (g != null) applyGroup(g.first, g.second, "join", null)
                        else if (party.canControl) party.sendPlayback(false, player.currentPosition / 1000.0, "sync")
                        else party.requestState()
                    }
                }
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_ENDED && !loadedOnce[0]) {
                    error = "Deze bron speelt niet af. Kies een andere bron." // nooit beeld gehad: niet door naar de volgende aflevering
                } else if (state == Player.STATE_ENDED) {
                    // Echt het einde? (Hield de bron midden in de film op, dan niet naar de volgende aflevering springen.)
                    val d = player.duration
                    val p = player.currentPosition
                    val nearEnd = d == C.TIME_UNSET || d <= 0 || p >= d - 180_000 || p >= d * 9 / 10
                    if (!nearEnd) {
                        error = "De bron hield op met sturen (bij ${formatTime(p)}). Kies een andere bron; je plek is bewaard."
                    } else {
                        saveProgress(true)
                        if (next != null) playNext()
                    }
                }
            }

            override fun onPlayerError(e: PlaybackException) {
                com.maluku.luku.data.ErrorLog.add("Speler", "${e.errorCodeName} ${e.cause?.javaClass?.simpleName.orEmpty()}")
                error = "Afspelen mislukt: " + spelerFout(e)
            }
        }
        player.addListener(listener)
        party.onPlayback = { p, t, a, by -> applyGroup(p, t, a, by) }
        onDispose {
            party.onPlayback = null
            saveProgress(true)
            player.removeListener(listener)
            runCatching { enhancer[0]?.release() }
            // Eerst de torrent dicht, zodat de speler niet blijft wachten op stukjes die nooit komen
            app.torrents.stop()
            player.release()
        }
    }

    // App verlaten (Home-knop op telefoon of afstandsbediening): pauzeren en plek opslaan.
    // Eerst speelde de film (met geluid) op de achtergrond door. Bij een party alleen bij jezelf pauzeren.
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_START && away[0]) {
                away[0] = false
                // Terug in de app: de party inhalen, of een film starten die nog aan het laden was toen je wegging
                val g = if (party.active) party.groupTime() else null
                if (g != null) applyGroup(g.first, g.second, "join", null)
                else if (playOnReturn[0]) { suppressUntil[0] = System.currentTimeMillis() + 1500; player.playWhenReady = true }
                playOnReturn[0] = false
            }
            if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                away[0] = true
                if (player.playWhenReady) {
                    if (!loadedOnce[0]) playOnReturn[0] = true // was nog aan het laden: straks gewoon beginnen
                    suppressUntil[0] = System.currentTimeMillis() + 1500 // niet doorsturen naar de party
                    player.playWhenReady = false
                }
                saveProgress(true)
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    // Telefoon: liggend en schermvullend tijdens het kijken
    val view = LocalView.current
    DisposableEffect(tv) {
        val act = ctx as? Activity
        val ctl = act?.window?.let { WindowCompat.getInsetsController(it, view) }
        if (PlayerWindow.orientationBefore == null) PlayerWindow.orientationBefore = act?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (!tv && act != null) {
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ctl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            // Alleen terugdraaien als je de speler echt verlaat (niet bij een andere bron/aflevering: dan draaide het scherm even)
            if (nav.current !is Screen.Player) {
                if (!tv && act != null) {
                    act.requestedOrientation = PlayerWindow.orientationBefore ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    ctl?.show(WindowInsetsCompat.Type.systemBars())
                }
                PlayerWindow.orientationBefore = null
            }
        }
    }

    LaunchedEffect(startStream) {
        val startedAt = System.currentTimeMillis()
        try {
            val resume = app.library.resumeFor(info.metaId, info.videoId).let { if (it < 5_000) 0L else it }
            // Ondertitels tegelijk ophalen, terwijl de torrent start
            val subsJob = async(kotlinx.coroutines.Dispatchers.IO) {
                withTimeoutOrNull(10_000) {
                    val list = runCatching { app.stremio.subtitles(info.type, info.videoId) }.getOrNull() ?: emptyList()
                    downloadSubs(ctx, list)
                } ?: emptyList<SubtitleItem>()
            }
            var t: TorrentStream? = null
            if (race.size > 1) {
                stage = "race met ${race.size} bronnen"
                val (wi, won) = app.torrents.openRace(race.map { Triple(it.infoHash!!, it.fileIdx, it.trackers) }) { status = it }
                stream = race[wi]
                t = won
                torrent = won
                notice = "🏁 Bron ${wi + 1} was het snelst"
            } else if (stream.isTorrent) {
                t = app.torrents.open(stream.infoHash!!, stream.fileIdx, stream.trackers) { status = it }
                torrent = t
            }
            status = "Bufferen…"
            stage = "ondertitels ophalen"
            // Even op de ondertitels wachten: minstens 1,5 s, en tot ±5 s na het begin (bij een bron die meteen klaar is
            // kregen de ondertitels anders maar 1,5 s en kwamen ze vaak niet mee)
            val waitSubs = maxOf(1_500L, 5_000L - (System.currentTimeMillis() - startedAt))
            val subs = withTimeoutOrNull(waitSubs) { subsJob.await() } ?: emptyList<SubtitleItem>()
            if (!subsJob.isCompleted) subsJob.cancel()
            stage = "speler gestart (${subs.size} ondertitels)"
            Players.play(player, t, stream.url, subs, resume)
            if (away[0]) {
                // App verlaten tijdens het laden: niet op de achtergrond met geluid beginnen
                suppressUntil[0] = System.currentTimeMillis() + 1500
                player.playWhenReady = false
                playOnReturn[0] = true
            }
            if (resume > 0) notice = "Verder vanaf " + formatTime(resume)
            val langs = listOf("nl" to "NL", "en" to "EN", "es" to "ES").filter { (c, _) -> subs.any { it.lang == c } }.joinToString(", ") { it.second }
            notice = (notice?.let { "$it · " } ?: "") + if (langs.isEmpty()) "Geen losse ondertitels gevonden" else "Ondertitels gevonden: $langs"
        } catch (e: Exception) {
            error = foutTekst(e)
        }
    }

    // Status tijdens bufferen, voortgang opslaan, en de knop "Volgende aflevering" in de laatste 90 seconden
    LaunchedEffect(torrent) {
        var tick = 0
        while (true) {
            torrent?.let { status = it.stats(); debug = it.debug() }
            // Na 20 s nog niets binnen → deze bron wordt niet (genoeg) gedeeld
            stalled = torrent != null && tick >= 20 && torrent!!.downloaded() == 0L && !ready // (niet op tijd 0 letten: bij Hervat begint hij later)
            val st = when (player.playbackState) { Player.STATE_IDLE -> "IDLE"; Player.STATE_BUFFERING -> "BUFFERING"; Player.STATE_READY -> "READY"; else -> "ENDED" }
            debug = "Fase: $stage · speler $st · ${player.currentPosition / 1000}s · info na ${app.torrents.metaSeconds}s\n" + (torrent?.debug() ?: "gewone link")
            val d = player.duration
            showNext = next != null && d != C.TIME_UNSET && d > 0 && d - player.currentPosition < 90_000
            // Host geeft elke 5 s door waar hij is, zodat iedereen gelijk blijft lopen
            if (party.active && party.amHost && !away[0] && tick % 5 == 4 && loadedOnce[0] && player.playbackState == Player.STATE_READY &&
                System.currentTimeMillis() > suppressUntil[0] && System.currentTimeMillis() - lastGroupCommand[0] > 8000 &&
                System.currentTimeMillis() - lastOwnAction[0] > 3000
            ) party.sendPlayback(!player.playWhenReady, player.currentPosition / 1000.0, "sync")
            if (tick % 15 == 14) {
                val nowT = System.currentTimeMillis()
                val push = nowT - lastSave[0] > 60_000
                if (push) lastSave[0] = nowT
                saveProgress(push)
            }
            tick++
            delay(1000)
        }
    }

    // Tijdbalk bijwerken (4× per seconde)
    LaunchedEffect(Unit) {
        while (true) {
            pos = player.currentPosition
            dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
            playing = player.isPlaying
            delay(250)
        }
    }

    // Bediening na 4 s vanzelf verbergen (niet als er een paneel open is of als hij op pauze staat)
    LaunchedEffect(controls, lastTouch, panel, playing) {
        if (controls && panel == null && playing) {
            delay(4000)
            if (System.currentTimeMillis() - lastTouch >= 3900) { controls = false; more = false }
        }
    }
    LaunchedEffect(controls, ready) { if (tv && controls && ready && panel == null) { delay(50); runCatching { playFocus.requestFocus() } } }
    LaunchedEffect(panel) { panel?.let { lastPanel = it } }
    LaunchedEffect(buffering, ready) { if (ready && buffering) { delay(8_000); com.maluku.luku.data.ErrorLog.add("Speler", "film stond langer dan 8 tellen stil om te laden") } }
    LaunchedEffect(error) { error?.let { com.maluku.luku.data.ErrorLog.add("Speler", it) } }
    LaunchedEffect(stalled) { if (stalled) com.maluku.luku.data.ErrorLog.add("Speler", "bron komt niet op gang (20 s niets binnen)") }
    // Tv: selectie meteen in het menu zetten als het opent, en terug naar ⏯ als het sluit
    // (anders bleef de afstandsbediening hangen op de knoppen áchter het menu)
    val panelFocus = remember { FocusRequester() }
    LaunchedEffect(panel) {
        if (!tv) return@LaunchedEffect
        delay(350)
        if (panel != null) runCatching { panelFocus.requestFocus() }
        else if (controls && ready) runCatching { playFocus.requestFocus() }
    }
    LaunchedEffect(lockHint) { if (lockHint) { delay(2500); lockHint = false } }

    // Melding pas laten verdwijnen 6 s nadat het beeld er is (anders mis je hem tijdens het laden)
    LaunchedEffect(notice, buffering) {
        if (notice != null && !buffering) {
            delay(6000)
            notice = null
        }
    }

    // Party gestart vanuit de speler: deze film meteen aan de anderen doorgeven
    LaunchedEffect(party.code, party.connected) {
        if (party.active && party.connected && party.canControl) {
            party.sendPlace(PartyPlace.Player(stream, info, emptyList()))
            // Alleen als de groep nog geen tijd heeft: na een korte storing trok je anders iedereen naar jouw (oude) plek
            if (ready && !away[0] && party.groupTime() == null) party.sendPlayback(!player.playWhenReady, player.currentPosition / 1000.0, "sync")
        }
    }

    LaunchedEffect(speed) { player.setPlaybackSpeed(speed) }
    LaunchedEffect(boost) {
        runCatching {
            if (boost > 0 && enhancer[0] == null) enhancer[0] = LoudnessEnhancer(player.audioSessionId)
            enhancer[0]?.setTargetGain(boost * 100)
            enhancer[0]?.setEnabled(boost > 0)
        }
    }

    // Afstandsbediening
    val backDown = remember { booleanArrayOf(false) }
    DisposableEffect(Unit) {
        com.maluku.luku.MainActivity.playerKeys = { e ->
            val down = e.action == KeyEvent.ACTION_DOWN
            when (e.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> { if (down) { player.playWhenReady = !player.playWhenReady; poke() }; true }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { if (down) player.playWhenReady = true; true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { if (down) { player.playWhenReady = false; poke() }; true }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { if (down) { player.seekTo(player.currentPosition + 10_000); poke() }; true }
                KeyEvent.KEYCODE_MEDIA_REWIND -> { if (down) { player.seekTo(maxOf(0, player.currentPosition - 10_000)); poke() }; true }
                KeyEvent.KEYCODE_BACK -> {
                    if (!tv) false
                    else if (down) {
                        backDown[0] = when {
                            panel != null -> { panel = null; true }
                            locked -> { locked = false; poke(); true }
                            // Alleen bediening verbergen als die echt te zien is (niet tijdens laden of bij een foutmelding)
                            controls && ready && error == null && !stalled -> { controls = false; more = false; true }
                            else -> false
                        }
                        backDown[0]
                    } else backDown[0]
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (!controls && panel == null && error == null && !stalled) {
                        // Bediening verborgen: OK = pauze/play, ◀▶ = 10 s, ▲▼ = bediening tonen
                        if (down) {
                            when (e.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> player.seekTo(maxOf(0, player.currentPosition - 10_000))
                                KeyEvent.KEYCODE_DPAD_RIGHT -> player.seekTo(player.currentPosition + 10_000)
                                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {}
                                else -> player.playWhenReady = !player.playWhenReady
                            }
                            locked = false
                            poke()
                        }
                        true
                    } else {
                        lastTouch = System.currentTimeMillis()
                        false // de knoppen zelf regelen het (focus)
                    }
                }
                else -> false
            }
        }
        onDispose { com.maluku.luku.MainActivity.playerKeys = null }
    }
    BackHandler(enabled = panel != null) { panel = null }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    this.player = player
                    useController = false
                    keepScreenOn = true
                    isFocusable = false
                    isFocusableInTouchMode = false
                }
            },
            update = { it.resizeMode = resize },
            modifier = Modifier.fillMaxSize(),
        )

        // Tikken: bediening aan/uit. Dubbel tikken links/rechts: 10 s terug/verder.
        Box(
            Modifier.fillMaxSize().pointerInput(locked) {
                detectTapGestures(
                    onTap = {
                        if (locked) lockHint = true
                        else if (controls) { controls = false; more = false } else poke()
                    },
                    onDoubleTap = { o ->
                        if (!locked) {
                            if (o.x < size.width / 2) player.seekTo(maxOf(0, player.currentPosition - 10_000))
                            else player.seekTo(player.currentPosition + 10_000)
                            poke()
                        }
                    },
                )
            },
        )

        val loadingScreen = !ready && error == null
        if (loadingScreen) {
            LoadingCover(info, video, meta, status, debug)
        } else if (buffering && error == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(54.dp))
                if (torrent != null) Text(status, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp).background(Color(0x99000000), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 6.dp))
            }
        }

        // ---------- Bediening ----------
        if (controls && !locked && !loadingScreen && error == null) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xB0000000), 0.25f to Color(0x30000000), 0.6f to Color(0x30000000), 1f to Color(0xD0000000))))
            // Rechtsboven: bron wisselen, party, vergrendelen, terug
            Row(Modifier.align(Alignment.TopEnd).padding(if (tv) 28.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlainIcon(Icons.Filled.SwapHoriz, "Andere bron") { panel = "sources" }
                PlainIcon(Icons.Filled.Groups, "Samen kijken", tint = if (party.active) Color(0xFF7CFFB2) else Color.White) { panel = "party" }
                if (!tv) PlainIcon(Icons.Filled.Lock, "Scherm vergrendelen") { locked = true; controls = false; lockHint = true }
                PlainIcon(Icons.AutoMirrored.Filled.ArrowBack, "Terug") { nav.back() }
            }
            // Midden: 10 s terug, play/pauze, 10 s verder
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (tv) 56.dp else 48.dp)) {
                PlainIcon(Icons.Filled.Replay10, "10 seconden terug", size = 56.dp) { player.seekTo(maxOf(0, player.currentPosition - 10_000)); poke() }
                PlainIcon(
                    if (playing || (player.playWhenReady && buffering)) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    "Pauze",
                    size = 84.dp,
                    modifier = Modifier.focusRequester(playFocus),
                ) { player.playWhenReady = !player.playWhenReady; poke() }
                PlainIcon(Icons.Filled.Forward10, "10 seconden verder", size = 56.dp) { player.seekTo(player.currentPosition + 10_000); poke() }
            }
            // Onder: titel, tijdbalk, knoppen
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = if (tv) 48.dp else 24.dp, vertical = if (tv) 28.dp else 12.dp)) {
                Text(info.name, color = Color.White, fontSize = if (tv) 30.sp else 24.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = if (video != null) "S${video.season} E${video.episode} • ${video.title}" else info.label.removePrefix(info.name).removePrefix(" · ").ifBlank { null }
                if (sub != null) Text(sub, color = Color(0xFFCCCCCC), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                SeekBar(pos, dur, onTouch = { lastTouch = System.currentTimeMillis() }) { player.seekTo(it); poke() }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (next != null) item { PlainIcon(Icons.Filled.SkipNext, "Volgende aflevering") { playNext() } }
                        item { PlainIcon(Icons.Filled.ClosedCaption, "Ondertitels") { panel = "subs" } }
                        item { PlainIcon(Icons.AutoMirrored.Filled.VolumeUp, "Geluid") { panel = "audio" } }
                        if (info.type == "series") item { PlainIcon(Icons.Filled.VideoLibrary, "Afleveringen") { panel = "episodes" } }
                        if (!more) {
                            item { PlainIcon(Icons.Filled.ChevronRight, "Meer") { more = true; poke() } }
                        } else {
                            item { PlainIcon(Icons.Filled.Speed, "Snelheid") { panel = "speed" } }
                            item {
                                PlainIcon(Icons.Filled.AspectRatio, "Beeldformaat") {
                                    resize = when (resize) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                    notice = when (resize) {
                                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Beeld: inzoomen"
                                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Beeld: uitrekken"
                                        else -> "Beeld: passend"
                                    }
                                    poke()
                                }
                            }
                            item { PlainIcon(Icons.Filled.ChevronLeft, "Minder") { more = false; poke() } }
                        }
                    }
                    Text("${formatTime(pos)} / ${formatTime(dur)}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Vergrendeld: alleen een slotje om te ontgrendelen
        if (locked && lockHint) {
            Box(Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                PlainIcon(Icons.Filled.LockOpen, "Ontgrendelen", bg = Color(0x99000000)) { locked = false; lockHint = false; poke() }
            }
        }

        // Melding bovenin (Verder vanaf…, Ondertitels gevonden…)
        notice?.let { n ->
            Text(
                n,
                color = Color.White,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = if (tv) 28.dp else 18.dp, start = 80.dp, end = 80.dp)
                    .background(Color(0xE0262626), RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }

        if (showNext && error == null && next != null && !locked) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = if (tv) 48.dp else 24.dp, bottom = if (controls) 150.dp else 40.dp)) {
                LukuButton(if (nextBusy) "Laden…" else "Volgende aflevering", icon = Icons.Filled.SkipNext) { playNext() }
            }
        }

        if (error != null) {
            Problem(error!!) { panel = "sources" } // niet terug: na 'volgende aflevering' kwam je bij de vorige uit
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
            val wide = p == "subs" || p == "audio"
            val frac = if (tv) (if (wide) 0.6f else 0.42f) else (if (wide) 0.75f else 0.6f)
            Column(
                Modifier.fillMaxHeight().fillMaxWidth(frac)
                    .background(Color(0xF71C1C1C), RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(start = 22.dp, end = 22.dp, top = 20.dp),
            ) {
                val title = when (p) {
                    "episodes" -> "Afleveringen"; "sources" -> "Bronnen"; "subs" -> "Ondertitels"; "audio" -> "Geluid"
                    "speed" -> "Snelheid"; else -> "Samen kijken"
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 14.dp)) {
                    Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                    Box(Modifier.focusRequester(panelFocus)) { Chip("Sluiten", false) { panel = null } }
                }
                when (p) {
                    "episodes" -> EpisodesPanel(meta, info.videoId) { v -> panel = null; playEpisode(v.id, "${info.name} · ${v.label}") }
                    "sources" -> SourcesPanel(info, video, stream) { s -> panel = null; if (s != stream || error != null || stalled) nav.replace(Screen.Player(s, info, attempt = System.nanoTime())) }
                    "subs" -> SubsPanel(player, tracks)
                    "audio" -> AudioPanel(player, tracks, boost) { boost = it }
                    "speed" -> SpeedPanel(speed) { speed = it }
                    else -> PartyPanel()
                }
            }
        }
    }
}

/** Waarom afspelen mislukte, in een gewone zin (eerst stond er Engelse computertaal, zoals "Response code: 404"). */
private fun spelerFout(e: PlaybackException): String {
    val http = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>().firstOrNull()
    val eigen = e.cause?.takeIf { it is java.io.IOException && it !is androidx.media3.datasource.HttpDataSource.HttpDataSourceException }
    return when {
        http?.responseCode == 404 -> "deze bron bestaat niet meer"
        http != null -> "de bron weigert (HTTP ${http.responseCode})"
        e.errorCode in 3000..3999 -> "het bestand is kapot of van een onbekend soort"
        e.errorCode in 4000..5999 -> "dit apparaat kan deze video niet afspelen"
        eigen != null && e.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> com.maluku.luku.data.ErrorLog.uitleg(eigen)
        e.errorCode in 2000..2999 -> "verbinding mislukt of verbroken"
        else -> e.errorCodeName
    }
}

/** Hoe het scherm stond vóór de speler opende. */
private object PlayerWindow {
    var orientationBefore: Int? = null
}

/** Icoon zonder achtergrond (dun en wit, zoals Nuvio). Met de afstandsbediening krijgt hij een rand. */
@Composable
private fun PlainIcon(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    tint: Color = Color.White,
    bg: Color = Color.Transparent,
    onClick: () -> Unit,
) {
    Box(modifier.size(size).tv(CircleShape, onClick).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = tr(label), tint = tint, modifier = Modifier.size(size * 0.62f))
    }
}

/** Dunne afgeronde tijdbalk: tikken of slepen om te spoelen. */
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
private fun LoadingCover(info: PlayInfo, video: Video?, meta: Meta?, status: String, debug: String) {
    val tv = isTv()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val img = video?.thumbnail ?: meta?.background ?: stillFor(info.type, info.metaId, info.videoId)
        AsyncImage(model = img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)))
        Column(Modifier.align(Alignment.Center).padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            LogoOrTitle(info.metaId + "p", meta?.logo ?: logoFor(info.metaId), info.name, if (tv) 100.dp else 70.dp, Alignment.Center)
            if (video != null) Text("S${video.season} E${video.episode} • ${video.title}", color = Color(0xFFDDDDDD), fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(22.dp))
            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(46.dp))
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
        // Meetbalk (tijdelijk, om de opstartsnelheid te verbeteren)
        Text(
            debug,
            color = Color(0xFF8A8A8A),
            fontSize = 10.sp,
            lineHeight = 13.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
        )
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

// ---------- Panelen ----------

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
        state = androidx.compose.foundation.lazy.rememberLazyListState(start),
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
                Box(Modifier.width(140.dp).height(79.dp).clip(RoundedCornerShape(10.dp)).background(Z.panel)) {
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

private fun langName(code: String?): String {
    if (code.isNullOrBlank() || code == "und") return "Onbekend"
    val n = Locale(code).getDisplayLanguage(I18n.locale)
    return if (n.isBlank() || n == code) code.uppercase() else n.replaceFirstChar { it.uppercase() }
}

private data class TrackRef(val group: Tracks.Group, val index: Int) {
    val format get() = group.getTrackFormat(index)
    val selected get() = group.isTrackSelected(index)
}

private fun tracksOf(t: Tracks, type: Int): List<TrackRef> =
    t.groups.filter { it.type == type }.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { TrackRef(g, it) } }

/** Ondertitels: links de talen (met aantal), rechts de keuzes binnen die taal. */
@Composable
private fun SubsPanel(player: androidx.media3.exoplayer.ExoPlayer, tracks: Tracks) {
    val list = tracksOf(tracks, C.TRACK_TYPE_TEXT)
    val disabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
    val byLang = list.groupBy { it.format.language ?: "und" }
    val current = list.firstOrNull { it.selected }
    var lang by remember { mutableStateOf<String?>(if (disabled) null else current?.format?.language ?: byLang.keys.firstOrNull()) }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(0.45f)) {
            Text("Talen", color = Z.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    LangRow("Geen", null, lang == null) {
                        lang = null
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                    }
                }
                val keys = byLang.keys.toList()
                items(keys.size) { i ->
                    val k = keys[i]
                    LangRow(langName(k), byLang[k]?.size, lang == k) { lang = k }
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(0.55f)) {
            Text("Ondertitels", color = Z.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            val opts = lang?.let { byLang[it] } ?: emptyList()
            if (lang == null) Text("Ondertitels staan uit.", color = Z.dim, fontSize = 14.sp)
            else if (list.isEmpty()) Text("Geen ondertitels gevonden.", color = Z.dim, fontSize = 14.sp)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(opts.size) { i ->
                    val t = opts[i]
                    val on = t.selected && !disabled
                    // Label is "Nederlands · Add-on": taal in de taal van de app tonen
                    val src = t.format.label?.substringAfter(" · ", "")?.ifBlank { null }
                    OptionCard(langName(t.format.language) + (src?.let { " · $it" } ?: " ${i + 1}"), null, on) {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, t.index))
                            .build()
                    }
                }
            }
        }
    }
}

@Composable
private fun LangRow(name: String, count: Int?, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .tv(RoundedCornerShape(22.dp), onClick)
            .background(if (on) Color.White else Color.Transparent, RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, color = if (on) Color.Black else Color.White, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count != null) {
            Box(Modifier.size(24.dp).background(if (on) Color(0xFFDDDDDD) else Color(0xFF3A3A3A), CircleShape), contentAlignment = Alignment.Center) {
                Text("$count", color = if (on) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun OptionCard(title: String, sub: String?, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .tv(RoundedCornerShape(16.dp), onClick)
            .background(if (on) Color.White else Color(0xFF262626), RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (on) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = if (on) Color(0xFF444444) else Z.dim, fontSize = 12.sp)
        }
        if (on) Text("✓", color = Color.Black, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

private fun audioLabel(f: androidx.media3.common.Format): String {
    val ch = when (f.channelCount) { 1 -> "mono"; 2 -> "stereo"; 6 -> "5.1 surround"; 8 -> "7.1 surround"; -1 -> null; else -> "${f.channelCount} kanalen" }
    val codec = when (f.sampleMimeType) {
        "audio/eac3", "audio/eac3-joc" -> "E-AC-3"; "audio/ac3" -> "AC-3"; "audio/mp4a-latm" -> "AAC"; "audio/vnd.dts", "audio/vnd.dts.hd" -> "DTS"
        "audio/true-hd" -> "TrueHD"; "audio/opus" -> "Opus"; "audio/mpeg" -> "MP3"; "audio/flac" -> "FLAC"; else -> null
    }
    return listOfNotNull(langName(f.language), ch, codec?.let { "($it)" }).joinToString(", ").replace(", (", " (")
}

/** Geluid: de sporen links, versterking rechts. */
@Composable
private fun AudioPanel(player: androidx.media3.exoplayer.ExoPlayer, tracks: Tracks, boost: Int, onBoost: (Int) -> Unit) {
    val list = tracksOf(tracks, C.TRACK_TYPE_AUDIO)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(0.6f)) {
            Text("Geluidssporen", color = Z.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            if (list.isEmpty()) Text("Nog geen geluidssporen.", color = Z.dim, fontSize = 14.sp)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(list.size) { i ->
                    val t = list[i]
                    OptionCard(t.format.label ?: audioLabel(t.format), if (t.format.label != null) audioLabel(t.format) else null, t.selected) {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, t.index))
                            .build()
                    }
                }
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(0.4f)) {
            Text("Versterking", color = Z.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            Text("Voor zachte films: maak het geluid harder dan normaal.", color = Z.dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip("−", false) { onBoost((boost - 3).coerceAtLeast(0)) }
                Text("$boost dB", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Chip("+", false) { onBoost((boost + 3).coerceAtMost(15)) }
            }
            if (boost > 0) {
                Spacer(Modifier.height(10.dp))
                Chip("Normaal", false) { onBoost(0) }
            }
        }
    }
}

@Composable
private fun SpeedPanel(speed: Float, onSpeed: (Float) -> Unit) {
    val opts = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(opts.size) { i ->
            val o = opts[i]
            OptionCard(if (o == 1f) "Normaal (1×)" else "${o}×", null, speed == o) { onSpeed(o) }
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

/**
 * Haalt ondertitels vooraf zelf op (max. een paar seconden per stuk) en geeft lokale bestanden terug.
 * Zo hoeft de speler nooit op een trage ondertitel-server te wachten.
 */
private suspend fun downloadSubs(ctx: android.content.Context, list: List<SubtitleItem>): List<SubtitleItem> =
    kotlinx.coroutines.coroutineScope {
        val dir = java.io.File(ctx.cacheDir, "subs").apply { deleteRecursively(); mkdirs() }
        val client = com.maluku.luku.data.Net.client.newBuilder()
            .callTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        list.mapIndexed { i, s ->
            async {
                runCatching {
                    val req = okhttp3.Request.Builder().url(s.url).header("User-Agent", "TeyfeyLuku/0.1").build()
                    client.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return@runCatching null
                        val bytes = res.body?.bytes() ?: return@runCatching null
                        if (bytes.size < 50) return@runCatching null
                        val head = String(bytes, 0, minOf(bytes.size, 16))
                        val ext = if (head.contains("WEBVTT")) "vtt" else "srt"
                        val f = java.io.File(dir, "sub$i.$ext")
                        f.writeBytes(toUtf8(bytes))
                        s.copy(url = android.net.Uri.fromFile(f).toString())
                    }
                }.getOrNull()
            }
        }.map { it.await() }.filterNotNull()
    }

/**
 * Ondertitels moeten UTF-8 zijn voor de speler. Oude .srt-bestanden zijn vaak "Windows-1252":
 * dan werden letters als é, ë, ñ rare tekens (Ã© of �). Zo'n bestand zetten we hier om.
 */
private fun toUtf8(bytes: ByteArray): ByteArray {
    val dec = Charsets.UTF_8.newDecoder()
        .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
    val ok = runCatching { dec.decode(java.nio.ByteBuffer.wrap(bytes)) }.isSuccess
    if (ok) return bytes
    return String(bytes, java.nio.charset.Charset.forName("windows-1252")).toByteArray(Charsets.UTF_8)
}

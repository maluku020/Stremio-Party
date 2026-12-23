package com.maluku.luku.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.maluku.luku.App
import com.maluku.luku.data.Meta
import com.maluku.luku.data.MetaPreview
import com.maluku.luku.data.PlayInfo
import com.maluku.luku.data.StreamItem
import com.maluku.luku.data.Video
import com.maluku.luku.data.stillFor
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

// ======================= Film / serie (Nuvio-stijl) =======================

@Composable
fun DetailScreen(nav: Nav, type: String, id: String) {
    val app = App.instance
    var meta by remember(id) { mutableStateOf(app.stremio.cachedMeta(type, id)) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(id, retry) {
        // Eerst tonen wat we al weten, daarna bijwerken (nieuwe afleveringen); bij een fout de oude houden
        error = null
        try {
            meta = app.stremio.meta(type, id)
        } catch (e: Exception) {
            if (meta == null) error = e.message ?: "Kon de informatie niet laden"
        }
    }

    val m = meta
    when {
        error != null -> ErrorBox(error!!) { retry++ }
        m == null -> Loading()
        else -> DetailContent(nav, m)
    }
}

fun formatTime(ms: Long): String {
    val t = ms / 1000
    val h = t / 3600
    val mnt = (t % 3600) / 60
    val sec = t % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, mnt, sec) else String.format("%d:%02d", mnt, sec)
}

/** "2008-01-21T05:00:00.000Z" → "21 jan 2008" */
fun niceDate(iso: String?): String? {
    if (iso == null || iso.length < 10) return null
    return runCatching {
        val p = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        SimpleDateFormat("d MMM yyyy", I18n.locale).format(p.parse(iso.take(10))!!)
    }.getOrNull()
}

@Composable
private fun DetailContent(nav: Nav, m: Meta) {
    val app = App.instance
    val tv = isTv()
    val hp: Dp = if (tv) 48.dp else 18.dp
    val isSeries = m.type == "series" && m.videos.isNotEmpty()
    val libItems by app.library.items.collectAsState()
    val lib = libItems.firstOrNull { it.id == m.id }
    val episodes = remember(m.id) {
        m.videos.filter { it.season > 0 }.ifEmpty { m.videos }.map { it.id to "${m.name} · ${it.label}" }
    }
    fun infoFor(videoId: String, label: String) = PlayInfo(m.type, m.id, videoId, m.name, m.poster, label, episodes)
    val lastSeason = lib?.videoId?.let { vid -> m.videos.firstOrNull { it.id == vid }?.season }
    var season by remember(m.id) { mutableIntStateOf(lastSeason ?: m.seasons.firstOrNull { it > 0 } ?: m.seasons.firstOrNull() ?: 1) }
    val inLib = lib?.inLibrary == true
    val toggleLib = { app.library.toggleLibrary(MetaPreview(m.id, m.type, m.name, m.poster, m.year)) }
    val seasonEpisodes = m.videos.filter { it.season == season }

    // Hoofdknop: Afspelen / Hervatten
    val resumeMs = if (!isSeries) app.library.resumeFor(m.id, m.id) else 0L
    val (playLabel, playAction) = if (!isSeries) {
        (if (resumeMs > 1000) "Hervat (${formatTime(resumeMs)})" else "Afspelen") to
            { nav.go(Screen.Streams(infoFor(m.id, m.name))) }
    } else {
        val v = m.videos.firstOrNull { it.id == lib?.videoId }
            ?: m.videos.firstOrNull { it.season == season } ?: m.videos.first()
        // "Hervat" alleen als je echt al een stuk gekeken hebt (na een afgekeken aflevering staat de volgende op 0)
        val started = v.id == lib?.videoId && (lib?.timeOffset ?: 0L) > 5_000
        val txt = if (started) "Hervat S${v.season} E${v.episode}" else "Afspelen S${v.season} E${v.episode}"
        txt to { nav.go(Screen.Streams(infoFor(v.id, "${m.name} · ${v.label}"))) }
    }

    val list = rememberLazyListState()
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(m.id) { if (tv) runCatching { playFocus.requestFocus() } }
    val screenH = LocalConfiguration.current.screenHeightDp

    Box(Modifier.fillMaxSize().background(Z.bg)) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            // ---------- Groot beeld met logo en genres ----------
            item(key = "head") {
                Box(Modifier.fillMaxWidth().height((screenH * if (tv) 0.62f else 0.56f).dp)) {
                    AsyncImage(
                        model = m.background ?: m.poster,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x66000000), 0.3f to Color.Transparent, 0.6f to Color(0x660D0D0D), 1f to Z.bg)))
                    if (tv) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xDD0D0D0D), Color.Transparent))))
                    Column(
                        Modifier.align(if (tv) Alignment.BottomStart else Alignment.BottomCenter)
                            .fillMaxWidth(if (tv) 0.5f else 1f)
                            .padding(horizontal = hp, vertical = 8.dp),
                        horizontalAlignment = if (tv) Alignment.Start else Alignment.CenterHorizontally,
                    ) {
                        LogoOrTitle(m.id, m.logo ?: logoFor(m.id), m.name, if (tv) 110.dp else 90.dp, if (tv) Alignment.CenterStart else Alignment.Center)
                        if (m.genres.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text(m.genres.take(3).joinToString(" • ") { com.maluku.luku.data.Folders.genreLabel(it) }, color = Color(0xFFDDDDDD), fontSize = 14.sp)
                        }
                    }
                }
            }
            // ---------- Afspelen + bibliotheek ----------
            item(key = "buttons") {
                Column(Modifier.padding(horizontal = hp)) {
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LukuButton(
                            playLabel,
                            icon = Icons.Filled.PlayArrow,
                            modifier = (if (tv) Modifier.width(320.dp) else Modifier.weight(1f)).focusRequester(playFocus),
                            onClick = playAction,
                        )
                        RoundIcon(if (inLib) Icons.Filled.Check else Icons.Filled.Add, if (inLib) "In bibliotheek" else "Bibliotheek", size = 48.dp, onClick = toggleLib)
                    }
                    if (resumeMs > 1000) Text("Je gaat verder vanaf ${formatTime(resumeMs)}", color = Z.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
            // ---------- Jaar, IMDb, regie, beschrijving ----------
            item(key = "info") { InfoBlock(m, hp) }
            if (m.cast.isNotEmpty()) item(key = "cast") {
                CastRow(m.cast, hp) { name -> PendingSearch.set(name); nav.go(Screen.Search) }
            }
            if (m.trailers.isNotEmpty()) item(key = "trailers") { TrailerRow(m, hp) }
            if (isSeries) {
                item(key = "seasons") {
                    SeasonRow(m, season, hp) { season = it }
                }
                item(key = "eps-$season") {
                    EpisodeRowList(seasonEpisodes, lib?.videoId, lib?.progress ?: 0f, m.runtime, hp) { v ->
                        nav.go(Screen.Streams(infoFor(v.id, "${m.name} · ${v.label}")))
                    }
                }
            }
            item(key = "details") { ShowDetails(m, hp) }
        }

        // Kop die verschijnt als je naar beneden scrollt
        if (scrolled && !tv) {
            Row(
                Modifier.fillMaxWidth().background(Z.bg.copy(alpha = 0.96f)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Terug", size = 40.dp) { nav.back() }
                Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    LogoOrTitle(m.id + "s", m.logo ?: logoFor(m.id), m.name, 34.dp, Alignment.Center)
                }
                RoundIcon(if (inLib) Icons.Filled.Check else Icons.Filled.Add, "Bibliotheek", size = 40.dp, onClick = toggleLib)
            }
        } else {
            RoundIcon(
                Icons.AutoMirrored.Filled.ArrowBack,
                "Terug",
                modifier = Modifier.padding(if (tv) 28.dp else 14.dp),
                bg = Color(0x88000000),
            ) { nav.back() }
        }
    }
}

@Composable
private fun InfoBlock(m: Meta, hp: Dp) {
    var expanded by remember(m.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = hp)) {
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            m.year?.let { Text(it, color = Z.text, fontSize = 14.sp) }
            statusLabel(m.status)?.let { OutlineBadge(it) }
            m.runtime?.let { Text(it, color = Z.text, fontSize = 14.sp) }
            m.imdbRating?.let { ImdbTag(it, 14) }
        }
        val crew = when {
            m.director.isNotEmpty() -> "Regie: " + m.director.take(2).joinToString(", ")
            m.writer.isNotEmpty() -> "Bedenker: " + m.writer.take(2).joinToString(", ")
            else -> null
        }
        if (crew != null) Text(crew, color = Z.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
        if (m.description != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                m.description,
                color = Color(0xFFDDDDDD),
                fontSize = 15.sp,
                lineHeight = 21.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (expanded) "Minder tonen ▴" else "Meer tonen ▾",
                color = Z.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp).tv(RoundedCornerShape(8.dp)) { expanded = !expanded }.padding(vertical = 4.dp, horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun CastRow(cast: List<String>, hp: Dp, onPick: (String) -> Unit) {
    Column {
        Box(Modifier.padding(horizontal = hp)) { SectionTitle("Cast") }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = hp)) {
            items(cast.take(15).size) { i ->
                val name = cast[i]
                // Tikken op een acteur = zoeken op zijn/haar naam
                Column(Modifier.width(76.dp).tv(RoundedCornerShape(12.dp)) { onPick(name) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    val initials = name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
                    Box(Modifier.size(68.dp).background(Z.pill, CircleShape), contentAlignment = Alignment.Center) {
                        Text(initials, color = Z.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(name, color = Z.text, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun TrailerRow(m: Meta, hp: Dp) {
    val ctx = LocalContext.current
    Column {
        Box(Modifier.padding(horizontal = hp)) { SectionTitle("Trailers") }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = hp)) {
            items(m.trailers.take(6).size) { i ->
                val (yt, title) = m.trailers[i]
                Column(Modifier.width(240.dp)) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                            .tv(RoundedCornerShape(14.dp)) {
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$yt")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }
                            .background(Z.panel2, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(model = "https://img.youtube.com/vi/$yt/hqdefault.jpg", contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Box(Modifier.size(46.dp).background(Color(0xAA000000), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Trailer", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                    }
                    Text(if (title == m.name) "Trailer" else title, color = Z.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

private fun seasonLabel(s: Int) = if (s == 0) "Extra's" else "Seizoen $s"

@Composable
private fun SeasonRow(m: Meta, season: Int, hp: Dp, onPick: (Int) -> Unit) {
    Column {
        Box(Modifier.padding(horizontal = hp)) { SectionTitle("Seizoenen") }
        val start = m.seasons.indexOf(season).coerceAtLeast(0)
        LazyRow(
            state = rememberLazyListState(start),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = hp),
        ) {
            items(m.seasons.size) { i ->
                val s = m.seasons[i]
                val on = s == season
                Column(Modifier.width(96.dp)) {
                    Box(
                        Modifier.width(96.dp).height(144.dp)
                            .tv(RoundedCornerShape(12.dp)) { onPick(s) }
                            .border(if (on) 2.dp else 0.dp, if (on) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
                            .background(Z.panel2, RoundedCornerShape(12.dp)),
                    ) {
                        if (m.poster != null) AsyncImage(model = m.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Text(
                        seasonLabel(s),
                        color = if (on) Z.text else Z.dim,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

/** Afleveringen als brede liggende kaarten; de volgende kaart steekt rechts uit. */
@Composable
private fun EpisodeRowList(eps: List<Video>, currentId: String?, progress: Float, runtime: String?, hp: Dp, onClick: (Video) -> Unit) {
    val w = (LocalConfiguration.current.screenWidthDp * if (isTv()) 0.32f else 0.8f).dp
    val start = eps.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    Column {
        Box(Modifier.padding(horizontal = hp)) { SectionTitle("Afleveringen") }
        LazyRow(
            state = rememberLazyListState(start),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = hp),
        ) {
            items(eps.size) { i ->
                val v = eps[i]
                val cur = v.id == currentId
                Column(Modifier.width(w)) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                            .tv(RoundedCornerShape(14.dp)) { onClick(v) }
                            .border(if (cur) 2.dp else 0.dp, if (cur) Color.White else Color.Transparent, RoundedCornerShape(14.dp))
                            .background(Z.panel2, RoundedCornerShape(14.dp)),
                    ) {
                        if (v.thumbnail != null) AsyncImage(model = v.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        EpBadge("S${v.season} E${v.episode}", Modifier.align(Alignment.TopStart).padding(8.dp))
                        if (cur && progress > 0f) ProgressLine(progress, Modifier.align(Alignment.BottomCenter).padding(start = 10.dp, end = 10.dp, bottom = 10.dp))
                    }
                    Text(v.title, color = Z.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                    if (v.description != null) {
                        Text(v.description, color = Z.dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp, modifier = Modifier.padding(top = 3.dp))
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        runtime?.let { Text(it, color = Z.dim, fontSize = 12.sp) }
                        v.rating?.let { ImdbTag(it, 12) }
                        Spacer(Modifier.weight(1f))
                        niceDate(v.released)?.let { Text(it, color = Z.dim, fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowDetails(m: Meta, hp: Dp) {
    val rows = listOfNotNull(
        statusLabel(m.status)?.let { "Status" to it.lowercase().replaceFirstChar { c -> c.uppercase() } },
        (niceDate(m.released) ?: m.year)?.let { "Uitgebracht" to it },
        m.runtime?.let { "Speelduur" to it },
        m.country?.let { "Land" to it },
        m.language?.let { "Taal" to it },
        m.director.takeIf { it.isNotEmpty() }?.let { "Regie" to it.take(3).joinToString(", ") },
        m.writer.takeIf { it.isNotEmpty() }?.let { "Schrijver" to it.take(3).joinToString(", ") },
    )
    if (rows.isEmpty()) return
    Column(Modifier.padding(horizontal = hp)) {
        SectionTitle("Details")
        rows.forEachIndexed { i, (k, v) ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Z.line))
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text(k, color = Z.dim, fontSize = 14.sp, modifier = Modifier.width(130.dp))
                Text(v, color = Z.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
            }
        }
    }
}

// ======================= Bronnen (Nuvio-stijl, per kwaliteit) =======================

@Composable
fun StreamsScreen(nav: Nav, info: PlayInfo) {
    val app = App.instance
    val tv = isTv()
    val hp: Dp = if (tv) 48.dp else 16.dp
    var retry by remember { mutableIntStateOf(0) }
    val (found, done) = rememberStreams(info.type, info.videoId, retry)
    var addon by remember { mutableStateOf<String?>(null) }
    var quality by remember { mutableStateOf<String?>(null) }
    val free = remember { app.torrents.freeBytes() }
    var meta by remember(info.metaId) { mutableStateOf(app.stremio.cachedMeta(info.type, info.metaId)) }
    LaunchedEffect(info.metaId) { meta = runCatching { app.stremio.meta(info.type, info.metaId) }.getOrNull() ?: meta }
    val video = meta?.videos?.firstOrNull { it.id == info.videoId }
    val screenH = LocalConfiguration.current.screenHeightDp

    val addons = remember(found.size) { found.map { it.addonName }.distinct() }
    val shown = if (addon == null) found else found.filter { it.addonName == addon }
    val groups = remember(shown.size, addon) { qualityGroups(shown) }
    // Tv: zodra er bronnen zijn, staat de Race/Snelste-knop meteen klaar (één keer OK = starten)
    val fastFocus = remember { FocusRequester() }
    var autoFocused by remember(info.videoId) { mutableStateOf(false) }
    val hasFast = remember(found.size) { rankStreams(found).isNotEmpty() }
    LaunchedEffect(hasFast) {
        if (tv && hasFast && !autoFocused) {
            kotlinx.coroutines.delay(150)
            runCatching { fastFocus.requestFocus() }
            autoFocused = true
        }
    }

    Box(Modifier.fillMaxSize().background(Z.bg)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item(key = "head") {
                Box(Modifier.fillMaxWidth().height((screenH * if (tv) 0.45f else 0.34f).dp)) {
                    val img = if (info.type == "series") video?.thumbnail ?: stillFor(info.type, info.metaId, info.videoId) else meta?.background ?: stillFor(info.type, info.metaId, info.videoId)
                    AsyncImage(model = img ?: info.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x55000000), 0.4f to Color.Transparent, 1f to Z.bg)))
                    Column(Modifier.align(Alignment.BottomStart).padding(horizontal = hp, vertical = 6.dp)) {
                        if (video != null) {
                            Text("S${video.season} E${video.episode}", color = Z.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(video.title, color = Z.text, fontSize = 30.sp, fontWeight = FontWeight.Black, lineHeight = 34.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(info.name, color = Z.dim, fontSize = 15.sp)
                        } else {
                            Text(info.name, color = Z.text, fontSize = 30.sp, fontWeight = FontWeight.Black, lineHeight = 34.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val sub = info.label.removePrefix(info.name).removePrefix(" · ")
                            if (sub.isNotBlank()) Text(sub, color = Z.dim, fontSize = 15.sp)
                            else meta?.year?.let { Text(it, color = Z.dim, fontSize = 15.sp) }
                        }
                    }
                }
            }
            item(key = "filters") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    contentPadding = PaddingValues(horizontal = hp, vertical = 10.dp),
                ) {
                    item { RoundIcon(Icons.Filled.Refresh, "Opnieuw zoeken", size = 40.dp) { addon = null; retry++ } }
                    item { Chip("Alle", addon == null) { addon = null } }
                    items(addons.size) { i -> Chip(addons[i], addon == addons[i]) { addon = addons[i] } }
                }
            }
            item(key = "fast") {
                Box(Modifier.padding(horizontal = hp)) {
                    FastestButton(found, onRace = { top -> nav.go(Screen.Player(top.first(), info, top)) }, focus = fastFocus) { nav.go(Screen.Player(it, info)) }
                }
            }
            val sel = pickQuality(groups, quality, shown)
            item(key = "tabs") { QualityTabs(groups, sel?.first, hp) { quality = it } }
            streamGroups(listOfNotNull(sel), hp, free, null, headers = false) { s -> nav.go(Screen.Player(s, info)) }
            item(key = "foot") {
                Box(Modifier.padding(horizontal = hp)) {
                    when {
                        found.isEmpty() && !done -> Box(Modifier.height(160.dp)) { Loading("Bronnen zoeken bij je add-ons…") }
                        found.isEmpty() -> Column {
                            Text("Geen bronnen gevonden. Heb je een add-on met bronnen (zoals Torrentio) in je Stremio-account?", color = Z.dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
                            LukuButton("Opnieuw proberen", primary = false) { retry++ }
                        }
                        !done -> Text("Meer bronnen laden…", color = Z.dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
                    }
                }
            }
        }
        RoundIcon(
            Icons.AutoMirrored.Filled.ArrowBack,
            "Terug",
            modifier = Modifier.padding(if (tv) 28.dp else 14.dp),
            bg = Color(0x88000000),
        ) { nav.back() }
    }
}

/** Kwaliteitskopjes in vaste volgorde. */
private val QUALITY_ORDER = listOf("4K", "1080p", "720p", "480p", "Overig")

fun qualityOf(s: StreamItem): String = s.quality.ifBlank { "Overig" }

/** Bronnen ingedeeld per kwaliteit; binnen elk kopje de beste (veel delers, niet te groot) bovenaan. */
fun qualityGroups(list: List<StreamItem>): List<Pair<String, List<StreamItem>>> {
    val ranked = rankAll(list)
    return QUALITY_ORDER.mapNotNull { q ->
        val inQ = ranked.filter { qualityOf(it) == q }
        if (inQ.isEmpty()) null else q to inQ
    }
}

/** De kopjes en kaarten in een lijst zetten (bronnenscherm en het bronnenpaneel in de speler). */
fun LazyListScope.streamGroups(
    groups: List<Pair<String, List<StreamItem>>>,
    hp: Dp,
    freeBytes: Long,
    playing: StreamItem?,
    headers: Boolean = true,
    onPick: (StreamItem) -> Unit,
) {
    groups.forEach { (q, inQ) ->
        if (headers) item(key = "q-$q") {
            Row(Modifier.padding(start = hp, end = hp, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(q, color = Z.text, fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text("  ${inQ.size}", color = Z.dim, fontSize = 15.sp)
            }
        }
        items(inQ.size, key = { i -> "s-$q-$i" }) { i ->
            val s = inQ[i]
            Box(Modifier.padding(horizontal = hp, vertical = 5.dp)) {
                StreamCard(s, freeBytes, playing != null && s.infoHash == playing.infoHash && s.url == playing.url) { onPick(s) }
            }
        }
    }
}

/**
 * Welk kwaliteit-tabje open staat: wat je zelf koos, anders het tabje met de snelste bron.
 */
fun pickQuality(groups: List<Pair<String, List<StreamItem>>>, chosen: String?, all: List<StreamItem>): Pair<String, List<StreamItem>>? {
    groups.firstOrNull { it.first == chosen }?.let { return it }
    val best = bestStream(all)
    return groups.firstOrNull { g -> best != null && g.second.any { it === best } } ?: groups.firstOrNull()
}

/** Tabjes naast elkaar: 4K · 1080p · 720p · 480p · Overig (met aantal). */
@Composable
fun QualityTabs(groups: List<Pair<String, List<StreamItem>>>, selected: String?, hp: Dp, onPick: (String) -> Unit) {
    if (groups.isEmpty()) return
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(start = hp, end = hp, top = 18.dp, bottom = 8.dp),
    ) {
        items(groups.size) { i ->
            val (q, list) = groups[i]
            Chip("$q  ${list.size}", q == selected) { onPick(q) }
        }
    }
}

/** Alle bronnen gesorteerd: torrents op verwachte snelheid, daarna de rest. */
private fun rankAll(list: List<StreamItem>): List<StreamItem> {
    val ranked = rankStreams(list)
    val rest = list.filter { s -> ranked.none { it === s } }
    return ranked + rest
}

/** Kiest de bron die waarschijnlijk het snelst start: veel delers, niet te groot, liefst geen 4K. */
fun bestStream(list: List<StreamItem>): StreamItem? = rankStreams(list).firstOrNull()

/** Bronnen gesorteerd op verwachte startsnelheid (elke torrent maar één keer). */
fun rankStreams(list: List<StreamItem>): List<StreamItem> {
    val torrents = list.filter { it.isTorrent && it.seeders != null }.distinctBy { it.infoHash }
    return torrents.sortedByDescending { s ->
        val seeds = (s.seeders ?: 0).toDouble()
        val size = s.sizeBytes ?: 2_000_000_000L
        val sizeFactor = when {
            size <= 3_000_000_000L -> 1.0
            size <= 6_000_000_000L -> 0.6
            else -> 0.3
        }
        val qFactor = if (s.quality == "4K") 0.6 else 1.0
        seeds * sizeFactor * qFactor
    }
}

@Composable
fun FastestButton(list: List<StreamItem>, onRace: ((List<StreamItem>) -> Unit)? = null, focus: FocusRequester? = null, onPick: (StreamItem) -> Unit) {
    val ranked = remember(list.size) { rankStreams(list) }
    val best = ranked.firstOrNull() ?: return
    val info = listOfNotNull(best.seeders?.let { "👤 $it" }, best.quality.ifBlank { null }, best.sizeText).joinToString(" · ")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (onRace != null && ranked.size >= 2) {
            val top = ranked.distinctBy { it.infoHash?.lowercase() ?: it.url }.take(3) // 3 verschillende torrents (zelfde torrent van 2 add-ons telt één keer)
            LukuButton("🏁  Race: ${top.size} beste bronnen tegelijk, snelste wint", modifier = Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier)) { onRace(top) }
        }
        val single = onRace == null || ranked.size < 2
        LukuButton("⚡  Snelste bron  ($info)", primary = single, modifier = Modifier.fillMaxWidth().then(if (focus != null && single) Modifier.focusRequester(focus) else Modifier)) { onPick(best) }
    }
}

/** Bronnen ophalen: elke add-on verschijnt zodra hij antwoordt (zoals Stremio). */
@Composable
fun rememberStreams(type: String, id: String, retry: Int = 0): Pair<List<StreamItem>, Boolean> {
    val app = App.instance
    var list by remember(id, retry) { mutableStateOf<List<StreamItem>>(emptyList()) }
    var done by remember(id, retry) { mutableStateOf(false) }
    LaunchedEffect(id, retry) {
        list = emptyList()
        done = false
        runCatching { app.stremio.streamsProgressive(type, id) { chunk -> list = list + chunk } }
        done = true
    }
    return list to done
}

/** Bronkaart zoals Nuvio: add-on, kwaliteit, bestandsnaam, delers/grootte/site en vlaggetjes. */
@Composable
fun StreamCard(s: StreamItem, freeBytes: Long, playing: Boolean = false, onClick: () -> Unit) {
    val tooBig = s.isTorrent && (s.sizeBytes ?: 0L) > freeBytes - 200L * 1024 * 1024
    Column(
        Modifier
            .fillMaxWidth()
            .tv(RoundedCornerShape(18.dp), onClick)
            .border(if (playing) 1.5.dp else 0.dp, if (playing) Color(0xCCFFFFFF) else Color.Transparent, RoundedCornerShape(18.dp))
            .background(if (playing) Color(0xFF2A2A2A) else Z.panel, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.addonName, color = Z.text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (playing) {
                Box(Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    Text("Speelt nu", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                val seeds = s.seeders
                if (s.isTorrent && seeds != null) {
                    val (col, txt) = when {
                        seeds >= 50 -> Z.good to "snel"
                        seeds >= 10 -> Z.mid to "gemiddeld"
                        else -> Z.bad to "traag"
                    }
                    Box(Modifier.size(8.dp).background(col, CircleShape))
                    Text("  $txt", color = col, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        val q = s.quality.ifBlank { extraQuality(s) }
        if (q != null) Text(q, color = Z.text, fontWeight = FontWeight.Black, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
        val lines = s.title.split("\n").map { it.trim() }.filter { it.isNotBlank() }
        val statLines = lines.filter { "👤" in it || "💾" in it || "⚙" in it }
        val flagLines = lines.filter { it !in statLines && hasFlag(it) }
        val nameLines = lines.filter { it !in statLines && it !in flagLines }
        if (nameLines.isNotEmpty()) {
            Text(nameLines.joinToString("\n"), color = Z.dim, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        } else if (s.name != s.addonName) {
            Text(s.name, color = Z.dim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        }
        statLines.forEach { Text(it, color = Color(0xFFCCCCCC), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
        flagLines.forEach { Text(it, color = Color(0xFFCCCCCC), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
        if (tooBig) Text("Te groot voor de opslag van dit apparaat", color = Z.bad, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

private fun extraQuality(s: StreamItem): String? {
    val t = "${s.name} ${s.title}".uppercase()
    return when {
        "HDTV" in t -> "HDTV"
        // Als los woord: anders kreeg bijv. "Camelot" of "Campbell" het label CAM (stiekem gefilmd in de bioscoop)
        Regex("(?<![A-Z])(HD)?CAM(RIP)?(?![A-Z])").containsMatchIn(t) -> "CAM"
        "SD" in t.split(" ", "\n", ".") -> "SD"
        else -> null
    }
}

/** Bevat de tekst een vlaggetje (twee "regional indicator"-tekens)? */
private fun hasFlag(t: String): Boolean {
    var i = 0
    while (i < t.length) {
        val cp = t.codePointAt(i)
        if (cp in 0x1F1E6..0x1F1FF) return true
        i += Character.charCount(cp)
    }
    return false
}

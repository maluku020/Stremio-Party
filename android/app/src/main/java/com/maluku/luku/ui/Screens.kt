package com.maluku.luku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maluku.luku.App
import com.maluku.luku.data.CatalogDef
import com.maluku.luku.data.LibItem
import com.maluku.luku.data.MetaPreview
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage
import com.maluku.luku.data.stillFor
import com.maluku.luku.data.typeLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

@Composable
fun lukuFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Z.focus,
    unfocusedBorderColor = Z.panel2,
    focusedTextColor = Z.text,
    unfocusedTextColor = Z.text,
    cursorColor = Z.focus,
    focusedLabelColor = Z.focus,
    unfocusedLabelColor = Z.dim,
)

// ======================= Inloggen =======================

@Composable
fun LoginScreen(onDone: () -> Unit) {
    val app = App.instance
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(app.prefs.email ?: "") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun login() {
        if (busy || email.isBlank() || password.isBlank()) return
        busy = true
        error = null
        scope.launch {
            try {
                app.stremio.login(email.trim(), password)
                app.stremio.refreshAddons()
                onDone()
            } catch (e: Exception) {
                error = e.message ?: "Inloggen mislukt"
            } finally {
                busy = false
            }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Brand()
            Text(
                "Log in met je Stremio-account. Dan staan je add-ons (zoals Torrentio) er meteen in.",
                color = Z.dim,
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("E-mail") },
                singleLine = true,
                colors = lukuFieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Wachtwoord") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                colors = lukuFieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { login() }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (error != null) Text(error!!, color = Z.bad)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LukuButton(if (busy) "Bezig…" else "Inloggen", enabled = !busy) { login() }
                LukuButton("Zonder account", primary = false) {
                    app.stremio.useGuest()
                    scope.launch {
                        runCatching { app.stremio.refreshAddons() }
                        onDone()
                    }
                }
            }
            Text(
                "Je wachtwoord wordt alleen naar Stremio gestuurd en niet bewaard.",
                color = Z.dim,
                fontSize = 12.sp,
            )
        }
    }
}

// ======================= Home (Nuvio-stijl) =======================

@Composable
fun HomeScreen(nav: Nav) {
    val app = App.instance
    var catalogs by remember { mutableStateOf(app.stremio.homeCatalogs()) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val libItems by app.library.items.collectAsState()
    val continueList = remember(libItems) { app.library.continueWatching() }
    val hp = if (isTv()) 0.dp else 16.dp

    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(reload) {
        try {
            app.stremio.refreshAddons()
            catalogs = app.stremio.homeCatalogs()
            error = null
        } catch (e: Exception) {
            if (catalogs.isEmpty()) error = e.message
        }
        loaded = true
    }
    LaunchedEffect(Unit) { runCatching { app.library.refresh() } }

    when {
        error != null -> ErrorBox(error!!) { reload++ }
        catalogs.isEmpty() && continueList.isEmpty() && !loaded -> Loading("Je add-ons laden…")
        // Klaar met laden maar niets om te tonen (bijv. alleen Torrentio, geen Cinemeta): niet eeuwig "laden" tonen
        catalogs.isEmpty() && continueList.isEmpty() -> ErrorBox(
            "Je add-ons hebben geen lijsten met films of series. Voeg Cinemeta toe in Stremio (of via Profiel → Add-ons beheren) en probeer opnieuw.",
        ) { loaded = false; reload++ }
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomSpace())) {
            catalogs.firstOrNull()?.let { first -> item(key = "hero") { HeroBanner(nav, first) } }
            if (continueList.isNotEmpty()) {
                item(key = "continue") {
                    Column {
                        Box(Modifier.padding(horizontal = hp)) { RowHeader("Verder kijken") }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = hp, vertical = 4.dp)) {
                            items(continueList) { li ->
                                ContinueCard(li) { nav.go(Screen.Detail(li.type, li.id)) }
                            }
                        }
                    }
                }
            }
            items(catalogs.size) { i -> CatalogRow(nav, catalogs[i]) }
        }
    }
}

/** Grote banner bovenaan die door een paar titels bladert (zoals Nuvio). */
@Composable
private fun HeroBanner(nav: Nav, c: CatalogDef) {
    val app = App.instance
    val tv = isTv()
    var list by remember(c) { mutableStateOf<List<MetaPreview>>(emptyList()) }
    LaunchedEffect(c) { list = runCatching { app.stremio.catalog(c) }.getOrDefault(emptyList()).take(6) }
    val screenH = LocalConfiguration.current.screenHeightDp
    val h = (screenH * if (tv) 0.62f else 0.58f).dp
    if (list.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(h).background(Z.panel))
        return
    }
    val pager = rememberPagerState { list.size }
    // Tv: bij het openen van de app staat de selectie meteen op "Bekijk details" (één keer per start)
    val heroFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) {
        if (tv && !HeroFocus.done) {
            delay(300)
            if (runCatching { heroFocus.requestFocus() }.isSuccess) HeroFocus.done = true
        }
    }
    LaunchedEffect(list) {
        while (true) {
            delay(8000)
            pager.animateScrollToPage((pager.currentPage + 1) % list.size)
        }
    }
    Box(Modifier.fillMaxWidth().height(h)) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val item = list[page]
            val img = if (tv) item.background ?: bgFor(item.id) ?: item.poster else item.poster ?: item.background
            AsyncImage(model = img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x55000000), 0.25f to Color.Transparent, 0.55f to Color.Transparent, 1f to Z.bg)))
        if (tv) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xCC0D0D0D), Color.Transparent))))
        val item = list[pager.currentPage.coerceIn(0, list.size - 1)]
        var meta by remember(item.id) { mutableStateOf(app.stremio.cachedMeta(item.type, item.id)) }
        LaunchedEffect(item.id) { meta = runCatching { app.stremio.meta(item.type, item.id) }.getOrNull() ?: meta }
        Column(
            Modifier.align(if (tv) Alignment.BottomStart else Alignment.BottomCenter).fillMaxWidth(if (tv) 0.5f else 1f)
                .padding(start = 24.dp, end = 24.dp, bottom = 14.dp),
            horizontalAlignment = if (tv) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            val logo = meta?.logo ?: item.logo ?: logoFor(item.id)
            LogoOrTitle(item.id, logo, item.name, if (tv) 90.dp else 80.dp, if (tv) Alignment.CenterStart else Alignment.Center)
            Spacer(Modifier.height(10.dp))
            val m = meta
            val line = listOfNotNull(if (item.type == "series") "Serie" else "Film", m?.genres?.firstOrNull()?.let { com.maluku.luku.data.Folders.genreLabel(it) }, (m?.year ?: item.year)?.take(4)).joinToString(" • ")
            Text(line, color = Color(0xFFDDDDDD), fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                statusLabel(m?.status)?.let { OutlineBadge(it) }
                m?.imdbRating?.let { ImdbTag(it) }
            }
            Spacer(Modifier.height(14.dp))
            LukuButton("Bekijk details", modifier = Modifier.widthIn(min = 170.dp).focusRequester(heroFocus)) { nav.go(Screen.Detail(item.type, item.id)) }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in list.indices) {
                    val on = i == pager.currentPage
                    Box(Modifier.size(if (on) 18.dp else 6.dp, 6.dp).background(if (on) Color.White else Color(0x66FFFFFF), RoundedCornerShape(3.dp)))
                }
            }
        }
    }
}

private object HeroFocus { var done = false }

fun bgFor(id: String): String? = if (id.startsWith("tt")) "https://images.metahub.space/background/large/$id/img" else null
fun logoFor(id: String): String? = if (id.startsWith("tt")) "https://images.metahub.space/logo/medium/$id/img" else null

fun statusLabel(s: String?): String? = when (s?.lowercase()) {
    null, "" -> null
    "continuing", "returning series", "in production" -> "LOOPT NOG"
    "ended", "canceled", "cancelled" -> "AFGELOPEN"
    else -> s.uppercase()
}

/** Titel-logo (plaatje) of anders de naam in grote letters. */
@Composable
fun LogoOrTitle(key: String, logo: String?, name: String, height: Dp, align: Alignment) {
    var failed by remember(key, logo) { mutableStateOf(logo == null) }
    if (!failed) {
        AsyncImage(
            model = logo,
            contentDescription = name,
            contentScale = ContentScale.Fit,
            alignment = align,
            onError = { failed = true },
            modifier = Modifier.fillMaxWidth(0.8f).height(height),
        )
    } else {
        Text(
            name,
            color = Z.text,
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            lineHeight = 34.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (align == Alignment.Center) TextAlign.Center else TextAlign.Start,
        )
    }
}

/** Brede kaart voor "Verder kijken": beeld van de aflevering, tijd over en voortgang. */
@Composable
fun ContinueCard(li: LibItem, onClick: () -> Unit) {
    val app = App.instance
    val w = if (isTv()) 300.dp else 250.dp
    var meta by remember(li.id) { mutableStateOf(app.stremio.cachedMeta(li.type, li.id)) }
    LaunchedEffect(li.id) { if (li.type == "series") meta = runCatching { app.stremio.meta(li.type, li.id) }.getOrNull() ?: meta }
    val video = meta?.videos?.firstOrNull { it.id == li.videoId }
    val still = video?.thumbnail ?: stillFor(li.type, li.id, li.videoId) ?: li.poster
    Column(Modifier.width(w)) {
        Box(
            Modifier
                .tv(RoundedCornerShape(14.dp), onClick)
                .width(w)
                .aspectRatio(16f / 9f)
                .background(Z.panel2, RoundedCornerShape(14.dp)),
        ) {
            var failed by remember(still) { mutableStateOf(false) }
            AsyncImage(
                model = if (failed) li.poster else still,
                contentDescription = li.name,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xAA000000))))
            val left = (li.duration - li.timeOffset) / 60_000
            if (li.duration > 0 && left > 0) {
                Box(Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color(0xCC000000), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp)) {
                    Text("nog $left min", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            ProgressLine(li.progress, Modifier.align(Alignment.BottomCenter).padding(start = 10.dp, end = 10.dp, bottom = 10.dp))
        }
        val parts = li.videoId?.split(":")?.takeIf { it.size >= 3 }
        if (parts != null) Text("S${parts[1]} E${parts[2]}", color = Z.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        Text(li.name, color = Z.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (parts == null) 8.dp else 0.dp))
        if (video != null) Text(video.title, color = Z.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun CatalogRow(nav: Nav, c: CatalogDef) {
    val app = App.instance
    val hp = if (isTv()) 0.dp else 16.dp
    var items by remember(c) { mutableStateOf<List<MetaPreview>?>(null) }
    LaunchedEffect(c) {
        items = runCatching { app.stremio.catalog(c) }.getOrDefault(emptyList())
    }
    val list = items
    if (list != null && list.isEmpty()) return
    Column {
        Box(Modifier.padding(horizontal = hp)) { RowHeader(c.name.ifBlank { typeLabel(c.type) } + " - " + typeLabel(c.type)) { nav.go(Screen.CatalogAll(c)) } }
        if (list == null) {
            Box(Modifier.height(200.dp).padding(horizontal = hp)) { Text("Laden…", color = Z.dim) }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = hp, vertical = 4.dp)) {
                items(list.size) { i -> val m = list[i]; Poster(m, width = if (isTv()) 140 else 118) { nav.go(Screen.Detail(m.type, m.id)) } }
            }
        }
    }
}

// ======================= Zoeken + Ontdekken (Nuvio-stijl) =======================

/** Zoekwoord dat het zoekscherm meteen moet gebruiken (bijv. na tikken op een acteur). */
object PendingSearch {
    private var q: String? = null
    fun set(text: String) { q = text }
    fun take(): String? = q.also { q = null }
}

@Composable
fun posterColumns(): GridCells {
    val w = LocalConfiguration.current.screenWidthDp
    return if (w < 600) GridCells.Fixed(3) else GridCells.Adaptive(140.dp)
}

@Composable
fun SearchScreen(nav: Nav) {
    val app = App.instance
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(PendingSearch.take() ?: "") }
    var results by remember { mutableStateOf<List<MetaPreview>?>(null) }
    var busy by remember { mutableStateOf(false) }

    // Ontdekken
    val types = listOf("movie" to "Films", "series" to "Series")
    var typeIdx by remember { mutableIntStateOf(0) }
    val type = types[typeIdx].first
    val catalogs = remember(type, app.stremio.addons) { app.stremio.discoverCatalogs(type) }
    var catIdx by remember(type) { mutableIntStateOf(0) }
    val catalog = catalogs.getOrNull(catIdx)
    val genreEx = catalog?.genreExtra
    var genre by remember(catalog) { mutableStateOf(if (genreEx?.required == true) genreEx.options.firstOrNull() else null) }
    var items by remember { mutableStateOf<List<MetaPreview>?>(null) }
    var more by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<String?>(null) }
    val grid = rememberLazyGridState()

    fun filters(): Map<String, String> {
        val g = genre ?: return emptyMap()
        return mapOf((genreEx?.name ?: "genre") to g)
    }

    var searchTick by remember { mutableIntStateOf(0) }
    val handledTick = remember { intArrayOf(0) }

    // Zoeken terwijl je typt (na een korte pauze). Resultaten verschijnen per add-on zodra die antwoordt.
    LaunchedEffect(query, searchTick) {
        val q = query.trim()
        if (q.isEmpty()) { results = null; busy = false; return@LaunchedEffect }
        // Na Enter meteen zoeken; tijdens typen even wachten tot je klaar bent
        val now = searchTick != handledTick[0]
        handledTick[0] = searchTick
        delay(if (now) 100 else 600)
        busy = true
        results = null
        val acc = ArrayList<MetaPreview>()
        runCatching {
            app.stremio.searchProgressive(q) { chunk ->
                acc += chunk
                results = acc.distinctBy { it.id }
            }
        }
        ensureActive() // al iets nieuws getypt? Dan de oude resultaten niet meer tonen
        results = acc.distinctBy { it.id }
        busy = false
    }

    LaunchedEffect(catalog, genre) {
        items = null
        more = true
        val c = catalog ?: run { items = emptyList(); return@LaunchedEffect }
        val list = runCatching { app.stremio.catalog(c, filters = filters()) }.getOrDefault(emptyList())
        ensureActive()
        items = list
        more = c.supportsSkip && list.isNotEmpty()
    }

    fun loadMore() {
        val c = catalog ?: return
        val cur = items ?: return
        if (loadingMore || !more || query.isNotBlank()) return
        loadingMore = true
        scope.launch {
            val extra = runCatching { app.stremio.catalog(c, filters = filters(), skip = cur.size) }.getOrDefault(emptyList())
            loadingMore = false
            // Intussen naar een andere lijst gewisseld (Films → Series, ander genre)? Dan niet erbij plakken
            if (items !== cur) return@launch
            val merged = (cur + extra).distinctBy { it.id }
            more = merged.size > cur.size
            items = merged
        }
    }

    LaunchedEffect(grid, items) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (last >= (items?.size ?: 0) - 6) loadMore() }
    }

    val searching = query.isNotBlank()
    val shown: List<MetaPreview>? = if (searching) results else items

    LazyVerticalGrid(
        state = grid,
        columns = posterColumns(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomSpace()),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                ScreenTitle("Zoeken")
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Zoek films en series…", color = Z.dim) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Z.dim) },
                    trailingIcon = {
                        if (query.isNotEmpty()) RoundIcon(Icons.Filled.Close, "Wissen", size = 32.dp, bg = Color.Transparent) { query = "" }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Z.panel2,
                        unfocusedContainerColor = Z.panel2,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = Z.text,
                        unfocusedTextColor = Z.text,
                        cursorColor = Z.text,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { searchTick++ }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Tip: je kunt ook op de naam van een acteur zoeken.", color = Z.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, start = 6.dp))
            }
        }
        if (!searching) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text("Ontdekken", color = Z.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        item { DropButton(types[typeIdx].second) { picker = "type" } }
                        if (catalogs.isNotEmpty()) item { DropButton(catalog?.name?.ifBlank { catalog.id } ?: "Catalogus", Modifier.widthIn(max = 220.dp)) { picker = "catalog" } }
                        if (genreEx != null) item { DropButton(genre?.let { com.maluku.luku.data.Folders.genreLabel(it) } ?: "Alle genres") { picker = "genre" } }
                    }
                    if (catalog != null) {
                        Text("${catalog.addonName} • ${typeLabel(catalog.type)}", color = Z.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
        }
        when {
            searching && busy && shown == null -> item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(200.dp)) { Loading("Zoeken…") } }
            !searching && catalogs.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) { Text("Geen catalogi gevonden bij je add-ons.", color = Z.dim) }
            shown == null -> item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(200.dp)) { Loading() } }
            shown.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) { Text("Niets gevonden.", color = Z.dim) }
            else -> {
                items(shown.size) { i -> val m = shown[i]; GridPoster(m) { nav.go(Screen.Detail(m.type, m.id)) } }
                if (!searching && loadingMore) item(span = { GridItemSpan(maxLineSpan) }) { Text("Meer laden…", color = Z.dim, modifier = Modifier.padding(16.dp)) }
                if (searching && busy) item(span = { GridItemSpan(maxLineSpan) }) { Text("Meer zoeken…", color = Z.dim, modifier = Modifier.padding(16.dp)) }
            }
        }
    }

    when (picker) {
        "type" -> PickerDialog("Type", types.map { it.second }, typeIdx, { typeIdx = it }) { picker = null }
        "catalog" -> PickerDialog(
            "Catalogus",
            catalogs.map { c -> c.name.ifBlank { c.id } + if (catalogs.count { it.name == c.name } > 1) " · ${c.addonName}" else "" },
            catIdx,
            { catIdx = it },
        ) { picker = null }
        "genre" -> {
            val g = genreEx
            if (g != null) {
                val opts = (if (g.required) emptyList() else listOf<String?>(null)) + g.options
                PickerDialog(
                    "Genre",
                    opts.map { it?.let { o -> com.maluku.luku.data.Folders.genreLabel(o) } ?: "Alle genres" },
                    opts.indexOf(genre).coerceAtLeast(0),
                    { genre = opts[it] },
                ) { picker = null }
            } else picker = null
        }
    }
}

// ======================= Add-ons =======================

@Composable
fun AddonsScreen(nav: Nav) {
    val app = App.instance
    val scope = rememberCoroutineScope()
    var addonUrl by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var addons by remember { mutableStateOf(app.stremio.addons) }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 30.dp)) {
        item {
            TopBar(nav, "Add-ons (${addons.size})")
            Text(
                "Add-ons komen uit je Stremio-account. Pas je ze aan in Stremio, druk dan hier op Vernieuwen.",
                color = Z.dim,
                fontSize = 13.sp,
            )
        }
        items(addons) { a ->
            Row(
                Modifier.fillMaxWidth().background(Z.panel, RoundedCornerShape(10.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(a.name, color = Z.text, fontWeight = FontWeight.Bold)
                    Text(a.resources.joinToString { it.name }, color = Z.dim, fontSize = 12.sp)
                }
                if (a.transportUrl in app.prefs.extraAddons) {
                    LukuButton("Verwijder", primary = false) {
                        app.stremio.removeExtraAddon(a.transportUrl)
                        scope.launch { runCatching { app.stremio.refreshAddons() }; addons = app.stremio.addons }
                    }
                }
            }
        }
        item {
            SectionTitle("Add-on toevoegen via link")
            OutlinedTextField(
                value = addonUrl,
                onValueChange = { addonUrl = it },
                label = { Text("https://…/manifest.json") },
                singleLine = true,
                colors = lukuFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LukuButton("Toevoegen") {
                    scope.launch {
                        msg = try {
                            app.stremio.addAddon(addonUrl)
                            addons = app.stremio.addons
                            addonUrl = ""
                            "Toegevoegd ✓"
                        } catch (e: Exception) {
                            "Lukt niet: ${e.message}"
                        }
                    }
                }
                LukuButton("Vernieuwen", primary = false) {
                    scope.launch {
                        msg = try {
                            app.stremio.refreshAddons(); addons = app.stremio.addons; "Vernieuwd ✓"
                        } catch (e: Exception) {
                            "Lukt niet: ${e.message}"
                        }
                    }
                }
            }
            if (msg != null) Text(msg!!, color = Z.dim, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

// ======================= Profiel (instellingen) =======================

@Composable
fun SettingsScreen(nav: Nav) {
    val app = App.instance
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = bottomSpace())) {
        item { ScreenTitle("Profiel") }
        item {
            Row(
                Modifier.fillMaxWidth().background(Z.panel, RoundedCornerShape(20.dp)).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(58.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.prefs.partyName.ifBlank { "MALUKU" }, color = Z.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        app.prefs.email?.let { "Ingelogd als $it" } ?: "Zonder account (alleen Cinemeta + zelf toegevoegde add-ons)",
                        color = Z.dim,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        item {
            SettingsCard("Taal") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(3) { i ->
                        val (code, label) = listOf("nl" to "🇳🇱 Nederlands", "en" to "🇬🇧 English", "es" to "🇪🇸 Español")[i]
                        Chip(label, I18n.lang == code) {
                            I18n.lang = code
                            app.prefs.lang = code
                        }
                    }
                }
            }
        }
        item {
            SettingsCard("Add-ons") {
                Text("${app.stremio.addons.size} add-ons uit je Stremio-account", color = Z.dim, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                LukuButton("Add-ons beheren", primary = false) { nav.go(Screen.Addons) }
            }
        }
        item {
            SettingsCard("Opslag") {
                Text(
                    "Vrij op dit apparaat: " + String.format("%.1f GB", app.torrents.freeBytes() / 1e9) +
                        ". Films worden tijdelijk opgeslagen en na het kijken weer verwijderd.",
                    color = Z.dim,
                    fontSize = 13.sp,
                )
            }
        }
        item {
            SettingsCard(l3("Controle", "Check", "Comprobación")) { ControleBlok() }
        }
        item {
            SettingsCard("Account") {
                LukuButton("Uitloggen", primary = false) {
                    if (app.party.active) app.party.leave() // niet als "oud account" in een party blijven hangen
                    app.prefs.logout()
                    app.library.clear()
                    nav.reset(Screen.Login)
                }
            }
        }
        item {
            val ver = remember { runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrDefault("") }
            Text("Teyfey Luku $ver · gemaakt voor MALUKU", color = Z.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Z.panel, RoundedCornerShape(20.dp)).padding(18.dp)) {
        Text(title, color = Z.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

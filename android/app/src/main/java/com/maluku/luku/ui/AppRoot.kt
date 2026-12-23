package com.maluku.luku.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maluku.luku.App
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.maluku.luku.party.PartyPlace
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.vector.ImageVector
import com.maluku.luku.data.CatalogDef
import com.maluku.luku.data.PlayInfo
import com.maluku.luku.data.StreamItem

/** De vaste onderdelen van de zwevende menubalk (onderaan op de telefoon, links op de tv). */
enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    SEARCH("Zoeken", Icons.Filled.Search),
    LIBRARY("Bibliotheek", Icons.Filled.VideoLibrary),
    PARTY("Samen", Icons.Filled.Groups),
    CALENDAR("Kalender", Icons.Filled.CalendarMonth),
    PROFILE("Profiel", Icons.Filled.Person),
}

sealed class Screen {
    data object Login : Screen()
    data class Main(val tab: Tab = Tab.HOME) : Screen()
    data object Search : Screen()
    data object Calendar : Screen()
    data object Addons : Screen()
    data object Discover : Screen()
    data class Folder(val type: String, val folderId: String) : Screen()
    data class CatalogAll(
        val catalog: CatalogDef,
        val filters: Map<String, String> = emptyMap(),
        val title: String? = null,
    ) : Screen()
    data class Detail(val type: String, val id: String) : Screen()
    data class Streams(val info: PlayInfo) : Screen()
    data class Player(val stream: StreamItem, val info: PlayInfo, val race: List<StreamItem> = emptyList(),
        /** Ander nummer = speler opnieuw starten, ook met dezelfde bron. */
        val attempt: Long = 0L,
    ) : Screen()
}

class Nav(start: Screen) {
    val stack = mutableStateListOf(start)
    val current: Screen get() = stack.last()
    fun go(s: Screen) { stack.add(s) }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
    fun reset(s: Screen) { stack.clear(); stack.add(s) }
    fun replace(s: Screen) { stack[stack.lastIndex] = s }
    /** Bij een andere aflevering: ook het bronnenscherm eronder bijwerken (Terug ging eerst naar de vorige aflevering). */
    fun updateStreamsBelow(info: PlayInfo) {
        val i = stack.lastIndex - 1
        val below = stack.getOrNull(i) as? Screen.Streams ?: return
        if (below.info.metaId == info.metaId) stack[i] = Screen.Streams(info)
    }
}

@Composable
fun AppRoot() {
    val app = App.instance
    val nav = remember { Nav(if (app.prefs.loggedIn) Screen.Main() else Screen.Login) }
    val tv = isTv()

    BackHandler(enabled = nav.stack.size > 1) { nav.back() }
    // Op een ander tabblad (Zoeken, Bibliotheek…): Terug gaat eerst naar Home, niet meteen de app uit
    val onOtherTab = nav.stack.size == 1 && (nav.current as? Screen.Main)?.let { it.tab != Tab.HOME } == true
    BackHandler(enabled = onOtherTab) { nav.replace(Screen.Main()) }

    // ---- Samen kijken: navigatie delen ----
    val party = app.party
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        // Volgnummer: afleveringen ophalen duurt soms even. Komt er intussen een nieuwere plek binnen
        // (bijv. eerst Bronnen, meteen daarna Speler), dan mag de oude die niet meer overschrijven.
        var seq = 0
        party.onPlace = { p ->
            val mine = ++seq
            scope.launch {
                val s = when (p) {
                    is PartyPlace.Detail -> Screen.Detail(p.type, p.id)
                    is PartyPlace.Streams -> Screen.Streams(withEpisodes(p.info))
                    is PartyPlace.Player -> Screen.Player(p.stream, withEpisodes(p.info), p.race)
                }
                if (mine == seq) openShared(nav, s)
            }
        }
    }
    val cur = nav.current
    LaunchedEffect(cur) {
        if (!party.active) return@LaunchedEffect
        when (cur) {
            is Screen.Detail -> party.sendPlace(PartyPlace.Detail(cur.type, cur.id))
            is Screen.Streams -> party.sendPlace(PartyPlace.Streams(cur.info))
            is Screen.Player -> party.sendPlace(PartyPlace.Player(cur.stream, cur.info, cur.race))
            else -> {}
        }
    }
    LaunchedEffect(party.notice) {
        if (party.notice != null) { delay(4500); party.notice = null }
    }

    LukuTheme {
        val screen = nav.current
        // Op een tv een rand vrijlaten, anders valt de tekst buiten beeld (overscan)
        val pad = when {
            screen is Screen.Player || screen is Screen.Detail || screen is Screen.Streams || screen is Screen.Main || screen is Screen.Search -> Modifier
            tv -> Modifier.padding(horizontal = 48.dp, vertical = 27.dp)
            else -> Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        }
        Box(Modifier.fillMaxSize().background(Z.bg).then(pad)) {
            when (screen) {
                Screen.Login -> LoginScreen(onDone = { nav.reset(Screen.Main()) })
                is Screen.Main -> MainShell(nav, screen.tab)
                Screen.Search -> MainShell(nav, Tab.SEARCH)
                Screen.Calendar -> CalendarScreen(nav)
                Screen.Addons -> AddonsScreen(nav)
                Screen.Discover -> DiscoverScreen(nav)
                is Screen.Folder -> FolderScreen(nav, screen.type, screen.folderId)
                is Screen.CatalogAll -> CatalogAllScreen(nav, screen.catalog, screen.filters, screen.title)
                is Screen.Detail -> DetailScreen(nav, screen.type, screen.id)
                is Screen.Streams -> StreamsScreen(nav, screen.info)
                // Andere bron of aflevering = nieuwe speler (anders bleef de oude bron spelen)
                is Screen.Player -> androidx.compose.runtime.key(screen.stream, screen.info.videoId, screen.attempt) {
                    PlayerScreen(nav, screen.stream, screen.info, screen.race)
                }
            }
        }
        party.notice?.let { n ->
            Box(Modifier.fillMaxSize().padding(top = 40.dp, start = 20.dp, end = 20.dp), contentAlignment = Alignment.TopCenter) {
                Text(
                    "🎉 $n",
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier.background(Color(0xF0262626), RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
    }
}


/** Iets openen dat een ander in de party koos (zonder het terug te sturen). */
private fun openShared(nav: Nav, s: Screen) {
    val cur = nav.current
    // Al op dezelfde plek? Niets doen.
    if (cur is Screen.Player && s is Screen.Player && cur.info.videoId == s.info.videoId) return
    if (cur == s) return
    if (cur is Screen.Player || (cur is Screen.Streams && s is Screen.Player)) nav.replace(s) else nav.go(s)
}

/** De afleveringenlijst opnieuw ophalen (zit niet in het party-bericht), zodat "volgende aflevering" werkt. */
private suspend fun withEpisodes(info: PlayInfo): PlayInfo {
    if (info.type != "series") return info
    val m = kotlinx.coroutines.withTimeoutOrNull(4000) {
        runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { App.instance.stremio.meta(info.type, info.metaId) } }.getOrNull()
    } ?: return info
    val eps = m.videos.filter { it.season > 0 }.ifEmpty { m.videos }.map { it.id to "${m.name} · ${it.label}" }
    return info.copy(episodes = eps)
}

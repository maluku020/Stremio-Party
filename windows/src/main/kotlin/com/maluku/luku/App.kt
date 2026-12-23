package com.maluku.luku

import com.maluku.luku.data.Library
import com.maluku.luku.data.Prefs
import com.maluku.luku.data.StremioRepo
import com.maluku.luku.player.VlcPlayer
import com.maluku.luku.torrent.TorrentEngine

class App {
    val prefs = Prefs()
    val stremio = StremioRepo(prefs)
    val torrents = TorrentEngine()
    val library = Library(stremio)
    val party = com.maluku.luku.party.Party()
    /** Windows: VLC ingebouwd in het venster. Mac: VLC in een eigen venster (ingebouwd crashte op de Mac). */
    val vlc: com.maluku.luku.player.MediaEngine by lazy {
        // Mac: weer in het app-venster. De crashes kwamen door de torrent-motor (zie MacSignals), niet door VLC.
        // ExternalVlcPlayer blijft bestaan als reserve.
        val inApp = VlcPlayer()
        if (inApp.available || !com.maluku.luku.data.AppDirs.isMac) inApp else com.maluku.luku.player.ExternalVlcPlayer()
    }

    init {
        com.maluku.luku.data.ErrorLog.open(java.io.File(com.maluku.luku.data.AppDirs.data, "foutenboekje.txt"))
        com.maluku.luku.data.ErrorLog.geheim = {
            listOfNotNull(prefs.authKey, prefs.email, prefs.partyName, party.code) + prefs.extraAddons.map { it.removeSuffix("/manifest.json") }
        }
        com.maluku.luku.ui.I18n.lang = prefs.lang
        stremio.loadCached()
    }

    companion object {
        val instance: App by lazy { App() }
    }
}

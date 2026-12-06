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
        if (com.maluku.luku.data.AppDirs.isMac) com.maluku.luku.player.ExternalVlcPlayer() else VlcPlayer()
    }

    init {
        com.maluku.luku.ui.I18n.lang = prefs.lang
        stremio.loadCached()
    }

    companion object {
        val instance: App by lazy { App() }
    }
}

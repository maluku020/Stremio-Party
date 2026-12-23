package com.maluku.luku

import android.app.Application
import com.maluku.luku.data.Library
import com.maluku.luku.data.Prefs
import com.maluku.luku.data.StremioRepo
import com.maluku.luku.torrent.TorrentEngine

class App : Application(), coil.ImageLoaderFactory {
    /** Lichte instellingen voor plaatjes: minder geheugen en werk, vooral op de Chromecast. */
    override fun newImageLoader(): coil.ImageLoader {
        val tv = packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
        return coil.ImageLoader.Builder(this)
            .crossfade(!tv)
            .allowRgb565(tv)
            .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(if (tv) 0.15 else 0.25).build() }
            .diskCache { coil.disk.DiskCache.Builder().directory(cacheDir.resolve("img")).maxSizeBytes(150L * 1024 * 1024).build() }
            .respectCacheHeaders(false)
            .build()
    }

    lateinit var prefs: Prefs
    lateinit var stremio: StremioRepo
    lateinit var torrents: TorrentEngine
    lateinit var library: Library
    val party = com.maluku.luku.party.Party()

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        com.maluku.luku.data.ErrorLog.open(filesDir.resolve("foutenboekje.txt"))
        com.maluku.luku.data.ErrorLog.geheim = {
            listOfNotNull(prefs.authKey, prefs.email, prefs.partyName, party.code) + prefs.extraAddons.map { it.removeSuffix("/manifest.json") }
        }
        val gewoon = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { com.maluku.luku.data.ErrorLog.add("CRASH", e) }
            gewoon?.uncaughtException(t, e)
        }
        vorigeKeer()
        com.maluku.luku.ui.I18n.lang = prefs.lang
        stremio = StremioRepo(prefs)
        torrents = TorrentEngine(this)
        library = Library(this, stremio)
        stremio.loadCached()
        torrents.warmUp()
        party.wake()
    }

    /** Crashes die Kotlin zelf niet ziet (torrent- of videodeel, vastlopen): Android onthoudt de reden. */
    private fun vorigeKeer() {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        runCatching {
            val sp = getSharedPreferences("luku_controle", MODE_PRIVATE)
            val gezien = sp.getLong("gezien", 0L)
            val am = getSystemService(android.app.ActivityManager::class.java)
            val nieuw = am.getHistoricalProcessExitReasons(packageName, 0, 8).filter { it.timestamp > gezien }
            for (r in nieuw.sortedBy { it.timestamp }) {
                val wat = when (r.reason) {
                    android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash in het torrent- of videodeel"
                    android.app.ApplicationExitInfo.REASON_ANR -> "app liep vast"
                    android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> if (r.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) "geheugen vol tijdens gebruik" else null
                    else -> null
                }
                if (wat != null) com.maluku.luku.data.ErrorLog.add("CRASH vorige keer", wat)
            }
            nieuw.maxOfOrNull { it.timestamp }?.let { sp.edit().putLong("gezien", it).apply() }
        }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}

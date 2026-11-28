package com.maluku.luku.torrent

import com.maluku.luku.data.AppDirs
import java.io.File

/**
 * De torrent-motor (libtorrent4j) is een Windows-dll die in een jar zit.
 * Bij de start pakken we hem uit naar %LOCALAPPDATA%\TeyfeyLuku en vertellen we libtorrent4j waar hij staat.
 */
object NativeLib {
    fun prepare() {
        if (System.getProperty("libtorrent4j.jni.path").orEmpty().isNotBlank()) return
        val cl = NativeLib::class.java.classLoader
        val candidates = listOf("lib/x86_64/libtorrent4j.dll", "lib/libtorrent4j.dll", "x86_64/libtorrent4j.dll", "libtorrent4j.dll")
        for (res in candidates) {
            val input = cl.getResourceAsStream(res) ?: continue
            val dir = File(AppDirs.cache.parentFile, "native").apply { mkdirs() }
            val out = File(dir, "libtorrent4j.dll")
            runCatching {
                input.use { i -> val tmp = File(dir, "libtorrent4j.dll.tmp"); tmp.outputStream().use { i.copyTo(it) }; if (!out.exists() || out.length() != tmp.length()) { out.delete(); tmp.renameTo(out) } else tmp.delete() }
            }
            if (out.exists()) System.setProperty("libtorrent4j.jni.path", out.absolutePath)
            return
        }
    }
}

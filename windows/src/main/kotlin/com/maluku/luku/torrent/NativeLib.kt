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
        val arm = System.getProperty("os.arch").orEmpty().let { it.contains("aarch64") || it.contains("arm64") }
        val file = if (AppDirs.isMac) "libtorrent4j.dylib" else "libtorrent4j.dll"
        val archDirs = if (arm) listOf("arm64", "aarch64") else listOf("x86_64", "amd64")
        val candidates = archDirs.map { "lib/$it/$file" } + listOf("lib/$file", "$file")
        for (res in candidates) {
            val input = cl.getResourceAsStream(res) ?: continue
            val dir = File(AppDirs.cache, "native").apply { mkdirs() }
            val out = File(dir, file)
            runCatching {
                input.use { i -> val tmp = File(dir, "$file.tmp"); tmp.outputStream().use { i.copyTo(it) }; if (!out.exists() || out.length() != tmp.length()) { out.delete(); tmp.renameTo(out) } else tmp.delete() }
            }
            if (out.exists()) System.setProperty("libtorrent4j.jni.path", out.absolutePath)
            return
        }
    }
}

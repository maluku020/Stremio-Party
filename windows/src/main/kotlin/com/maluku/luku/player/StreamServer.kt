package com.maluku.luku.player

import com.maluku.luku.torrent.TorrentStream
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import kotlin.concurrent.thread

/**
 * Kleine webserver op deze pc (alleen 127.0.0.1): VLC leest de film via http,
 * en wij halen de bytes uit de torrent zodra ze binnen zijn. Spoelen werkt via "Range".
 */
object StreamServer {
    @Volatile var stream: TorrentStream? = null
    /** Nummer in de link van de huidige film: een oude VLC-verbinding (vorige film) krijgt geen bytes van de nieuwe. */
    @Volatile private var token: String? = null
    private var server: ServerSocket? = null

    val port: Int
        @Synchronized get() {
            val s = server ?: ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also {
                server = it
                thread(isDaemon = true, name = "stream-server") { acceptLoop(it) }
            }
            return s.localPort
        }

    /** Link voor VLC. Een nieuwe link per film, zodat VLC niets oud onthoudt. */
    fun urlFor(t: TorrentStream): String {
        val tok = System.nanoTime().toString()
        token = tok
        stream = t
        val name = URLEncoder.encode(t.name.substringAfterLast('/').ifBlank { "video.mkv" }, "UTF-8").replace("+", "%20")
        return "http://127.0.0.1:$port/$tok/$name"
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (!ss.isClosed) {
            val sock = runCatching { ss.accept() }.getOrNull() ?: continue
            thread(isDaemon = true, name = "stream-client") { runCatching { serve(sock) }; runCatching { sock.close() } }
        }
    }

    private val logFile by lazy { java.io.File(com.maluku.luku.data.AppDirs.logs, "stream.log").apply { if (length() > 300_000) delete() } }
    fun log(msg: String) {
        runCatching { logFile.appendText(java.text.SimpleDateFormat("HH:mm:ss.SSS").format(java.util.Date()) + "  " + msg + "\n") }
    }

    private fun serve(sock: Socket) {
        sock.tcpNoDelay = true
        val input = BufferedInputStream(sock.getInputStream())
        val out = sock.getOutputStream()
        while (true) {
            val lines = readHeader(input) ?: return
            val first = lines.firstOrNull() ?: return
            val method = first.substringBefore(' ')
            val range = lines.firstOrNull { it.startsWith("range:", ignoreCase = true) }?.substringAfter(':')?.trim()
            val t = stream
            log("$first  range=$range  stream=${t?.name}  closed=${t?.closed}")
            val path = first.substringAfter(' ').substringBefore(' ')
            val tok = path.removePrefix("/").substringBefore('/')
            if (t == null || t.closed || tok != token) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                out.flush()
                return
            }
            val size = t.size
            var start = 0L
            var end = size - 1
            var partial = false
            if (range != null && range.startsWith("bytes=")) {
                val spec = range.removePrefix("bytes=").substringBefore(',')
                val a = spec.substringBefore('-').trim()
                val b = spec.substringAfter('-').trim()
                if (a.isEmpty() && b.isNotEmpty()) {
                    start = maxOf(0, size - b.toLong())
                } else {
                    start = a.toLongOrNull() ?: 0L
                    if (b.isNotEmpty()) end = minOf(size - 1, b.toLong())
                }
                partial = true
            }
            if (start >= size || end < start) {
                out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$size\r\nContent-Length: 0\r\n\r\n".toByteArray())
                out.flush()
                continue
            }
            val len = end - start + 1
            val head = StringBuilder()
            head.append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            head.append("Content-Type: ${mime(t.name)}\r\n")
            head.append("Accept-Ranges: bytes\r\n")
            head.append("Content-Length: $len\r\n")
            if (partial) head.append("Content-Range: bytes $start-$end/$size\r\n")
            head.append("Connection: keep-alive\r\n\r\n")
            out.write(head.toString().toByteArray())
            log("  -> ${if (partial) 206 else 200} $start-$end/$size")
            if (method == "HEAD") { out.flush(); continue }
            try { send(t, out, start, len) } catch (e: Exception) { log("  !! ${e.message}"); throw e }
            out.flush()
        }
    }

    private fun send(t: TorrentStream, out: OutputStream, start: Long, len: Long) {
        val buf = ByteArray(256 * 1024)
        var pos = start
        var left = len
        while (left > 0) {
            if (t.closed || stream !== t) throw java.io.IOException("gestopt")
            val n = t.read(pos, buf, 0, minOf(buf.size.toLong(), left).toInt())
            // Eerder klaar dan beloofd: verbinding sluiten (anders denkt VLC dat de volgende bytes nog bij dit stuk horen)
            if (n <= 0) throw java.io.IOException("einde bestand na ${len - left} van $len bytes")
            out.write(buf, 0, n)
            pos += n
            left -= n
        }
    }

    private fun readHeader(input: BufferedInputStream): List<String>? {
        val lines = ArrayList<String>()
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return null
            if (c == '\n'.code) {
                val line = sb.toString().trimEnd('\r')
                sb.setLength(0)
                if (line.isEmpty()) return if (lines.isEmpty()) null else lines
                lines.add(line)
            } else sb.append(c.toChar())
            if (sb.length > 8192) return null
        }
    }

    private fun mime(name: String) = when (name.substringAfterLast('.').lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "ts" -> "video/mp2t"
        else -> "video/x-matroska"
    }
}

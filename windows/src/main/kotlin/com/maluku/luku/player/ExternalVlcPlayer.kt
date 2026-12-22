package com.maluku.luku.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

/**
 * Mac: de film speelt in een eigen VLC-venster (de VLC-app zit in Teyfey Luku).
 * Teyfey Luku bestuurt dat venster via VLC's ingebouwde webbediening op 127.0.0.1
 * (pauze, spoelen, tijd uitlezen), zodat Samen kijken en Verder kijken gewoon werken.
 * Zo hoeft VLC nooit zelf terug te bellen naar Java; dat liet de app op de Mac crashen.
 */
class ExternalVlcPlayer : MediaEngine {
    private val vlcBin: File? = listOfNotNull(
        System.getProperty("compose.application.resources.dir")?.let { File(it, "VLC.app/Contents/MacOS/VLC") },
        File("/Applications/VLC.app/Contents/MacOS/VLC"),
    ).firstOrNull { it.exists() }

    override val available: Boolean = vlcBin != null
    override val frame: ImageBitmap? = null
    override val external = true
    override var playing by mutableStateOf(false); private set
    override var buffering by mutableStateOf(true); private set
    override var ended by mutableIntStateOf(0); private set
    override var error by mutableStateOf<String?>(null); private set
    override var closedByUser by mutableIntStateOf(0); private set
    override var onFirstPlay: (() -> Unit)? = null

    private val http = OkHttpClient.Builder().connectTimeout(1, TimeUnit.SECONDS).readTimeout(2, TimeUnit.SECONDS).build()
    private val auth = Credentials.basic("", "luku")
    private var proc: Process? = null
    private var port = 0
    @Volatile private var timeMs = 0L
    @Volatile private var lengthMs = 0L
    @Volatile private var paused = false
    @Volatile private var vol = 256
    private var started = false
    private var stopping = false
    private var poller: Thread? = null

    override fun play(url: String, startMs: Long, subtitles: List<File>, title: String) {
        stop()
        val bin = vlcBin ?: run { error = "VLC zit niet in de app."; return }
        if (!bin.canExecute()) runCatching { bin.setExecutable(true, false) }
        port = ServerSocket(0).use { it.localPort }
        started = false
        stopping = false
        playing = false
        buffering = true
        error = null
        timeMs = startMs
        lengthMs = 0
        val args = ArrayList<String>()
        args += bin.absolutePath
        args += listOf(
            "--extraintf=http", "--http-host=127.0.0.1", "--http-port=$port", "--http-password=luku",
            "--fullscreen", "--no-video-title-show", "--play-and-exit", "--no-playlist-autostart",
            "--network-caching=5000", "--meta-title=$title", "--video-title=$title",
        )
        if (startMs > 0) args += "--start-time=${startMs / 1000}"
        subtitles.firstOrNull()?.let { args += "--sub-file=${it.absolutePath}" }
        if (subtitles.size > 1) args += "--input-slave=" + subtitles.drop(1).joinToString("#") { it.toPath().toUri().toString() }
        args += url
        val p = runCatching { ProcessBuilder(args).redirectErrorStream(true).redirectOutput(File(com.maluku.luku.data.AppDirs.logs, "vlc-venster.log")).start() }
            .getOrElse { error = "VLC kon niet starten: ${it.message}"; return }
        proc = p
        poller = Thread({ pollLoop(p) }, "vlc-poll").apply { isDaemon = true; start() }
    }

    private fun pollLoop(p: Process) {
        while (p.isAlive) {
            runCatching {
                val res = http.newCall(Request.Builder().url("http://127.0.0.1:$port/requests/status.json").header("Authorization", auth).build()).execute()
                res.use {
                    if (it.isSuccessful) {
                        val o = JSONObject(it.body!!.string())
                        val state = o.optString("state")
                        timeMs = (o.optDouble("position", -1.0).takeIf { pos -> pos >= 0 && o.optLong("length") > 0 }
                            ?.let { pos -> (pos * o.optLong("length") * 1000).toLong() }) ?: (o.optLong("time") * 1000)
                        lengthMs = o.optLong("length") * 1000
                        vol = o.optInt("volume", vol)
                        paused = state == "paused"
                        when (state) {
                            "playing" -> {
                                playing = true
                                if (lengthMs > 0) buffering = false
                                if (!started && lengthMs > 0) { started = true; onFirstPlay?.invoke() }
                            }
                            "paused" -> { playing = false; buffering = false }
                        }
                    }
                }
            }
            Thread.sleep(500)
        }
        playing = false
        if (stopping) return
        // Venster dicht: aan het eind = afgelopen, anders heeft de gebruiker VLC zelf gesloten
        if (lengthMs > 0 && timeMs >= lengthMs - 15_000) ended++ else if (started) closedByUser++ else error = "VLC is gestopt voordat de film begon."
    }

    private fun command(q: String) {
        val p = port
        if (p == 0) return
        Thread {
            runCatching {
                http.newCall(Request.Builder().url("http://127.0.0.1:$p/requests/status.json?$q").header("Authorization", auth).build()).execute().close()
            }
        }.apply { isDaemon = true; start() }
    }

    override fun isPaused() = paused
    override fun setPaused(paused: Boolean) {
        this.paused = paused
        command(if (paused) "command=pl_forcepause" else "command=pl_forceresume")
    }
    override fun position() = timeMs
    override fun duration() = lengthMs
    override fun seekTo(ms: Long) {
        timeMs = ms.coerceAtLeast(0)
        command("command=seek&val=${timeMs / 1000}")
    }
    // Audio- en ondertitelkeuze doe je op de Mac in het VLC-venster zelf (menu Audio / Ondertitels)
    override fun audioTracks(): List<Track> = emptyList()
    override fun audioTrack() = -1
    override fun setAudioTrack(id: Int) {}
    override fun subtitleTracks(): List<Track> = emptyList()
    override fun subtitleTrack() = -1
    override fun setSubtitleTrack(id: Int) {}
    override fun volume() = vol * 100 / 256
    override fun setVolume(v: Int) {
        vol = v.coerceIn(0, 150) * 256 / 100
        command("command=volume&val=$vol")
    }
    override fun setMuted(m: Boolean) = setVolume(if (m) 0 else 100)

    override fun stop() {
        stopping = true
        val p = proc ?: return
        proc = null
        runCatching { p.destroy() }
        Thread { runCatching { if (!p.waitFor(3, TimeUnit.SECONDS)) p.destroyForcibly() } }.apply { isDaemon = true; start() }
        playing = false
    }

    override fun release() = stop()
}

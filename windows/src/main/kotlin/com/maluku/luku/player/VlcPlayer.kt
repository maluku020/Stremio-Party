package com.maluku.luku.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ImageInfo
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.media.MediaSlaveType
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.State
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import uk.co.caprica.vlcj.player.embedded.videosurface.CallbackVideoSurface
import uk.co.caprica.vlcj.player.embedded.videosurface.VideoSurfaceAdapters
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat
import java.io.File
import java.nio.ByteBuffer

data class Track(val id: Int, val name: String)

/**
 * Eén VLC-speler voor de hele app (VLC zit in de installatie).
 * Beeldjes gaan naar een Compose-plaatje ([frame]), zodat de knoppen er gewoon overheen kunnen.
 */
class VlcPlayer : MediaEngine {
    override val available: Boolean = runCatching { NativeDiscovery().discover() }.getOrDefault(false)

    private val factory: MediaPlayerFactory? =
        if (available) runCatching {
            val args = arrayListOf(
                "--no-video-title-show", "--network-caching=2000", "--file-caching=2000", // 2 s voorraad (was 3): sneller beeld na spoelen
                "--file-logging", "--logfile=" + java.io.File(com.maluku.luku.data.AppDirs.logs, "vlc.log").absolutePath, "--log-verbose=1",
            )
            if (com.maluku.luku.data.AppDirs.isMac) {
                // Mac: niet met de videochip (VideoToolbox) uitpakken. Die beeldjes (CVPN) kan VLC niet combineren met
                // ondertitels ("blending RGBA to CVPN failed"), dus ondertitels in .mkv bleven onzichtbaar.
                // Apple-chips pakken 1080p/4K makkelijk gewoon met de processor uit.
                args += listOf("--codec=avcodec,all", "--avcodec-hw=none")
            }
            MediaPlayerFactory(*args.toTypedArray())
        }.getOrNull() else null
    private val mp: EmbeddedMediaPlayer? = factory?.mediaPlayers()?.newEmbeddedMediaPlayer()

    override var frame by mutableStateOf<ImageBitmap?>(null); private set
    override var playing by mutableStateOf(false); private set
    override var buffering by mutableStateOf(true); private set
    /** Telt op elke keer dat een video helemaal af is. */
    override var ended by mutableStateOf(0); private set
    override var error by mutableStateOf<String?>(null)
    /** Wordt aangeroepen als de speler voor het eerst echt speelt. */
    override var onFirstPlay: (() -> Unit)? = null
    override val external = false
    override val closedByUser = 0
    private var startedOnce = false

    /**
     * Alle start/stop-opdrachten voor VLC gaan één voor één via deze aparte thread.
     * Stoppen kan even duren (VLC wacht tot zijn eigen threads klaar zijn); op de scherm-thread
     * liep de app dan vast, en twee opdrachten tegelijk lieten VLC soms crashen.
     */
    private val ctl = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "vlc-control").apply { isDaemon = true } }

    private var info: ImageInfo? = null
    private var bytes = ByteArray(0)

    init {
        mp?.videoSurface()?.set(
            CallbackVideoSurface(
                object : BufferFormatCallback {
                    override fun getBufferFormat(w: Int, h: Int): BufferFormat {
                        com.sun.jna.Native.detach(false)
                        info = ImageInfo.makeN32(w, h, ColorAlphaType.OPAQUE)
                        return RV32BufferFormat(w, h)
                    }

                    override fun allocatedBuffers(buffers: Array<out ByteBuffer>) {
                        bytes = ByteArray(buffers[0].limit())
                    }
                },
                object : RenderCallback {
                    override fun display(mediaPlayer: MediaPlayer, nativeBuffers: Array<out ByteBuffer>, bufferFormat: BufferFormat) {
                        // Deze VLC-thread aan Java gekoppeld laten (niet elk beeldje opnieuw koppelen: dat crashte soms op de Mac)
                        com.sun.jna.Native.detach(false)
                        val i = info ?: return
                        val buf = nativeBuffers[0]
                        if (bytes.size != buf.limit()) bytes = ByteArray(buf.limit())
                        buf.get(bytes)
                        buf.rewind()
                        val bmp = Bitmap()
                        bmp.allocPixels(i)
                        bmp.installPixels(bytes)
                        frame = bmp.asComposeImageBitmap()
                    }
                },
                true,
                VideoSurfaceAdapters.getVideoSurfaceAdapter(),
            )
        )
        // Geen VLC-gebeurtenissen (die komen op VLC's eigen threads binnen en lieten de Mac soms crashen):
        // we kijken zelf 4x per seconde hoe het ervoor staat.
        java.util.Timer("vlc-status", true).scheduleAtFixedRate(object : java.util.TimerTask() {
            override fun run() { runCatching { pollState() } }
        }, 250, 250)
    }

    private var lastState: State? = null

    private fun pollState() {
        val p = mp ?: return
        val st = p.status().state() ?: return
        if (st == lastState) return
        lastState = st
        when (st) {
            State.PLAYING -> {
                playing = true
                buffering = false
                error = null
                if (!startedOnce) { startedOnce = true; onFirstPlay?.invoke() }
            }
            State.PAUSED -> { playing = false; buffering = false }
            State.OPENING, State.BUFFERING -> buffering = true
            State.ENDED -> { playing = false; ended++ }
            State.ERROR -> { playing = false; error = "Deze video speelt niet af." }
            else -> {}
        }
    }

    /** Video starten. [subtitles] = lokale .srt/.vtt-bestanden. */
    override fun play(url: String, startMs: Long, subtitles: List<File>, title: String) {
        val p = mp ?: run { error = VlcLocations.diagnosis(); return }
        frame = null
        buffering = true
        startedOnce = false
        lastState = null
        error = null
        val opts = ArrayList<String>()
        opts += ":http-user-agent=TeyfeyLuku/0.1"
        opts += ":network-caching=2000" // was 5 s: na elke sprong 3 s langer wachten dan nodig (film komt van de eigen computer)
        if (startMs > 0) opts += ":start-time=${startMs / 1000}"
        ctl.execute {
            runCatching { p.media().play(url, *opts.toTypedArray()) }
                .onSuccess { hasMedia = true }
                .onFailure { error = "Afspelen mislukt: ${it.message}" }
            // Ondertitels toevoegen; de eerste (Nederlands heeft voorrang) meteen aanzetten
            subtitles.forEachIndexed { i, f ->
                // file:/// (drie streepjes): File.toURI() geeft "file:/Users/…" en dat weigerde VLC ("failed to add … as slave")
                runCatching { p.media().addSlave(MediaSlaveType.SUBTITLE, f.toPath().toUri().toString(), i == 0) }
            }
        }
    }

    override fun isPaused(): Boolean = mp?.status()?.isPlaying != true
    override fun setPaused(paused: Boolean) { mp?.controls()?.setPause(paused) }
    fun togglePause() { mp?.controls()?.pause() }
    override fun position(): Long = mp?.status()?.time() ?: 0L
    override fun duration(): Long = mp?.status()?.length() ?: 0L
    override fun seekTo(ms: Long) { mp?.controls()?.setTime(ms.coerceAtLeast(0)) }
    fun skip(delta: Long) = seekTo(position() + delta)

    override fun audioTracks(): List<Track> = mp?.audio()?.trackDescriptions()?.filter { it.id() >= 0 }?.map { Track(it.id(), it.description()) }.orEmpty()
    override fun audioTrack(): Int = mp?.audio()?.track() ?: -1
    override fun setAudioTrack(id: Int) { mp?.audio()?.setTrack(id) }
    override fun subtitleTracks(): List<Track> = mp?.subpictures()?.trackDescriptions()?.map { Track(it.id(), if (it.id() < 0) "Uit" else it.description()) }.orEmpty()
    override fun subtitleTrack(): Int = mp?.subpictures()?.track() ?: -1
    override fun setSubtitleTrack(id: Int) { mp?.subpictures()?.setTrack(id) }
    override fun volume(): Int = mp?.audio()?.volume() ?: 100
    override fun setVolume(v: Int) { mp?.audio()?.setVolume(v.coerceIn(0, 150)) }
    override fun setMuted(m: Boolean) { mp?.audio()?.isMute = m }

    /**
     * Speelt VLC iets (sinds de laatste stop)? VLC crasht als je "stop" zegt terwijl er nog nooit iets
     * gespeeld heeft (crash 22 dec 06:47 en 15 dec: weg uit de speler tijdens "Torrent zoeken…" of de app sluiten).
     */
    @Volatile private var hasMedia = false

    override fun stop() {
        playing = false
        frame = null
        error = null // hoort bij de vorige film
        ctl.execute {
            if (hasMedia) runCatching { mp?.controls()?.stop() }
            hasMedia = false
        }
    }

    override fun release() {
        val done = java.util.concurrent.CountDownLatch(1)
        ctl.execute {
            if (hasMedia) runCatching { mp?.controls()?.stop() }
            hasMedia = false
            // Geen mp.release()/factory.release(): de app sluit toch af en het opruimen in VLC zelf
            // (input_resource_Terminate) liet de app bij het afsluiten crashen. De Mac ruimt alles op.
            done.countDown()
        }
        // Bij afsluiten hooguit 3 s wachten, dan toch doorgaan
        runCatching { done.await(3, java.util.concurrent.TimeUnit.SECONDS) }
    }
}

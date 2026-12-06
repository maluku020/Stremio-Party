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
class VlcPlayer {
    val available: Boolean = runCatching { NativeDiscovery().discover() }.getOrDefault(false)

    private val factory: MediaPlayerFactory? =
        if (available) runCatching { MediaPlayerFactory("--no-video-title-show", "--quiet", "--network-caching=3000", "--file-caching=3000") }.getOrNull() else null
    private val mp: EmbeddedMediaPlayer? = factory?.mediaPlayers()?.newEmbeddedMediaPlayer()

    var frame by mutableStateOf<ImageBitmap?>(null); private set
    var playing by mutableStateOf(false); private set
    var buffering by mutableStateOf(true); private set
    /** Telt op elke keer dat een video helemaal af is. */
    var ended by mutableStateOf(0); private set
    var error by mutableStateOf<String?>(null)
    /** Wordt aangeroepen als de speler voor het eerst echt speelt. */
    var onFirstPlay: (() -> Unit)? = null
    private var startedOnce = false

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
    fun play(url: String, startMs: Long, subtitles: List<File>) {
        val p = mp ?: run { error = VlcLocations.diagnosis(); return }
        frame = null
        buffering = true
        startedOnce = false
        lastState = null
        error = null
        val opts = ArrayList<String>()
        opts += ":http-user-agent=TeyfeyLuku/0.1"
        opts += ":network-caching=5000"
        if (startMs > 0) opts += ":start-time=${startMs / 1000}"
        p.media().play(url, *opts.toTypedArray())
        // Ondertitels toevoegen; de eerste (Nederlands heeft voorrang) meteen aanzetten
        subtitles.forEachIndexed { i, f ->
            runCatching { p.media().addSlave(MediaSlaveType.SUBTITLE, f.toURI().toString(), i == 0) }
        }
    }

    fun isPaused(): Boolean = mp?.status()?.isPlaying != true
    fun setPaused(paused: Boolean) { mp?.controls()?.setPause(paused) }
    fun togglePause() { mp?.controls()?.pause() }
    fun position(): Long = mp?.status()?.time() ?: 0L
    fun duration(): Long = mp?.status()?.length() ?: 0L
    fun seekTo(ms: Long) { mp?.controls()?.setTime(ms.coerceAtLeast(0)) }
    fun skip(delta: Long) = seekTo(position() + delta)

    fun audioTracks(): List<Track> = mp?.audio()?.trackDescriptions()?.filter { it.id() >= 0 }?.map { Track(it.id(), it.description()) }.orEmpty()
    fun audioTrack(): Int = mp?.audio()?.track() ?: -1
    fun setAudioTrack(id: Int) { mp?.audio()?.setTrack(id) }
    fun subtitleTracks(): List<Track> = mp?.subpictures()?.trackDescriptions()?.map { Track(it.id(), if (it.id() < 0) "Uit" else it.description()) }.orEmpty()
    fun subtitleTrack(): Int = mp?.subpictures()?.track() ?: -1
    fun setSubtitleTrack(id: Int) { mp?.subpictures()?.setTrack(id) }
    fun volume(): Int = mp?.audio()?.volume() ?: 100
    fun setVolume(v: Int) { mp?.audio()?.setVolume(v.coerceIn(0, 150)) }
    fun setMuted(m: Boolean) { mp?.audio()?.isMute = m }

    fun stop() {
        runCatching { mp?.controls()?.stop() }
        playing = false
        frame = null
    }

    fun release() {
        runCatching { mp?.controls()?.stop() }
        runCatching { mp?.release() }
        runCatching { factory?.release() }
    }
}

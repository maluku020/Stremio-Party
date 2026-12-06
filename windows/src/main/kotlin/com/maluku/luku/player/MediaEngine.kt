package com.maluku.luku.player

import androidx.compose.ui.graphics.ImageBitmap
import java.io.File

/** Wat de speler-schermen van een videospeler nodig hebben (ingebouwd op Windows, apart VLC-venster op de Mac). */
interface MediaEngine {
    val available: Boolean
    /** Huidig beeldje; null als de film in een eigen venster speelt. */
    val frame: ImageBitmap?
    /** true = de film speelt in een eigen VLC-venster (Mac). */
    val external: Boolean
    val playing: Boolean
    val buffering: Boolean
    val ended: Int
    val error: String?
    /** De gebruiker heeft het VLC-venster zelf gesloten (alleen Mac). */
    val closedByUser: Int
    var onFirstPlay: (() -> Unit)?

    fun play(url: String, startMs: Long, subtitles: List<File>, title: String)
    fun isPaused(): Boolean
    fun setPaused(paused: Boolean)
    fun position(): Long
    fun duration(): Long
    fun seekTo(ms: Long)
    fun audioTracks(): List<Track>
    fun audioTrack(): Int
    fun setAudioTrack(id: Int)
    fun subtitleTracks(): List<Track>
    fun subtitleTrack(): Int
    fun setSubtitleTrack(id: Int)
    fun volume(): Int
    fun setVolume(v: Int)
    fun setMuted(m: Boolean)
    fun stop()
    fun release()
}

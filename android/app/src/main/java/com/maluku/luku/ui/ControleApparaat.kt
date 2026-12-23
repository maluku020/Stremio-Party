package com.maluku.luku.ui

import android.media.MediaCodecList
import android.os.Build
import com.maluku.luku.App

/** Wat voor apparaat en versie (voor bovenaan de gekopieerde uitslag). */
fun apparaatNaam(): String {
    val app = App.instance
    val v = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
    return "$v · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}"
}

/** Controles die alleen op Android kunnen. */
fun apparaatProeven(): List<Proef> = listOf(
    Proef(l3("Video op dit apparaat", "Video on this device", "Vídeo en este dispositivo")) {
        val soorten = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }.flatMap { it.supportedTypes.toList() }.map { it.lowercase() }.toSet()
        val mist = listOf("video/avc" to "H.264", "video/hevc" to "H.265 (HEVC)").filter { it.first !in soorten }.map { it.second }
        if (mist.isEmpty()) Uitslag(Lamp.GOED, "H.264, H.265" + if ("video/av01" in soorten) ", AV1" else "")
        else Uitslag(if ("H.264" in mist) Lamp.FOUT else Lamp.LETOP, l3("kan niet: ", "not supported: ", "no compatible: ") + mist.joinToString(", "))
    },
)

/** Echte tv (Chromecast), dus zonder iets om in te plakken. */
fun opTelevisie(): Boolean = App.instance.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)

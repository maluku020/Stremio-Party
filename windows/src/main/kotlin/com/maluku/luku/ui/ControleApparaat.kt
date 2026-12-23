package com.maluku.luku.ui

import com.maluku.luku.App

/** Wat voor computer en versie (voor bovenaan de gekopieerde uitslag). */
fun apparaatNaam(): String =
    "${System.getProperty("jpackage.app-version") ?: "dev"} · ${System.getProperty("os.name")} ${System.getProperty("os.version")} ${System.getProperty("os.arch")}"

/** Controles die alleen op de computer kunnen. */
fun apparaatProeven(): List<Proef> = listOf(
    Proef(l3("Videospeler (VLC)", "Video player (VLC)", "Reproductor (VLC)")) {
        if (App.instance.vlc.available) Uitslag(Lamp.GOED, l3("klaar voor gebruik", "ready", "listo"))
        else Uitslag(Lamp.FOUT, l3("start niet: installeer de app opnieuw", "won't start: install the app again", "no arranca: instala la aplicación de nuevo"))
    },
)

/** Echte tv (Chromecast), dus zonder iets om in te plakken. */
fun opTelevisie(): Boolean = false

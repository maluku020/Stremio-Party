package com.maluku.luku.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maluku.luku.App
import com.maluku.luku.data.ErrorLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Tekst meteen in de drie talen van de app. */
fun l3(nl: String, en: String, es: String) = when (I18n.lang) { "en" -> en; "es" -> es; else -> nl }

enum class Lamp(val teken: String) { GOED("🟢"), LETOP("🟠"), FOUT("🔴"), WACHT("⏳") }
class Uitslag(val lamp: Lamp, val tekst: String)
class Proef(val naam: String, val maxMs: Long = 40_000, val doe: suspend () -> Uitslag)

private fun goed(t: String) = Uitslag(Lamp.GOED, t)
private fun letop(t: String) = Uitslag(Lamp.LETOP, t)
private fun fout(t: String) = Uitslag(Lamp.FOUT, t)

/** "Test alles": vaste controles met de echte bronnen, vanaf dit apparaat. Geen AI. */
object Controle {
    var bezig by mutableStateOf(false); private set
    val uit = mutableStateListOf<Pair<String, Uitslag>>()
    private var wanneer = 0L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Bekende rechtenvrije film (Big Buck Bunny) en een heel bekende film om bronnen mee te zoeken. */
    @Volatile var proefTorrent = "dd8255ecdc7ca55fb0bbf81323d87062db1f6d1c"
    private const val PROEF_FILM = "tt0111161"

    private fun proeven(): List<Proef> {
        val app = App.instance
        val repo = app.stremio
        return listOf(
            Proef(l3("Stremio-account", "Stremio account", "Cuenta de Stremio")) {
                repo.refreshAddons() // gooit een fout als de login niet meer goed is
                if (repo.authKey == null) letop(l3("niet ingelogd (zonder account)", "not logged in (no account)", "sin iniciar sesión (sin cuenta)"))
                else goed(l3("ingelogd, ${repo.addons.size} add-ons", "logged in, ${repo.addons.size} add-ons", "sesión iniciada, ${repo.addons.size} complementos"))
            },
            Proef(l3("Lijsten met films", "Movie lists", "Listas de películas")) {
                val c = repo.homeCatalogs().firstOrNull() ?: return@Proef fout(l3("geen add-on met lijsten (Cinemeta)", "no add-on with lists (Cinemeta)", "ningún complemento con listas (Cinemeta)"))
                val n = repo.catalog(c).size
                if (n == 0) fout(l3("lijst is leeg", "list is empty", "la lista está vacía")) else goed(l3("$n titels", "$n titles", "$n títulos"))
            },
            Proef(l3("Film-informatie", "Movie information", "Información de películas")) {
                val m = repo.meta("movie", PROEF_FILM)
                if (m.name == "?" || m.year == null) letop(l3("niet compleet", "incomplete", "incompleta")) else goed(l3("werkt", "works", "funciona"))
            },
            Proef(l3("Bronnen", "Sources", "Fuentes")) {
                if (repo.addons.none { it.supports("stream", "movie", PROEF_FILM) }) return@Proef fout(l3("geen add-on met bronnen (zoals Torrentio)", "no add-on with sources (like Torrentio)", "ningún complemento con fuentes (como Torrentio)"))
                val s = repo.streams("movie", PROEF_FILM)
                val per = s.groupingBy { it.addonName }.eachCount().entries.joinToString(", ") { "${it.key}: ${it.value}" }
                if (s.isEmpty()) fout(l3("geen bronnen voor een heel bekende film", "no sources for a very well-known movie", "sin fuentes para una película muy conocida")) else goed(per)
            },
            Proef(l3("Ondertitels", "Subtitles", "Subtítulos")) {
                if (repo.addons.none { it.supports("subtitles", "movie", PROEF_FILM) }) return@Proef letop(l3("geen add-on met ondertitels (zoals OpenSubtitles)", "no add-on with subtitles (like OpenSubtitles)", "ningún complemento con subtítulos (como OpenSubtitles)"))
                val s = repo.subtitles("movie", PROEF_FILM)
                val talen = s.map { it.lang.uppercase() }.distinct().joinToString(", ")
                if (s.none { it.lang == "nl" }) letop(l3("geen Nederlandse gevonden", "no Dutch ones found", "no hay en neerlandés") + if (talen.isEmpty()) "" else " ($talen)") else goed(talen)
            },
            Proef(l3("Bibliotheek", "Library", "Biblioteca")) {
                if (repo.authKey == null) return@Proef letop(l3("alleen op dit apparaat (niet ingelogd)", "only on this device (not logged in)", "solo en este dispositivo (sin sesión)"))
                app.library.refresh()
                goed(l3("${app.library.items.value.size} bewaard", "${app.library.items.value.size} saved", "${app.library.items.value.size} guardados"))
            },
            Proef(l3("Samen kijken (party-server)", "Watch together (party server)", "Ver juntos (servidor)"), 75_000) {
                val ms = app.party.ping()
                val sec = String.format(java.util.Locale.ROOT, "%.1f", ms / 1000.0)
                if (ms > 8_000) letop(l3("werkt, maar moest eerst wakker worden ($sec s)", "works, but had to wake up first ($sec s)", "funciona, pero tuvo que despertarse ($sec s)"))
                else goed(l3("antwoord in $sec s", "answered in $sec s", "respondió en $sec s"))
            },
            Proef(l3("Torrent-motor", "Torrent engine", "Motor de torrents"), 100_000) {
                if (app.torrents.inGebruik) return@Proef letop(l3("overgeslagen: er speelt een film", "skipped: a movie is playing", "omitido: hay una película en marcha"))
                val t0 = System.currentTimeMillis()
                try {
                    val t = app.torrents.open(proefTorrent, null, emptyList()) {}
                    while (!t.startReady() && !t.closed && System.currentTimeMillis() - t0 < 80_000) delay(200)
                    val sec = String.format(java.util.Locale.ROOT, "%.0f", (System.currentTimeMillis() - t0) / 1000.0)
                    val wie = app.torrents.adressen()
                    when {
                        t.closed -> letop(l3("afgebroken: er werd een film gestart", "stopped: a movie was started", "detenido: se inició una película"))
                        !t.startReady() -> fout(l3("proeffilm kwam niet binnen ($wie contacten)", "test movie didn't arrive ($wie contacts)", "la película de prueba no llegó ($wie contactos)"))
                        else -> goed(l3("proeffilm begon na $sec s ($wie contacten)", "test movie started after $sec s ($wie contacts)", "la película de prueba empezó en $sec s ($wie contactos)")).let { if (System.currentTimeMillis() - t0 > 40_000) letop(it.tekst) else it }
                    }
                } finally {
                    app.torrents.stopProef(proefTorrent)
                }
            },
            Proef(l3("Opslag", "Storage", "Almacenamiento")) {
                val f = java.io.File(app.torrents.dir.apply { mkdirs() }.parentFile, "proef.tmp")
                withContext(Dispatchers.IO) { f.writeText("proef"); check(f.readText() == "proef") { "lezen klopt niet" }; f.delete() }
                val gb = app.torrents.freeBytes() / 1e9
                val t = String.format(java.util.Locale.ROOT, "%.1f GB", gb).let { l3("$it vrij", "$it free", "$it libres") }
                if (gb < 2.5) letop(l3("$t: te weinig voor veel films", "$t: too little for many movies", "$t: poco para muchas películas")) else goed(t)
            },
        ) + apparaatProeven()
    }

    fun start() {
        if (bezig) return
        bezig = true
        wanneer = System.currentTimeMillis()
        val alle = proeven()
        uit.clear()
        uit.addAll(alle.map { it.naam to Uitslag(Lamp.WACHT, "") })
        scope.launch {
            // Eerst het account (dat haalt de add-ons op), daarna de rest tegelijk
            doe(0, alle[0])
            val rest = alle.drop(1).mapIndexed { i, p -> launch { doe(i + 1, p) } }
            rest.forEach { it.join() }
            bezig = false
        }
    }

    private suspend fun doe(i: Int, p: Proef) {
        val u = try {
            withContext(Dispatchers.IO) { withTimeout(p.maxMs) { p.doe() } }
        } catch (e: Throwable) {
            ErrorLog.add("Test ${i + 1}", e)
            fout(tr(ErrorLog.schoon(ErrorLog.uitleg(e))))
        }
        if (i < uit.size) uit[i] = p.naam to u
    }

    fun kop(): String {
        val f = uit.count { it.second.lamp == Lamp.FOUT }
        val o = uit.count { it.second.lamp == Lamp.LETOP }
        return when {
            bezig -> l3("Even geduld…", "One moment…", "Un momento…")
            f > 0 -> l3("$f rood. Kopieer de uitslag en stuur hem naar Claude.", "$f red. Copy the result and send it to Claude.", "$f en rojo. Copia el resultado y envíalo a Claude.")
            o > 0 -> l3("Geen fouten, wel iets om op te letten.", "No errors, but something to note.", "Sin errores, pero hay algo que mirar.")
            else -> l3("Alles werkt! 🎉", "Everything works! 🎉", "¡Todo funciona! 🎉")
        }
    }

    /** Tekst om te kopiëren. Alles gaat nog een keer door de schoonmaak van het foutenboekje. */
    fun kopie(metTest: Boolean): String {
        val d = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT)
        val kop = "TEYFEY LUKU ${apparaatNaam()} · ${d.format(java.util.Date())} · ${java.util.TimeZone.getDefault().id} · ${I18n.lang}"
        val test = if (!metTest || uit.isEmpty()) "" else "\n\nTEST ${d.format(java.util.Date(wanneer))}\n" + uit.joinToString("\n") { (n, u) -> "${u.lamp.teken} $n: ${ErrorLog.schoon(u.tekst)}" }
        return kop + test + "\n\nFOUTENBOEKJE (${ErrorLog.lijst().size})\n" + ErrorLog.tekst()
    }
}

/** Op een tv kun je niets plakken: dan is een foto het handigst. */
@Composable
private fun FotoTip() = Text(
    l3("📷 Op de tv: maak met je telefoon een foto van deze lijst en stuur die naar Claude. Zorg dat je e-mailadres er niet op staat.",
        "📷 On the TV: take a photo of this list with your phone and send it to Claude. Make sure your email address isn't in it.",
        "📷 En la tele: haz una foto de esta lista con el móvil y envíala a Claude. Que no salga tu correo electrónico."),
    color = Z.text, fontSize = 14.sp,
)

/** Blok op de Profiel-pagina: Test alles + foutenboekje, allebei met een kopieerknop. */
@Composable
fun ControleBlok() {
    val clip = LocalClipboardManager.current
    var boekje by remember { mutableStateOf<List<ErrorLog.Regel>?>(null) }
    var gekopieerd by remember { mutableStateOf("") }
    fun kopieer(metTest: Boolean) {
        gekopieerd = runCatching { clip.setText(AnnotatedString(Controle.kopie(metTest))) }.fold(
            { l3("Gekopieerd. Plak het in je gesprek met Claude.", "Copied. Paste it in your chat with Claude.", "Copiado. Pégalo en tu chat con Claude.") },
            { l3("Kopiëren lukte niet. Maak een foto van het scherm.", "Copying failed. Take a picture of the screen.", "No se pudo copiar. Haz una foto de la pantalla.") },
        )
    }

    // Op de tv met ▲▼ regel voor regel langs de uitslag (anders sprong je er in één keer overheen)
    val tv = isTv()
    @Composable
    fun regel(): Modifier = if (tv) Modifier.fillMaxWidth().tv(RoundedCornerShape(8.dp)) {}.padding(horizontal = 8.dp, vertical = 2.dp) else Modifier

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LukuButton(if (Controle.bezig) l3("Bezig met testen…", "Testing…", "Probando…") else "🩺  " + l3("Test alles", "Test everything", "Probar todo"), primary = false) { gekopieerd = ""; Controle.start() }
        Text(l3("Kijkt of alles werkt. Duurt hooguit anderhalve minuut. Er wordt een klein stukje proeffilm opgehaald.", "Checks if everything works. Takes at most a minute and a half. A small piece of a test movie is downloaded.", "Comprueba si todo funciona. Tarda como mucho minuto y medio. Se descarga un trocito de una película de prueba."), color = Z.dim, fontSize = 13.sp)
        if (Controle.uit.isNotEmpty()) {
            Text(Controle.kop(), color = Z.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Controle.uit.forEach { (naam, u) ->
                Row(regel()) {
                    Text(u.lamp.teken, fontSize = 15.sp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(naam, color = Z.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        if (u.tekst.isNotEmpty()) Text(u.tekst, color = Z.dim, fontSize = 13.sp)
                    }
                }
            }
            if (!Controle.bezig && opTelevisie()) FotoTip()
            if (!Controle.bezig) LukuButton("📋  " + l3("Uitslag kopiëren", "Copy result", "Copiar resultado"), primary = false) { kopieer(true) }
        }
        Spacer(Modifier.height(6.dp))
        LukuButton("📒  " + l3("Foutenboekje", "Error log", "Registro de errores"), primary = false) { gekopieerd = ""; boekje = if (boekje == null) ErrorLog.lijst() else null }
        boekje?.let { lijst ->
            Text(l3("Blijft op dit apparaat tot jij het kopieert. Je login, party-code en wat je kijkt staan er niet in. Een paar internetfoutjes zijn normaal.", "Stays on this device until you copy it. Your login, party code and what you watch are not in it. A few internet errors are normal.", "Se queda en este dispositivo hasta que lo copies. No incluye tu sesión, el código de la fiesta ni lo que ves. Algunos errores de internet son normales."), color = Z.dim, fontSize = 13.sp)
            if (lijst.isEmpty()) Text(l3("Leeg. Geen fouten! 🎉", "Empty. No errors! 🎉", "Vacío. ¡Sin errores! 🎉"), color = Z.text, fontSize = 14.sp)
            val f = java.text.SimpleDateFormat("d MMM HH:mm", I18n.locale)
            lijst.take(25).forEach { r ->
                Text("${f.format(java.util.Date(r.laatst))} · ${r.tekst}" + if (r.aantal > 1) "  (${r.aantal}×)" else "", color = Z.dim, fontSize = if (tv) 14.sp else 12.sp, modifier = regel())
            }
            if (opTelevisie()) FotoTip()
            LukuButton("📋  " + l3("Boekje kopiëren", "Copy log", "Copiar registro"), primary = false) { kopieer(false) }
            if (lijst.isNotEmpty()) LukuButton(l3("Boekje leegmaken", "Clear log", "Vaciar registro"), primary = false) { ErrorLog.wis(); boekje = emptyList() }
        }
        if (gekopieerd.isNotEmpty()) Text(gekopieerd, color = Z.good, fontSize = 14.sp)
    }
}

@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import com.maluku.luku.App
import com.maluku.luku.data.AppDirs
import com.maluku.luku.data.ErrorLog
import com.maluku.luku.data.StremioRepo
import com.maluku.luku.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters
import java.io.File
import java.util.Locale
import java.util.Random
import java.util.TimeZone

/** Controle-robot: loopt alle schermen af bij een nep-aanbieder (testbank/nep.py), met goede en met kapotte antwoorden. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SchermenTest {
    companion object {
        private val poort = java.net.ServerSocket(0).use { it.localPort }
        private val partyPoort = java.net.ServerSocket(0).use { it.localPort }
        private val repo = System.getProperty("luku.repo")
        private val app get() = App.instance
        private val video = System.getProperty("luku.video").orEmpty()

        init {
            val p = listOf(
                ProcessBuilder("python3", "$repo/testbank/nep.py", "$poort", video.ifEmpty { "$repo/testbank/nep.py" }),
                ProcessBuilder("node", "$repo/party-server/server.js").also { it.environment()["PORT"] = "$partyPoort" },
            ).map { it.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() }
            Runtime.getRuntime().addShutdownHook(Thread { p.forEach { it.destroyForcibly() } })
            for (x in listOf(poort, partyPoort)) { val eind = System.currentTimeMillis() + 10_000; while (runCatching { java.net.Socket("127.0.0.1", x).close() }.isFailure) { check(System.currentTimeMillis() < eind); Thread.sleep(50) } }
            App.instance.party.serverUrl = "ws://127.0.0.1:$partyPoort"
            stand("ok")
        }

        /** "ok" of "c<getal>" (kapotte antwoorden). */
        fun stand(s: String) {
            StremioRepo.API = "http://127.0.0.1:$poort/$s/api"
            StremioRepo.CINEMETA = "http://127.0.0.1:$poort/$s/cinemeta/manifest.json"
        }

        fun login(s: String, taal: String = "nl") {
            stand(s); app.prefs.logout(); app.library.clear(); I18n.lang = taal
            runBlocking { app.stremio.login("jan@geheim.nl", "nepwachtwoord"); app.stremio.refreshAddons(); runCatching { app.library.refresh() } }
        }

        val ONZIN = Regex("""\b(null|NaN|undefined|Infinity)\b|Invalid Date|Exception|\[\]|NEPGEHEIM|NEPSLEUTEL|\{"|<html""")
        /** Wat van de nep-aanbieder komt begint met Q; dat hoeft niet vertaald. */
        val gezien = HashMap<String, MutableSet<String>>()
        val teSmal = sortedSetOf<String>()
        private var nr = 0
    }

    private fun ComposeUiTest.stap(ms: Long = 300) { mainClock.advanceTimeBy(ms); Thread.sleep(35) }
    private fun ComposeUiTest.is_(t: String) = onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.wacht(t: String, sec: Int = 20) {
        val eind = System.currentTimeMillis() + sec * 1000L
        while (!is_(t)) { if (System.currentTimeMillis() > eind) { foto("FOUT-$t"); fail("niet gezien: $t. Wel: " + teksten().take(40)) }; stap() }
    }
    private fun ComposeUiTest.klik(t: String, heel: Boolean = false) {
        val m = hasClickAction() and (if (heel) hasText(t) or hasContentDescription(t) else hasText(t, substring = true) or hasContentDescription(t, substring = true))
        zoek("knop '$t'") { onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(m).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        stap()
    }
    /** Staat iets onder de rand (dan bestaat het nog niet)? Met het muiswiel een stukje verder. */
    private fun ComposeUiTest.scrol(n: Float = 3f): Boolean {
        onAllNodes(isRoot()).onFirst().performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(width * 0.7f, height * 0.6f)); scroll(n) }
        stap(250); return true
    }
    private fun ComposeUiTest.zoek(t: String) = zoek("'$t'") { is_(t) }
    /** Eerst even wachten (laden), dan naar beneden schuiven, dan weer omhoog. */
    private fun ComposeUiTest.zoek(wat: String, er: () -> Boolean) {
        var n = 0
        tot("$wat in beeld", 40) { if (er()) true else { n++; if (n in 16..40) scrol() else if (n > 40) scrol(-6f); false } }
    }
    private fun ComposeUiTest.icoon(d: String) { tot("icoon $d", 10) { onAllNodes(hasClickAction() and hasContentDescription(d)).fetchSemanticsNodes().isNotEmpty() }; onAllNodes(hasClickAction() and hasContentDescription(d)).onLast().performSemanticsAction(SemanticsActions.OnClick); stap() }
    private fun ComposeUiTest.terug() { runOnIdle { BackDispatcher.back() }; stap() }
    private fun ComposeUiTest.foto(naam: String) {
        val dir = File(System.getProperty("luku.foto") ?: return).apply { mkdirs() }
        runCatching { javax.imageio.ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", File(dir, "%03d-%s.png".format(nr++, naam.filter { it.isLetterOrDigit() || it == '-' }.take(40)))) }
    }
    private fun ComposeUiTest.teksten(): List<String> =
        onAllNodes(SemanticsMatcher("tekst") { SemanticsProperties.Text in it.config }).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }.map { it.text }

    /** Onzin in beeld, en tekst die niet past. */
    private fun ComposeUiTest.kijk(waar: String, verzamel: Boolean = false) {
        for (n in onAllNodes(SemanticsMatcher("tekst") { SemanticsProperties.Text in it.config }).fetchSemanticsNodes()) {
            for (t in n.config[SemanticsProperties.Text]) {
                // (regels uit het foutenboekje mogen een foutsoort noemen)
                if (ONZIN.containsMatchIn(t.text) && " @ " !in t.text) { foto("ONZIN"); fail("onzin in beeld bij $waar: ${t.text}") }
                if (verzamel) gezien.getOrPut(I18n.lang) { sortedSetOf() } += t.text
            }
        }
        // De filmspeler op telefoonbreedte bestaat niet echt: de telefoon draait dan liggend, en het venster op de computer is minstens 900 breed.
        if (onAllNodes(hasTestTag("speler")).fetchSemanticsNodes().any { it.size.width < 600 }) return
        // Past elke losse tekst? (losse stukjes bekijken, niet de samengevoegde knop: daar hoort de maat bij een ander stukje)
        for (n in onAllNodes(SemanticsMatcher("tekst") { SemanticsProperties.Text in it.config }, useUnmergedTree = true).fetchSemanticsNodes()) {
            val t = n.config[SemanticsProperties.Text].singleOrNull()?.text ?: continue
            val l = ArrayList<TextLayoutResult>(); n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(l); val r = l.firstOrNull() ?: continue
            val breed = (0 until r.lineCount).maxOfOrNull { r.getLineRight(it) - r.getLineLeft(it) } ?: 0f
            val geknipt = r.layoutInput.overflow == TextOverflow.Clip && (breed > r.size.width + 4 || r.multiParagraph.height > r.size.height + 6)
            val geplet = t.length > 4 && r.size.width < 22 // bijna geen plek: één letter per regel
            if (t.isNotBlank() && (geknipt || geplet) && teSmal.none { it.endsWith(": " + t.take(60)) }) teSmal += "${waar.take(40)}: ${t.take(60)}"
        }
    }

    private fun scherm(b: Int, h: Int, doe: ComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(b.toFloat(), h.toFloat())) {
        mainClock.autoAdvance = false
        setContent { AppRoot() }
        stap(); doe()
    }

    // ---------------------------------------------------------------- test de test

    @Test fun a_robotZietOnzin() {
        for (t in listOf("Jaar null", "NaN%", "JSONException: x", "nog undefined min", """{"user":1}""")) assertTrue(t, ONZIN.containsMatchIn(t))
        for (t in listOf("Nullify (2020)", "Nannie", "1080p [x]")) assertFalse(t, ONZIN.containsMatchIn(t))
    }

    // ---------------------------------------------------------------- alles goed

    @Test fun b_inloggen() {
        stand("ok"); app.prefs.logout(); I18n.lang = "nl"
        scherm(1280, 800) {
            wacht("Wachtwoord")
            val velden = onAllNodes(hasSetTextAction())
            velden[0].performTextReplacement("jan@geheim.nl"); velden[1].performTextReplacement("fout"); klik("Inloggen", true)
            wacht("Wrong passphrase"); kijk("inloggen fout")
            onAllNodes(hasSetTextAction())[1].performTextReplacement("nepwachtwoord"); stap(); klik("Inloggen", true)
            wacht("Verder kijken"); kijk("home"); zoek("Topper"); kijk("home onder"); foto("home")
        }
    }

    private fun rondje(taal: String, tv: Boolean, b: Int, h: Int) {
        login("ok", taal); Vorm.tv = tv
        fun T(nl: String) = tr(nl)
        try {
            scherm(b, h) {
                val w = "$taal ${b}x$h"
                wacht(T("Verder kijken")); wacht("Qbewaard 1001"); kijk("$w home", true); foto("$w-home")
                icoon(T("Zoeken")); wacht("Qfilm 3"); kijk("$w zoeken", true); klik(T("Films"), true); klik(T("Series"), true); wacht("Qserie 1"); kijk("$w ontdekken", true)
                onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("iets"); stap(900); wacht("1990"); kijk("$w gezocht", true); foto("$w-zoeken")
                icoon(T("Bibliotheek")); wacht("Qbewaard 1002"); klik("A-Z"); kijk("$w bibliotheek", true); foto("$w-bibliotheek")
                icoon(T("Kalender")); wacht("Qdeel"); kijk("$w kalender", true); foto("$w-kalender")
                icoon(T("Samen")); wacht(T("Jouw naam")); kijk("$w samen", true); foto("$w-samen")
                icoon(T("Profiel")); wacht(T("Taal")); kijk("$w profiel", true); foto("$w-profiel"); zoek("Teyfey Luku"); kijk("$w profiel onder", true); repeat(6) { scrol(-20f) }
                klik(T("Add-ons beheren")); wacht("NepTor"); kijk("$w add-ons", true); terug()
                icoon(T("Bibliotheek")); klik("Qbewaard 5001"); wacht("Qverhaal"); kijk("$w serie", true); foto("$w-serie"); repeat(14) { scrol(); stap(80); kijk("$w serie onder", true) }; foto("$w-serie-onder"); repeat(6) { scrol(-20f) }
                klik(if (taal == "nl") "Hervat S1 E2" else if (taal == "en") "Resume S1 E2" else "Reanudar T1 E2"); zoek("Qbestand"); kijk("$w bronnen", true); foto("$w-bronnen")
                klik("720p"); zoek("Qweg"); kijk("$w bronnen 720", true); terug(); terug()
                klik("Qbewaard 1001"); wacht("Qverhaal"); kijk("$w film", true); foto("$w-film"); terug()
            }
        } finally { Vorm.tv = true }
    }

    @Test fun c_rondjeBreed() { rondje("nl", true, 1320, 820); rondje("en", true, 1320, 820); rondje("es", true, 1320, 820) }
    @Test fun c_rondjeKleinVenster() = rondje("nl", true, 900, 560)
    @Test fun c_rondjeTelefoon() { rondje("nl", false, 360, 740); rondje("en", false, 360, 740); rondje("es", false, 360, 740) }

    @Test fun d_anderePlekOpDeWereld() {
        val z = TimeZone.getDefault(); val l = Locale.getDefault()
        try {
            for ((zone, loc) in listOf("Pacific/Auckland" to "tr", "America/Los_Angeles" to "ar", "Asia/Kolkata" to "nl")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone)); Locale.setDefault(Locale(loc))
                login("ok")
                scherm(1320, 820) {
                    icoon("Kalender"); wacht("Qdeel"); kijk("kalender $zone")
                    // narekenen: aflevering S1E1 staat op dag -10; zelf uitgerekend in deze tijdzone
                    val dag = java.time.Instant.now().minus(java.time.Duration.ofDays(4)).atZone(java.time.ZoneId.of(zone)).toLocalDate()
                    val kop = dag.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", Locale("nl", "NL"))).replaceFirstChar { it.uppercase() }
                    assertTrue("$zone: $kop niet in " + teksten().take(30), is_(kop))
                }
            }
        } finally { TimeZone.setDefault(z); Locale.setDefault(l) }
    }

    // ---------------------------------------------------------------- kapotte antwoorden

    /** Alles wat de aanbieder stuurt is op een willekeurige manier stuk, en een aapje klikt overal op. */
    @Test fun e_chaos() {
        val rondes = (System.getenv("RONDES") ?: "16").toInt(); var klikken = 0
        for (zaad in 1..rondes) {
            val r = Random(zaad.toLong()); val taal = listOf("nl", "en", "es")[zaad % 3]
            login("c$zaad", taal); Vorm.tv = zaad % 2 == 0
            try {
                scherm(if (Vorm.tv) 1320 else 360, 800) {
                    repeat(4) { stap(500) }; kijk("chaos $zaad start")
                    val pad = ArrayDeque<String>()
                    repeat(70) {
                        val knoppen = onAllNodes(hasClickAction() and isEnabled()); val n = knoppen.fetchSemanticsNodes()
                        if (n.isEmpty() || r.nextInt(9) == 0) { pad += "terug"; terug() }
                        else {
                            val i = r.nextInt(n.size); val c = n[i].config
                            val naam = c.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "knop $i"
                            if (listOf("Uitloggen", "Log out", "Cerrar ses", "Trailer").any { it in naam }) return@repeat
                            pad += naam.take(30)
                            try { knoppen[i].performSemanticsAction(SemanticsActions.OnClick) } catch (e: AssertionError) { /* net verdwenen */ }
                            klikken++
                        }
                        while (pad.size > 8) pad.removeFirst()
                        repeat(2) { stap(350) }
                        kijk("chaos $zaad na ${pad.joinToString(" > ")}")
                    }
                    if (app.party.active) runOnIdle { app.party.leave() }
                }
            } finally { Vorm.tv = true }
        }
        println("aapje: $klikken klikken in $rondes kapotte werelden")
        assertTrue(klikken > rondes * 30)
        assertTrue("er kwam niets in het foutenboekje", ErrorLog.lijst().isNotEmpty())
        geenGeheimen("na chaos", Controle.kopie(true) + File(AppDirs.data, "foutenboekje.txt").readText())
    }

    // ---------------------------------------------------------------- speler (echte VLC)

    @Test fun f_speler() {
        if (video.isEmpty() || !app.vlc.available) { println("GEEN VLC: speler niet getest"); assertNull("op GitHub hoort VLC er te zijn", System.getenv("CI")); return }
        login("ok")
        scherm(1280, 800) {
            wacht("Verder kijken"); klik("Qbewaard 5001"); klik("Afspelen S1 E1".takeIf { is_(it) } ?: "Hervat S1 E2"); wacht("Qbestand")
            klik("720p"); wacht("Qweg"); klik("Qweg"); wacht("Andere bron kiezen", 40); kijk("kapotte bron"); foto("speler-kapot")
            // Eerst gaf elke volgende bron ook meteen een fout
            klik("Andere bron kiezen"); wacht("1080p"); klik("1080p"); wacht("Qbestand"); klik("Qbestand")
            tot("nog steeds dezelfde aflevering na een kapotte bron", 10) { is_("S1 E1") || is_("S1 E2") }
            tot("beeld na een kapotte bron", 40) { app.vlc.playing && app.vlc.position() > 0 }; assertFalse(is_("Andere bron kiezen")); foto("speler")
            val p0 = app.vlc.position(); runOnIdle { app.vlc.seekTo(p0 + 20_000) }; tot("spoelen", 15) { app.vlc.position() >= p0 + 18_000 }
            kijk("speler")
            icoon("Volgende aflevering"); tot("volgende aflevering", 40) { app.vlc.playing && app.vlc.position() in 1..15_000 }
            terug(); tot("terug bij de goede aflevering", 15) { is_("S1 E3") && is_("Qbestand") }; kijk("terug")
        }
    }
    private fun ComposeUiTest.tot(wat: String, sec: Int, klaar: ComposeUiTest.() -> Boolean) {
        val eind = System.currentTimeMillis() + sec * 1000L
        while (!klaar()) { if (System.currentTimeMillis() > eind) { foto("FOUT-$wat"); fail("$wat lukt niet. In beeld: " + teksten().take(30)) }; stap(200) }
    }

    // ---------------------------------------------------------------- Test alles + foutenboekje

    private fun geenGeheimen(waar: String, t: String) {
        for (x in listOf("NEPGEHEIM", "NEPSLEUTEL", "jan@", "nepwachtwoord", "127.0.0.1", "MLK-", "GEHEIMECODE")) assertFalse("$x staat in de tekst ($waar): $t", x.lowercase() in t.lowercase())
        assertNull("naam van een film of aflevering in de tekst ($waar): $t", Regex("""\bQ[a-z]+""").find(t))
    }

    @Test fun g_testAlles() {
        login("ok"); ErrorLog.wis()
        app.prefs.partyName = "Geheimenaam"
        ErrorLog.add("Proef", java.io.IOException("Unable to resolve host \"mijnserver\": http://jan:NEPGEHEIM@127.0.0.1/x NEPSLEUTEL-GEHEIM-123 jan@geheim.nl /home/x/Qfilm geheim (2020).mkv"))
        scherm(1320, 900) {
            icoon("Profiel"); wacht("Test alles"); klik("Test alles"); tot("test klaar", 60) { !Controle.bezig }; stap(); kijk("test alles"); foto("test-alles")
            for ((n, u) in Controle.uit) println("   ${u.lamp.teken} $n: ${u.tekst}")
            fun lamp(n: String) = Controle.uit.first { it.first.startsWith(n) }.second.lamp
            for (n in listOf("Stremio-account", "Lijsten", "Film-informatie", "Bronnen", "Ondertitels", "Bibliotheek", "Samen")) assertEquals(n, Lamp.GOED, lamp(n))
            assertEquals("zonder torrent-deel hoort dit rood te zijn, geen crash", Lamp.FOUT, lamp("Torrent-motor"))
            klik("Foutenboekje"); wacht("Boekje kopiëren")
            // Bij het boekje staat de QR-knop meteen onder de knop Foutenboekje, boven alle regels (op de tv is hij anders niet te vinden)
            val hoog = onAllNodes(hasText("Toon als QR-code", substring = true) and hasClickAction()).fetchSemanticsNodes().map { it.positionInRoot.y }
            val boek = onAllNodes(hasText("Foutenboekje", substring = true) and hasClickAction()).fetchSemanticsNodes().minOf { it.positionInRoot.y }
            val regels = onAllNodes(hasText("Proef: ", substring = true)).fetchSemanticsNodes().minOf { it.positionInRoot.y }
            assertTrue("QR-knop bij het boekje hoort boven de lijst: $hoog, boekje $boek, regels $regels", hoog.any { it > boek && it < regels })
            kijk("foutenboekje"); foto("foutenboekje")
            // QR-code: van het scherm aflezen zoals een telefoon dat doet
            klik("Toon als QR-code"); wacht("Scan met de camera"); foto("qr")
            val b = onNodeWithContentDescription("QR-code").captureToImage().toAwtImage()
            val gelezen = com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(b.width, b.height, b.getRGB(0, 0, b.width, b.height, null, 0, b.width))))).text
            println("   QR: " + gelezen.replace("\n", " | ")); assertTrue(gelezen, "FOUT Torrent-motor" in gelezen && "BOEKJE" in gelezen); geenGeheimen("QR", gelezen)
            val vol = QrTekst.tekst(Controle.uit.toList(), List(60) { ErrorLog.Regel(it, 0, "Speler: een lange regel met é en nummer $it") }); assertTrue(vol.toByteArray().size <= QrTekst.MAX_BYTES); QrTekst.blokjes(vol)
            klik("Sluiten", true)
            geenGeheimen("uitslag", Controle.kopie(true)); assertFalse("geheimenaam" in Controle.kopie(true).lowercase())
            assertTrue(Controle.kopie(true).contains("Bronnen: NepTor: 7"))
            // Server weg: rood, met een nette melding
            StremioRepo.API = "http://127.0.0.1:9/ok/api"; klik("Test alles"); tot("test klaar", 90) { !Controle.bezig }
            assertEquals(Lamp.FOUT, lamp("Stremio-account")); geenGeheimen("uitslag zonder server", Controle.kopie(true))
        }
        // Ook op telefoonmaat: de knop is er, en de hele code past in beeld en is te lezen
        stand("ok"); Vorm.tv = false; ErrorLog.wis(); repeat(60) { ErrorLog.add("Speler", "een lange regel met é en nummer $it") }
        try {
            scherm(360, 800) {
                icoon("Profiel"); klik("Foutenboekje"); wacht("Boekje kopiëren"); kijk("boekje telefoon"); klik("Toon als QR-code"); wacht("Scan met de camera"); foto("qr-telefoon")
                val k = onNodeWithContentDescription("QR-code"); val v = k.fetchSemanticsNode().boundsInRoot
                println("   QR telefoon: $v"); assertTrue("QR-code vierkant: $v", kotlin.math.abs(v.width - v.height) < 2 && v.width > 230)
                val b = k.captureToImage().toAwtImage()
                val t = com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(b.width, b.height, b.getRGB(0, 0, b.width, b.height, null, 0, b.width))))).text
                assertTrue(t, "BOEKJE (60)" in t)
            }
        } finally { Vorm.tv = true }
        stand("ok"); app.prefs.partyName = ""
        ErrorLog.wis(); repeat(3) { ErrorLog.add("X", "zelfde") }; assertEquals(3, ErrorLog.lijst().single().aantal)
        repeat(200) { ErrorLog.add("X", "nummer $it") }; assertEquals(60, ErrorLog.lijst().size)
        ErrorLog.open(File(AppDirs.data, "foutenboekje.txt")); assertEquals("bewaard na opnieuw openen", 60, ErrorLog.lijst().size); ErrorLog.wis()
    }

    // ---------------------------------------------------------------- vertaling en ruimte (na alle rondjes)

    @Test fun z_vertaald() {
        val nl = gezien["nl"].orEmpty(); val gelijk = Regex("""[A-Za-zÀ-ÿ]{3,}""")
        // Woorden die in beide talen hetzelfde horen te zijn (namen, merken)
        val mag = Regex("""\d+ \w+ \d{4}|\bQ\w+|Jansen|Isseur|mkv|min|Add-ons|Nep\w+|Topper|Vers|IMDb|Teyfey Luku|MALUKU|catalog|meta|stream|subtitles|Torrentio|PAPA|B4QD|https?\S+|[A-Z]-[A-Z]|1080p|720p|HDTV|Nederlands|English|Español|Party|Status|Home|Trailers?|Cast|Account|Details|Genre|Type|Chat|Recent|Extra|Series?|Films?|Drama|Test|dev|Linux|nl|MKV|GB|MB""")
        for (t in listOf("en", "es")) {
            val fout = gezien[t].orEmpty().filter { it in nl && gelijk.containsMatchIn(it.replace(mag, "")) }
            println("NIET VERTAALD ($t): $fout"); assertTrue("niet vertaald ($t): $fout", fout.isEmpty())
        }
    }
    @Test fun z_tekstPast() { println("TE SMAL: $teSmal"); assertTrue("tekst past niet: $teSmal", teSmal.isEmpty()) }
}

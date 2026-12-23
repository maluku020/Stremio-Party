package com.maluku.luku.data

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Foutenboekje: de laatste fouten, alleen op dit apparaat. Er wordt nooit iets verstuurd.
 * Er komen geen links, inloggegevens, party-codes, bestandsnamen of filmtitels in.
 */
object ErrorLog {
    private const val MAX = 60

    data class Regel(val aantal: Int, val laatst: Long, val tekst: String)

    private val regels = ArrayList<Regel>() // nieuwste vooraan
    private var file: File? = null

    /** Teksten die er nooit in mogen (sleutel, e-mail, naam, party-code, eigen add-on-links). Gezet door App. */
    @Volatile var geheim: () -> List<String> = { emptyList() }

    @Synchronized fun open(f: File) {
        file = f
        regels.clear()
        runCatching {
            if (f.exists()) f.readLines().forEach { l ->
                val p = l.split('\t', limit = 3)
                if (p.size == 3) regels += Regel(p[0].toInt(), p[1].toLong(), p[2])
            }
        }
    }

    fun add(plek: String, e: Throwable) {
        if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) return // gewoon weggegaan
        add(plek, uitleg(e) + waar(e))
    }

    fun add(plek: String, wat: String) {
        if (wat.startsWith("Gestopt") || wat.startsWith("Race verloren")) return // zelf weggegaan, geen fout
        val tekst = schoon("$plek: $wat")
        synchronized(this) {
            val oud = regels.firstOrNull { it.tekst == tekst } // dezelfde fout: teller omhoog
            if (oud != null) regels.remove(oud)
            regels.add(0, Regel((oud?.aantal ?: 0) + 1, System.currentTimeMillis(), tekst))
            while (regels.size > MAX) regels.removeAt(regels.lastIndex)
            save()
        }
    }

    @Synchronized fun lijst(): List<Regel> = regels.toList()

    fun tekst(): String {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)
        return lijst().joinToString("\n") { "${f.format(Date(it.laatst))}  ${it.aantal}x  ${it.tekst}" }.ifEmpty { "-" }
    }

    @Synchronized fun wis() { regels.clear(); save() }

    private fun save() {
        val f = file ?: return
        runCatching { f.writeText(regels.joinToString("\n") { "${it.aantal}\t${it.laatst}\t${it.tekst}" }) }
    }

    /** Korte uitleg. Van internetfouten nooit de eigen tekst: daar staat vaak een adres in. */
    fun uitleg(e: Throwable): String {
        val m = e.message.orEmpty()
        return when (e) {
            is kotlinx.coroutines.TimeoutCancellationException, is java.net.SocketTimeoutException, is java.io.InterruptedIOException -> "te traag, geen antwoord op tijd"
            is java.net.UnknownHostException -> "geen internet, of het adres bestaat niet"
            is java.net.SocketException -> "verbinding mislukt of verbroken"
            is javax.net.ssl.SSLException -> "beveiligde verbinding mislukt"
            is org.json.JSONException -> "antwoord was niet te lezen"
            is java.io.IOException -> Regex("""HTTP (\d{3})""").find(m)?.value ?: m.ifBlank { e.javaClass.simpleName } // eigen, leesbare tekst
            else -> Regex("""HTTP (\d{3})""").find(m)?.value ?: (e.javaClass.simpleName + if (m.isBlank()) "" else ": $m")
        }
    }

    private fun waar(e: Throwable): String =
        e.stackTrace.firstOrNull { it.className.startsWith("com.maluku.luku") && !it.className.endsWith("ErrorLog") }
            ?.let { " @ ${it.className.substringAfterLast('.').substringBefore('$')}.${it.methodName.take(40)}:${it.lineNumber}" }.orEmpty()

    /** Alles eruit wat privé is of een adres. */
    fun schoon(s: String): String {
        var t = s
        for (g in runCatching { geheim() }.getOrDefault(emptyList())) {
            if (g.length < 3) continue
            for (vorm in setOf(g, runCatching { java.net.URLEncoder.encode(g, "UTF-8") }.getOrDefault(g))) t = t.replace(vorm, "[geheim]", ignoreCase = true)
        }
        return t
            .replace(Regex("""[A-Za-z][A-Za-z0-9+.-]*:/{1,3}\S+"""), "[link]")
            .replace(Regex("""magnet:\S+"""), "[link]")
            .replace(Regex("""\S+@\S+\.\S+"""), "[e-mail]")
            .replace(Regex("""(?:"[^"]*"|“[^”]*”)"""), "[…]")                           // tussen aanhalingstekens: naam, adres of antwoord
            .replace(Regex("""\{.*"""), "[antwoord]")                                    // stuk van een serverantwoord
            .replace(Regex("""(?<![\w@])(?:[A-Za-z]:)?(?:[/\\][^/\\\s]+){2,}.*"""), "[bestand]")  // pad (met bestandsnaam)
            .replace(Regex("""\b[0-9a-fA-F]{24,}\b"""), "[code]")
            .replace(Regex("""\[?\b[0-9a-fA-F]{1,4}(?::[0-9a-fA-F]{0,4}){3,}\]?(?::\d+)?"""), "[server]")
            .replace(Regex("""\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b"""), "[server]")
            .replace(Regex("""(?<![\w.@])(?:[A-Za-z0-9-]+\.)+(?:com|net|org|io|tv|nl|fun|app|dev|me|xyz|club|cc|to|online|site|info|eu|uk|de|be)\b(?::\d+)?""")) { "[server]" }
            .replace(Regex("""\d+:\d\d(?::\d\d)?(?!\d)"""), "…")         // tijd in de film: anders elke keer een nieuwe regel
            .replace(Regex("""\s+"""), " ").trim().take(260)
    }
}

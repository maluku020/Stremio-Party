package com.maluku.luku.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.maluku.luku.data.ErrorLog

/** De uitslag als QR-code: van de tv naar je telefoon. Op het apparaat zelf gemaakt, er wordt niets verstuurd. (Zelfde idee als in Teyfey.) */
object QrTekst {
    /** Meer dan dit maakt de blokjes te klein om vanaf de bank te scannen. */
    const val MAX_BYTES = 700

    /** Eerst wat fout is, daarna zo veel van het foutenboekje als past. */
    fun tekst(uit: List<Pair<String, Uitslag>>, boekje: List<ErrorLog.Regel>): String {
        val t = StringBuilder(ErrorLog.schoon("TEYFEY LUKU ${apparaatNaam()}"))
        fun erbij(s: String): Boolean {
            if ((t.toString() + "\n" + s).toByteArray().size > MAX_BYTES - 4) return false
            t.append('\n').append(s)
            return true
        }
        for (l in listOf(Lamp.FOUT to "FOUT", Lamp.LETOP to "LET OP")) uit.filter { it.second.lamp == l.first }.forEach { (n, u) -> erbij("${l.second} $n: ${ErrorLog.schoon(u.tekst)}") }
        if (uit.isNotEmpty()) erbij("GOED: ${uit.count { it.second.lamp == Lamp.GOED }} van ${uit.size}")
        erbij("BOEKJE (${boekje.size}):")
        val f = java.text.SimpleDateFormat("dd-MM HH:mm", java.util.Locale.ROOT)
        for (r in boekje) if (!erbij("${f.format(java.util.Date(r.laatst))} ${r.aantal}x ${r.tekst}")) { t.append("\n..."); break }
        return t.toString()
    }

    /** true = zwart blokje. */
    fun blokjes(tekst: String): Array<BooleanArray> {
        val m = QRCodeWriter().encode(
            tekst, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 4),
        )
        return Array(m.height) { y -> BooleanArray(m.width) { x -> m[x, y] } }
    }
}

/** Grote QR-code op wit, midden op het scherm. */
@Composable
fun QrVenster(tekst: String, dicht: () -> Unit) {
    val blokjes = remember(tekst) { QrTekst.blokjes(tekst) }
    val focus = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = dicht) {
        Column(
            Modifier.background(Z.panel, RoundedCornerShape(22.dp)).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(l3("Scan met de camera van je telefoon", "Scan with your phone's camera", "Escanea con la cámara del móvil"), color = Z.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Canvas(Modifier.widthIn(max = 310.dp).fillMaxWidth().aspectRatio(1f).background(Color.White).semantics { contentDescription = "QR-code" }) {
                // Hele puntjes, anders komen er dunne streepjes tussen de blokjes
                val n = blokjes.size
                val b = kotlin.math.floor(size.minDimension / n).coerceAtLeast(1f)
                val rand = kotlin.math.floor((size.minDimension - b * n) / 2)
                for (y in 0 until n) for (x in 0 until n) if (blokjes[y][x]) drawRect(Color.Black, Offset(rand + x * b, rand + y * b), Size(b, b))
            }
            Text(l3("Kopieer de tekst op je telefoon en plak hem bij Claude.", "Copy the text on your phone and paste it to Claude.", "Copia el texto en el móvil y pégalo en Claude."), color = Z.dim, fontSize = 13.sp)
            LukuButton(l3("Sluiten", "Close", "Cerrar"), modifier = Modifier.focusRequester(focus)) { dicht() }
        }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    }
}

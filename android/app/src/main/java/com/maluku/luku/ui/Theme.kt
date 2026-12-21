package com.maluku.luku.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Kleuren in Nuvio-stijl: bijna zwart, wit, grijs. */
object Z {
    val bg = Color(0xFF0D0D0D)
    val panel = Color(0xFF1A1A1A)
    val panel2 = Color(0xFF262626)
    val pill = Color(0xFF333333)
    val line = Color(0xFF2A2A2A)
    val accent = Color(0xFFFFFFFF)
    val onAccent = Color(0xFF000000)
    val focus = Color(0xFFFFFFFF)
    val text = Color(0xFFFFFFFF)
    val dim = Color(0xFF9E9E9E)
    val good = Color(0xFF22B365)
    val mid = Color(0xFFFFB347)
    val bad = Color(0xFFFF6B6B)
    val imdb = Color(0xFFF5C518)
}

@Composable
fun LukuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Z.accent,
            background = Z.bg,
            surface = Z.panel,
            onPrimary = Z.onAccent,
            onBackground = Z.text,
            onSurface = Z.text,
        ),
        content = content,
    )
}

package com.maluku.luku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maluku.luku.App

/** Ruimte onderaan zodat de zwevende menubalk niets bedekt. */
@Composable
fun bottomSpace(): Dp = if (isTv()) 30.dp else 110.dp

/**
 * Hoofdscherm met een zwevende, afgeronde menubalk zoals Nuvio:
 * telefoon = pil onderaan, tv = pil links (zelfde onderdelen).
 */
@Composable
fun MainShell(nav: Nav, tab: Tab) {
    val tv = isTv()
    val select: (Tab) -> Unit = { t -> if (t != tab) nav.replace(Screen.Main(t)) }
    Box(Modifier.fillMaxSize()) {
        val pad = when {
            tv -> Modifier.padding(start = 120.dp, end = 48.dp, top = if (tab == Tab.HOME) 0.dp else 27.dp)
            tab == Tab.HOME -> Modifier
            else -> Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)
        }
        Box(Modifier.fillMaxSize().then(pad)) { TabContent(nav, tab) }
        if (tv) {
            Column(
                Modifier.align(Alignment.CenterStart).padding(start = 22.dp)
                    .background(Color(0xF21C1C1C), RoundedCornerShape(36.dp)).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { for (t in Tab.entries) BarItem(t, t == tab, 56.dp) { select(t) } }
        } else {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
                    .background(Color(0xF21C1C1C), RoundedCornerShape(36.dp)).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { for (t in Tab.entries) BarItem(t, t == tab, 50.dp) { select(t) } }
        }
    }
}

@Composable
private fun TabContent(nav: Nav, tab: Tab) {
    when (tab) {
        Tab.HOME -> HomeScreen(nav)
        Tab.SEARCH -> SearchScreen(nav)
        Tab.LIBRARY -> LibraryScreen(nav)
        Tab.CALENDAR -> CalendarScreen(nav)
        Tab.PARTY -> PartyScreen(nav)
        Tab.PROFILE -> SettingsScreen(nav)
    }
}

@Composable
private fun BarItem(t: Tab, on: Boolean, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size, size - 6.dp)
            .tv(RoundedCornerShape(24.dp), onClick)
            .background(if (on) Color(0xFF3A3A3A) else Color.Transparent, RoundedCornerShape(24.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (t == Tab.PROFILE) {
            // Naam erbij voor de voorleesfunctie (het rondje toont alleen een letter)
            Box(Modifier.semantics { contentDescription = tr(t.label) }) { Avatar(26.dp, on) }
        } else {
            Icon(t.icon, contentDescription = tr(t.label), tint = if (on) Z.text else Z.dim, modifier = Modifier.size(24.dp))
        }
    }
}

/** Rond profielplaatje met de eerste letter van je naam. */
@Composable
fun Avatar(size: Dp, on: Boolean = true) {
    val prefs = App.instance.prefs
    val name = prefs.partyName.ifBlank { prefs.email ?: "" }
    val letter = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "M"
    Box(
        Modifier.size(size).background(if (on) Color.White else Color(0xFF8A8A8A), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(letter, color = Color.Black, fontWeight = FontWeight.Black, fontSize = (size.value * 0.5f).sp) }
}

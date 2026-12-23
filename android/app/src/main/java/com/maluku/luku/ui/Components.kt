package com.maluku.luku.ui

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.maluku.luku.data.MetaPreview

/** Draait de app op een tv (Chromecast met Google TV)? */
@Composable
fun isTv(): Boolean {
    val ctx = LocalContext.current
    return remember { ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }
}

/** Fout als gewone zin (geen technische of Engelse tekst van het systeem). */
fun foutTekst(e: Throwable): String = com.maluku.luku.data.ErrorLog.uitleg(e).replaceFirstChar { it.uppercase() }

/** Klikbaar met vinger én afstandsbediening: witte rand en iets groter als hij geselecteerd is. */
@Composable
fun Modifier.tv(shape: Shape = RoundedCornerShape(12.dp), onClick: () -> Unit): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { focused = it.isFocused }
        .scale(if (focused) 1.05f else 1f)
        .border(if (focused) 3.dp else 0.dp, if (focused) Z.focus else Color.Transparent, shape)
        .clip(shape)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
}

/** Pil-knop: wit met zwarte tekst (hoofdknop) of donkergrijs met witte tekst. */
@Composable
fun LukuButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier
            .tv(shape) { if (enabled) onClick() }
            .background(if (primary) Z.accent.copy(alpha = if (enabled) 1f else 0.4f) else Z.pill, shape)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (primary) Z.onAccent else Z.text
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Rond knopje met een icoon (zoals ••• , ＋ en ← in Nuvio). */
@Composable
fun RoundIcon(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    bg: Color = Z.pill,
    tint: Color = Z.text,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(size).tv(CircleShape, onClick).background(bg, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(size * 0.5f)) }
}

/** Staande poster met afgeronde hoeken, titel (wit) en jaar (grijs) eronder. */
@Composable
fun Poster(item: MetaPreview, width: Int = 120, showTitle: Boolean = true, onClick: () -> Unit) {
    val libItems by com.maluku.luku.App.instance.library.items.collectAsState()
    val inLib = libItems.any { it.id == item.id && it.inLibrary }
    Column(Modifier.width(width.dp)) {
        Box(
            Modifier
                .tv(RoundedCornerShape(12.dp), onClick)
                .width(width.dp)
                .height((width * 1.5f).dp)
                .background(Z.panel2, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            PosterImage(item)
            if (inLib) LibCheck(Modifier.align(Alignment.TopStart))
        }
        if (showTitle) PosterCaption(item)
    }
}

@Composable
private fun PosterImage(item: MetaPreview) {
    if (item.poster != null) {
        AsyncImage(model = item.poster, contentDescription = item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    } else {
        Text(item.name, color = Z.dim, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
    }
}

@Composable
private fun PosterCaption(item: MetaPreview) {
    Text(item.name, color = Z.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
    if (item.year != null) Text(item.year, color = Z.dim, fontSize = 12.sp, maxLines = 1)
}

@Composable
private fun LibCheck(modifier: Modifier) {
    Box(
        modifier.padding(7.dp).size(24.dp).background(Color(0xCC000000), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text("✓", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
}

/** Poster die de hele breedte van een rastervak vult, met titel en jaar eronder. */
@Composable
fun GridPoster(
    item: MetaPreview,
    progress: Float? = null,
    showTitle: Boolean = true,
    onFocus: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val libItems by com.maluku.luku.App.instance.library.items.collectAsState()
    val inLib = libItems.any { it.id == item.id && it.inLibrary }
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .onFocusChanged { if (it.isFocused) onFocus?.invoke() }
                .tv(RoundedCornerShape(12.dp), onClick)
                .background(Z.panel2, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            PosterImage(item)
            if (inLib) LibCheck(Modifier.align(Alignment.TopStart))
            if (progress != null && progress > 0f) {
                ProgressLine(progress, Modifier.align(Alignment.BottomCenter).padding(start = 10.dp, end = 10.dp, bottom = 10.dp))
            }
        }
        if (showTitle) PosterCaption(item)
    }
}

/** Dunne witte voortgangsbalk op een grijze ondergrond. */
@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier, height: Dp = 4.dp) {
    Box(modifier.fillMaxWidth().height(height).background(Color(0x55FFFFFF), RoundedCornerShape(height))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0.03f, 1f)).height(height).background(Color.White, RoundedCornerShape(height)))
    }
}

/** Pil-knop met pijltje, zoals "Movies ▾". */
@Composable
fun DropButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .tv(RoundedCornerShape(24.dp), onClick)
            .background(Z.pill, RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Geen weight: in een LazyRow is de breedte onbeperkt en dan werd de tekst 0 breed (onzichtbaar)
        Text(label, color = Z.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
        Text("  ▾", color = Z.dim, fontSize = 14.sp)
    }
}

/** Keuzelijst: huidige keuze wit en vet met ✓. */
@Composable
fun PickerDialog(title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .background(Z.panel, RoundedCornerShape(22.dp))
                .padding(vertical = 14.dp),
        ) {
            Text(title, color = Z.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp))
            androidx.compose.foundation.lazy.LazyColumn {
                items(options.size) { i ->
                    val on = i == selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .tv(RoundedCornerShape(12.dp)) { onPick(i); onDismiss() }
                            .padding(horizontal = 22.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            options[i],
                            color = if (on) Z.text else Z.dim,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 17.sp,
                            modifier = Modifier.weight(1f),
                        )
                        if (on) Text("✓", color = Z.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun Loading(text: String = "Laden…") {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = Z.text, strokeWidth = 3.dp)
        Text(text, color = Z.dim, modifier = Modifier.padding(top = 14.dp), textAlign = TextAlign.Center)
    }
}

@Composable
fun ErrorBox(text: String, onRetry: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Er ging iets mis", color = Z.bad, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(text, color = Z.dim, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 12.dp))
        if (onRetry != null) LukuButton("Opnieuw proberen", onClick = onRetry)
    }
}

@Composable
fun Brand(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(34.dp).background(Color.White, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) { Text("M", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 20.sp) }
        Text("  Teyfey Luku", color = Z.text, fontWeight = FontWeight.Bold, fontSize = 22.sp)
    }
}

/** Pil-keuze: gekozen = wit met zwarte tekst. */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .tv(RoundedCornerShape(22.dp), onClick)
            .background(if (selected) Z.accent else Z.pill, RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) { Text(text, color = if (selected) Z.onAccent else Z.text, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        color = Z.text,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 12.dp),
    )
}

/** Kop van een rij, met rechts een rond ›-knopje (alles zien). */
@Composable
fun RowHeader(title: String, onAll: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Z.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (onAll != null) RoundIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Alles zien", size = 32.dp, onClick = onAll)
    }
}

/** Grote paginatitel, zoals "Search" in Nuvio. */
@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = Z.text, fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = modifier.padding(top = 8.dp, bottom = 14.dp))
}

/** Omrande badge, zoals "TV-MA" of "ONGOING". */
@Composable
fun OutlineBadge(text: String) {
    Box(
        Modifier.border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    ) { Text(text, color = Z.text, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
}

/** "IMDb 8.0" met het cijfer in geel. */
@Composable
fun ImdbTag(rating: String, size: Int = 13) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("IMDb ", color = Z.text, fontSize = size.sp, fontWeight = FontWeight.Black)
        Text(rating, color = Z.imdb, fontSize = size.sp, fontWeight = FontWeight.Bold)
    }
}

/** Afleveringsbadge "S1 E1" op een plaatje. */
@Composable
fun EpBadge(text: String, modifier: Modifier = Modifier) {
    Box(modifier.background(Color(0xCC000000), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp)) {
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

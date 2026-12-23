package com.maluku.luku

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.maluku.luku.torrent.NativeLib
import com.maluku.luku.ui.AppRoot
import com.maluku.luku.ui.KeyRouter
import com.maluku.luku.ui.LukuTheme
import com.maluku.luku.ui.Text
import com.maluku.luku.ui.ToastHost
import com.maluku.luku.ui.WindowCtl
import com.maluku.luku.ui.Z
import java.awt.Cursor

fun main(args: Array<String>) {
    com.maluku.luku.torrent.MacSignals.snapshot()
    NativeLib.prepare()
    val app = App.instance
    val gewoon = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { t, e ->
        runCatching { com.maluku.luku.data.ErrorLog.add("CRASH", e) }
        gewoon?.uncaughtException(t, e) ?: e.printStackTrace()
    }
    // Briefje dat de app draait; ligt het er bij de start nog, dan is hij de vorige keer omgevallen (bijv. in VLC)
    val draait = java.io.File(com.maluku.luku.data.AppDirs.data, "draait")
    if (draait.exists()) com.maluku.luku.data.ErrorLog.add("CRASH vorige keer", "app sloot niet netjes af")
    runCatching { draait.writeText("1") }
    // Ook bij Cmd+Q, afmelden of de computer uitzetten: dat is geen crash
    Runtime.getRuntime().addShutdownHook(Thread { draait.delete() })
    app.torrents.warmUp()
    app.party.wake()
    com.maluku.luku.torrent.MacSignals.check("na start torrent-motor")
    com.maluku.luku.torrent.MacSignals.startWatching()
    application {
        val state = rememberWindowState(width = 1320.dp, height = 820.dp, position = WindowPosition(Alignment.Center))
        WindowCtl.state = state
        val close = {
            // Kijk je nog? Dan eerst je plek opslaan (anders ging de laatste ±15 s verloren)
            runCatching { com.maluku.luku.ui.PlayerHooks.beforeClose?.invoke() }
            // Eerst de torrent dicht (dan wacht VLC niet meer op stukjes), daarna VLC
            com.maluku.luku.player.StreamServer.stream = null
            runCatching { app.torrents.stop() }
            runCatching { app.vlc.release() }
            exitApplication()
        }
        Window(
            onCloseRequest = close,
            state = state,
            title = "Teyfey Luku",
            icon = painterResource("icon.png"),
            undecorated = true,
            resizable = true,
            onKeyEvent = { KeyRouter.onWindowKey(it) },
        ) {
            WindowCtl.window = window
            window.minimumSize = java.awt.Dimension(900, 560)
            LukuTheme {
                val fm = LocalFocusManager.current
                SideEffect { KeyRouter.focusManager = fm }
                Column(Modifier.fillMaxSize().background(Z.bg)) {
                    if (!WindowCtl.isFullscreen) TitleBar(close)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        AppRoot()
                        ToastHost(Modifier.align(Alignment.BottomCenter))
                        if (!WindowCtl.isFullscreen && !WindowCtl.isMaximized) ResizeGrip(Modifier.align(Alignment.BottomEnd))
                    }
                }
            }
        }
    }
}

@Composable
private fun TitleBar(onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(34.dp).background(Z.panel), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).height(34.dp).pointerInput(Unit) {
                var startMouse = java.awt.Point()
                var startWin = java.awt.Point()
                detectDragGestures(
                    onDragStart = {
                        val w = WindowCtl.window
                        if (w != null && WindowCtl.isMaximized) {
                            WindowCtl.toggleMaximize()
                            val m = java.awt.MouseInfo.getPointerInfo().location
                            w.setLocation(m.x - w.width / 2, m.y - 17)
                        }
                        startMouse = java.awt.MouseInfo.getPointerInfo().location
                        startWin = WindowCtl.window?.location ?: java.awt.Point()
                    },
                ) { change, _ ->
                    change.consume()
                    val m = java.awt.MouseInfo.getPointerInfo().location
                    WindowCtl.window?.setLocation(startWin.x + (m.x - startMouse.x), startWin.y + (m.y - startMouse.y))
                }
            }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { WindowCtl.toggleMaximize() }) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(10.dp))
            Image(painterResource("icon.png"), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Teyfey Luku", color = Z.dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        BarButton("—") { WindowCtl.minimize() }
        BarButton(if (WindowCtl.isMaximized) "❐" else "☐") { WindowCtl.toggleMaximize() }
        BarButton("✕", danger = true, onClick = onClose)
    }
}

@Composable
private fun BarButton(label: String, danger: Boolean = false, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    Box(
        Modifier.width(46.dp).height(34.dp)
            .background(if (hovered) (if (danger) Color(0xFFE81123) else Z.panel2) else Color.Transparent)
            .hoverable(src)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Z.text, fontSize = 14.sp) }
}

@Composable
private fun ResizeGrip(modifier: Modifier) {
    val density = LocalDensity.current.density
    Box(
        modifier.size(18.dp)
            .pointerHoverIcon(PointerIcon(Cursor(Cursor.SE_RESIZE_CURSOR)))
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    val w = WindowCtl.window ?: return@detectDragGestures
                    w.setSize(
                        (w.width + drag.x / density).toInt().coerceAtLeast(w.minimumSize.width),
                        (w.height + drag.y / density).toInt().coerceAtLeast(w.minimumSize.height),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) { Text("◢", color = Z.dim, fontSize = 11.sp) }
}



package com.maluku.luku.party

import javax.swing.SwingUtilities
import javax.swing.Timer

/** Vervanger van Android's Handler(Looper.getMainLooper()): werk op de UI-thread uitvoeren. */
object MainHandler {
    fun post(r: () -> Unit): Boolean {
        SwingUtilities.invokeLater(r)
        return true
    }

    fun postDelayed(r: () -> Unit, ms: Long): Boolean {
        Timer(ms.toInt()) { r() }.apply { isRepeats = false; start() }
        return true
    }
}

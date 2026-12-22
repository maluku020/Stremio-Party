package com.maluku.luku

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.maluku.luku.ui.AppRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Tv: scherm aan laten (anders komt de screensaver over een party heen die net een film start).
        // Telefoon: NIET altijd aan (batterij, inbranden); de speler houdt het scherm zelf aan tijdens het kijken.
        if (packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        setContent { AppRoot() }
    }

    /** Afstandsbediening tijdens een video: eerst naar de speler (anders blijft hij in het menu erachter hangen). */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        playerKeys?.let { if (it(event)) return true }
        return super.dispatchKeyEvent(event)
    }

    companion object {
        var playerKeys: ((android.view.KeyEvent) -> Boolean)? = null
    }

    override fun onDestroy() {
        if (isFinishing) App.instance.torrents.stop()
        super.onDestroy()
    }
}

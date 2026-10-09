package com.larkpdf.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.larkpdf.app.data.Tema
import com.larkpdf.app.ui.AplikasiLark
import com.larkpdf.app.ui.tema.LarkTema
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** PDF dari "Buka dengan" (WhatsApp, Gmail, Drive, Files). */
    private val masuk = MutableStateFlow<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wadah = (application as LarkApp).wadah
        if (savedInstanceState == null) terima(intent)
        setContent {
            val tema by wadah.setelan.tema.collectAsState(Tema.GELAP)
            val gelap = when (tema) {
                Tema.SISTEM -> isSystemInDarkTheme()
                Tema.GELAP -> true
                Tema.TERANG -> false
            }
            DisposableEffect(gelap) {
                val gaya = if (gelap) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = gaya, navigationBarStyle = gaya)
                onDispose {}
            }
            LarkTema(gelap) {
                AplikasiLark(wadah, masuk)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        terima(intent)
    }

    private fun terima(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) intent.data?.let { masuk.value = it }
    }
}

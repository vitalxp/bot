package app.taxicom.commandos

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taxicom.commandos.data.AppPrefs
import app.taxicom.commandos.ui.TaxiCommandosApp
import app.taxicom.commandos.ui.theme.TaxiCommandosTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = (application as TaxiCommandosApp).graph
        setContent {
            val prefs by graph.prefs.prefs.collectAsStateWithLifecycle(AppPrefs())
            val base = LocalContext.current
            val localized = remember(prefs.language, base) {
                LocaleHelper.wrap(base, prefs.language)
            }
            CompositionLocalProvider(
                LocalContext provides localized,
                LocalConfiguration provides localized.resources.configuration,
            ) {
                TaxiCommandosTheme(mode = prefs.themeMode, accent = prefs.themeAccent) {
                    TaxiCommandosApp(graph)
                }
            }
        }
    }
}

package `in`.sharadraj.localboli.ui

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import `in`.sharadraj.localboli.app
import `in`.sharadraj.localboli.localized
import `in`.sharadraj.localboli.service.KeyboardSwitch

enum class Screen { Home, Speech, Ai, Words, Speaking, Settings, Welcome, Ways, Guide, About }

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.localized())

    override fun onStart() {
        super.onStart()
        app.updates.checkIfDue()
        KeyboardSwitch.sync(this) // the keyboard or a permission may just have been switched on
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isDark()
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
            }
            BoliTheme {
                Surface(Modifier.fillMaxSize()) {
                    val (app, s) = rememberApp()
                    var screen by rememberSaveable { mutableStateOf(if (s.guideSeen) Screen.Home else Screen.Welcome) }
                    LaunchedEffect(s.way, s.switchNotification, s.switchFloating) { KeyboardSwitch.sync(app) }
                    var waysFrom by rememberSaveable { mutableStateOf(Screen.Home) }
                    val home = {
                        if (screen == Screen.Guide) app.settings.update { it.copy(guideSeen = true) }
                        screen = Screen.Home
                    }
                    BackHandler(screen != Screen.Home && screen != Screen.Welcome) { if (screen == Screen.Ways) screen = waysFrom else home() }
                    AnimatedContent(screen, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }, label = "screen") {
                        when (it) {
                            Screen.Home -> HomeScreen { to -> waysFrom = Screen.Home; screen = to }
                            Screen.Speech -> SpeechScreen(home)
                            Screen.Ai -> AiScreen(home)
                            Screen.Words -> WordsScreen(home)
                            Screen.Speaking -> SpeakingScreen({ waysFrom = Screen.Speaking; screen = Screen.Ways }, home)
                            Screen.Settings -> SettingsScreen(home)
                            Screen.Welcome -> WelcomeScreen { waysFrom = Screen.Welcome; screen = Screen.Ways }
                            Screen.Ways -> WaysScreen(first = !s.guideSeen, cancel = { screen = waysFrom }) { if (s.guideSeen) home() else screen = Screen.Guide }
                            Screen.Guide -> GuideScreen(home)
                            Screen.About -> AboutScreen(home)
                        }
                    }
                }
            }
        }
    }
}

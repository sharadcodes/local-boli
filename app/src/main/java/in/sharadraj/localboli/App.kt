package `in`.sharadraj.localboli

import android.app.Application
import android.content.Context
import android.content.res.Resources
import `in`.sharadraj.localboli.ai.AiClient
import `in`.sharadraj.localboli.data.History
import `in`.sharadraj.localboli.data.Secret
import `in`.sharadraj.localboli.data.SettingsStore
import `in`.sharadraj.localboli.engine.Catalog
import `in`.sharadraj.localboli.engine.Engine
import `in`.sharadraj.localboli.engine.ModelStore
import `in`.sharadraj.localboli.engine.phoneLanguages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/** The app's few long-lived objects, shared by the screens, the button and the keyboard. */
class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings by lazy { SettingsStore(this) { phoneLanguages(catalog.languages, phoneLocales()) } }
    val secret by lazy { Secret(this) }
    val history by lazy { History(this, scope) }
    val catalog by lazy { Catalog.load(this) }
    val models by lazy { ModelStore(this, scope) }
    val engine by lazy { Engine(models, catalog, scope) }
    val updates by lazy { Updates(this, settings, scope) }
    val ai by lazy { AiClient(secret::get) }

    /** The phone's languages, whatever the app itself is set to. */
    fun phoneLocales(): List<Locale> = Resources.getSystem().configuration.locales.let { l -> List(l.size()) { l[it] } }

    /** Until when (elapsed real time) the bubble hides itself. */
    val snoozedUntil = MutableStateFlow(0L)

    /** The speech keyboard is open, so the button is not needed. */
    val keyboardOpen = MutableStateFlow(false)
    /** Until this moment (elapsedRealtime) the speech keyboard was just chosen from the list, and should open by itself. */
    var openKeyboardUntil = 0L

    @Suppress("DEPRECATION") // the constants are; the callback is not
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == TRIM_MEMORY_RUNNING_CRITICAL || level == TRIM_MEMORY_COMPLETE) engine.releaseNow()
    }
}

val Context.app: App get() = applicationContext as App

package `in`.sharadraj.localboli

import android.app.Application
import android.content.Context
import android.content.res.Resources
import `in`.sharadraj.localboli.ai.AiClient
import `in`.sharadraj.localboli.ai.Assistant
import `in`.sharadraj.localboli.ai.LocalAi
import `in`.sharadraj.localboli.data.Clips
import `in`.sharadraj.localboli.data.History
import `in`.sharadraj.localboli.data.Secret
import `in`.sharadraj.localboli.data.SettingsStore
import `in`.sharadraj.localboli.engine.Catalog
import `in`.sharadraj.localboli.engine.Engine
import `in`.sharadraj.localboli.engine.ModelStore
import `in`.sharadraj.localboli.engine.phoneLanguages
import `in`.sharadraj.localboli.service.Layout
import `in`.sharadraj.localboli.text.Glide
import `in`.sharadraj.localboli.text.Hinglish
import `in`.sharadraj.localboli.text.Next
import `in`.sharadraj.localboli.text.Romanizer
import `in`.sharadraj.localboli.text.Typist
import `in`.sharadraj.localboli.text.Words
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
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
    val ai by lazy { Assistant(settings, models, AiClient(secret::get), LocalAi(models, scope)) }

    /** The phone's languages, whatever the app itself is set to. */
    fun phoneLocales(): List<Locale> = Resources.getSystem().configuration.locales.let { l -> List(l.size()) { l[it] } }

    /** Until when (elapsed real time) the bubble hides itself. */
    val snoozedUntil = MutableStateFlow(0L)

    /** Our keyboard is open, so the button is not needed. */
    val keyboardOpen = MutableStateFlow(false)

    /** What was copied lately, if the user wants that kept. */
    val clips by lazy { Clips(File(noBackupFilesDir, "clips.json")) }

    private val wordsInUse = HashMap<String, Words>()
    private var typistInUse: Pair<Any, Typist>? = null
    private var hinglishInUse: Hinglish? = null
    private fun lines(file: String) = runCatching { assets.open(file).bufferedReader().readLines() }.getOrDefault(emptyList())

    /** The commonest words of [language]. Slow the first time, as are the next three. */
    @Synchronized
    fun words(language: String): Words = wordsInUse.getOrPut(language) { Words(lines("words/$language.txt"), Locale.forLanguageTag(language)) }

    @Synchronized
    fun hinglish(): Hinglish = hinglishInUse ?: run {
        val english = words("en").list.take(8000).mapTo(HashSet()) { it.lowercase() }
        Hinglish(lines("words/${Layout.HINGLISH}.txt"), words("hi").list) { it in english }.also { hinglishInUse = it }
    }

    private var romanizerInUse: Romanizer? = null

    @Synchronized
    fun romanizer(): Romanizer = romanizerInUse ?: Romanizer(lines("words/hi-write.txt")).also { romanizerInUse = it }

    /** Tells whether a word is one that people write in [language]. Null: nobody knows. */
    fun everyday(language: String): ((String) -> Boolean)? {
        val hindi = language == "hi"
        val letters = if (hindi) "en" else language
        val list = words(letters).list.ifEmpty { return null }.mapTo(HashSet()) { it.lowercase() }
        list += lines("known/$letters.txt")
        val spoken = if (hindi) hinglish() else null
        return { it in list || spoken?.knows(it) == true }
    }

    /** Who helps with typing in this layout. */
    @Synchronized
    fun typist(layout: Layout): Typist {
        val s = settings.now
        val language = if (layout.isHinglish) "hi" else layout.language
        val indian = s.writesHinglish || phoneLocales().any { it.country == "IN" || it.language == "hi" }
        val key = listOf(language, s.languages, indian, layout.isHinglish)
        typistInUse?.let { if (it.first == key) return it.second }
        val latin = language != "hi" && language != "ru"
        val known = lines("known/$language.txt").toHashSet()
        if (latin) {
            // people mix their languages, and everybody mixes in English
            for (l in Layout.of(s.languages).map { it.language } - listOf(language, "hi", "ru")) words(l).list.mapTo(known) { it.lowercase() }
            if (language != "en") words("en").list.take(5000).filter { it.length > 2 }.mapTo(known) { it.lowercase() }
        }
        val next = runCatching { Next(assets.open("next/$language.bin").readBytes()) }.getOrNull()
        val places = if (layout.isHinglish) emptyList() else layout.places()
        return Typist(words(language), next, known, places, if (latin && indian) hinglish() else null, language != "de").also { typistInUse = key to it }
    }

    /** Finds drawn words in this layout; in Hinglish, their spellings. */
    fun glide(layout: Layout): Glide =
        if (layout.isHinglish) Glide(hinglish().drawable(), layout.places()) { it } else words(layout.language).let { Glide(it.list, layout.places(), it::plain) }

    @Suppress("DEPRECATION") // the constants are; the callback is not
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == TRIM_MEMORY_RUNNING_CRITICAL || level == TRIM_MEMORY_COMPLETE) { engine.releaseNow(); ai.local.release() }
    }
}

val Context.app: App get() = applicationContext as App

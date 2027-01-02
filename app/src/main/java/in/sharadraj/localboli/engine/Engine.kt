package `in`.sharadraj.localboli.engine

import `in`.sharadraj.localboli.Problem
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/** Text and the language it was spoken in. */
data class Recognized(val text: String, val language: String)

/**
 * Keeps the speech models in memory while they are needed. Everything native runs on one thread, which is pinned to
 * the phone's fast cores.
 */
class Engine(private val store: ModelStore, private val catalog: Catalog, private val scope: CoroutineScope) {
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "speech").apply { priority = Thread.MAX_PRIORITY } }.asCoroutineDispatcher()

    private class Loaded(val file: String, val paragraphs: Boolean, val handle: Long) {
        val streams = Native.canStream(handle)
        val tiny = file.endsWith(".tzf")
    }

    // Only touched on [thread].
    private val loaded = mutableListOf<Loaded>()
    private var detector = 0L
    private var unload: Job? = null

    /** Loads what the next dictation needs, so that it does not wait for it at the end. */
    suspend fun warmUp(s: Settings) = withContext(thread) {
        unload?.cancel()
        if (s.languages.size == 1) model(s, s.languages.first()) else {
            detector()
            model(s, s.languages.first())
        }
        Unit
    }

    /** Frees the memory a while after the last dictation. */
    fun rest() {
        unload?.cancel()
        unload = scope.launch(thread) {
            delay(KEEP_LOADED_MS)
            release()
        }
    }

    fun releaseNow() {
        scope.launch(thread) { release() }
    }

    /** Safe at any time: a running recognition holds its own reference to the model (engine/src/core.rs). */
    private fun release() {
        loaded.forEach { Native.free(it.handle) }
        loaded.clear()
    }

    private fun detector(): Long {
        if (detector == 0L) {
            val threads = Native.pinToFastCores(TINY_CORES)
            detector = Native.lidLoad(store.file(catalog.shared.language.file).path, store.file(catalog.shared.voice.file).path, threads)
        }
        return detector
    }

    private fun model(s: Settings, language: String): Loaded {
        val file = s.model ?: run {
            val installed = store.installed.value
            val packs = catalog.packsFor(s.languages) { it.download.file in installed }
            (packs.firstOrNull { language in it.languages } ?: throw Problem(R.string.error_no_pack)).download.file
        }
        loaded.firstOrNull { it.file == file && it.paragraphs == s.paragraphs }?.let {
            Native.pinToFastCores(if (it.tiny) TINY_CORES else GGUF_CORES)
            return it
        }
        if (file !in store.installed.value) throw Problem(R.string.error_download_first)
        // Two small packs (say Hindi and English) may stay side by side; a large model is alone.
        if (!file.endsWith(".tzf") || loaded.any { !it.tiny }) release()
        while (loaded.size >= 2) Native.free(loaded.removeAt(0).handle)
        val threads = Native.pinToFastCores(if (file.endsWith(".tzf")) TINY_CORES else GGUF_CORES)
        val handle = Native.load(store.file(file).path, store.file(catalog.shared.voice.file).path, if (s.paragraphs) store.file(catalog.shared.paragraphs.file).path else "", threads)
        return Loaded(file, s.paragraphs, handle).also(loaded::add)
    }

    /** "" when nobody speaks. */
    private fun detect(s: Settings, pcm: FloatArray, n: Int): String =
        if (s.languages.size == 1) s.languages.first() else Native.lidDetect(detector(), pcm, n, s.languages.joinToString("\n")).orEmpty()

    /** Turns the audio that keeps arriving in [mic] into text, until [Recorder.stopped]. */
    suspend fun recognize(s: Settings, mic: Recorder, onPartial: (text: String, language: String) -> Unit): Recognized = withContext(thread) {
        unload?.cancel()
        val phrases = s.dictionary.joinToString("\n") { it.word }
        var live = 0L
        var used: Loaded? = null
        var language = ""
        var position = 0
        var preview = s.livePreview
        try {
            while (true) {
                val stopped = mic.stopped
                val have = mic.size
                if (stopped) break
                if (preview && live == 0L && (s.languages.size == 1 || have >= DETECT_AFTER)) {
                    val pcm = mic.copy(0, have)
                    language = detect(s, pcm, pcm.size)
                    if (language.isNotEmpty()) {
                        val m = model(s, language).also { used = it }
                        if (m.streams) live = Native.liveNew(m.handle, language, false, phrases) else preview = false
                    }
                }
                if (live != 0L && have > position) {
                    // A phone that can't keep up gets its text at the end instead: a late preview only delays it.
                    if (have - position > FALLING_BEHIND) {
                        Native.liveFree(live)
                        live = 0L
                        preview = false
                        onPartial("", language)
                    } else {
                        val chunk = mic.copy(position, have)
                        position = have
                        onPartial(Native.livePush(live, chunk, chunk.size).orEmpty(), language)
                    }
                }
                delay(60)
            }

            val n = mic.size
            if (n < SHORTEST) return@withContext Recognized("", "")
            // One language: TinyASR has already heard nearly everything, so only the last moments are left to do.
            if (live != 0L && used!!.tiny && s.languages.size == 1) {
                val rest = mic.copy(position, n)
                Native.livePush(live, rest, rest.size)
                return@withContext Recognized(Native.liveFinish(live).orEmpty(), language)
            }
            val pcm = mic.copy(0, n)
            language = detect(s, pcm, n)
            if (language.isEmpty()) return@withContext Recognized("", "")
            Recognized(Native.transcribe(model(s, language).handle, pcm, n, language, phrases).orEmpty(), language)
        } finally {
            if (live != 0L) Native.liveFree(live)
            rest()
        }
    }

    private companion object {
        /** Share of the fastest core's speed another core needs to be used. TinyASR's steps wait for the slowest. */
        const val TINY_CORES = 90
        const val GGUF_CORES = 60
        const val DETECT_AFTER = Recorder.RATE * 5 / 2
        const val FALLING_BEHIND = Recorder.RATE * 5 / 2
        const val SHORTEST = Recorder.RATE / 5
        const val KEEP_LOADED_MS = 5 * 60_000L
    }
}

package `in`.sharadraj.localboli.service

import `in`.sharadraj.localboli.App
import `in`.sharadraj.localboli.BuildConfig
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.explain
import `in`.sharadraj.localboli.localized
import `in`.sharadraj.localboli.data.Entry
import `in`.sharadraj.localboli.engine.Recognized
import `in`.sharadraj.localboli.engine.Recorder
import `in`.sharadraj.localboli.engine.languageName
import `in`.sharadraj.localboli.text.TextPipeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import java.io.File

enum class Phase { Idle, Listening, Recognizing, Rewriting }

/** What the button for the letters of Hindi shows. */
internal fun scriptSign(latin: Boolean) = if (latin) "Aa" else "अ"

/** One dictation at a time: microphone, recognition, clean-up, AI, and handing the text over. Used from the main thread. */
class Dictation(private val app: App, private val scope: CoroutineScope, private val ui: Ui) {
    interface Ui {
        fun onPhase(phase: Phase)
        fun onLevel(level: Float)
        /** Text so far; "" clears it. */
        fun onPartial(text: String)
        fun onMessage(text: String)
        /** The package in front, "" when unknown. */
        fun currentApp(): String
        /** Text the user has selected, "" for none. */
        fun selection(): String
        suspend fun insert(text: String)
    }

    var phase = Phase.Idle
        private set(value) {
            field = value
            ui.onPhase(value)
        }
    private var mic: Recorder? = null
    private var job: Job? = null
    private var rewriting: Deferred<String>? = null

    /** [onHeard] takes what was said in place of the field, before any rewriting. */
    fun start(onHeard: ((String) -> Unit)? = null) {
        if (phase != Phase.Idle) return
        val recorder = Recorder(onLevel = { l -> scope.launch { ui.onLevel(l) } }, onFull = { scope.launch { finish() } })
        try {
            val clip = File(app.filesDir, "test-clip.f32")
            if (BuildConfig.TEST_CLIP && clip.exists()) recorder.play(clip) else recorder.start()
        } catch (e: Exception) {
            ui.onMessage(e.explain(app))
            return
        }
        mic = recorder
        phase = Phase.Listening
        val target = ui.currentApp()
        job = scope.launch {
            try {
                process(recorder, target, onHeard)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ui.onMessage(e.explain(app))
            } finally {
                recorder.stop()
                ui.onPartial("")
                if (mic === recorder) {
                    mic = null
                    phase = Phase.Idle
                }
            }
        }
    }

    /** Ends the recording and writes the text. */
    fun finish() {
        if (phase != Phase.Listening) return
        mic?.stop()
        phase = Phase.Recognizing
    }

    /** Throws the dictation away. */
    fun cancel() {
        val j = job ?: return
        mic?.stop()
        mic = null
        j.cancel()
        ui.onPartial("")
        phase = Phase.Idle
    }

    /** Stops waiting for the AI and takes the text as it is. */
    fun skipRewriting() {
        rewriting?.cancel()
    }

    private fun say(id: Int, vararg args: Any) = app.localized().getString(id, *args)

    /** Asked again each time: the letters may be changed while listening. */
    private fun inLatin(language: String, target: String) = language == "hi" && app.settings.now.latinHindiIn(target) == true
    private fun latin(text: String) = app.romanizer().write(text, app.settings.now.dictionary.map { it.word })

    private suspend fun process(recorder: Recorder, target: String, onHeard: ((String) -> Unit)?) {
        val s = app.settings.now
        val heard: Recognized = app.engine.recognize(s, recorder) { partial, language ->
            val shown = if (inLatin(language, target)) latin(partial) else partial
            scope.launch { if (phase == Phase.Listening || phase == Phase.Recognizing) ui.onPartial(shown) }
        }
        val raw = heard.text
        if (raw.isBlank()) {
            ui.onMessage(say(if (recorder.wasMuted) R.string.muted else R.string.heard_nothing))
            return
        }
        val clean = withContext(Dispatchers.Default) {
            val t = TextPipeline.clean(raw, s).let { if (inLatin(heard.language, target)) TextPipeline.correct(latin(it), s.dictionary) else it }
            if (s.dictionary.isEmpty()) t else app.everyday(heard.language)?.let { TextPipeline.names(t, s.dictionary, it) } ?: t
        }
        if (onHeard != null) return if (clean.isEmpty()) ui.onMessage(say(R.string.heard_nothing)) else onHeard(clean)
        // read again: the style button may have been used while listening
        val ai = app.settings.now.ai
        val selected = if (app.ai.ready && ai.editSelection) ui.selection() else ""
        val style = ai.styleFor(target)
        val words = s.dictionary.map { it.word }
        val text = when {
            clean.isEmpty() -> ""
            selected.isNotEmpty() -> rewrite { app.ai.edit(selected, clean) }
                ?: return // the selection stays as it was
            app.ai.ready && style != null -> TextPipeline.expand(
                rewrite { app.ai.rewrite(clean, style, languageName(heard.language), words) }
                    // a model may go back to the usual letters
                    ?.let { if (inLatin(heard.language, target)) latin(it) else it } ?: clean,
                s.snippets,
            )
            else -> TextPipeline.expand(clean, s.snippets)
        }
        if (text.isEmpty()) return ui.onMessage(say(R.string.heard_nothing))
        if (s.keepHistory) app.history.add(Entry(System.currentTimeMillis(), text, raw.takeIf { it != text }, recorder.size / Recorder.RATE.toFloat()))
        ui.onPartial("")
        ui.insert(text)
    }

    /** Null when the AI failed or the user skipped it. */
    private suspend fun rewrite(call: suspend () -> String): String? = supervisorScope {
        phase = Phase.Rewriting
        val d = async { call() }.also { rewriting = it }
        try {
            d.await()
        } catch (e: CancellationException) {
            if (!d.isCancelled || job?.isCancelled == true) throw e
            null
        } catch (e: Exception) {
            ui.onMessage(say(R.string.error_ai, e.explain(app)))
            null
        } finally {
            rewriting = null
        }
    }
}

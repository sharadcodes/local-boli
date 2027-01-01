package `in`.sharadraj.localboli.ai

import android.os.Build
import `in`.sharadraj.localboli.Problem
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.engine.Download
import `in`.sharadraj.localboli.engine.ModelStore
import `in`.sharadraj.localboli.engine.Native
import `in`.sharadraj.localboli.engine.cpuFeatures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors

/** The build for this phone's processor, or null when it is too old. */
internal fun aiLibrary(): String? {
    if (Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a") return "localboli_ai"
    val cpu = cpuFeatures()
    return when {
        "asimddp" !in cpu || "asimdhp" !in cpu -> null
        "i8mm" in cpu -> "localboli_ai_i8mm"
        else -> "localboli_ai_dotprod"
    }
}

/** llama.cpp, see engine/ai/ai.cpp. [LocalAi] makes every call from one thread, except [stop]. */
internal object Llm {
    init {
        System.loadLibrary(aiLibrary()!!)
    }

    @JvmStatic external fun load(path: ByteArray, room: Int, threads: Int): Long
    @JvmStatic external fun free(model: Long)
    @JvmStatic external fun stop(model: Long)
    @JvmStatic external fun start(model: Long, prompt: ByteArray, temperature: Float, reserve: Int): Int
    @JvmStatic external fun next(model: Long): ByteArray?
}

/** A language model that runs on the phone. [memory]: gigabytes the phone should have, as its maker counts them. */
data class LocalModel(val id: String, val name: String, val about: Int, val memory: Int, val size: Long, val sha256: String, val url: String) {
    // not .gguf, which are the speech models
    val file get() = "$id.llm"
    val download get() = Download(file, url, size, sha256, gzip = false)
}

object LocalModels {
    /** Both are under the Apache License 2.0. Smaller ones were tried: they change facts and answer instead of correcting. */
    val all = listOf(
        LocalModel(
            "qwen3.5-2b", "Qwen 3.5 · 2B", R.string.ai_model_2b, 6, 1_280_835_840, "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223",
            "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/f6d5376be1edb4d416d56da11e5397a961aca8ae/Qwen3.5-2B-Q4_K_M.gguf",
        ),
        LocalModel(
            "qwen3.5-4b", "Qwen 3.5 · 4B", R.string.ai_model_4b, 12, 2_740_937_888, "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4",
            "https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/resolve/e87f176479d0855a907a41277aca2f8ee7a09523/Qwen3.5-4B-Q4_K_M.gguf",
        ),
    )
}

/** Runs one [LocalModel] at a time and lets go of its memory soon after. */
class LocalAi(private val models: ModelStore, private val scope: CoroutineScope) {
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "ai") }.asCoroutineDispatcher()
    /** One answer at a time, so that stopping one never ends the next. */
    private val turn = Mutex()
    private val lock = Any()
    private var handle = 0L
    private var loaded = ""
    private var unload: Job? = null

    /** [onText] gets the answer so far, on any thread. */
    suspend fun complete(file: String, q: Question, onText: (String) -> Unit): String = turn.withLock { withContext(thread) {
        unload?.cancel()
        val context = coroutineContext
        // a call that runs cannot see that nobody waits for it any more
        val stopper = launch(Dispatchers.Default) { try { awaitCancellation() } finally { if (!context.isActive) synchronized(lock) { if (handle != 0L) Llm.stop(handle) } } }
        try {
            val h = open(models.file(file))
            context.ensureActive()
            val prompt = prompt(q).encodeToByteArray()
            // an answer is about as long as the text it is made from
            val reserve = (q.user.encodeToByteArray().size / 2).coerceIn(300, ROOM / 2)
            val read = Llm.start(h, prompt, if (q.creative) 0.6f else 0f, reserve)
            if (read < 0) throw Problem(R.string.error_ai_long)
            val answer = ByteArrayOutputStream()
            var left = minOf(reserve + 300, ROOM - read - 2)
            while (true) {
                context.ensureActive()
                val piece = Llm.next(h) ?: break
                // half an answer must never replace a whole text
                if (--left < 0) throw Problem(R.string.error_ai_long)
                answer.write(piece)
                onText(Prompts.unwrap(answer.toString("UTF-8").trimEnd('\uFFFD')))
            }
            context.ensureActive()
            Prompts.unwrap(answer.toString("UTF-8")).ifEmpty { throw Problem(R.string.error_ai_empty) }
        } finally {
            stopper.cancel()
            unload = scope.launch(thread) { delay(KEEP); close() }
        }
    } }

    /** Before its file is deleted, and when memory is short. */
    fun release() {
        unload?.cancel()
        unload = scope.launch(thread) { close() }
    }

    private fun open(file: File): Long {
        if (handle != 0L && loaded == file.name) return handle
        close()
        if (aiLibrary() == null) throw Problem(R.string.ai_phone_old)
        val threads = Native.pinToFastCores(60)
        val h = Llm.load(file.path.encodeToByteArray(), ROOM, threads)
        synchronized(lock) { handle = h }
        loaded = file.name
        return h
    }

    private fun close() = synchronized(lock) {
        if (handle != 0L) Llm.free(handle)
        handle = 0
    }

    companion object {
        /** In tokens: what goes in and what comes out. About two pages of English. */
        const val ROOM = 4096
        private const val KEEP = 90_000L

        /** Qwen's way of writing a conversation, with the thinking left out. */
        internal fun prompt(q: Question) = buildString {
            fun say(who: String, what: String) { append("<|im_start|>").append(who).append('\n').append(what.replace("<|im_", "<| im_")).append("<|im_end|>\n") }
            say("system", q.system)
            for ((asked, answered) in q.examples) { say("user", asked); say("assistant", "<think>\n\n</think>\n\n$answered") }
            say("user", q.user)
            append("<|im_start|>assistant\n<think>\n\n</think>\n\n")
        }
    }
}

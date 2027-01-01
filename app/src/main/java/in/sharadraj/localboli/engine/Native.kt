package `in`.sharadraj.localboli.engine

import java.io.File

/** The Rust side (engine/src/lib.rs). Handles are owned by [Engine], which calls everything from one thread. */
object Native {
    init {
        System.loadLibrary(bestLibrary())
    }

    /** arm64 ships three builds of the engine; the newer ones need CPU instructions that old phones lack. */
    private fun bestLibrary(): String = libraryFor(cpuFeatures())

    @JvmStatic external fun pinToFastCores(percent: Int): Int
    @JvmStatic external fun load(model: String, vad: String, para: String, threads: Int): Long
    @JvmStatic external fun free(model: Long)
    @JvmStatic external fun languages(model: Long): String?
    @JvmStatic external fun canStream(model: Long): Boolean
    @JvmStatic external fun transcribe(model: Long, pcm: FloatArray, n: Int, lang: String, phrases: String): String?
    @JvmStatic external fun liveNew(model: Long, lang: String, lowCpu: Boolean, phrases: String): Long
    @JvmStatic external fun livePush(live: Long, pcm: FloatArray, n: Int): String?
    @JvmStatic external fun liveFinish(live: Long): String?
    @JvmStatic external fun liveFree(live: Long)
    @JvmStatic external fun lidLoad(model: String, vad: String, threads: Int): Long
    @JvmStatic external fun lidDetect(lid: Long, pcm: FloatArray, n: Int, candidates: String): String?
}

/** What the processor can do, in Linux's words. */
internal fun cpuFeatures(): Set<String> = runCatching {
    File("/proc/cpuinfo").useLines { lines -> lines.first { it.startsWith("Features") }.substringAfter(':').trim().split(' ').toSet() }
}.getOrDefault(emptySet())

internal fun libraryFor(cpu: Set<String>): String {
    val dotprod = "asimddp" in cpu && "asimdhp" in cpu && "fphp" in cpu
    return when {
        dotprod && "i8mm" in cpu -> "localboli_i8mm"
        dotprod -> "localboli_dotprod"
        else -> "localboli"
    }
}

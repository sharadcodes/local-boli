package `in`.sharadraj.localboli.engine

import android.content.Context
import android.icu.util.ULocale
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

/** A TinyASR language pack. */
@Serializable
data class Pack(val id: String, val languages: List<String>, val size: Long, val sha256: String, val url: String) {
    val download get() = Download("$id.tzf", url, size, sha256, gzip = true)
}

/** A small model that every engine uses. */
@Serializable
data class SharedModel(val file: String, val size: Long, val sha256: String, val url: String) {
    val download get() = Download(file, url, size, sha256, gzip = true)
}

/** Finds speech in the sound, tells languages apart, and splits long texts. */
@Serializable
data class Shared(val voice: SharedModel, val language: SharedModel, val paragraphs: SharedModel)

/** A model from Handy's catalog. */
@Serializable
data class HandyModel(
    val id: String,
    val name: String,
    val about: String,
    val languages: List<String>,
    val size: Long,
    val sha256: String,
    val license: String,
    val live: Boolean,
    val url: String,
) {
    val download get() = Download("$id.gguf", url, size, sha256, gzip = false)
    fun knows(language: String) = languages.any { baseCode(it) == baseCode(language) }
}

/** assets/catalog.json, written by scripts/update-catalog.py. */
@Serializable
data class Catalog(val shared: Shared, val packs: List<Pack>, val models: List<HandyModel>) {
    /** Every language TinyASR has a pack for, by name. */
    val languages: List<String> by lazy { packs.flatMap { it.languages }.distinct().sortedBy(::languageName) }

    /**
     * The packs that together cover [wanted], as few and as small as possible: a pack that is [installed] or covers
     * more of the languages wins.
     */
    fun packsFor(wanted: List<String>, installed: (Pack) -> Boolean): List<Pack> {
        val left = wanted.toMutableSet()
        val chosen = mutableListOf<Pack>()
        while (left.isNotEmpty()) {
            val best = packs.filter { p -> p.languages.any(left::contains) }
                .maxWithOrNull(compareBy<Pack> { p -> p.languages.count(left::contains) }.thenBy { installed(it) }.thenBy { -it.size })
                ?: break
            chosen += best
            left -= best.languages.toSet()
        }
        return chosen
    }

    /** Everything dictation needs with these settings, on the phone or not. */
    fun needed(s: Settings, installed: Set<String>): List<Download> {
        val speech = if (s.model == null) packsFor(s.languages) { it.download.file in installed }.map { it.download } else models.map { it.download }.filter { it.file == s.model }
        return speech + listOfNotNull(shared.voice, shared.language.takeIf { s.languages.size > 1 }, shared.paragraphs.takeIf { s.paragraphs }).map { it.download }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): Catalog = json.decodeFromString(text)
        fun load(context: Context) = parse(context.assets.open("catalog.json").bufferedReader().use { it.readText() })
    }
}

fun baseCode(code: String): String = code.substringBefore('-').lowercase(Locale.ROOT)

/** In English, for the AI. */
fun languageName(code: String): String =
    Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifEmpty { code }.replaceFirstChar { it.titlecase(Locale.ENGLISH) }

/** The language's name for a reader of [reader]. */
fun languageName(code: String, reader: Locale): String =
    Locale.forLanguageTag(code).getDisplayLanguage(reader).ifEmpty { code }.replaceFirstChar { it.titlecase(reader) }

fun nativeLanguageName(code: String): String =
    Locale.forLanguageTag(code).let { it.getDisplayLanguage(it) }.replaceFirstChar { it.titlecase(Locale.ENGLISH) }

fun megabytes(bytes: Long): String = "${(bytes + 500_000) / 1_000_000} MB"

/** The phone's languages that TinyASR knows, the first one first; what its region also speaks comes in [likelyLanguages]. */
fun phoneLanguages(known: Collection<String>, phone: List<Locale>): List<String> =
    phone.mapNotNull { speechCode(it.language).takeIf(known::contains) }.distinct().take(3).ifEmpty { listOf("en") }

/** More languages to offer someone with this phone, most likely first. */
fun likelyLanguages(known: Collection<String>, phone: List<Locale>): List<String> {
    val regional = phone.flatMap { l ->
        if (l.country == "IN") listOf("hi", "bn", "mr", "te", "ta", "gu", "ur", "kn", "ml", "pa")
        else if (l.country.isEmpty()) emptyList()
        else listOf(speechCode(ULocale.addLikelySubtags(ULocale("und_${l.country}")).language))
    }
    return (regional + "en").distinct().filter { it in known }
}

/** Android still uses some old codes. */
private fun speechCode(language: String) = when (language) { "iw" -> "he"; "in" -> "id"; "nb", "nn" -> "no"; else -> language }

/** The catalog's descriptions, translated. */
fun HandyModel.aboutText(): Int? = when (id) {
    "parakeet-unified-en-0.6b" -> R.string.model_parakeet_unified_en_0_6b
    "parakeet-tdt-0.6b-v3" -> R.string.model_parakeet_tdt_0_6b_v3
    "parakeet-ultra" -> R.string.model_parakeet_ultra
    "parakeet-tdt_ctc-110m" -> R.string.model_parakeet_small
    "cohere-transcribe-2.0-nano" -> R.string.model_cohere
    "nemotron-3.5-asr-streaming-0.6b" -> R.string.model_nemotron
    "Qwen3-ASR-0.6B" -> R.string.model_qwen
    "whisper-large-v3-turbo" -> R.string.model_whisper_turbo
    "whisper-small" -> R.string.model_whisper_small
    "whisper-base" -> R.string.model_whisper_base
    "SenseVoiceSmall" -> R.string.model_sensevoice
    "canary-180m-flash" -> R.string.model_canary
    "moonshine-streaming-small" -> R.string.model_moonshine_small
    "moonshine-streaming-tiny" -> R.string.model_moonshine_tiny
    "gigaam-v3-e2e-rnnt" -> R.string.model_gigaam
    else -> null
}

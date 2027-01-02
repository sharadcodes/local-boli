package `in`.sharadraj.localboli.data

import android.content.Context
import `in`.sharadraj.localboli.ai.AiConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A word speech recognition should know. [heardAs]: what it writes instead, when that keeps happening. */
@Serializable
data class DictionaryWord(val word: String, val heardAs: String = "")

/** Saying [trigger] writes [text]. */
@Serializable
data class Snippet(val trigger: String, val text: String)

/** [corner]: radius as a share of the size. */
enum class BubbleShape(val corner: Float) { Circle(0.5f), Soft(0.34f), Square(0.18f) }
enum class BubbleIcon { Logo, Mic, Wave }
enum class BubbleFill { Dark, Light, Colour }

/** How the user dictates: the floating button over their keyboard, or a keyboard of ours with a microphone. */
enum class Way { Button, Keyboard }

/** The keyboard's colours. [Phone] are those of the wallpaper. [hue] is that of the ones with a colour of their own. */
enum class KeyTheme(val hue: Float = 0f) { Boli, Phone, Black, Ocean(212f), Forest(145f), Rose(342f), Violet(265f) }

/** How strongly keys vibrate, or how loud they are. */
enum class Strength { Soft, Medium, Strong }

enum class Appearance { System, Light, Dark }

@Serializable
data class Settings(
    val appearance: Appearance = Appearance.System,
    /** Before Android 13 only; see Context.appLanguage. */
    val appLanguage: String = "",
    /** Codes of TinyASR's languages, the main one first. Never empty. */
    val languages: List<String> = listOf("en"),
    /** File name of a .gguf model, or null for TinyASR. */
    val model: String? = null,
    /** Write spoken Hindi in Latin letters, "kal milte hain". */
    val latinHindi: Boolean = false,
    /** The same by package name, for apps where the user wants it otherwise. */
    val latinHindiApps: Map<String, Boolean> = emptyMap(),
    val livePreview: Boolean = true,
    val removeFillers: Boolean = true,
    val spokenLineBreaks: Boolean = true,
    val paragraphs: Boolean = false,
    val dictionary: List<DictionaryWord> = emptyList(),
    val snippets: List<Snippet> = emptyList(),
    val ai: AiConfig = AiConfig(),
    val way: Way = Way.Button,
    val bubble: Boolean = true,
    /** Width and height in dp, within [BUBBLE_SIZES]. */
    val bubbleSize: Int = 52,
    val bubbleShape: BubbleShape = BubbleShape.Circle,
    val bubbleIcon: BubbleIcon = BubbleIcon.Logo,
    val bubbleFill: BubbleFill = BubbleFill.Dark,
    /** ARGB, or [PHONE_COLOUR]. */
    val bubbleColour: Int = MARIGOLD,
    /** How solid the button is while it waits. */
    val bubbleOpacity: Float = 1f,
    /** Show the bubble only while the keyboard is open. */
    val bubbleOnlyWhenTyping: Boolean = true,
    val haptics: Boolean = true,
    /** The keyboard's letters were last those of this language. */
    val keyboardLanguage: String = "",
    val numberRow: Boolean = false,
    val suggestions: Boolean = true,
    /** Write words by sliding from letter to letter. */
    val glide: Boolean = true,
    /** Mend slips when a word ends. */
    val autoCorrect: Boolean = true,
    /** Hindi in Latin letters, turned into Hindi. Null: for those who speak Hindi. */
    val hinglish: Boolean? = null,
    /** Signs behind the letters, for a finger that stays. */
    val holdSigns: Boolean = true,
    val keyBorders: Boolean = true,
    /** Only while [haptics] are on. */
    val keyVibration: Strength = Strength.Medium,
    val keySound: Strength? = null,
    /** Remember what was copied, for an hour. */
    val keepClips: Boolean = false,
    val keyboardTheme: KeyTheme = KeyTheme.Boli,
    /** In percent of the usual height, within [KEYBOARD_HEIGHTS]. */
    val keyboardHeight: Int = 100,
    val recentEmoji: List<String> = emptyList(),
    val keepHistory: Boolean = true,
    /** Look for new versions three times a day. */
    val updateCheck: Boolean = true,
    val guideSeen: Boolean = false,
    /** The one request for support has been answered. */
    val thanked: Boolean = false,
    val bubbleX: Float = 1f,
    val bubbleY: Float = 0.42f,
) {
    val writesHinglish get() = hinglish ?: ("hi" in languages)

    /** Null when no Hindi is spoken, so that there is nothing to choose. */
    fun latinHindiIn(app: String): Boolean? = if ("hi" in languages) latinHindiApps[app] ?: latinHindi else null

    fun withOtherScript(app: String): Settings {
        val latin = latinHindiIn(app) != true
        return if (app.isEmpty()) copy(latinHindi = latin) else copy(latinHindiApps = latinHindiApps + (app to latin))
    }
}

const val MARIGOLD = 0xFFFFB020.toInt()
/** Follow the phone's own colours (Android 12 and later). */
const val PHONE_COLOUR = 0
val BUBBLE_SIZES = 36..96
val KEYBOARD_HEIGHTS = 70..140
val BUBBLE_OPACITIES = 0.3f..1f

/** [first]: the languages to start with. */
class SettingsStore(context: Context, first: () -> List<String>) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private val state = MutableStateFlow(
        prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString<Settings>(it) }.getOrNull() } ?: Settings(languages = first()),
    )
    val flow: StateFlow<Settings> = state
    val now: Settings get() = state.value

    fun update(change: (Settings) -> Settings) {
        state.update(change)
        prefs.edit().putString(KEY, json.encodeToString(state.value)).apply()
    }

    private companion object {
        const val KEY = "settings"
    }
}

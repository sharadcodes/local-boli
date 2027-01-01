package `in`.sharadraj.localboli.ai

import `in`.sharadraj.localboli.data.SettingsStore
import `in`.sharadraj.localboli.engine.ModelStore

/** The AI, wherever the user lets it run. */
class Assistant(private val settings: SettingsStore, private val models: ModelStore, val client: AiClient, val local: LocalAi) {
    private val config get() = settings.now.ai
    val ready get() = config.ready(models.installed.value)

    /** Who gets to see the text: the server's name, or null when it stays on the phone. */
    val server: String? get() = if (config.where == Where.Phone) null else runCatching { AiClient.endpoint(config.url, "").host }.getOrDefault(config.url)

    /**
     * [onText] gets the answer so far, on any thread, where that is possible. [again]: the last answer did not please, so
     * the next should differ.
     */
    suspend fun ask(q: Question, again: Boolean = false, onText: (String) -> Unit = {}): String {
        val c = config
        return if (c.where == Where.Phone) local.complete(c.local?.file.orEmpty(), if (again) q.copy(creative = true) else q, onText) else client.complete(c, q.system, q.user)
    }

    /** Rewrites what was said. */
    suspend fun rewrite(text: String, style: Style, language: String, words: List<String>): String =
        if (config.where == Where.Online) client.complete(config, Prompts.rewrite(style, language, words), Prompts.dictation(text))
        else ask(Prompts.improve(text, style.copy(prompt = style.prompt.replace("{language}", language) + if (words.isEmpty()) "" else " Spell these exactly when they occur: ${words.joinToString(", ")}.")))

    /** Changes [selection] as the user said. */
    suspend fun edit(selection: String, instruction: String, again: Boolean = false, onText: (String) -> Unit = {}): String =
        if (config.where == Where.Online) client.complete(config, Prompts.EDIT, Prompts.edit(selection, instruction))
        else ask(Prompts.change(selection, instruction), again, onText)
}

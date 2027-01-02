package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.icu.text.BreakIterator
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.app
import `in`.sharadraj.localboli.data.Settings
import `in`.sharadraj.localboli.data.SettingsStore
import `in`.sharadraj.localboli.text.Glide
import `in`.sharadraj.localboli.text.Words
import java.util.Currency
import kotlin.math.abs

/**
 * The whole keyboard: a bar with suggestions and the microphone, below it letters, signs, numbers or emoji. While
 * someone dictates, [voice] covers all of it.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class KeyboardView(context: Context, private val settings: SettingsStore, private val listener: Listener) : FrameLayout(context), KeysView.Listener {
    interface Listener : KeyboardPanel.Listener {
        /** What the AI page needs; closing it is up to this view. */
        val writing: KeyboardAi.Host
        fun onText(text: String)
        fun onSpace()
        /** Moves the cursor by this many places. */
        fun onMove(steps: Int)
        fun onSuggestion(word: String)
        /** A word was drawn over the letters; [capital] gives it the capitals that shift asks for. */
        fun onGlide(line: List<Glide.Point>, capital: (String) -> String)
        /** The finger on the delete key stays there; [on]: false when it lets go. */
        fun onErase(on: Boolean)
        fun onEraseWord()
        /** Selects this many words before the cursor, to be deleted. */
        fun onMark(words: Int)
        fun onMarked(delete: Boolean)
        fun onUndo()
        /** Starts or stops remembering what is copied. */
        fun onKeepClips()
        /** Opens the app where the keyboard is set up. */
        fun onSettings()
        /** To the keyboard before this one. */
        fun onOtherKeyboard()
        fun onKeyboardList()
        /** The letters are now those of another language. */
        fun onLayout(layout: Layout)
    }

    private enum class Page(val title: Int = 0) { Letters, Signs, MoreSigns, Numbers, Emoji, Look(R.string.key_look), Ai(R.string.ai_rewriting), Clips(R.string.clipboard), Menu(R.string.key_menu) }
    /** Something that is typed for the keyboard itself and not into the field. [go]: null if every letter counts at once. */
    private class Query(val title: String, val info: String, val hint: String, val act: String, var text: String, val back: () -> Unit, val go: ((String) -> Unit)?)
    private enum class Shift { Off, Once, Lock }

    private val density = resources.displayMetrics.density
    private fun dp(v: Number) = (v.toFloat() * density + 0.5f).toInt()
    private val face: Typeface = resources.getFont(R.font.google_sans)

    private val typing = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
    private val bar = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val menu = tool(R.drawable.ic_menu, 11) { go(if (page == Page.Menu) Page.Letters else Page.Menu) }
    private val ai = tool(R.drawable.ic_ai, 9) { go(Page.Ai) }
    private val clipboard = tool(R.drawable.ic_clipboard, 10) { go(Page.Clips) }
    private val undo = tool(R.drawable.ic_undo, 9) { listener.onUndo() }
    private val words = List(SUGGESTIONS) { word() }
    private val style = TextView(context).apply { textSize = 13f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0) }
    private val middle = FrameLayout(context)
    private val wordRow = LinearLayout(context)
    private val microphone = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val below = FrameLayout(context).apply { clipChildren = false }
    private val feel = Feel(context, settings)
    private val keys = KeysView(context, feel, this)
    /** Takes the place of the bar on pages that are not for typing: the way back, a title, and a few words more. */
    private val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; visibility = GONE }
    private val asking = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; visibility = GONE }
    private val found = LinearLayout(context)
    private val foundRow = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(found); visibility = GONE }
    private val preview = TextView(context).apply { textSize = 26f; gravity = Gravity.CENTER; visibility = GONE }
    private val choices = LinearLayout(context).apply { visibility = GONE }
    val voice = KeyboardPanel(context, settings, listener)

    private var layouts = emptyList<Layout>()
    var layout = Layout.of(settings.now.languages)[0]
        private set
    private var page = Page.Letters
    private var shift = Shift.Off
    /** The user has pressed shift, so the field has no say until the next letter. */
    private var byHand = false
    private var lastShift = -1000L
    private var colours = KeyColours.of(settings.now, context)
    private var type = 0
    private var options = 0
    private lateinit var parts: Parts
    private var query: Query? = null
    private var emojiNames: Pair<String, EmojiNames>? = null
    private var others = emptyList<String>()
    private var choice = 0

    val isPassword get() = isPassword(type)

    init {
        clipChildren = false
        for (t in listOf(menu, ai, clipboard, undo)) bar.addView(t, LinearLayout.LayoutParams(dp(40), dp(40)))
        for (w in words) wordRow.addView(w, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        middle.addView(wordRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        middle.addView(style, LayoutParams(LayoutParams.WRAP_CONTENT, dp(32), Gravity.CENTER))
        bar.addView(middle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        bar.addView(microphone, LinearLayout.LayoutParams(dp(56), dp(38)).apply { marginEnd = dp(3) })
        for (v in listOf(head, foundRow, asking, bar)) typing.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(BAR)))
        typing.addView(below, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(typing, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(voice, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(preview, LayoutParams(dp(48), dp(52)))
        addView(choices, LayoutParams(LayoutParams.WRAP_CONTENT, dp(52)))
        voice.visibility = GONE
        voice.onRender = ::showVoice

        style.setOnClickListener { tick(it); listener.onStyle() }
        microphone.setOnTouchListener(voice.tapOrHold())
        microphone.setOnClickListener { listener.onTap() }
        setOnApplyWindowInsetsListener { _, insets ->
            // the system's own row below keyboards
            @Suppress("DEPRECATION")
            val row = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).bottom else insets.systemWindowInsetBottom
            setPadding(0, 0, 0, row)
            insets
        }
    }

    private fun tool(icon: Int, pad: Int, act: () -> Unit) = ImageView(context).apply {
        setImageResource(icon)
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
        setOnClickListener { tick(it); act() }
    }

    private fun word() = TextView(context).apply {
        textSize = 16f
        maxLines = 1
        gravity = Gravity.CENTER
        ellipsize = TextUtils.TruncateAt.MIDDLE
        typeface = face
        setPadding(dp(4), 0, dp(4), 0)
        setOnClickListener { tick(it); listener.onSuggestion(text.toString()) }
    }

    /** Another field, or the same one again. */
    fun start(info: EditorInfo?, restarting: Boolean) {
        // some apps begin anew with every change, which must not end what the AI is doing
        if (restarting && (page == Page.Ai || query != null) && info?.inputType == type) return
        type = info?.inputType ?: 0
        options = info?.imeOptions ?: 0
        query = null
        chooseLayout()
        page = when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> Page.Numbers
            else -> Page.Letters
        }
        shift = Shift.Off
        byHand = false
        applySettings()
        listener.onLayout(layout)
    }

    private fun chooseLayout() {
        layouts = Layout.of(settings.now.languages, settings.now.writesHinglish).let { all -> if (latinOnly()) all.filter { it.capitals && it.language != "ru" && !it.isHinglish } else all }
        layout = layouts.find { it.language == settings.now.keyboardLanguage } ?: layouts[0]
    }

    private fun variation() = if (type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT) type and InputType.TYPE_MASK_VARIATION else 0
    private fun isAddress() = variation() in setOf(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_URI)
    private fun latinOnly() = isPassword || (isAddress() && variation() != InputType.TYPE_TEXT_VARIATION_URI)

    /** Suggestions make no sense, or are not wanted, in some fields. */
    fun wantsWords() = type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && !isPassword && !isAddress() &&
        type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0

    /** Ordinary sentences, where two spaces are a full stop. */
    fun isProse() = type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && !isPassword && !isAddress()

    fun textChanged() { (below.getChildAt(0) as? KeyboardAi)?.textChanged() }

    /** Back to typing into the field. */
    fun closeAi() {
        if (query == null && page !in PANELS) return
        query = null
        go(Page.Letters)
    }

    fun applySettings() {
        colours = KeyColours.of(settings.now, context)
        setBackgroundColor(colours.ground)
        parts = Parts(context, colours, face)
        for (t in listOf(menu, ai, clipboard, undo)) t.setColorFilter(colours.ink)
        ai.contentDescription = say(R.string.ai_rewriting)
        ai.visibility = if (isProse()) VISIBLE else GONE
        menu.contentDescription = say(R.string.key_menu)
        clipboard.contentDescription = say(R.string.clipboard)
        undo.contentDescription = say(R.string.undo)
        for (w in words) w.setTextColor(colours.ink)
        style.setTextColor(colours.ink)
        style.background = round((colours.ink and 0xFFFFFF) or 0x1F000000, 16)
        preview.typeface = face
        preview.setTextColor(colours.ink)
        preview.background = round(colours.pressed, 12)
        choices.background = round(colours.pressed, 12)
        microphone.background = round(colours.accent, 19)
        microphone.setImageDrawable(context.getDrawable(R.drawable.ic_mic)!!.mutate().apply { setTint(colours.onAccent) })
        microphone.setPadding(dp(9), dp(9), dp(9), dp(9))
        microphone.contentDescription = say(R.string.dictate)
        // Nothing may be dictated into a password, and there is no point in offering it.
        microphone.visibility = if (isPassword) INVISIBLE else VISIBLE
        voice.applySettings()
        showWords(emptyList())
        render()
    }

    private fun round(colour: Int, radius: Int) = GradientDrawable().apply { setColor(colour); cornerRadius = dp(radius).toFloat() }

    fun setStyle(name: String?) {
        voice.setStyle(name)
        style.text = name
        showWords(words.map { it.text.toString() }.filter { it.isNotEmpty() }, strong, undo.visibility == VISIBLE)
    }

    fun setScript(sign: String?) = voice.setScript(sign)

    private var strong = -1

    /** [strong]: which of them a space will write. [undoable]: something was deleted or replaced just now. */
    fun showWords(list: List<String>, strong: Int = -1, undoable: Boolean = false) {
        this.strong = strong
        words.forEachIndexed { i, v ->
            v.text = list.getOrNull(i).orEmpty()
            v.visibility = if (i < list.size) VISIBLE else GONE
            v.background = if (i == strong) round((colours.ink and 0xFFFFFF) or 0x1F000000, 16) else null
        }
        clipboard.visibility = if (list.isEmpty()) VISIBLE else GONE
        undo.visibility = if (undoable) VISIBLE else GONE
        style.visibility = if (list.isEmpty() && style.text.isNotEmpty() && !isPassword) VISIBLE else GONE
    }

    private fun showVoice() {
        val on = voice.isNeeded
        if (on == (voice.visibility == VISIBLE)) return
        voice.visibility = if (on) VISIBLE else GONE
        // not GONE: the finger may still be on the microphone, and the height must stay
        typing.visibility = if (on) INVISIBLE else VISIBLE
        if (on) { preview.visibility = GONE; choices.visibility = GONE }
    }

    /** The field wants a capital here, or not. */
    fun setCapital(on: Boolean) {
        if (byHand || shift == Shift.Lock || !layout.capitals || layout.isHinglish || query != null) return
        setShift(if (on) Shift.Once else Shift.Off)
    }

    private fun setShift(s: Shift) {
        if (s == shift) return
        shift = s
        label()
    }

    // --- drawing the page ---

    private fun render() {
        below.removeAllViews()
        frame()
        // Every page is as tall as the letters, so that nothing jumps.
        val total = total()
        val size = LayoutParams(LayoutParams.MATCH_PARENT, total).apply { leftMargin = dp(3); rightMargin = dp(3); bottomMargin = dp(4) }
        fun tall(at: Int) = size.apply { height = maxOf(total, dp(at)) }
        if (page in PANELS || page == Page.Emoji) keys.stop()
        val rows = when (page) {
            Page.Letters -> layout.keys(settings.now.numberRow, bottom(Key("?123", Act.Symbols, 1.5f)), if (settings.now.holdSigns) money else null)
            Page.Signs -> Layout.signs(false, bottom(Key(ABC, Act.Letters, 1.5f)))
            Page.MoreSigns -> Layout.signs(true, bottom(Key(ABC, Act.Letters, 1.5f)))
            Page.Numbers -> Layout.numbers()
            Page.Look -> return below.addView(KeyboardLook(context, settings, colours, face, ::resize, ::applySettings), tall(LOOK))
            Page.Menu -> return below.addView(menuPage(), tall(LOOK))
            Page.Clips -> return below.addView(ClipsView(context, parts, { settings.update { it.copy(keepClips = true) }; listener.onKeepClips() }) { listener.onText(it); go(Page.Letters) }, tall(LOOK))
            Page.Ai -> {
                val page = aiPage()
                below.addView(page, tall(if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) LOOK else AI))
                return page.begin()
            }
            Page.Emoji -> return below.addView(EmojiView(context, settings.now.recentEmoji, colours.ink, parts.icon(R.drawable.ic_search, say(R.string.emoji_search), 9, ::searchEmoji), ::emojiBottom, ::writeEmoji), size)
        }
        keys.show(rows.map { row -> row.map { KeyView(context, it, colours, face) } }, colours.accent)
        keys.glides = page == Page.Letters && query == null && settings.now.glide && type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && !isPassword && !isAddress()
        below.addView(keys, size)
        label()
    }

    private fun writeEmoji(e: String) {
        tick(below)
        settings.update { it.copy(recentEmoji = (listOf(e) + (it.recentEmoji - e)).take(RECENT)) }
        listener.onText(e)
    }

    /** What stands above the page: the bar, or a title, or what is being typed for the keyboard itself. */
    private fun frame() {
        val q = query
        bar.visibility = if (q == null && page !in PANELS) VISIBLE else GONE
        asking.visibility = if (q != null) VISIBLE else GONE
        foundRow.visibility = if (q != null && q.go == null) VISIBLE else GONE
        head.visibility = if (page in PANELS || q?.go != null) VISIBLE else GONE
        if (q?.go != null) title(q.title, q.info, q.back) else if (page in PANELS) title(say(page.title), "") { go(Page.Letters) }
        if (q != null) showQuery(q)
    }

    private fun title(title: String, info: String, back: () -> Unit) {
        head.removeAllViews()
        head.addView(parts.icon(R.drawable.ic_back, say(R.string.back), 11) { tick(head); back() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        head.addView(parts.text(title, 16f).apply { maxLines = 1; isAccessibilityHeading = true }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (info.isNotEmpty()) head.addView(parts.text(info, 12f, faint = true).apply { maxLines = 1; maxWidth = dp(170) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8); marginEnd = dp(12) })
    }

    private fun aiPage(): KeyboardAi = KeyboardAi(context, parts, listener.writing).also {
        it.frame = object : KeyboardAi.Frame {
            override fun title(title: String, info: String, back: () -> Unit) = this@KeyboardView.title(title, info, back)
            override fun close() = closeAi()
            override fun ask(title: String, hint: String, act: String, start: String, done: (KeyboardAi, String) -> Unit) {
                val info = context.app.ai.server?.let { s -> parts.say(R.string.ai_goes_to, s) } ?: say(R.string.ai_stays)
                query = Query(title, info, hint, act, start, back = {
                    query = null
                    go(if (listener.writing.written().text.isBlank()) Page.Letters else Page.Ai)
                }) { wish ->
                    query = null
                    page = Page.Ai
                    below.removeAllViews()
                    frame()
                    val next = aiPage()
                    below.addView(next, LayoutParams(LayoutParams.MATCH_PARENT, maxOf(total(), dp(if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) LOOK else AI))).apply { leftMargin = dp(3); rightMargin = dp(3); bottomMargin = dp(4) })
                    done(next, wish)
                }
                go(Page.Letters)
            }
        }
    }

    private fun searchEmoji() {
        query = Query("", "", say(R.string.emoji_search), "", "", back = { query = null; go(Page.Emoji) }, go = null)
        go(Page.Letters)
    }

    private fun showQuery(q: Query, fading: Int = 0) {
        asking.removeAllViews()
        if (q.go == null) asking.addView(parts.icon(R.drawable.ic_back, say(R.string.back), 11) { q.back() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        val field = parts.text("", 15f).apply {
            maxLines = 6
            minHeight = dp(40)
            gravity = Gravity.CENTER_VERTICAL
            ellipsize = null
            setPadding(dp(12), dp(5), dp(12), dp(5))
            text = if (q.text.isEmpty()) q.hint else SpannableStringBuilder(q.text).append("▏").apply {
                setSpan(ForegroundColorSpan(colours.accent), length - 1, length, 0)
                if (fading > 0) setSpan(BackgroundColorSpan(colours.pressed), q.text.length - fading, q.text.length, 0)
            }
            if (q.text.isEmpty()) alpha = 0.6f
            contentDescription = q.text.ifEmpty { q.hint }
        }
        val scroll = ScrollView(context).apply { addView(field); isFillViewport = true; background = round(colours.plate, 12); isVerticalScrollBarEnabled = false; post { fullScroll(View.FOCUS_DOWN) } }
        asking.addView(scroll, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(if (q.go == null) 0 else 8); marginEnd = dp(4) })
        q.go?.let { go ->
            asking.addView(parts.icon(R.drawable.ic_mic, say(R.string.dictate), 9) { listener.writing.listen { heard -> if (query === q) { q.text = "${q.text.trim()} $heard".trim(); showQuery(q) } } }, LinearLayout.LayoutParams(dp(42), dp(40)))
            asking.addView(parts.button(q.act, strong = true) { if (q.text.isNotBlank()) go(q.text.trim()) }.apply { alpha = if (q.text.isBlank()) 0.5f else 1f; setPadding(dp(14), 0, dp(14), 0); maxLines = 1 }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)).apply { marginStart = dp(2); marginEnd = dp(6) })
        }
        if (q.go == null) showFound(q.text)
    }

    private fun showFound(text: String) {
        val language = layout.language.substringBefore('-')
        val names = emojiNames?.takeIf { it.first == language }?.second ?: EmojiNames(context, language).also { emojiNames = language to it }
        found.removeAllViews()
        val list = if (text.isBlank()) settings.now.recentEmoji.ifEmpty { Emoji.groups[0].second }.take(RECENT) else names.find(text)
        if (list.isEmpty()) found.addView(parts.text(say(R.string.emoji_none), 14f, faint = true).apply { gravity = Gravity.CENTER; setPadding(dp(16), 0, dp(16), 0) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(BAR)))
        for (e in list) found.addView(TextView(context).apply { this.text = e; textSize = 26f; gravity = Gravity.CENTER; setTextColor(colours.ink); setOnClickListener { writeEmoji(e) } }, LinearLayout.LayoutParams(dp(46), dp(BAR)))
        foundRow.scrollTo(0, 0)
    }

    /** Changes what is typed for the keyboard, if anything is. */
    private fun ask(change: (String) -> String): Boolean {
        val q = query ?: return false
        q.text = change(q.text).trimStart()
        showQuery(q)
        return true
    }

    private fun menuPage(): View {
        val s = settings.now
        fun set(change: (Settings) -> Settings) { settings.update(change); chooseLayout(); listener.onLayout(layout); render() }
        val tiles = listOfNotNull(
            if (isProse()) parts.tile(R.drawable.ic_ai, say(R.string.ai_rewriting)) { go(Page.Ai) } else null,
            parts.tile(R.drawable.ic_clipboard, say(R.string.clipboard)) { go(Page.Clips) },
            if (isPassword) null else parts.tile(R.drawable.ic_search, say(R.string.emoji_search), act = ::searchEmoji),
            parts.tile(R.drawable.ic_palette, say(R.string.key_look)) { go(Page.Look) },
            parts.tile("ab✓", say(R.string.auto_correct), s.autoCorrect) { set { it.copy(autoCorrect = !s.autoCorrect) } },
            parts.tile("अa", say(R.string.hinglish), s.writesHinglish) {
                // whoever turns it on wants to use it now
                set { it.copy(hinglish = !s.writesHinglish, keyboardLanguage = if (s.writesHinglish) "" else Layout.HINGLISH) }
                if (layout.isHinglish) go(Page.Letters)
            },
            parts.tile(R.drawable.ic_settings, say(R.string.key_settings)) { listener.onSettings() },
            parts.tile(R.drawable.ic_keyboard, say(R.string.other_keyboard)) { listener.onOtherKeyboard() },
        )
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), 0, dp(5), 0)
            for (row in tiles.chunked(4)) addView(parts.row(row, 4), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { bottomMargin = dp(6) })
        }
    }

    private val money by lazy { (Resources.getSystem().configuration.locales[0]).let { l -> runCatching { Currency.getInstance(l).getSymbol(l) }.getOrNull()?.takeIf { it.length == 1 } ?: "$" } }

    private fun total(): Int {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        // lying down, the field above must stay visible
        val share = if (landscape) settings.now.keyboardHeight.coerceAtMost(110) else settings.now.keyboardHeight
        return dp((if (landscape) 38 else 52) * (if (settings.now.numberRow && !landscape) 5 else 4) * share / 100f)
    }

    /** The height has changed, and what is on show stays. */
    private fun resize() {
        val child = below.getChildAt(0) ?: return
        child.layoutParams = child.layoutParams.apply { height = maxOf(total(), dp(LOOK)) }
    }

    private fun bottom(first: Key): List<Key> {
        val address = isAddress()
        val comma = when (variation()) {
            InputType.TYPE_TEXT_VARIATION_URI -> Key("/", others = listOf("?", "&", "="))
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> Key("@", others = listOf("_", "-"))
            else -> Key(",", others = listOf("'", "\"", ";", "-"))
        }
        val stop = if (address) Key(".", others = listOf(".com", ".in", ".org")) else Key(layout.stop, others = listOf(".", "?", "!", "…", ":", "।").filter { it != layout.stop })
        val extra = listOfNotNull(
            if (layouts.size > 1) Key("", Act.Language) else null,
            if (isPassword) null else Key("", Act.Emoji),
        )
        // the rows above are 10 to 12 keys wide
        val wide = if (page == Page.Letters || page == Page.Emoji) layout.keys(false, emptyList())[0].size else 10
        return listOf(first, comma) + extra + Key("", Act.Space, wide - 5f - extra.size) + stop + Key("", Act.Enter, 1.5f)
    }

    private fun emojiBottom(row: LinearLayout) {
        fun add(k: Key) = KeyView(context, k, colours, face).let { v ->
            face(v)
            v.setOnClickListener { onKey(k, v) }
            row.addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, k.width))
            v
        }
        add(Key(ABC, Act.Letters, 1.5f))
        add(Key("", Act.Space, 5f))
        add(Key("", Act.Delete, 1.5f)).setOnTouchListener(voice.repeat())
    }

    private fun upper(s: String) = if (s == "ß") "ẞ" else s.uppercase(layout.locale)

    private fun written(key: Key) = when {
        key.act != Act.Text || shift == Shift.Off || page != Page.Letters -> key.text
        else -> key.shifted ?: if (layout.capitals) upper(key.text) else key.text
    }

    /** A vowel sign alone is drawn on a dotted circle. */
    private fun drawn(text: String) =
        if (text.isNotEmpty() && Character.getType(text[0]).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() }) "◌$text" else text

    private fun label() { for (v in keys.views) face(v) }

    private fun face(v: KeyView) {
        val key = v.key
        v.label = when {
            key.act == Act.Space -> if (page == Page.Letters && layouts.size > 1) (if (layout.isHinglish) "Hinglish" else layout.locale.getDisplayLanguage(layout.locale)).replaceFirstChar { it.titlecase(layout.locale) }.let { "‹  $it  ›" } else if (page == Page.Letters) "‹     ›" else ""
            key.act == Act.Letters -> if (layout.language == "hi") "कखग" else if (layout.language == "ru") "АБВ" else ABC
            else -> drawn(written(key))
        }
        v.hint = if (page == Page.Letters && key.text.firstOrNull()?.isLetter() == true && layout.capitals) key.others.firstOrNull()?.takeIf { it.length == 1 && !it[0].isLetter() }.orEmpty() else ""
        val icon = when (key.act) {
            Act.Shift -> if (shift == Shift.Lock) R.drawable.ic_shift_lock else R.drawable.ic_shift
            Act.Delete -> R.drawable.ic_backspace
            Act.Language -> R.drawable.ic_language
            Act.Emoji -> R.drawable.ic_emoji
            Act.Enter -> enterIcon()
            else -> 0
        }
        v.icon = if (icon == 0) null else context.getDrawable(icon)
        // shift that is on must be seen to be on
        if (key.act == Act.Shift) v.alpha = if (shift == Shift.Off) 0.6f else 1f
        v.contentDescription = when (key.act) {
            Act.Shift -> say(if (shift == Shift.Off) R.string.key_shift else R.string.key_shift_on)
            Act.Delete -> say(R.string.delete)
            Act.Symbols, Act.MoreSymbols -> say(R.string.key_signs)
            Act.Letters -> say(R.string.key_letters)
            Act.Language -> say(R.string.key_language)
            Act.Emoji -> say(R.string.key_emoji)
            Act.Space -> say(R.string.key_space)
            Act.Enter -> query?.act?.ifEmpty { null } ?: say(R.string.enter_key)
            Act.Text -> written(key)
        }
    }

    private fun enterIcon(): Int = if (query != null) R.drawable.ic_check else if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) R.drawable.ic_enter else when (options and EditorInfo.IME_MASK_ACTION) {
        EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_GO -> R.drawable.ic_search
        EditorInfo.IME_ACTION_SEND -> R.drawable.ic_send
        EditorInfo.IME_ACTION_DONE -> R.drawable.ic_check
        EditorInfo.IME_ACTION_NEXT -> R.drawable.ic_next
        else -> R.drawable.ic_enter
    }

    // --- the fingers ---

    override fun onKey(key: Key, view: KeyView) {
        when (key.act) {
            Act.Text -> write(written(key))
            Act.Space -> { if (!ask { "$it " }) listener.onSpace(); if (page == Page.Signs || page == Page.MoreSigns) go(Page.Letters) }
            Act.Delete -> if (!ask { t -> if (t.isEmpty()) t else t.dropLast(t.length - BreakIterator.getCharacterInstance().apply { setText(t) }.preceding(t.length)) }) listener.onBackspace()
            Act.Enter -> query.let { q -> if (q == null) listener.onEnter() else if (q.go == null) found.getChildAt(0)?.performClick() else if (q.text.isNotBlank()) q.go.invoke(q.text.trim()) }
            Act.Shift -> {
                val now = SystemClock.uptimeMillis()
                val twice = now - lastShift < 350
                lastShift = now
                byHand = true
                setShift(if (shift == Shift.Lock) Shift.Off else if (twice && layout.capitals) Shift.Lock else if (shift == Shift.Once) Shift.Off else Shift.Once)
            }
            Act.Symbols -> go(Page.Signs)
            Act.MoreSymbols -> go(Page.MoreSigns)
            Act.Letters -> go(Page.Letters)
            Act.Emoji -> go(Page.Emoji)
            Act.Language -> {
                layout = layouts[(layouts.indexOf(layout) + 1) % layouts.size]
                settings.update { it.copy(keyboardLanguage = layout.language) }
                shift = Shift.Off
                byHand = false
                render()
                listener.onLayout(layout)
            }
        }
    }

    private fun write(text: String) {
        // Before the text, because its arrival decides about the next capital.
        byHand = false
        lastShift = -1000L
        if (shift == Shift.Once) setShift(Shift.Off)
        if (!ask { it + text }) listener.onText(text)
    }

    private fun go(p: Page) {
        page = p
        render()
    }

    override fun onPress(view: KeyView?) {
        if (view != null) { tick(view); feel.sound(view.key.act) }
        if (view == null || view.key.act != Act.Text || page == Page.Numbers || isPassword) { preview.visibility = GONE; return }
        preview.text = view.label
        put(preview, view, preview.layoutParams.width)
    }

    /** Puts [v] right above [key], within the keyboard. */
    private fun put(v: View, key: KeyView, width: Int) {
        val row = key.parent as View
        val x = below.x + keys.x + row.x + key.x + key.width / 2f - width / 2f
        v.x = x.coerceIn(0f, maxOf(0f, (this.width - width).toFloat()))
        v.y = maxOf(0f, typing.y + below.y + keys.y + row.y - dp(48))
        v.visibility = VISIBLE
    }

    override fun onHold(view: KeyView): Boolean {
        if (view.key.act == Act.Space) {
            tick(view, long = true)
            listener.onKeyboardList()
            return true
        }
        if (view.key.act != Act.Text || view.key.others.isEmpty()) return false
        // In the order of use, with the first one under the finger.
        others = view.key.others.map { if (shift != Shift.Off && page == Page.Letters && layout.capitals) upper(it) else it }.take((width / dp(CHOICE)).coerceAtLeast(1))
        choices.removeAllViews()
        for (o in others) choices.addView(TextView(context).apply {
            text = drawn(o)
            textSize = if (o.length > 2) 14f else 22f
            typeface = face
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(CHOICE), LinearLayout.LayoutParams.MATCH_PARENT))
        preview.visibility = GONE
        put(choices, view, dp(CHOICE))
        // opens to the right, or as far to the left as it needs to
        choices.x = minOf(choices.x, (width - others.size * dp(CHOICE)).toFloat()).coerceAtLeast(0f)
        choose(nearest(keys.x + below.x + view.x + view.width / 2f))
        tick(view, long = true)
        return true
    }

    private fun nearest(x: Float) = others.indices.minBy { abs(choices.x + dp(CHOICE) * (it + 0.5f) - x) }

    private fun choose(i: Int) {
        choice = i
        for (j in 0 until choices.childCount) (choices.getChildAt(j) as TextView).apply {
            background = if (i == j) round(colours.accent, 12) else null
            setTextColor(if (i == j) colours.onAccent else colours.ink)
        }
    }

    override fun onChoose(x: Float) {
        val i = nearest(below.x + keys.x + x)
        if (i != choice) choose(i)
    }

    override fun onChosen(write: Boolean) {
        choices.visibility = GONE
        if (write) write(others[choice])
    }

    override fun onSlide(steps: Int) {
        if (query != null) return
        tick(keys)
        listener.onMove(steps)
    }

    override fun onErase(on: Boolean) { if (query == null) listener.onErase(on) }
    override fun onEraseWord() { if (!ask { it.take(Words.back(it, 1)) }) listener.onEraseWord() }

    override fun onMark(words: Int) {
        tick(keys)
        val q = query ?: return listener.onMark(words)
        marked = words
        showQuery(q, q.text.length - Words.back(q.text, words))
    }

    private var marked = 0
    override fun onMarked(delete: Boolean) {
        if (query == null) return listener.onMarked(delete)
        ask { if (delete) it.take(Words.back(it, marked)) else it }
        marked = 0
    }

    override fun onGlide(line: List<Glide.Point>) {
        val rowsAbove = if (settings.now.numberRow) 1f else 0f
        val s = shift
        byHand = false
        if (shift == Shift.Once) setShift(Shift.Off)
        listener.onGlide(line.map { Glide.Point(it.x, it.y - rowsAbove) }) { w ->
            when {
                !layout.capitals || s == Shift.Off -> w
                s == Shift.Lock -> upper(w)
                else -> w.replaceFirstChar { it.titlecase(layout.locale) }
            }
        }
    }

    private fun say(id: Int) = parts.say(id)

    private fun tick(v: View, long: Boolean = false) = feel.tick(v, long)

    private companion object {
        const val BAR = 46
        const val CHOICE = 44
        /** The AI page has the text, what to do with it, and two buttons below each other. */
        const val AI = 250
        const val LOOK = 148
        const val SUGGESTIONS = 3
        const val RECENT = 40
        const val ABC = "ABC"
        /** Pages with a title, and a way back to typing. */
        val PANELS = setOf(Page.Look, Page.Ai, Page.Clips, Page.Menu)
    }
}

package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.SettingsStore
import `in`.sharadraj.localboli.localized
import `in`.sharadraj.localboli.text.Glide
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
        /** To the keyboard before this one. */
        fun onOtherKeyboard()
        fun onKeyboardList()
        /** The letters are now those of another language. */
        fun onLayout(layout: Layout)
    }

    private enum class Page { Letters, Signs, MoreSigns, Numbers, Emoji, Look, Ai }
    private enum class Shift { Off, Once, Lock }

    private val density = resources.displayMetrics.density
    private fun dp(v: Number) = (v.toFloat() * density + 0.5f).toInt()
    private val face: Typeface = resources.getFont(R.font.google_sans)

    private val typing = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
    private val bar = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val other = ImageView(context).apply { setImageResource(R.drawable.ic_keyboard); scaleType = ImageView.ScaleType.FIT_CENTER; setPadding(dp(10), dp(10), dp(10), dp(10)) }
    private val ai = ImageView(context).apply { setImageResource(R.drawable.ic_ai); scaleType = ImageView.ScaleType.FIT_CENTER; setPadding(dp(9), dp(9), dp(9), dp(9)) }
    private val adjust = ImageView(context).apply { setImageResource(R.drawable.ic_palette); scaleType = ImageView.ScaleType.FIT_CENTER; setPadding(dp(10), dp(10), dp(10), dp(10)) }
    private val words = List(SUGGESTIONS) { word() }
    private val style = TextView(context).apply { textSize = 13f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0) }
    private val middle = FrameLayout(context)
    private val wordRow = LinearLayout(context)
    private val microphone = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val below = FrameLayout(context).apply { clipChildren = false }
    private val keys = KeysView(context, this)
    private val preview = TextView(context).apply { textSize = 26f; gravity = Gravity.CENTER; visibility = GONE }
    private val choices = LinearLayout(context).apply { visibility = GONE }
    val voice = KeyboardPanel(context, settings, listener)

    private var layouts = Layout.of(settings.now.languages)
    var layout = layouts[0]
        private set
    private var page = Page.Letters
    private var shift = Shift.Off
    /** The user has pressed shift, so the field has no say until the next letter. */
    private var byHand = false
    private var lastShift = -1000L
    private var colours = KeyColours.of(settings.now, context)
    private var type = 0
    private var options = 0
    private var others = emptyList<String>()
    private var choice = 0

    val isPassword get() = isPassword(type)

    init {
        clipChildren = false
        bar.addView(other, LinearLayout.LayoutParams(dp(40), dp(40)))
        bar.addView(ai, LinearLayout.LayoutParams(dp(40), dp(40)))
        bar.addView(adjust, LinearLayout.LayoutParams(dp(40), dp(40)))
        for (w in words) wordRow.addView(w, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        middle.addView(wordRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        middle.addView(style, LayoutParams(LayoutParams.WRAP_CONTENT, dp(32), Gravity.CENTER))
        bar.addView(middle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        bar.addView(microphone, LinearLayout.LayoutParams(dp(56), dp(38)).apply { marginEnd = dp(3) })
        typing.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(BAR)))
        typing.addView(below, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(typing, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(voice, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(preview, LayoutParams(dp(48), dp(52)))
        addView(choices, LayoutParams(LayoutParams.WRAP_CONTENT, dp(52)))
        voice.visibility = GONE
        voice.onRender = ::showVoice

        other.setOnClickListener { tick(it); listener.onOtherKeyboard() }
        ai.setOnClickListener { tick(it); go(if (page == Page.Ai) Page.Letters else Page.Ai) }
        adjust.setOnClickListener { tick(it); go(if (page == Page.Look) Page.Letters else Page.Look) }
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
        if (restarting && page == Page.Ai && info?.inputType == type) return
        type = info?.inputType ?: 0
        options = info?.imeOptions ?: 0
        layouts = Layout.of(settings.now.languages).let { all -> if (latinOnly()) all.filter { it.capitals && it.language != "ru" } else all }
        layout = layouts.find { it.language == settings.now.keyboardLanguage } ?: layouts[0]
        page = when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> Page.Numbers
            else -> Page.Letters
        }
        shift = Shift.Off
        byHand = false
        applySettings()
        listener.onLayout(layout)
    }

    private fun variation() = if (type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT) type and InputType.TYPE_MASK_VARIATION else 0
    private fun isAddress() = variation() in setOf(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_URI)
    private fun latinOnly() = isPassword || (isAddress() && variation() != InputType.TYPE_TEXT_VARIATION_URI)

    /** Suggestions make no sense, or are not wanted, in some fields. */
    fun wantsWords() = settings.now.suggestions && type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && !isPassword && !isAddress() &&
        type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0

    /** Ordinary sentences, where two spaces are a full stop. */
    fun isProse() = type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && !isPassword && !isAddress()

    fun textChanged() { (below.getChildAt(0) as? KeyboardAi)?.textChanged() }

    fun closeAi() { if (page == Page.Ai) go(Page.Letters) }

    fun applySettings() {
        colours = KeyColours.of(settings.now, context)
        setBackgroundColor(colours.ground)
        other.setColorFilter(colours.ink)
        adjust.setColorFilter(colours.ink)
        ai.setColorFilter(colours.ink)
        ai.contentDescription = say(R.string.ai_rewriting)
        ai.visibility = if (isProse()) VISIBLE else GONE
        adjust.contentDescription = say(R.string.key_look)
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
        other.contentDescription = say(R.string.other_keyboard)
        voice.applySettings()
        showWords(emptyList())
        render()
    }

    private fun round(colour: Int, radius: Int) = GradientDrawable().apply { setColor(colour); cornerRadius = dp(radius).toFloat() }

    fun setStyle(name: String?) {
        voice.setStyle(name)
        style.text = name
        showWords(words.map { it.text.toString() }.filter { it.isNotEmpty() })
    }

    fun showWords(list: List<String>) {
        words.forEachIndexed { i, v ->
            v.text = list.getOrNull(i).orEmpty()
            v.visibility = if (i < list.size) VISIBLE else GONE
        }
        adjust.visibility = if (list.isEmpty()) VISIBLE else GONE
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
        if (byHand || shift == Shift.Lock || !layout.capitals) return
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
        val rows = when (page) {
            Page.Letters, Page.Emoji, Page.Look, Page.Ai -> layout.keys(settings.now.numberRow, bottom(Key("?123", Act.Symbols, 1.5f)))
            Page.Signs -> Layout.signs(false, bottom(Key(ABC, Act.Letters, 1.5f)))
            Page.MoreSigns -> Layout.signs(true, bottom(Key(ABC, Act.Letters, 1.5f)))
            Page.Numbers -> Layout.numbers()
        }
        // Every page is as tall as the letters, so that nothing jumps.
        val total = total()
        val size = LayoutParams(LayoutParams.MATCH_PARENT, total).apply { leftMargin = dp(3); rightMargin = dp(3); bottomMargin = dp(4) }
        if (page == Page.Look) {
            keys.stop()
            return below.addView(KeyboardLook(context, settings, colours, face, ::resize, ::applySettings) { go(Page.Letters) }, size.apply { height = maxOf(total, dp(LOOK)) })
        }
        if (page == Page.Ai) {
            keys.stop()
            val host = object : KeyboardAi.Host by listener.writing { override fun closeAi() = go(Page.Letters) }
            return below.addView(KeyboardAi(context, colours, face, host), size.apply { height = maxOf(total, dp(if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) LOOK else AI)) })
        }
        if (page == Page.Emoji) {
            keys.stop()
            return below.addView(EmojiView(context, settings.now.recentEmoji, colours.ink, ::emojiBottom) { e ->
                tick(below)
                settings.update { it.copy(recentEmoji = (listOf(e) + (it.recentEmoji - e)).take(RECENT)) }
                listener.onText(e)
            }, size)
        }
        keys.show(rows.map { row -> row.map { KeyView(context, it, colours, face) } }, colours.accent)
        keys.glides = page == Page.Letters && settings.now.glide && type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && !isPassword && !isAddress()
        below.addView(keys, size)
        label()
    }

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
            key.act == Act.Space -> if (page == Page.Letters && layouts.size > 1) layout.locale.getDisplayLanguage(layout.locale).replaceFirstChar { it.titlecase(layout.locale) }.let { "‹  $it  ›" } else if (page == Page.Letters) "‹     ›" else ""
            key.act == Act.Letters -> if (layout.language == "hi") "कखग" else if (layout.language == "ru") "АБВ" else ABC
            else -> drawn(written(key))
        }
        v.hint = if (page == Page.Letters && key.act == Act.Text && layout.capitals) key.others.firstOrNull()?.takeIf { it.length == 1 && it[0].isDigit() }.orEmpty() else ""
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
            Act.Enter -> say(R.string.enter_key)
            Act.Text -> written(key)
        }
    }

    private fun enterIcon(): Int = if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) R.drawable.ic_enter else when (options and EditorInfo.IME_MASK_ACTION) {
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
            Act.Space -> { listener.onSpace(); if (page == Page.Signs || page == Page.MoreSigns) go(Page.Letters) }
            Act.Delete -> listener.onBackspace()
            Act.Enter -> listener.onEnter()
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
        listener.onText(text)
    }

    private fun go(p: Page) {
        page = p
        render()
    }

    override fun onPress(view: KeyView?) {
        if (view != null) tick(view)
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
            tick(view, HapticFeedbackConstants.LONG_PRESS)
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
        tick(view, HapticFeedbackConstants.LONG_PRESS)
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
        tick(keys)
        listener.onMove(steps)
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

    private fun say(id: Int) = context.localized().getString(id)

    private fun tick(v: View, kind: Int = HapticFeedbackConstants.KEYBOARD_TAP) {
        if (settings.now.haptics) v.performHapticFeedback(kind)
    }

    private companion object {
        const val BAR = 46
        const val CHOICE = 44
        /** The AI page has two parts below each other. */
        const val AI = 246
        const val LOOK = 148
        const val SUGGESTIONS = 3
        const val RECENT = 40
        const val ABC = "ABC"
    }
}

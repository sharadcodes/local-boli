package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/** Every emoji this phone can draw, in groups. */
object Emoji {
    private fun range(vararg r: IntRange) = r.flatMap { it.toList() }.map { String(Character.toChars(it)) }

    private val pen = Paint()
    private fun known(e: String): Boolean {
        val c = e.codePointAt(0)
        return pen.hasGlyph(e) && (e.length > Character.charCount(c) || UCharacter.hasBinaryProperty(c, UProperty.EMOJI_PRESENTATION))
    }

    /** The sign on the tab, and what is behind it. */
    val groups: List<Pair<String, List<String>>> by lazy {
        listOf(
            "😀" to range(0x1F600..0x1F64F, 0x1F910..0x1F917, 0x1F920..0x1F92F, 0x1F970..0x1F97A, 0x1F9D0..0x1F9D0, 0x1FAE0..0x1FAEF, 0x1F47B..0x1F480, 0x1F4A9..0x1F4A9),
            "❤️" to listOf("❤️", "❣️", "♥️") + range(0x1F9E1..0x1F9E1, 0x1F493..0x1F49F, 0x1F5A4..0x1F5A4, 0x1F90D..0x1F90E, 0x1FA75..0x1FA77, 0x1F4AF..0x1F4AF, 0x2728..0x2728, 0x1F525..0x1F525, 0x1F4A5..0x1F4A6, 0x1F4AB..0x1F4AB, 0x2B50..0x2B50, 0x1F31F..0x1F31F, 0x1F389..0x1F38A, 0x1F386..0x1F387),
            "👋" to listOf("✌️", "☝️", "✍️") + range(0x1F442..0x1F478, 0x1F47C..0x1F47C, 0x1F481..0x1F487, 0x1F4AA..0x1F4AA, 0x1F590..0x1F596, 0x1F90C..0x1F90F, 0x1F918..0x1F91F, 0x1F930..0x1F93E, 0x1F9B5..0x1F9BB, 0x1F9CD..0x1F9DF, 0x270A..0x270B, 0x1FAF0..0x1FAF8, 0x1F3C2..0x1F3CC, 0x1F6B4..0x1F6B6),
            "🐶" to range(0x1F400..0x1F43F, 0x1F980..0x1F9AE, 0x1FAB0..0x1FABF, 0x1F330..0x1F344, 0x1F30D..0x1F320, 0x1F300..0x1F30C, 0x26C4..0x26C5, 0x26A1..0x26A1),
            "🍔" to range(0x1F345..0x1F37F, 0x1F950..0x1F96F, 0x1F9C0..0x1F9CB, 0x1FAD0..0x1FADB, 0x2615..0x2615),
            "⚽" to range(0x26BD..0x26BE, 0x1F380..0x1F385, 0x1F388..0x1F388, 0x1F38B..0x1F3C1, 0x1F3CF..0x1F3D3, 0x1F3F8..0x1F3FA, 0x1F947..0x1F94F, 0x1F9E9..0x1F9E9, 0x1FA70..0x1FA74),
            "🚗" to range(0x1F680..0x1F6B3, 0x1F6D5..0x1F6DF, 0x1F6EB..0x1F6EC, 0x1F6F4..0x1F6FC, 0x1F3E0..0x1F3F0, 0x26F2..0x26FD, 0x1F5FB..0x1F5FF, 0x231A..0x231B, 0x23F0..0x23F3, 0x1F550..0x1F567),
            "💡" to range(0x1F484..0x1F492, 0x1F4A1..0x1F4A4, 0x1F4A7..0x1F4A8, 0x1F4AC..0x1F4AE, 0x1F4B0..0x1F4FC, 0x1F50A..0x1F52F, 0x1F6B7..0x1F6D2, 0x1F97B..0x1F97F, 0x1F9AF..0x1F9B4, 0x1F9BC..0x1F9C2, 0x1F9E0..0x1F9E0, 0x1F9E2..0x1F9FF, 0x1FA78..0x1FA7C, 0x1FA80..0x1FAAF),
            "✅" to listOf("✔️", "☑️", "⚠️", "➡️", "⬅️", "⬆️", "⬇️", "♻️", "©️", "®️", "™️") +
                range(0x2705..0x2705, 0x274C..0x2757, 0x2795..0x2797, 0x27B0..0x27BF, 0x1F500..0x1F509, 0x1F530..0x1F53D, 0x1F7E0..0x1F7EB, 0x26AA..0x26AB, 0x2B1B..0x2B1C, 0x2B55..0x2B55, 0x1F191..0x1F19A, 0x1F514..0x1F515, 0x2648..0x2653, 0x1F54B..0x1F54E),
            "🏁" to listOf("🏁", "🚩", "🎌") + (listOf("IN") + Locale.getISOCountries()).distinct().map { c -> c.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") },
        ).map { (tab, all) -> tab to all.filter(::known).distinct() }
    }
}

/** [recent] is the first tab, if there is any. [search]: the button before the tabs. */
@SuppressLint("ViewConstructor")
class EmojiView(context: Context, recent: List<String>, ink: Int, search: View, bottom: (LinearLayout) -> Unit, private val write: (String) -> Unit) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density + 0.5f).toInt()
    private val groups = (if (recent.isEmpty()) emptyList() else listOf("🕘" to recent)) + Emoji.groups
    private var shown = emptyList<String>()

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View = ((old as? TextView) ?: TextView(context).apply {
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(ink)
            layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, dp(46))
        }).apply { text = shown[i] }
    }
    private val grid = GridView(context).apply {
        numColumns = GridView.AUTO_FIT
        columnWidth = dp(44)
        isVerticalScrollBarEnabled = false
        setOnItemClickListener { _, _, i, _ -> write(shown[i]) }
    }
    private val tabs = groups.mapIndexed { i, (sign, _) ->
        TextView(context).apply {
            text = sign
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(ink)
            setOnClickListener { open(i) }
        }
    }

    init {
        orientation = VERTICAL
        grid.adapter = adapter
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(LinearLayout(context).apply { addView(search, LayoutParams(dp(42), LayoutParams.MATCH_PARENT)); for (t in tabs) addView(t, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)) }, LayoutParams(LayoutParams.MATCH_PARENT, dp(38)))
        addView(LinearLayout(context).also(bottom), LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))
        open(0)
    }

    private fun open(i: Int) {
        shown = groups[i].second
        tabs.forEachIndexed { j, t -> t.alpha = if (i == j) 1f else 0.45f; t.isSelected = i == j }
        adapter.notifyDataSetChanged()
        grid.setSelection(0)
    }
}

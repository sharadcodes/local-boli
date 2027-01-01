package `in`.sharadraj.localboli.service

import android.content.Context
import android.graphics.Color
import android.os.Build
import androidx.annotation.ColorInt
import `in`.sharadraj.localboli.data.BubbleFill
import `in`.sharadraj.localboli.data.KeyTheme
import `in`.sharadraj.localboli.data.Settings

/** [plate]: behind a letter; [side]: behind the other keys; [accent]: behind enter and the microphone. */
class KeyColours(
    @param:ColorInt val ground: Int,
    @param:ColorInt val ink: Int,
    @param:ColorInt val plate: Int,
    @param:ColorInt val side: Int,
    @param:ColorInt val pressed: Int,
    @param:ColorInt val accent: Int,
    @param:ColorInt val onAccent: Int,
) {
    /** Whether letters have a plate at all. */
    var borders = true
        private set

    companion object {
        /** Themes this phone has. The wallpaper's colours came with Android 12. */
        val themes = KeyTheme.entries.filter { it != KeyTheme.Phone || Build.VERSION.SDK_INT >= 31 }

        fun of(s: Settings, context: Context, theme: KeyTheme = s.keyboardTheme): KeyColours {
            val dark = isDark(s, context)
            val (fill, sign) = Look.of(s, context).strong(s.bubbleFill == BubbleFill.Colour)
            val colours = when (theme) {
                KeyTheme.Phone -> if (Build.VERSION.SDK_INT >= 31) phone(context, dark) else boli(dark, fill, sign)
                KeyTheme.Black -> KeyColours(Color.BLACK, 0xFFF4F5F7.toInt(), 0xFF1C1C1E.toInt(), 0xFF101012.toInt(), 0xFF3A3A3E.toInt(), fill, sign)
                KeyTheme.Boli -> boli(dark, fill, sign)
                else -> tinted(theme.hue, dark)
            }
            return colours.apply { borders = s.keyBorders }
        }

        private fun boli(dark: Boolean, fill: Int, sign: Int) =
            if (dark) KeyColours(INK, PAPER, 0xFF2B313A.toInt(), 0xFF1F242B.toInt(), 0xFF454D59.toInt(), fill, sign)
            else KeyColours(PAPER, INK, 0xFFFFFFFF.toInt(), 0xFFECE5D6.toInt(), 0xFFD9CFB9.toInt(), fill, sign)

        /** The colours Android takes from the wallpaper, used as Material You does. */
        @androidx.annotation.RequiresApi(31)
        private fun phone(c: Context, dark: Boolean): KeyColours {
            fun get(id: Int) = c.getColor(id)
            return if (dark) KeyColours(
                get(android.R.color.system_neutral1_900), get(android.R.color.system_neutral1_50), get(android.R.color.system_neutral2_800),
                get(android.R.color.system_accent2_800), get(android.R.color.system_neutral2_600), get(android.R.color.system_accent1_200), get(android.R.color.system_accent1_800),
            ) else KeyColours(
                get(android.R.color.system_neutral2_100), get(android.R.color.system_neutral1_900), get(android.R.color.system_neutral1_10),
                get(android.R.color.system_accent2_200), get(android.R.color.system_neutral2_300), get(android.R.color.system_accent1_600), get(android.R.color.system_accent1_0),
            )
        }

        private fun tinted(hue: Float, dark: Boolean): KeyColours {
            fun c(saturation: Float, value: Float) = Color.HSVToColor(floatArrayOf(hue, saturation, value))
            return if (dark) KeyColours(c(0.45f, 0.11f), c(0.05f, 0.96f), c(0.40f, 0.25f), c(0.45f, 0.17f), c(0.38f, 0.42f), c(0.42f, 0.95f), c(0.75f, 0.16f))
            else KeyColours(c(0.10f, 0.94f), c(0.65f, 0.14f), Color.WHITE, c(0.17f, 0.88f), c(0.25f, 0.78f), c(0.72f, 0.50f), Color.WHITE)
        }
    }
}

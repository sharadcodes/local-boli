package `in`.sharadraj.localboli.service

import android.content.Context
import android.graphics.Color
import android.os.Build
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.BubbleFill
import `in`.sharadraj.localboli.data.BubbleIcon
import `in`.sharadraj.localboli.data.MARIGOLD
import `in`.sharadraj.localboli.data.PHONE_COLOUR
import `in`.sharadraj.localboli.data.Settings

/** The button's colours and icon, worked out from the settings. Shared by the button and its preview. */
class Look(
    @param:ColorInt val background: Int,
    /** The icon while waiting, the sound bars and the small signs. */
    @param:ColorInt val content: Int,
    /** The finish button. */
    @param:ColorInt val button: Int,
    @param:ColorInt val onButton: Int,
    @param:ColorInt val captionBackground: Int,
    @param:ColorInt val captionText: Int,
    @param:DrawableRes val icon: Int,
    /** Free space around the icon, as a share of the size. */
    val inset: Float,
) {
    /** Background and sign for what must stand out: always in the user's colour. */
    fun strong(coloured: Boolean) = if (coloured) background to content else button to onButton

    companion object {
        private const val INK = 0xFF14171C.toInt()
        private const val PAPER = 0xFFF4F5F7.toInt()
        private const val GLASS = 0xF2FFFFFF.toInt() // lets a little of the screen through

        fun of(s: Settings, context: Context): Look {
            val colour = when {
                s.bubbleColour != PHONE_COLOUR -> s.bubbleColour
                Build.VERSION.SDK_INT >= 31 -> context.getColor(android.R.color.system_accent1_300)
                else -> MARIGOLD
            }
            val onColour = if (Color.luminance(colour) > 0.3f) INK else Color.WHITE
            val light = s.bubbleFill == BubbleFill.Light
            val (icon, inset) = when (s.bubbleIcon) {
                BubbleIcon.Logo -> R.drawable.ic_logo to 0.17f
                BubbleIcon.Mic -> R.drawable.ic_mic to 0.27f
                BubbleIcon.Wave -> R.drawable.ic_wave to 0.27f
            }
            return Look(
                background = when (s.bubbleFill) { BubbleFill.Dark -> INK and GLASS; BubbleFill.Light -> Color.WHITE; BubbleFill.Colour -> colour },
                content = when (s.bubbleFill) { BubbleFill.Dark -> colour; BubbleFill.Light -> INK; BubbleFill.Colour -> onColour },
                button = if (s.bubbleFill == BubbleFill.Colour) onColour else colour,
                onButton = if (s.bubbleFill == BubbleFill.Colour) colour else onColour,
                captionBackground = if (light) Color.WHITE else INK and GLASS,
                captionText = if (light) INK else PAPER,
                icon = icon,
                inset = inset,
            )
        }
    }
}

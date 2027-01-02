// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance as relativeLuminance
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One window-chrome palette, derived from a single seed colour exactly as the website derives it.
 *
 * The site never writes its greys as literals: `applyWindowColors()` (`js/bgimg.js:711`) takes the
 * theme's `defaultWcPreset` and computes the whole family from it. Both of the app's palettes go
 * through [from] for that reason — quoting hex per theme is how the two colour regressions of
 * beta21 and beta22 happened, and a second hand-written palette would only double the chance.
 *
 * **The seed's luminance selects a branch**, and the dark one is not a recolour of the light one:
 * below 100 the site stops using white for the lit bevel ring and for the fill of sunken wells, and
 * derives both from the seed instead. A dark theme built by swapping greys but keeping white
 * highlights would glow along every bevel.
 */
class Win98Palette private constructor(
    val face: Color,
    val faceLit: Color,
    val highlight: Color,
    val shadow: Color,
    val darkEdge: Color,
    val borderMid: Color,
    val ink: Color,
    val inkDim: Color,
    val link: Color,
    val error: Color,
    val sunken: Color,
    val titlebarStops: List<Color>,
    val titlebarText: Color,
    /** Top to bottom; a flat desktop has one colour. */
    val desktopStops: List<Color>,
    /** Whether text sits on dark wells, so chat colours and bars use their bright variants. */
    val isDark: Boolean,
    /** Text of a disabled control: engraved, and readable on both faces. */
    val disabledInk: Color,
    /** Readout text in the player's VFD: `--song-title-color`. */
    val lcdText: Color,
    /** The display's second colour: song title, lit indicators, counters, the progress fill. */
    val lcdAccent: Color,
    /** The top of the bars. */
    val lcdPeak: Color,
    /** The display's own background. */
    val glass: Color,
    /** `--mp3-led-color` / `--hls-led-color`: the lit LEDs of the keys. */
    val ledOn: Color,
    /** `--led-off-color`: a dark LED still shows its coloured glass. */
    val ledOff: Color,
    /** `.rating-led-like.is-on` / `.rating-led-dislike.is-on` / `.rating-led.is-pending`. */
    val ledLike: Color,
    val ledDislike: Color,
    val ledPending: Color,
) {
    val desktop: Color get() = desktopStops.first()

    fun desktopBrush(): Brush =
        Brush.verticalGradient(if (desktopStops.size == 1) desktopStops + desktopStops else desktopStops)

    companion object {
        /** `js/bgimg.js:352` — clamp, round, pack. */
        private fun rgb(r: Double, g: Double, b: Double): Color {
            fun ch(c: Double) = min(255.0, max(0.0, c)).roundToInt()
            return Color(ch(r), ch(g), ch(b))
        }

        /** `c * factor` — the site darkens by scaling toward black. */
        private fun Color.scaled(factor: Double) =
            rgb(red * 255.0 * factor, green * 255.0 * factor, blue * 255.0 * factor)

        /** `c + (255 - c) * amount` — and lightens toward white this way. */
        private fun Color.lightened(amount: Double) = rgb(
            red * 255.0 + (255 - red * 255.0) * amount,
            green * 255.0 + (255 - green * 255.0) * amount,
            blue * 255.0 + (255 - blue * 255.0) * amount,
        )

        /**
         * The dark branch's bevel strengths. **A deliberate divergence from theme22** (decided
         * 2026-11-29): the site lightens the highlight by 0.2, the lit face by 0.13 and keeps the
         * shadow at 0.67, which on a #2d2d2d face leaves raised and sunken edges barely visible on
         * a phone. The app widens both sides of the bevel; the light theme still matches the site.
         */
        const val DARK_HIGHLIGHT = 0.32
        const val DARK_FACE_LIT = 0.18
        const val DARK_SHADOW = 0.45

        /** The site's own luminance, on a 0–255 scale. */
        fun luminance(seed: Color): Double =
            seed.red * 255.0 * 0.299 + seed.green * 255.0 * 0.587 + seed.blue * 255.0 * 0.114

        /** WCAG contrast ratio, 1 to 21. */
        fun contrast(a: Color, b: Color): Float {
            val (low, high) = listOf(a.relativeLuminance(), b.relativeLuminance()).sorted()
            return (high + 0.05f) / (low + 0.05f)
        }

        /** Body text needs 4.5 to 1. */
        const val READABLE = 4.5f

        /** [preferred] where it can be read on every one of [grounds], else the most readable of the others. */
        private fun readable(preferred: Color, others: List<Color>, grounds: List<Color>): Color {
            fun worst(c: Color) = grounds.minOf { contrast(c, it) }
            return if (worst(preferred) >= READABLE) preferred else (listOf(preferred) + others).maxBy(::worst)
        }

        /** Black or white, whichever reads better on [ground]. */
        fun inkOn(ground: Color): Color = listOf(Color.White, Color.Black).maxBy { contrast(it, ground) }

        /** [ink] and [inkDim] are worked out from the seed when null, for colours no theme foresaw. */
        fun from(
            seed: Color,
            ink: Color?,
            titlebarStops: List<Color>,
            desktopStops: List<Color>,
            link: Color = LINK,
            inkDim: Color? = null,
            error: Color? = null,
            titlebarText: Color = Color.White,
            lcdText: Color = READOUT,
            lcdAccent: Color = AMBER,
            lcdPeak: Color = PEAK,
            glass: Color = GLASS,
            ledOn: Color = AMBER,
        ): Win98Palette {
            val dark = luminance(seed) < 100
            val text = ink ?: if (dark) Color.White else Color.Black
            // The dark branch: `--button-highlight` and `--window` come off the seed rather than being
            // white. A text colour picked by hand can need the other well, or vanish in this one.
            val wells = listOf(if (dark) seed.scaled(0.5) else Color.White, seed.scaled(0.5), Color.Black, Color.White)
            val sunken = wells.firstOrNull { contrast(text, it) >= READABLE } ?: wells.first()
            return Win98Palette(
                face = seed,
                faceLit = seed.lightened(if (dark) DARK_FACE_LIT else 0.13),
                highlight = if (dark) seed.lightened(DARK_HIGHLIGHT) else Color.White,
                shadow = seed.scaled(if (dark) DARK_SHADOW else 0.67),
                darkEdge = seed.scaled(0.05),
                borderMid = seed.scaled(0.93),
                ink = text,
                // Dimmer than the text, as far as it stays readable on the face.
                inkDim = inkDim ?: listOf(0.4f, 0.3f, 0.2f, 0.1f).map { lerp(text, seed, it) }
                    .firstOrNull { contrast(it, seed) >= READABLE } ?: text,
                link = readable(link, listOf(LINK, Color(0xFF000080), PALE_LINK, text), listOf(seed, sunken)),
                error = error ?: readable(ERROR, listOf(PALE_ERROR), listOf(seed, sunken)),
                sunken = sunken,
                titlebarStops = titlebarStops,
                titlebarText = titlebarText,
                desktopStops = desktopStops,
                isDark = luminance(sunken) < 100,
                // Under a dark seed `shadow` is darker than the face, so disabled text would vanish:
                // the invisible pagination arrows were exactly that.
                disabledInk = if (dark) seed.lightened(0.25) else seed.scaled(0.67),
                lcdText = lcdText,
                lcdAccent = lcdAccent,
                lcdPeak = lcdPeak,
                glass = glass,
                ledOn = ledOn,
                // Dark glass on the light face, or a lit LED next to it would not stand out.
                ledOff = if (dark) ledOn.copy(alpha = 0.12f) else ledOn.scaled(0.48),
                ledLike = Color(0xFF00FF00),
                ledDislike = Color(0xFFFF2020),
                ledPending = Color(0xFFFFC83D),
            )
        }

        val LINK = Color(0xFF0000CC)
        val PALE_LINK = Color(0xFFA6CAF0)
        private val ERROR = Color(0xFF7A0000)
        private val PALE_ERROR = Color(0xFFFF6B6B)

        // The display and LEDs of the site's theme23, behind every theme that does not bring its own.
        val READOUT = Color(0xFF74E6FF)
        val AMBER = Color(0xFFFFC94A)
        val PEAK = Color(0xFFFF4A3A)
        val GLASS = Color(0xFF050C14)

        /** What the app opens with, before the stored choice arrives. */
        // Lazy: AppTheme reads the colours above while it is being built.
        val Light by lazy { AppTheme.DEFAULT.palette() }
        val Dark by lazy { AppTheme.DARK.palette() }
    }
}

package com.music.violence.ui.violencestyle

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/**
 * Pure colour maths for the accent engine. Colours are packed ARGB ints (the same layout as
 * android.graphics.Color), so everything here runs in plain JVM unit tests.
 */
object AccentMath {

    /** How far apart two hues are round the wheel, in degrees. */
    fun hueDistance(a: Float, b: Float): Float {
        val d = abs(a - b) % 360f
        return if (d > 180f) 360f - d else d
    }

    /** [hue] moved toward [target] the short way round, by at most [limit] degrees. */
    fun leanHue(hue: Float, target: Float, limit: Float): Float {
        var d = (target - hue) % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return ((hue + d.coerceIn(-limit, limit)) % 360f + 360f) % 360f
    }

    /** The app's dark background (`colorScheme.background` is pure black while the style is on). */
    const val DARK_BACKGROUND: Int = 0xFF000000.toInt()

    /** The page colour of the light version: a very light, faintly cool gray. */
    const val LIGHT_BACKGROUND: Int = 0xFFF4F4F8.toInt()
    const val WHITE: Int = 0xFFFFFFFF.toInt()
    const val BLACK: Int = 0xFF000000.toInt()

    // Perceptual OKLCH clamp bounds for chromatic accents.
    const val MIN_OKLCH_CHROMA = 0.11f
    const val MAX_OKLCH_CHROMA = 0.23f
    const val MIN_OKLCH_LIGHTNESS = 0.58f
    const val MAX_OKLCH_LIGHTNESS = 0.78f

    // Legacy HSL bounds kept for reference; glow uses OKLCH depth in AccentTokens.from.
    const val MIN_SATURATION = 0.55f
    const val MAX_SATURATION = 0.90f
    const val MIN_LIGHTNESS = 0.45f
    const val MAX_LIGHTNESS = 0.65f

    /** Glow lightness is the accent's x0.8 (section 3). */
    const val GLOW_LIGHTNESS_FACTOR = 0.8f

    /** Below this HSL saturation a colour is treated as neutral (gray / white / black). */
    const val NEUTRAL_SATURATION = 0.08f

    /** HSL saturation explodes near white and black, so a small channel spread also counts as neutral. */
    const val NEUTRAL_CHROMA = 0.08f

    /** Minimum contrast for small text (WCAG AA). */
    const val SMALL_TEXT_CONTRAST = 4.5

    fun alpha(argb: Int) = (argb ushr 24) and 0xFF
    fun red(argb: Int) = (argb shr 16) and 0xFF
    fun green(argb: Int) = (argb shr 8) and 0xFF
    fun blue(argb: Int) = argb and 0xFF
    fun argb(a: Int, r: Int, g: Int, b: Int) =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    fun withAlpha(argb: Int, alpha: Float): Int =
        argb(((alpha.coerceIn(0f, 1f)) * 255f).roundToInt(), red(argb), green(argb), blue(argb))

    private fun channel(v: Int): Double {
        val c = v / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /** WCAG relative luminance, ignoring alpha. */
    fun relativeLuminance(argb: Int): Double =
        0.2126 * channel(red(argb)) + 0.7152 * channel(green(argb)) + 0.0722 * channel(blue(argb))

    /** WCAG contrast ratio, 1.0 to 21.0. */
    fun contrastRatio(a: Int, b: Int): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** Spread between the strongest and weakest channel, 0..1 (colour you can see). */
    fun chroma(argb: Int): Float =
        (max(red(argb), max(green(argb), blue(argb))) - min(red(argb), min(green(argb), blue(argb)))) / 255f

    /** Hue 0..360, saturation 0..1, lightness 0..1. */
    class Hsl(val h: Float, val s: Float, val l: Float)

    fun toHsl(argb: Int): Hsl {
        val r = red(argb) / 255f
        val g = green(argb) / 255f
        val b = blue(argb) / 255f
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val l = (mx + mn) / 2f
        val d = mx - mn
        if (d == 0f) return Hsl(0f, 0f, l)
        val s = d / (1f - abs(2f * l - 1f))
        val h = when (mx) {
            r -> 60f * (((g - b) / d) % 6f)
            g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }
        return Hsl(if (h < 0f) h + 360f else h, s.coerceIn(0f, 1f), l)
    }

    fun fromHsl(h: Float, s: Float, l: Float, alpha: Int = 255): Int {
        val hh = ((h % 360f) + 360f) % 360f
        val ss = s.coerceIn(0f, 1f)
        val ll = l.coerceIn(0f, 1f)
        val c = (1f - abs(2f * ll - 1f)) * ss
        val x = c * (1f - abs((hh / 60f) % 2f - 1f))
        val m = ll - c / 2f
        val (r1, g1, b1) = when {
            hh < 60f -> Triple(c, x, 0f)
            hh < 120f -> Triple(x, c, 0f)
            hh < 180f -> Triple(0f, c, x)
            hh < 240f -> Triple(0f, x, c)
            hh < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return argb(
            alpha,
            ((r1 + m) * 255f).roundToInt().coerceIn(0, 255),
            ((g1 + m) * 255f).roundToInt().coerceIn(0, 255),
            ((b1 + m) * 255f).roundToInt().coerceIn(0, 255),
        )
    }

    /** Perceptual OKLCH: L 0..1, chroma C 0..~0.37, hue h 0..360. */
    class Oklch(val l: Float, val c: Float, val h: Float)

    private fun srgbToLinear(v: Int): Double {
        val c = v / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun linearToSrgb(c: Double): Int {
        val v = if (c <= 0.0031308) 12.92 * c else 1.055 * c.coerceAtLeast(0.0).pow(1.0 / 2.4) - 0.055
        return (v * 255.0).roundToInt().coerceIn(0, 255)
    }

    private fun cbrtSigned(x: Double): Double = sign(x) * abs(x).pow(1.0 / 3.0)

    fun toOklch(argb: Int): Oklch {
        val r = srgbToLinear(red(argb))
        val g = srgbToLinear(green(argb))
        val b = srgbToLinear(blue(argb))
        val l = cbrtSigned(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrtSigned(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrtSigned(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        val bigL = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
        val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
        val bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
        val c = hypot(a, bb)
        val h = if (c < 1e-6) 0.0 else ((atan2(bb, a) * 180.0 / PI) % 360.0 + 360.0) % 360.0
        return Oklch(bigL.toFloat(), c.toFloat(), h.toFloat())
    }

    private fun oklchToLinearRgb(l: Double, c: Double, hDeg: Double): Triple<Double, Double, Double> {
        val rad = hDeg * PI / 180.0
        val a = c * cos(rad)
        val b = c * sin(rad)
        val l_ = l + 0.3963377774 * a + 0.2158037573 * b
        val m_ = l - 0.1055613458 * a - 0.0638541728 * b
        val s_ = l - 0.0894841775 * a - 1.2914855480 * b
        val ll = l_ * l_ * l_
        val mm = m_ * m_ * m_
        val ss = s_ * s_ * s_
        return Triple(
            +4.0767416621 * ll - 3.3077115913 * mm + 0.2309699292 * ss,
            -1.2684380046 * ll + 2.6097574011 * mm - 0.3413193965 * ss,
            -0.0041960863 * ll - 0.7034186147 * mm + 1.7076147010 * ss,
        )
    }

    private fun inSrgbGamut(r: Double, g: Double, b: Double): Boolean =
        r in -0.0005..1.0005 && g in -0.0005..1.0005 && b in -0.0005..1.0005

    /** Converts OKLCH to ARGB, preserving exact perceptual hue and lightness via chroma gamut-mapping. */
    fun fromOklch(l: Float, c: Float, h: Float, alpha: Int = 255): Int {
        val ll = l.toDouble().coerceIn(0.0, 1.0)
        if (ll <= 0.0001) return argb(alpha, 0, 0, 0)
        if (ll >= 0.9999) return argb(alpha, 255, 255, 255)
        val hh = ((h.toDouble() % 360.0) + 360.0) % 360.0
        val cc = c.toDouble().coerceAtLeast(0.0)
        var rgb = oklchToLinearRgb(ll, cc, hh)
        if (!inSrgbGamut(rgb.first, rgb.second, rgb.third)) {
            var lo = 0.0
            var hi = cc
            repeat(14) {
                val mid = (lo + hi) * 0.5
                val cand = oklchToLinearRgb(ll, mid, hh)
                if (inSrgbGamut(cand.first, cand.second, cand.third)) lo = mid else hi = mid
            }
            rgb = oklchToLinearRgb(ll, lo, hh)
        }
        return argb(
            alpha,
            linearToSrgb(rgb.first.coerceIn(0.0, 1.0)),
            linearToSrgb(rgb.second.coerceIn(0.0, 1.0)),
            linearToSrgb(rgb.third.coerceIn(0.0, 1.0)),
        )
    }

    /**
     * True when the colour has no usable hue (gray, white, black).
     *
     * Judged in OKLCH, where chroma is what the eye sees as colour. The old test (HSL saturation and
     * the spread of the channels) called a near-white pastel chromatic, because HSL saturation blows
     * up near white and black, and let a dim, murky tint through as an "accent".
     */
    fun isNeutral(argb: Int): Boolean = toOklch(argb).c < NEUTRAL_OKLCH_CHROMA

    /** Below this OKLCH chroma a colour reads as grey (or white, or black), whatever hue it is given. */
    const val NEUTRAL_OKLCH_CHROMA = 0.03f

    /** Below this OKLCH chroma artwork has no colour worth a glow. */
    const val DULL_OKLCH_CHROMA = 0.035f

    /**
     * How far apart two colours look, as the distance in OKLab (ΔE-OK). About 0.02 is the smallest
     * difference a person can see; 0.05 is plainly another colour.
     */
    fun deltaEOk(a: Int, b: Int): Float {
        val x = toOklch(a)
        val y = toOklch(b)
        val ax = x.c * cos(x.h * PI.toFloat() / 180f)
        val bx = x.c * sin(x.h * PI.toFloat() / 180f)
        val ay = y.c * cos(y.h * PI.toFloat() / 180f)
        val by = y.c * sin(y.h * PI.toFloat() / 180f)
        val dl = x.l - y.l
        return hypot(hypot(dl, ax - ay), bx - by)
    }

    /**
     * Clamps a chromatic colour in perceptual OKLCH (preserving exact hue while keeping lightness
     * luminous and chroma rich without neon oversaturation or muddy olive shift on yellows).
     * A neutral colour (the White preset) keeps its low saturation and is lifted to a light gray.
     */
    fun clampAccent(argb: Int): Int {
        if (isNeutral(argb)) {
            val hsl = toHsl(argb)
            return fromHsl(hsl.h, min(hsl.s, NEUTRAL_SATURATION), hsl.l.coerceIn(0.80f, 0.95f))
        }
        val ok = toOklch(argb)
        // Warm yellows/golds (~75..115°) naturally peak at higher lightness; lifting their floor
        // prevents them from turning muddy olive.
        val dWarm = hueDistance(ok.h, 95f) / 28f
        val warmBell = exp(-(dWarm * dWarm))
        val minL = MIN_OKLCH_LIGHTNESS + warmBell * 0.15f
        val maxL = MAX_OKLCH_LIGHTNESS + warmBell * 0.08f
        val targetL = ok.l.coerceIn(minL, maxL)
        // A muted colour is brought most of the way up to the floor, not all of it: pushing a
        // dusty teal cover to the same vivid cyan as a neon one made the accent a different colour
        // from the picture it was taken from. A colour already above the floor is only capped.
        val targetC = if (ok.c >= MIN_OKLCH_CHROMA) {
            ok.c.coerceAtMost(MAX_OKLCH_CHROMA)
        } else {
            ok.c + (MIN_OKLCH_CHROMA - ok.c) * MUTED_CHROMA_LIFT
        }
        return fromOklch(targetL, targetC, ok.h)
    }

    /**
     * Raises the perceptual OKLCH lightness of [argb] until it reaches [minContrast] against
     * [background], keeping perceptual hue intact. Used for small accent text.
     */
    fun liftToContrast(argb: Int, background: Int = DARK_BACKGROUND, minContrast: Double = SMALL_TEXT_CONTRAST): Int {
        if (contrastRatio(argb, background) >= minContrast) return argb or (0xFF shl 24)
        val ok = toOklch(argb)
        var l = ok.l
        while (l < 1f) {
            l = min(1f, l + 0.02f)
            val candidate = fromOklch(l, ok.c, ok.h)
            if (contrastRatio(candidate, background) >= minContrast) return candidate
        }
        return WHITE
    }

    /**
     * The mirror of [liftToContrast] for a light page: lowers the perceptual OKLCH lightness of
     * [argb] until it reaches [minContrast] against [background], keeping perceptual hue intact.
     */
    fun dropToContrast(argb: Int, background: Int = LIGHT_BACKGROUND, minContrast: Double = SMALL_TEXT_CONTRAST): Int {
        if (contrastRatio(argb, background) >= minContrast) return argb or (0xFF shl 24)
        val ok = toOklch(argb)
        var l = ok.l
        while (l > 0f) {
            l = max(0f, l - 0.02f)
            val candidate = fromOklch(l, ok.c, ok.h)
            if (contrastRatio(candidate, background) >= minContrast) return candidate
        }
        return 0xFF16131C.toInt()
    }

    /** Black or white text on [argb], whichever contrasts more. */
    fun onColor(argb: Int): Int =
        if (contrastRatio(WHITE, argb) >= contrastRatio(BLACK, argb)) WHITE else BLACK

    /**
     * Whether two colours are too alike to be worth re-fading the glow for: a difference below
     * [NEGLIGIBLE_DELTA_E] in OKLab. HSL distances (hue within 6 degrees, lightness within 4 percent)
     * said a 6 degree step was the same everywhere, but it is a far bigger jump at a vivid blue than
     * at a dusty brown, and a 4 percent lightness step is bigger in the dark than in the light.
     */
    fun isNegligibleChange(a: Int, b: Int): Boolean = deltaEOk(a, b) < NEGLIGIBLE_DELTA_E

    const val NEGLIGIBLE_DELTA_E = 0.025f

    /** How much of the way a muted colour is lifted to the chroma floor. */
    const val MUTED_CHROMA_LIFT = 0.65f

    /**
     * A colour is dull (no glow worth showing) when it has almost no chroma, or its saturation is
     * very low. Gray artwork must never produce a gray glow (STYLE_SPEC.md section 3).
     */
    fun isDull(argb: Int): Boolean {
        val ok = toOklch(argb)
        // No chroma to speak of; or so dark or so light that whatever hue it has cannot be seen.
        return ok.c < DULL_OKLCH_CHROMA || (ok.l < 0.14f && ok.c < 0.07f) || ok.l > 0.97f
    }

    /**
     * The colour picker's guard. Returns a usable accent derived from [argb], or null when the
     * colour cannot be made usable: black and dark grays have no glow, and a mid gray would read as
     * dirt. White and light grays are allowed and become the neutral accent.
     */
    fun makeUsable(argb: Int): Int? {
        val hsl = toHsl(argb)
        if (isNeutral(argb)) {
            return if (hsl.l >= 0.70f) clampAccent(argb) else null
        }
        // Almost-black or almost-white chromatic colours carry no hue worth keeping.
        if (hsl.l < 0.08f || hsl.l > 0.97f) return null
        return clampAccent(argb)
    }
}


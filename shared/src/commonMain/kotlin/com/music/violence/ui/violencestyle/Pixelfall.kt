package com.music.violence.ui.violencestyle

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Pixelfall (experimental): five-stop curved gradient ("Base"), diffused glow ("Glow"),
 * slanted falling curtains with stippled pixel dispersion and film grain ("Grain"), driven
 * dynamically by song artwork swatches or the Violence Style accent source.
 *
 * Pure cross-platform math with zero Android or Compose dependencies so the toning,
 * readability bounds, and software fallback renderer are unit-tested on the JVM.
 */

/** The five colour stops of Pixelfall, packed ARGB. [vivid] is the hero accent. */
data class PixelfallPalette(
    val highlight: Int,
    val soft: Int,
    val vivid: Int,
    val deepGlow: Int,
    val floor: Int,
)

/** Which screen composition is rendered. */
enum class PixelfallLayout {
    /** Dark pages: luminance-toned top aurora cascading through deepGlow into a dark grainy floor. */
    PAGE,

    /** Light pages: lifted pastel aurora over pale tinted paper, safe for dark ink. */
    PAGE_LIGHT,

    /** Full player: aurora crest framing the artwork, fading into a deep grainy floor under controls. */
    PLAYER,

    /** Full player with full-bleed hero artwork: aurora emerges seamlessly below the cover seam behind controls. */
    PLAYER_HERO,
}

/** Builds a five-stop [PixelfallPalette] from song artwork swatches or a single accent colour. */
object PixelfallPalettes {

    /** For black, white, and grey artwork: crisp silver-slate without invented hue. */
    val NEUTRAL = PixelfallPalette(
        highlight = 0xFFECEEF4.toInt(),
        soft = 0xFFC5CBD6.toInt(),
        vivid = 0xFF838C9E.toInt(),
        deepGlow = 0xFF39435E.toInt(),
        floor = 0xFF0C0E14.toInt(),
    )

    private const val DEFAULT_DEEP_TARGET_HUE = 255f
    private const val DEFAULT_DEEP_MAX_SHIFT = 72f
    private const val SECOND_HUE_DISTANCE = 25f
    private const val WARM_HIGHLIGHT_HUE = 285f
    private const val HIGHLIGHT_MAX_SHIFT = 28f

    /**
     * Derives the 5 stops from [vivid] and optional [others] swatches (dominant, edge, etc.).
     * When a secondary chromatic swatch sits at least [SECOND_HUE_DISTANCE] degrees away, it
     * supplies [deepGlow]'s hue; otherwise [deepGlow] leans toward rich indigo/violet.
     */
    fun from(vivid: Int, others: List<Int> = emptyList()): PixelfallPalette {
        if (AccentMath.isDull(vivid)) return NEUTRAL
        val v = AccentMath.toHsl(vivid)
        val second = others.firstOrNull {
            if (AccentMath.isDull(it)) return@firstOrNull false
            val hsl = AccentMath.toHsl(it)
            hsl.l in 0.08f..0.92f && AccentMath.hueDistance(hsl.h, v.h) >= SECOND_HUE_DISTANCE
        }
        val deepHue = second?.let { AccentMath.toHsl(it).h }
            ?: AccentMath.leanHue(v.h, DEFAULT_DEEP_TARGET_HUE, DEFAULT_DEEP_MAX_SHIFT)
        val highlightHue = AccentMath.leanHue(v.h, WARM_HIGHLIGHT_HUE, HIGHLIGHT_MAX_SHIFT)
        val softHue = AccentMath.leanHue(v.h, 350f, 12f)

        return PixelfallPalette(
            highlight = AccentMath.fromHsl(highlightHue, 0.78f, 0.92f),
            soft = AccentMath.fromHsl(softHue, 0.90f, 0.84f),
            vivid = AccentMath.fromHsl(v.h, v.s.coerceIn(0.68f, 0.95f), v.l.coerceIn(0.50f, 0.60f)),
            deepGlow = AccentMath.fromHsl(deepHue, 0.78f, 0.43f),
            floor = AccentMath.fromHsl(deepHue, 0.48f, 0.07f),
        )
    }

    /**
     * Generates all 5 stops directly from the cover's full extracted swatch list without pulling
     * hues toward preset targets. When a cover has 3+ distinct hues, those real hues populate
     * [highlight], [soft], [vivid], [deepGlow], and [floor]; monochromatic covers fan analogously
     * across their own hue family.
     */
    fun fromTrueArtwork(vivid: Int, others: List<Int> = emptyList()): PixelfallPalette {
        val all = (listOf(vivid) + others).filter { !AccentMath.isDull(it) }
        if (all.isEmpty()) return NEUTRAL

        val primary = all.first()
        val pHsl = AccentMath.toHsl(primary)

        val distinct = mutableListOf<Int>()
        for (c in all.drop(1)) {
            val h = AccentMath.toHsl(c)
            if (distinct.none { existing ->
                    val eh = AccentMath.toHsl(existing)
                    AccentMath.hueDistance(h.h, eh.h) < 18f && abs(h.l - eh.l) < 0.14f
                }
            ) {
                distinct += c
            }
        }

        val deepSwatch = distinct
            .filter { AccentMath.hueDistance(AccentMath.toHsl(it).h, pHsl.h) >= 22f }
            .minByOrNull { AccentMath.toHsl(it).l }
        val deepHsl = deepSwatch?.let { AccentMath.toHsl(it) }
        val deepHue = deepHsl?.h ?: ((pHsl.h - 22f + 360f) % 360f)
        val deepSat = deepHsl?.s ?: pHsl.s

        val remaining = distinct.filter { c ->
            c != deepSwatch && AccentMath.hueDistance(AccentMath.toHsl(c).h, pHsl.h) >= 18f
        }
        val softSwatch = remaining.firstOrNull()
        val softHsl = softSwatch?.let { AccentMath.toHsl(it) }
        val softHue = softHsl?.h ?: ((pHsl.h + 10f) % 360f)
        val softSat = softHsl?.s ?: pHsl.s

        val highlightSwatch = remaining.drop(1).maxByOrNull { AccentMath.toHsl(it).l }
            ?: distinct.filter { it != deepSwatch && it != softSwatch }.maxByOrNull { AccentMath.toHsl(it).l }
        val highlightHsl = highlightSwatch?.let { AccentMath.toHsl(it) }
        val highlightHue = highlightHsl?.h ?: ((softHue + 12f) % 360f)
        val highlightSat = highlightHsl?.s ?: (pHsl.s * 0.85f)

        return PixelfallPalette(
            highlight = AccentMath.fromHsl(highlightHue, highlightSat.coerceIn(0.45f, 0.85f), 0.91f),
            soft = AccentMath.fromHsl(softHue, softSat.coerceIn(0.55f, 0.92f), 0.82f),
            vivid = AccentMath.fromHsl(pHsl.h, pHsl.s.coerceIn(0.62f, 0.95f), pHsl.l.coerceIn(0.48f, 0.60f)),
            deepGlow = AccentMath.fromHsl(deepHue, deepSat.coerceIn(0.58f, 0.90f), 0.42f),
            floor = AccentMath.fromHsl(deepHue, deepSat.coerceIn(0.32f, 0.55f), 0.065f),
        )
    }

    /** Resolves the active palette from the Violence Style accent source. */
    fun resolve(
        source: StyleAccentSource,
        song: PixelfallPalette?,
        deviceAccent: Int?,
        custom: Int,
        trueColors: Boolean = false,
    ): PixelfallPalette {
        fun build(color: Int) = if (trueColors) fromTrueArtwork(color) else from(color)
        return when (source) {
            StyleAccentSource.FROM_SONG -> song ?: build(deviceAccent ?: custom)
            StyleAccentSource.FROM_DEVICE -> build(deviceAccent ?: StyleDefaults.CUSTOM_COLOR)
            StyleAccentSource.CUSTOM -> build(custom)
        }
    }
}

/** Toned 5-stop palette ready for a specific [PixelfallLayout] and text-contrast rules. */
data class TonedPixelfallPalette(
    val highlight: Int,
    val soft: Int,
    val vivid: Int,
    val deepGlow: Int,
    val floor: Int,
)

/** Luminance toning and ramp evaluation shared by the GPU shader, CPU fallback, and contrast tests. */
object PixelfallColors {

    // Dark page ceilings (WCAG >= 3.0:1 for white top headings, >= 7.0:1 in lower half).
    private const val PAGE_HIGHLIGHT_CEILING = 0.275f
    private const val PAGE_SOFT_CEILING = 0.215f
    private const val PAGE_VIVID_CEILING = 0.175f
    private const val PAGE_DEEP_CEILING = 0.120f
    private const val PAGE_FLOOR_CEILING = 0.016f

    // Player ceilings (brighter glow framed behind album art; deep floor behind bottom controls).
    private const val PLAYER_HIGHLIGHT_CEILING = 0.275f
    private const val PLAYER_SOFT_CEILING = 0.215f
    private const val PLAYER_VIVID_CEILING = 0.175f
    private const val PLAYER_DEEP_CEILING = 0.125f
    private const val PLAYER_FLOOR_CEILING = 0.015f

    // Light page floors for #16131C dark ink (WCAG >= 4.5:1 everywhere).
    private const val LIGHT_HIGHLIGHT_FLOOR = 0.78f
    private const val LIGHT_SOFT_FLOOR = 0.58f
    private const val LIGHT_VIVID_FLOOR = 0.40f
    private const val LIGHT_DEEP_FLOOR = 0.34f
    private const val LIGHT_FLOOR_FLOOR = 0.78f

    /** Visible calm breathing amplitude when playback is paused (~28% of playing surge). */
    const val PAUSED_ACTIVITY = 0.28f

    /** Clock rate multiplier when playback is paused (~4x calmer resting drift than playing). */
    const val PAUSED_SPEED_FACTOR = 0.24f

    private val PAGE_STOPS = floatArrayOf(0.00f, 0.14f, 0.26f, 0.39f, 0.56f)
    private val PLAYER_STOPS = floatArrayOf(0.00f, 0.11f, 0.22f, 0.33f, 0.46f)
    private val PLAYER_HERO_STOPS = floatArrayOf(0.36f, 0.46f, 0.56f, 0.68f, 0.84f)

    fun stops(layout: PixelfallLayout): FloatArray = when (layout) {
        PixelfallLayout.PAGE, PixelfallLayout.PAGE_LIGHT -> PAGE_STOPS
        PixelfallLayout.PLAYER -> PLAYER_STOPS
        PixelfallLayout.PLAYER_HERO -> PLAYER_HERO_STOPS
    }

    /** Tones [palette] for [layout] so text remains legible across every frame. */
    fun tone(palette: PixelfallPalette, layout: PixelfallLayout): TonedPixelfallPalette = when (layout) {
        PixelfallLayout.PAGE -> {
            val top = if (AccentMath.chroma(palette.highlight) < 0.10f) {
                mix(palette.highlight, palette.vivid, 0.45f)
            } else {
                palette.highlight
            }
            TonedPixelfallPalette(
                highlight = dimmed(top, top, PAGE_HIGHLIGHT_CEILING, pullStrength = 0.25f),
                soft = dimmed(palette.soft, palette.vivid, PAGE_SOFT_CEILING, pullStrength = 0.45f),
                vivid = dimmed(palette.vivid, palette.vivid, PAGE_VIVID_CEILING),
                deepGlow = dimmed(palette.deepGlow, palette.deepGlow, PAGE_DEEP_CEILING),
                floor = dimmed(palette.floor, palette.deepGlow, PAGE_FLOOR_CEILING),
            )
        }

        PixelfallLayout.PLAYER, PixelfallLayout.PLAYER_HERO -> {
            val top = if (AccentMath.chroma(palette.highlight) < 0.10f) {
                mix(palette.highlight, palette.vivid, 0.45f)
            } else {
                palette.highlight
            }
            TonedPixelfallPalette(
                highlight = dimmed(top, top, PLAYER_HIGHLIGHT_CEILING, pullStrength = 0.25f),
                soft = dimmed(palette.soft, palette.vivid, PLAYER_SOFT_CEILING, pullStrength = 0.45f),
                vivid = dimmed(palette.vivid, palette.vivid, PLAYER_VIVID_CEILING),
                deepGlow = dimmed(palette.deepGlow, palette.deepGlow, PLAYER_DEEP_CEILING),
                floor = dimmed(palette.floor, palette.deepGlow, PLAYER_FLOOR_CEILING),
            )
        }

        PixelfallLayout.PAGE_LIGHT -> TonedPixelfallPalette(
            highlight = lifted(mix(AccentMath.LIGHT_BACKGROUND, palette.highlight, 0.45f), LIGHT_HIGHLIGHT_FLOOR),
            soft = lifted(palette.soft, LIGHT_SOFT_FLOOR),
            vivid = lifted(palette.vivid, LIGHT_VIVID_FLOOR),
            deepGlow = lifted(palette.deepGlow, LIGHT_DEEP_FLOOR),
            floor = lifted(mix(AccentMath.LIGHT_BACKGROUND, palette.highlight, 0.24f), LIGHT_FLOOR_FLOOR),
        )
    }

    /**
     * Evaluates the smooth 5-stop curved gradient at normalised coordinates ([u], [v]) for [layout]
     * at animation time [seconds], without pixel noise (mirroring the `Glow` baseline for tests).
     */
    fun sampleGlowAt(
        u: Float,
        v: Float,
        toned: TonedPixelfallPalette,
        layout: PixelfallLayout,
        seconds: Double,
        motion: StyleMotion,
        intensity: StyleIntensity,
    ): Int {
        val pos = samplePosition(u, v, layout, seconds, motion, intensity, scatter = 0f)
        return sampleRamp(pos, toned, stops(layout))
    }

    internal fun samplePosition(
        u: Float,
        v: Float,
        layout: PixelfallLayout,
        seconds: Double,
        motion: StyleMotion,
        intensity: StyleIntensity,
        scatter: Float,
        vizActivity: Float = 1f,
    ): Float {
        val t = if (motion == StyleMotion.OFF) 0.0 else seconds * motionSpeed(motion)
        val act = if (motion == StyleMotion.OFF) 0f else vizActivity.coerceIn(0f, 1f)
        val bendPulse = if (motion == StyleMotion.OFF) 0f else 0.022f * act * sin(t * 1.45).toFloat()
        val bend = 0.062f + bendPulse
        val sway = if (motion == StyleMotion.OFF) 0f else 0.012f * act * sin(t * 0.72 + 1.1).toFloat()
        val xWave = 0.014f * sin(u * 4.5f + t.toFloat() * 0.35f)
        val arc = bend * (1f - (2f * u - 1f) * (2f * u - 1f))

        // Vertical visualizer curtains: column bands anchored across `s` that surge up and down.
        val s = u + v * STREAK_SLANT
        val b1 = vizBand(s * 5.2f, t.toFloat(), baseSpeed = 1.65f, seed = 11)
        val b2 = vizBand(s * 11.8f + 3.1f, t.toFloat(), baseSpeed = 2.35f, seed = 37)
        val b3 = vizBand(s * 23.0f + 7.9f, t.toFloat(), baseSpeed = 3.15f, seed = 73)
        val micro = ridge(valueNoise(s * 18.0f + 4.3f, v * 1.6f))
        val vizSurge = ((b1 - 0.45f) * 0.24f + (b2 - 0.45f) * 0.15f + (b3 - 0.45f) * 0.07f) * (0.45f + 0.55f * act) +
            (micro - 0.45f) * 0.06f

        val (winFadeStart, winFadeEnd) = when (layout) {
            PixelfallLayout.PLAYER_HERO -> 0.68f to 0.92f
            PixelfallLayout.PLAYER -> 0.36f to 0.52f
            PixelfallLayout.PAGE, PixelfallLayout.PAGE_LIGHT -> 0.56f to 0.84f
        }
        val winStart = when (layout) {
            PixelfallLayout.PLAYER_HERO -> 0.34f
            PixelfallLayout.PLAYER -> 0.03f
            PixelfallLayout.PAGE, PixelfallLayout.PAGE_LIGHT -> 0.05f
        }
        val winPeak = when (layout) {
            PixelfallLayout.PLAYER_HERO -> 0.48f
            PixelfallLayout.PLAYER -> 0.15f
            PixelfallLayout.PAGE, PixelfallLayout.PAGE_LIGHT -> 0.22f
        }
        val window = smooth(winStart, winPeak, v) * (1f - smooth(winFadeStart, winFadeEnd, v))
        val amp = intensityScale(intensity)
        return (v - arc - sway - xWave) - vizSurge * window * amp + scatter * window * amp
    }

    /**
     * Smoothly interpolated column wave where each column rises and falls vertically like an
     * equalizer bar at its own frequency and phase.
     */
    private fun vizBand(x: Float, t: Float, baseSpeed: Float, seed: Int): Float {
        val ix = floor(x).toInt()
        var fx = x - ix
        fx = fx * fx * (3f - 2f * fx)
        fun col(i: Int): Float {
            val freq = baseSpeed * (0.72f + 0.68f * hash(i, seed, 1))
            val phase = hash(i, seed, 2) * (2f * PI.toFloat())
            val wave = 0.5f + 0.5f * sin(t * freq + phase)
            return wave.pow(1.35f)
        }
        val a = col(ix)
        val b = col(ix + 1)
        return a + (b - a) * fx
    }

    fun motionSpeed(motion: StyleMotion): Double = when (motion) {
        StyleMotion.OFF -> 0.0
        StyleMotion.SUBTLE -> 0.85
        StyleMotion.NORMAL -> 1.65
    }

    fun intensityScale(intensity: StyleIntensity): Float = when (intensity) {
        StyleIntensity.LOW -> 0.72f
        StyleIntensity.MEDIUM -> 1.00f
        StyleIntensity.HIGH -> 1.25f
    }

    private fun sampleRamp(pos: Float, toned: TonedPixelfallPalette, stops: FloatArray): Int {
        val c0 = toned.highlight
        val c1 = toned.soft
        val c2 = toned.vivid
        val c3 = toned.deepGlow
        val c4 = toned.floor
        return when {
            pos <= stops[0] -> c0
            pos <= stops[1] -> mix(c0, c1, smooth(stops[0], stops[1], pos))
            pos <= stops[2] -> mix(c1, c2, smooth(stops[1], stops[2], pos))
            pos <= stops[3] -> mix(c2, c3, smooth(stops[2], stops[3], pos))
            pos <= stops[4] -> mix(c3, c4, smooth(stops[3], stops[4], pos))
            else -> c4
        }
    }

    // ---- toning & colour helpers ----------------------------------------------------------------

    private fun dimmed(colour: Int, vivid: Int, ceiling: Float, pullStrength: Float = 0.70f): Int {
        val need = (ceiling / max(AccentMath.relativeLuminance(colour).toFloat(), 1e-6f)).coerceIn(0f, 1f)
        val pulled = mix(colour, vivid, (1f - need) * pullStrength)
        val lum = AccentMath.relativeLuminance(pulled).toFloat()
        val knee = ceiling * 0.62f
        if (lum <= knee) return pulled or (0xFF shl 24)
        val target = knee + (ceiling - knee) * (1f - exp(-(lum - knee) / (ceiling - knee)))
        val k = target / lum
        var r = linear(AccentMath.red(pulled)) * k
        var g = linear(AccentMath.green(pulled)) * k
        var b = linear(AccentMath.blue(pulled)) * k
        val grey = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val boost = 1f + 0.30f * (1f - k).coerceIn(0f, 1f)
        r = (grey + (r - grey) * boost).coerceIn(0f, 1f)
        g = (grey + (g - grey) * boost).coerceIn(0f, 1f)
        b = (grey + (b - grey) * boost).coerceIn(0f, 1f)
        val after = 0.2126f * r + 0.7152f * g + 0.0722f * b
        if (after > ceiling) {
            val s = ceiling / after
            r *= s; g *= s; b *= s
        }
        return AccentMath.argb(255, encode(r, 0.25f), encode(g, 0.25f), encode(b, 0.25f))
    }

    private fun lifted(colour: Int, floor: Float): Int {
        val lum = AccentMath.relativeLuminance(colour).toFloat()
        if (lum >= floor) return colour or (0xFF shl 24)
        val t = (floor - lum) / (1f - lum)
        fun up(channel: Int): Int {
            val c = linear(channel)
            return encode(c + (1f - c) * t, 0.75f)
        }
        return AccentMath.argb(255, up(AccentMath.red(colour)), up(AccentMath.green(colour)), up(AccentMath.blue(colour)))
    }

    private fun linear(channel: Int): Float {
        val c = channel / 255.0
        return (if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)).toFloat()
    }

    private fun encode(linear: Float, rounding: Float): Int {
        val c = linear.toDouble().coerceIn(0.0, 1.0)
        val e = if (c <= 0.0031308) c * 12.92 else 1.055 * c.pow(1 / 2.4) - 0.055
        return (e * 255.0 + rounding).toInt().coerceIn(0, 255)
    }

    internal fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x + (y - x) * t + 0.5f).toInt().coerceIn(0, 255)
        return AccentMath.argb(
            255,
            ch(AccentMath.red(a), AccentMath.red(b)),
            ch(AccentMath.green(a), AccentMath.green(b)),
            ch(AccentMath.blue(a), AccentMath.blue(b)),
        )
    }

    internal fun smooth(from: Float, to: Float, x: Float): Float {
        val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun ridge(n: Float): Float = 1f - abs(2f * n - 1f)

    internal fun hash(x: Int, y: Int, seed: Int = 0): Float {
        var n = x * 374761393 + y * 668265263 + seed * 1442695041
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0xFFFF) / 65535f
    }

    private fun valueNoise(x: Float, y: Float): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        var fx = x - ix
        var fy = y - iy
        fx = fx * fx * (3f - 2f * fx)
        fy = fy * fy * (3f - 2f * fy)
        val a = hash(ix, iy)
        val b = hash(ix + 1, iy)
        val c = hash(ix, iy + 1)
        val d = hash(ix + 1, iy + 1)
        return (a + (b - a) * fx) * (1f - fy) + (c + (d - c) * fx) * fy
    }

    private const val STREAK_SLANT = 0.36f
}

/**
 * Software fallback renderer (used on Android API 26–32, Desktop JVM, and unit tests).
 * Renders crisp frames including slanted curtains, stippled pixel dispersion, and monochrome grain.
 */
object PixelfallRenderer {

    /** Balanced pose shown when motion is Off. */
    const val STILL_SECONDS = 1.6

    fun gridSize(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 0 to 0
        val aspect = height.toFloat() / width
        return if (aspect >= 1f) {
            180 to (180 * aspect).roundToInt().coerceIn(180, 420)
        } else {
            280 to (280 * aspect).roundToInt().coerceIn(140, 280)
        }
    }

    fun render(
        palette: PixelfallPalette,
        layout: PixelfallLayout,
        width: Int,
        height: Int,
        seconds: Double,
        motion: StyleMotion,
        intensity: StyleIntensity,
        out: IntArray = IntArray(width * height),
    ): IntArray {
        require(out.size >= width * height)
        val toned = PixelfallColors.tone(palette, layout)
        val stops = PixelfallColors.stops(layout)
        val effectiveTime = if (motion == StyleMotion.OFF) STILL_SECONDS else seconds
        for (y in 0 until height) {
            val v = (y + 0.5f) / height
            for (x in 0 until width) {
                val u = (x + 0.5f) / width
                val scatter = (PixelfallColors.hash(x, y, 1) + PixelfallColors.hash(x, y, 2) - 1f) * 0.068f
                val pos = PixelfallColors.samplePosition(u, v, layout, effectiveTime, motion, intensity, scatter)
                val baseRgb = when {
                    pos <= stops[0] -> toned.highlight
                    pos <= stops[1] -> PixelfallColors.mix(toned.highlight, toned.soft, PixelfallColors.smooth(stops[0], stops[1], pos))
                    pos <= stops[2] -> PixelfallColors.mix(toned.soft, toned.vivid, PixelfallColors.smooth(stops[1], stops[2], pos))
                    pos <= stops[3] -> PixelfallColors.mix(toned.vivid, toned.deepGlow, PixelfallColors.smooth(stops[2], stops[3], pos))
                    pos <= stops[4] -> PixelfallColors.mix(toned.deepGlow, toned.floor, PixelfallColors.smooth(stops[3], stops[4], pos))
                    else -> toned.floor
                }
                val grainScale = if (layout == PixelfallLayout.PLAYER) 4.5f else 7f
                val grain = (PixelfallColors.hash(x, y, 3) + PixelfallColors.hash(x, y, 4) - 1f) * grainScale
                val r = (AccentMath.red(baseRgb) + grain).roundToInt().coerceIn(0, 255)
                val g = (AccentMath.green(baseRgb) + grain).roundToInt().coerceIn(0, 255)
                val b = (AccentMath.blue(baseRgb) + grain).roundToInt().coerceIn(0, 255)
                out[y * width + x] = AccentMath.argb(255, r, g, b)
            }
        }
        return out
    }
}

package com.music.violence.ui.effects

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Flags for the React Bits inspired UI effects, persisted as a single bitmask integer
 * so storage and IPC stay minimal.
 */
@Immutable
data class UiEffectsConfig(
    val pixelCard: Boolean = false,
    val pixelTransition: Boolean = false,
    val dither: Boolean = false,
    val spotlightCard: Boolean = false,
    val blurText: Boolean = false,
    val splitText: Boolean = false,
    val shinyText: Boolean = false,
    val decryptedText: Boolean = false,
    val animatedList: Boolean = false,
    val numberTicker: Boolean = false,
    val pixelBlast: Boolean = false,
) {
    fun toMask(): Int {
        var mask = 0
        if (pixelCard) mask = mask or BIT_PIXEL_CARD
        if (pixelTransition) mask = mask or BIT_PIXEL_TRANSITION
        if (dither) mask = mask or BIT_DITHER
        if (spotlightCard) mask = mask or BIT_SPOTLIGHT_CARD
        if (blurText) mask = mask or BIT_BLUR_TEXT
        if (splitText) mask = mask or BIT_SPLIT_TEXT
        if (shinyText) mask = mask or BIT_SHINY_TEXT
        if (decryptedText) mask = mask or BIT_DECRYPTED_TEXT
        if (animatedList) mask = mask or BIT_ANIMATED_LIST
        if (numberTicker) mask = mask or BIT_NUMBER_TICKER
        if (pixelBlast) mask = mask or BIT_PIXEL_BLAST
        return mask
    }

    val enabledCount: Int
        get() = Integer.bitCount(toMask())

    companion object {
        const val BIT_PIXEL_CARD = 1 shl 0
        const val BIT_PIXEL_TRANSITION = 1 shl 1
        const val BIT_DITHER = 1 shl 2
        // Bit 3 (Noise) and bit 12 (Gooey Nav) were retired: their positions stay empty so a saved
        // mask means what it always did, and [RETIRED_MASK] clears them from one that still has them.
        const val BIT_SPOTLIGHT_CARD = 1 shl 4
        const val BIT_BLUR_TEXT = 1 shl 5
        const val BIT_SPLIT_TEXT = 1 shl 6
        const val BIT_SHINY_TEXT = 1 shl 7
        const val BIT_DECRYPTED_TEXT = 1 shl 8
        const val BIT_ANIMATED_LIST = 1 shl 9
        const val BIT_NUMBER_TICKER = 1 shl 10
        const val BIT_PIXEL_BLAST = 1 shl 11
        const val RETIRED_MASK = (1 shl 3) or (1 shl 12)
        const val TOTAL_COUNT = 11
        const val ALL_ON_MASK = ((1 shl 13) - 1) and RETIRED_MASK.inv()
        const val DEFAULT_MASK = ALL_ON_MASK

        val ALL_OFF = UiEffectsConfig()
        val DEFAULT = fromMask(DEFAULT_MASK)

        /** A stored mask with the retired effects' bits cleared. */
        fun sanitized(mask: Int): Int = mask and ALL_ON_MASK

        fun fromMask(mask: Int): UiEffectsConfig = UiEffectsConfig(
            pixelCard = (mask and BIT_PIXEL_CARD) != 0,
            pixelTransition = (mask and BIT_PIXEL_TRANSITION) != 0,
            dither = (mask and BIT_DITHER) != 0,
            spotlightCard = (mask and BIT_SPOTLIGHT_CARD) != 0,
            blurText = (mask and BIT_BLUR_TEXT) != 0,
            splitText = (mask and BIT_SPLIT_TEXT) != 0,
            shinyText = (mask and BIT_SHINY_TEXT) != 0,
            decryptedText = (mask and BIT_DECRYPTED_TEXT) != 0,
            animatedList = (mask and BIT_ANIMATED_LIST) != 0,
            numberTicker = (mask and BIT_NUMBER_TICKER) != 0,
            pixelBlast = (mask and BIT_PIXEL_BLAST) != 0,
        )
    }
}

/** Provided at the app root; defaults to all off on hosts that do not wire settings. */
val LocalUiEffects = compositionLocalOf { UiEffectsConfig.ALL_OFF }

/** Pure helpers kept top-level for JVM unit tests and effect modules. */
object ReactBitsMath {
    private const val SCRAMBLE_GLYPHS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789#$%&*+"

    /** Deterministic 0..1 hash for a 2D integer cell and seed. */
    fun cellHash(x: Int, y: Int, seed: Int = 0): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) ushr 8).toFloat() / 16777216f
    }

    /** 4x4 ordered Bayer threshold in [0, 1). */
    fun bayer4(x: Int, y: Int): Float = BAYER_4X4[((y and 3) shl 2) or (x and 3)] / 16f

    /** Scrambles unrevealed trailing characters while preserving spaces and punctuation. */
    fun scrambleStep(target: String, revealedCount: Int, tick: Int): String {
        if (revealedCount >= target.length) return target
        val out = StringBuilder(target.length)
        for (i in target.indices) {
            val ch = target[i]
            if (i < revealedCount || !ch.isLetterOrDigit()) {
                out.append(ch)
            } else {
                val idx = ((i * 31 + tick * 17 + ch.code) and 0x7FFFFFFF) % SCRAMBLE_GLYPHS.length
                out.append(SCRAMBLE_GLYPHS[idx])
            }
        }
        return out.toString()
    }

    /**
     * Scales every integer token (including comma-grouped ones like "1,240") in [text] by
     * [fraction] in [0, 1], keeping non-numeric prefixes/suffixes untouched for Magic UI Number Ticker.
     */
    fun interpolateNumbers(text: String, fraction: Float): String {
        val f = fraction.coerceIn(0f, 1f)
        if (f >= 0.999f) return text
        var found = false
        val result = NUMBER_TOKEN.replace(text) { match ->
            val raw = match.value
            val grouped = raw.contains(',')
            val digits = raw.replace(",", "")
            val target = digits.toLongOrNull() ?: return@replace raw
            found = true
            val current = (target * f).roundToLong().coerceIn(0L, target)
            if (grouped) NumberFormat.getIntegerInstance(Locale.US).format(current) else current.toString()
        }
        return if (found) result else text
    }

    /** Deterministic Fisher-Yates permutation of 0 until [count] for crisp pixel-tile reveals. */
    fun shuffledIndices(count: Int, seed: Int): IntArray {
        val out = IntArray(count) { it }
        var state = seed * 747796405 + 289133645
        for (i in count - 1 downTo 1) {
            state = state * 1664525 + 1013904223
            val j = ((state ushr 1) % (i + 1))
            val tmp = out[i]
            out[i] = out[j]
            out[j] = tmp
        }
        return out
    }

    private val NUMBER_TOKEN = Regex("""\d{1,3}(?:,\d{3})+|\d+""")

    private val BAYER_4X4 = intArrayOf(
        0, 8, 2, 10,
        12, 4, 14, 6,
        3, 11, 1, 9,
        15, 7, 13, 5,
    )
}

// ── 1. Pixel Card ────────────────────────────────────────────────────────────

/**
 * React Bits Pixel Card: bursts a twinkling grid of accent pixels outward from the touch point
 * on press/drag without consuming pointer events so card clicks and scrolls remain untouched.
 */
fun Modifier.pixelCard(
    enabled: Boolean,
    accent: Color = Color.White,
): Modifier = if (!enabled) this else composed {
    var touch by remember { mutableStateOf<Offset?>(null) }
    var active by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val intensity by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = if (active) 260 else 420, easing = FastOutSlowInEasing),
        label = "pixelCardIntensity",
    )

    LaunchedEffect(active) {
        while (active) {
            delay(65L)
            tick++
        }
    }

    this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val down = event.changes.firstOrNull { it.pressed }
                    if (down != null) {
                        touch = down.position
                        active = true
                    } else {
                        active = false
                    }
                }
            }
        }
        .drawWithContent {
            drawContent()
            val strength = intensity
            if (strength <= 0.01f) return@drawWithContent
            val origin = touch ?: Offset(size.width * 0.5f, size.height * 0.5f)
            val cell = 6.dp.toPx().coerceAtLeast(4f)
            val gap = 1.5.dp.toPx()
            val maxR = hypot(size.width, size.height) * 0.65f * strength
            val cols = ceil(size.width / cell).toInt().coerceAtMost(48)
            val rows = ceil(size.height / cell).toInt().coerceAtMost(64)
            val cellW = size.width / cols
            val cellH = size.height / rows
            val drawSize = Size((cellW - gap).coerceAtLeast(1f), (cellH - gap).coerceAtLeast(1f))
            for (r in 0 until rows) {
                val cy = (r + 0.5f) * cellH
                for (c in 0 until cols) {
                    val cx = (c + 0.5f) * cellW
                    val dist = hypot(cx - origin.x, cy - origin.y)
                    if (dist > maxR) continue
                    val h = ReactBitsMath.cellHash(c, r, tick)
                    if (h < 0.66f) continue
                    val falloff = (1f - dist / maxR.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val alpha = (0.14f + 0.36f * (h - 0.66f) / 0.34f) * falloff * strength
                    drawRect(
                        color = if (h > 0.88f) Color.White.copy(alpha = alpha) else accent.copy(alpha = alpha),
                        topLeft = Offset(c * cellW, r * cellH),
                        size = drawSize,
                    )
                }
            }
        }
}

// ── 2. Pixel Transition ──────────────────────────────────────────────────────

/**
 * React Bits Pixel Transition: crisp 8x8 shuffled binary pixel-tile curtain on [transitionKey]
 * changes. Covers in 180 ms, holds briefly until [ready] (capped at 420 ms) so the incoming
 * artwork is actually loaded, then reveals in a fresh shuffled order over 240 ms.
 *
 * Reads animation state strictly inside the Canvas draw pass (zero recompositions per frame).
 */
@Composable
fun PixelTransitionOverlay(
    transitionKey: Any?,
    enabled: Boolean,
    ready: Boolean = true,
    color: Color = Color(0xFF141418),
    gridSize: Int = 8,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    val total = gridSize * gridSize
    var lastKey by remember { mutableStateOf(transitionKey) }
    var running by remember { mutableStateOf(false) }
    var phase by remember { mutableIntStateOf(0) } // 0 = covering, 1 = revealing
    var inOrder by remember { mutableStateOf(IntArray(0)) }
    var outOrder by remember { mutableStateOf(IntArray(0)) }
    var seed by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(0f) }
    val currentReady = rememberUpdatedState(ready)

    LaunchedEffect(transitionKey) {
        if (transitionKey == null || transitionKey == lastKey) return@LaunchedEffect
        lastKey = transitionKey
        val s = ++seed
        inOrder = ReactBitsMath.shuffledIndices(total, s * 31 + 7)
        outOrder = ReactBitsMath.shuffledIndices(total, s * 97 + 13)
        phase = 0
        running = true
        try {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis = 180, easing = LinearEasing))
            // Wait briefly for the new cover bitmap so reveal never uncovers the previous art.
            if (!currentReady.value) {
                withTimeoutOrNull(420L) {
                    snapshotFlow { currentReady.value }.first { it }
                }
            }
            phase = 1
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis = 240, easing = LinearEasing))
        } finally {
            running = false
            progress.snapTo(0f)
        }
    }

    if (!running) return

    Canvas(modifier.fillMaxSize().graphicsLayer { }) {
        val p = progress.value
        val order = if (phase == 0) inOrder else outOrder
        if (order.size < total) return@Canvas
        val cellW = size.width / gridSize
        val cellH = size.height / gridSize
        val tileSize = Size(cellW + 0.75f, cellH + 0.75f)
        val cutoff = (p * total).toInt().coerceIn(0, total)
        if (phase == 0) {
            for (k in 0 until cutoff) {
                val idx = order[k]
                drawRect(
                    color = color,
                    topLeft = Offset((idx % gridSize) * cellW, (idx / gridSize) * cellH),
                    size = tileSize,
                )
            }
        } else {
            for (k in cutoff until total) {
                val idx = order[k]
                drawRect(
                    color = color,
                    topLeft = Offset((idx % gridSize) * cellW, (idx / gridSize) * cellH),
                    size = tileSize,
                )
            }
        }
    }
}

// ── 3. Dither Background ─────────────────────────────────────────────────────

/**
 * React Bits Dither: animated 4x4 ordered Bayer-matrix wave field tinted by [accent].
 * Throttled to ~18 fps and pauses automatically when [active] is false.
 */
@Composable
fun DitherBackgroundLayer(
    enabled: Boolean,
    accent: Color,
    active: Boolean = true,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos == 0L || now - lastNanos >= 55_000_000L) {
                    lastNanos = now
                    phase = (phase + 0.045f) % 628.3185f
                }
            }
        }
    }

    Canvas(modifier.fillMaxSize().graphicsLayer { }) {
        val cell = 7.dp.toPx().coerceAtLeast(5f)
        val cols = ceil(size.width / cell).toInt().coerceAtMost(72)
        val rows = ceil(size.height / cell).toInt().coerceAtMost(128)
        val cellW = size.width / cols
        val cellH = size.height / rows
        val dotSize = Size(cellW * 0.84f, cellH * 0.84f)
        val t = phase
        for (y in 0 until rows) {
            val ny = y.toFloat() / rows
            // Keep the dither waves strongest across the upper-mid canvas so content stays clean.
            val verticalFade = (1f - ny * 0.85f).coerceIn(0f, 1f)
            if (verticalFade <= 0.05f) continue
            for (x in 0 until cols) {
                val nx = x.toFloat() / cols
                val wave = 0.5f + 0.28f * sin(nx * 6.2f + t + sin(ny * 4.5f - t * 0.7f)) +
                    0.22f * sin((nx - ny) * 8.0f - t * 1.15f)
                val level = wave * verticalFade
                if (level > ReactBitsMath.bayer4(x, y)) {
                    drawRect(
                        color = accent.copy(alpha = 0.16f * verticalFade),
                        topLeft = Offset(x * cellW, y * cellH),
                        size = dotSize,
                    )
                }
            }
        }
    }
}

// ── 5. Spotlight Card ────────────────────────────────────────────────────────

/**
 * React Bits Spotlight Card: draws a soft radial spotlight following touch position over the card
 * without blocking clicks, long-presses, or horizontal shelf scrolling.
 */
fun Modifier.spotlightCard(
    enabled: Boolean,
    spotlightColor: Color = Color.White.copy(alpha = 0.24f),
): Modifier = if (!enabled) this else composed {
    var pointer by remember { mutableStateOf<Offset?>(null) }
    var active by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = if (active) 160 else 320),
        label = "spotlightAlpha",
    )

    this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val down = event.changes.firstOrNull { it.pressed }
                    if (down != null) {
                        pointer = down.position
                        active = true
                    } else {
                        active = false
                    }
                }
            }
        }
        .drawWithContent {
            drawContent()
            val a = alpha
            val pos = pointer
            if (a > 0.01f && pos != null) {
                val radius = maxOf(size.width, size.height) * 0.72f
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            spotlightColor.copy(alpha = spotlightColor.alpha * a),
                            Color.Transparent,
                        ),
                        center = pos,
                        radius = radius.coerceAtLeast(1f),
                    ),
                )
            }
        }
}

// ── 6. Blur Text ─────────────────────────────────────────────────────────────

/**
 * React Bits Blur Text: reveals words from soft blur + vertical drift into crisp focus.
 * Falls back cleanly to a plain [Text] when [enabled] is false.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlurText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    enabled: Boolean = true,
) {
    if (!enabled) {
        Text(text = text, style = style, color = color, maxLines = maxLines, overflow = overflow, modifier = modifier)
        return
    }
    val words = remember(text) { text.split(' ').filter { it.isNotEmpty() } }
    if (words.size in 2..6 && maxLines > 1) {
        // Use native space characters with Arrangement.Start so inter-word spacing matches Text exactly.
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.Start,
        ) {
            words.forEachIndexed { idx, word ->
                val progress = remember(text, idx) { Animatable(0f) }
                LaunchedEffect(text, idx) {
                    delay(idx * 55L)
                    progress.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
                }
                val p = progress.value
                val blurDp = ((1f - p) * 8f).dp
                Text(
                    text = if (idx < words.lastIndex) "$word " else word,
                    style = style,
                    color = color,
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = p
                            translationY = (1f - p) * 14f
                        }
                        .then(if (blurDp > 0.2.dp) Modifier.blur(blurDp) else Modifier),
                )
            }
        }
    } else {
        val progress = remember(text) { Animatable(0f) }
        LaunchedEffect(text) {
            progress.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
        val p = progress.value
        val blurDp = ((1f - p) * 8f).dp
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier
                .graphicsLayer {
                    alpha = p
                    translationY = (1f - p) * 12f
                }
                .then(if (blurDp > 0.2.dp) Modifier.blur(blurDp) else Modifier),
        )
    }
}

// ── 7. Split Text ────────────────────────────────────────────────────────────

/**
 * React Bits Split Text: staggers each character upward with spring physics on entrance.
 */
@Composable
fun SplitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Clip,
    enabled: Boolean = true,
) {
    if (!enabled || text.length > 24) {
        Text(text = text, style = style, color = color, maxLines = maxLines, overflow = overflow, modifier = modifier)
        return
    }
    // Single-character Texts drop trailing letterSpacing; preserve it explicitly via Row spacing.
    val density = LocalDensity.current
    val charSpacing = remember(style.letterSpacing, style.fontSize, density) {
        val ls = style.letterSpacing
        when {
            ls.isEm && style.fontSize.isSp -> with(density) { (style.fontSize.value * ls.value).sp.toDp() }
            ls.isSp -> with(density) { ls.toDp() }
            else -> 0.dp
        }
    }
    val charStyle = remember(style) { style.copy(letterSpacing = TextUnit.Unspecified) }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(charSpacing),
    ) {
        text.forEachIndexed { index, ch ->
            val progress = remember(text, index) { Animatable(0f) }
            LaunchedEffect(text, index) {
                delay(index * 36L)
                progress.animateTo(
                    1f,
                    spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
                )
            }
            val p = progress.value
            Text(
                text = ch.toString(),
                style = charStyle,
                color = color,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    alpha = p.coerceIn(0f, 1f)
                    translationY = (1f - p) * 20f
                    val s = 0.85f + 0.15f * p
                    scaleX = s
                    scaleY = s
                },
            )
        }
    }
}

// ── 8. Shiny Text ────────────────────────────────────────────────────────────

/**
 * React Bits Shiny Text: returns a [TextStyle] whose brush sweeps a metallic highlight band across
 * the text. Works seamlessly inside both [Text] and scrolling [MarqueeText].
 */
@Composable
fun rememberShinyTextStyle(
    baseStyle: TextStyle,
    baseColor: Color,
    shineColor: Color = Color.White,
    enabled: Boolean = true,
): TextStyle {
    if (!enabled) return baseStyle
    val transition = rememberInfiniteTransition(label = "shinyText")
    val shift by transition.animateFloat(
        initialValue = -200f,
        targetValue = 720f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shinyShift",
    )
    val dim = baseColor.copy(alpha = (baseColor.alpha * 0.78f).coerceAtLeast(0.55f))
    val brush = Brush.linearGradient(
        colors = listOf(dim, dim, shineColor, dim, dim),
        start = Offset(shift, 0f),
        end = Offset(shift + 170f, 52f),
    )
    return baseStyle.copy(brush = brush)
}

/**
 * React Bits Shiny Text overlay modifier: sweeps a diagonal metallic highlight across drawn text
 * pixels in the draw phase via [BlendMode.SrcAtop], avoiding per-frame recomposition or text
 * re-measurement (safe to stack on [MarqueeText]).
 */
fun Modifier.shinyTextOverlay(
    enabled: Boolean,
    shineColor: Color = Color.White,
): Modifier = if (!enabled) this else composed {
    val transition = rememberInfiniteTransition(label = "shinyOverlay")
    val progress = transition.animateFloat(
        initialValue = -0.45f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shinyOverlayPhase",
    )
    this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val p = progress.value
            val cx = size.width * p
            val band = (size.width * 0.24f).coerceAtLeast(48f)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        shineColor.copy(alpha = 0.62f),
                        Color.Transparent,
                    ),
                    start = Offset(cx - band, 0f),
                    end = Offset(cx + band, size.height),
                ),
                blendMode = BlendMode.SrcAtop,
            )
        }
}

@Composable
fun ShinyText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.White,
    shineColor: Color = Color.White,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    enabled: Boolean = true,
) {
    val styled = rememberShinyTextStyle(style, color, shineColor, enabled)
    Text(
        text = text,
        style = styled,
        color = if (enabled) Color.Unspecified else color,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier,
    )
}

// ── 9. Decrypted Text ────────────────────────────────────────────────────────

/**
 * React Bits Decrypted Text: scrambles characters through cipher glyphs and locks them in
 * left-to-right whenever [text] changes.
 */
@Composable
fun DecryptedText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    enabled: Boolean = true,
) {
    if (!enabled) {
        Text(text = text, style = style, color = color, maxLines = maxLines, overflow = overflow, modifier = modifier)
        return
    }
    var shown by remember(text) { mutableStateOf(text) }
    LaunchedEffect(text) {
        if (text.isEmpty()) {
            shown = text
            return@LaunchedEffect
        }
        val steps = text.length.coerceIn(6, 18)
        for (step in 0..steps) {
            val revealed = (text.length * step) / steps
            shown = ReactBitsMath.scrambleStep(text, revealed, step)
            if (step < steps) delay(24L)
        }
        shown = text
    }
    Text(
        text = shown,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier,
    )
}

// ── 10. Animated List ────────────────────────────────────────────────────────

/**
 * React Bits Animated List item modifier: smooth scale + slide + fade reveal on mount using
 * graphicsLayer only (zero relayouts).
 */
fun Modifier.animatedListItem(enabled: Boolean): Modifier = if (!enabled) this else composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
    }
    graphicsLayer {
        val p = progress.value
        alpha = p
        val s = 0.965f + 0.035f * p
        scaleX = s
        scaleY = s
        translationY = (1f - p) * 14f
    }
}

// ── 11. Magic UI Number Ticker ───────────────────────────────────────────────

/**
 * Magic UI Number Ticker: smoothly rolls numeric values inside [text] up from 0 on mount or change,
 * preserving commas and non-numeric prefixes/suffixes (e.g. "1,240", "#3", "2h 15m").
 */
@Composable
fun rememberNumberTickerText(
    text: String,
    enabled: Boolean = LocalUiEffects.current.numberTicker,
    durationMillis: Int = 780,
): String {
    if (!enabled) return text
    val progress = remember(text) { Animatable(0f) }
    LaunchedEffect(text) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = durationMillis, easing = FastOutSlowInEasing))
    }
    return ReactBitsMath.interpolateNumbers(text, progress.value)
}

// ── 12. React Bits Pixel Blast (NFC Feedback) ────────────────────────────────

/**
 * React Bits Pixel Blast: radial burst of glowing pixel squares and expanding shockwave ring,
 * triggered whenever [triggerKey] is non-null and changes (green for NFC success, red for failure).
 */
@Composable
fun PixelBlastOverlay(
    triggerKey: Any?,
    color: Color,
    sparkColor: Color = Color.White,
    enabled: Boolean = LocalUiEffects.current.pixelBlast,
    modifier: Modifier = Modifier,
) {
    if (!enabled || triggerKey == null) return
    val progress = remember(triggerKey) { Animatable(0f) }
    LaunchedEffect(triggerKey) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 1050, easing = FastOutSlowInEasing))
    }
    val p = progress.value
    if (p >= 0.999f) return

    Canvas(modifier.fillMaxSize().graphicsLayer { }) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val maxRadius = hypot(size.width, size.height) * 0.56f
        val seed = triggerKey.hashCode()
        // Soft radial blast flash at the core
        val flashAlpha = ((1f - p * 1.4f).coerceIn(0f, 1f)) * 0.32f
        if (flashAlpha > 0.01f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = flashAlpha), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = (maxRadius * (0.28f + 0.72f * p)).coerceAtLeast(1f),
                ),
                radius = maxRadius * (0.28f + 0.72f * p),
                center = Offset(cx, cy),
            )
        }
        // Pixel particles exploding outward in concentric waves
        val count = 84
        val basePx = 7.dp.toPx()
        for (i in 0 until count) {
            val h1 = ReactBitsMath.cellHash(i, 11, seed)
            val h2 = ReactBitsMath.cellHash(i, 29, seed)
            val h3 = ReactBitsMath.cellHash(i, 47, seed)
            val angle = h1 * 2f * PI.toFloat()
            val speed = 0.42f + h2 * 0.68f
            val delayFrac = h3 * 0.16f
            val localP = ((p - delayFrac) / (1f - delayFrac)).coerceIn(0f, 1f)
            if (localP <= 0f) continue
            val dist = maxRadius * speed * (1f - (1f - localP) * (1f - localP))
            val px = cx + cos(angle) * dist
            val py = cy + sin(angle) * dist
            val cellSize = basePx * (0.55f + h3 * 0.85f) * (1f - localP * 0.45f)
            // Snap to pixel grid for authentic crisp Pixel Blast look
            val snap = basePx.coerceAtLeast(4f)
            val sx = (px / snap).toInt() * snap
            val sy = (py / snap).toInt() * snap
            val fade = (1f - localP).coerceIn(0f, 1f)
            val twinkle = 0.65f + 0.35f * sin(localP * 18f + i)
            val pixelColor = if (h3 > 0.78f) sparkColor else color
            drawRect(
                color = pixelColor.copy(alpha = fade * twinkle * 0.85f),
                topLeft = Offset(sx, sy),
                size = Size(cellSize, cellSize),
            )
        }
    }
}

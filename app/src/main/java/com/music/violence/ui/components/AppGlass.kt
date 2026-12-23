package com.music.violence.ui.components

import com.music.violence.ui.violencestyle.violenceGlassRim
import com.music.violence.ui.violencestyle.violenceButtonColor
import com.music.violence.ui.violencestyle.violencePanelSolid
import com.music.violence.ui.violencestyle.violencePanelTint
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.violence.data.settings.AppSettings
import com.music.violence.ui.components.backdrop.backdrops.SnapshotBackdrop
import com.music.violence.ui.components.backdrop.drawBackdrop
import com.music.violence.ui.components.backdrop.effects.blur
import com.music.violence.ui.components.backdrop.effects.colorControls
import com.music.violence.ui.components.backdrop.highlight.Highlight
import com.music.violence.ui.components.backdrop.shadow.Shadow
import com.music.violence.ui.eglass.GlassOpticsPresets
import com.music.violence.ui.eglass.GlassToastsOverWindow
import com.music.violence.ui.eglass.LocalGlassFloor
import com.music.violence.ui.eglass.LocalGlassFloorColor
import com.music.violence.ui.eglass.LocalGlassStage
import com.music.violence.ui.eglass.enhancedGlass
import com.music.violence.ui.eglass.glassEdge
import com.music.violence.ui.eglass.glassInk
import com.music.violence.ui.eglass.glassIsDark
import com.music.violence.ui.eglass.glassPane
import com.music.violence.ui.eglass.glassShaderSupported
import com.music.violence.ui.eglass.rememberDimmedBackdrop

/**
 * The page, held as one small still for the surfaces that live in windows of their own (dialogs,
 * bottom sheets): they cannot sample the page live the way the bars do, because the page is drawn
 * in another window, but a panel sitting still over a page nobody is touching has no use for a live
 * one. One picture is taken when the first such panel opens, shared by every panel that opens
 * while it is up, and let go shortly after the last one has gone.
 */
class AppStill(val backdrop: SnapshotBackdrop) {
    private var users = 0
    private val handler = Handler(Looper.getMainLooper())
    private val letGo = Runnable { if (users == 0) backdrop.release() }

    fun acquire() {
        handler.removeCallbacks(letGo)
        users++
        if (users == 1 || !backdrop.hasStill) backdrop.capture()
    }

    fun release() {
        users = (users - 1).coerceAtLeast(0)
        // Not at once: a panel is still playing its exit when it leaves composition.
        if (users == 0) handler.postDelayed(letGo, LET_GO_DELAY_MS)
    }

    private companion object {
        const val LET_GO_DELAY_MS = 500L
    }
}

/** Null where there is no page still to give (the TV build, previews): panels fall back to plain. */
val LocalAppStill = staticCompositionLocalOf<AppStill?> { null }

/** Same pipeline as the bars, tuned for panels: a lot of surface, so a wide bevel and more body. */
private const val PANEL_SCALE = 0.33f
private const val PANEL_BLUR_DP = 18f

/** The scrim behind a dialog or sheet darkens the page; the glass sits above it, so it is dimmed too. */
private const val SCRIM_ALPHA = 0.30f

/** Until the still lands, a panel is nearly solid, so it never opens as a see-through frame. */
private const val PANEL_UNREADY_ALPHA = 0.94f

private fun panelTint(dark: Boolean): Color = if (dark) Color(0xFF121214) else Color(0xFFFAFAFC)
private fun panelTintAlpha(dark: Boolean): Float = if (dark) 0.42f else 0.52f

/**
 * The glass for a dialog or a sheet: the page's still blurred, lensed at the edges (the same
 * refraction the bars have), with the light-catching rim and a shadow. Null — meaning draw the
 * ordinary surface — while Liquid Glass is off, unsupported, under "reduce dynamic blur", or with
 * no page still to sample.
 */
@Composable
private fun rememberPanelGlass(shape: CornerBasedShape): Modifier? {
    if (!LocalLiquidGlassEnabled.current || !isGlassSupported()) return null
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    if (reduceDynamicBlur) return null
    val still = LocalAppStill.current ?: return null
    DisposableEffect(still) {
        still.acquire()
        onDispose { still.release() }
    }
    val dark = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
    val ready = still.backdrop.hasStill
    val tintAlpha by animateFloatAsState(
        targetValue = if (ready) (if (violencePanelSolid()) PANEL_UNREADY_ALPHA else panelTintAlpha(dark)) else PANEL_UNREADY_ALPHA,
        animationSpec = tween(220),
        label = "panelGlassTint",
    )
    val density = LocalDensity.current
    val blurPx = with(density) { PANEL_BLUR_DP.dp.toPx() } * PANEL_SCALE
    // The tint's alpha is read where it is drawn (a state read inside the draw lambda), so the
    // fade from the near-solid opening frame to the glass re-draws without rebuilding the chain.
    val tint = violencePanelTint() ?: panelTint(dark)
    val alphaState = rememberAlphaHolder()
    alphaState.value = tintAlpha
    return remember(still, shape, blurPx, tint) {
        Modifier.drawBackdrop(
            backdrop = still.backdrop,
            shape = { shape },
            effects = {
                colorControls(saturation = 1.7f)
                blur(blurPx)
                // No lens: the refraction bent the page into a curved blob near the edges; the panel is blur and tint only.
            },
            highlight = { Highlight.Default },
            shadow = { Shadow.Default },
            onDrawSurface = {
                drawRect(Color.Black.copy(alpha = SCRIM_ALPHA), size = size)
                drawRect(tint.copy(alpha = alphaState.value), size = size)
            },
            backdropScale = PANEL_SCALE,
        )
    }
}

/** A state holder read at draw time; assigned during composition by its owner. */
private class AlphaHolder {
    private val state = androidx.compose.runtime.mutableFloatStateOf(PANEL_UNREADY_ALPHA)
    var value: Float
        get() = state.floatValue
        set(v) { state.floatValue = v }
}

@Composable
private fun rememberAlphaHolder(): AlphaHolder = remember { AlphaHolder() }

/**
 * A panel in a window of its own: Liquid Glass over the page's still when it can be, else a plain
 * [Surface] in [plainColor] exactly as before. The content is drawn in the theme's on-surface colour
 * either way.
 */
@Composable
fun GlassSurface(
    shape: CornerBasedShape,
    plainColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (enhancedGlass()) {
        EnhancedPanel(shape, modifier, content)
        return
    }
    val glass = rememberPanelGlass(shape)
    if (glass == null) {
        Surface(shape = shape, color = plainColor, modifier = modifier.violenceGlassRim(shape), content = content)
    } else {
        Box(modifier.then(glass).violenceGlassRim(shape)) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                content()
            }
        }
    }
}

/**
 * A dialog or sheet in Enhanced Liquid Glass: the kit's surface over the page's still, or nearly
 * solid where there is none (or under "reduce dynamic blur"). Popups opened inside it are
 * Material's, as the app's stage is in the window behind; toasts float over it.
 */
@Composable
private fun EnhancedPanel(shape: CornerBasedShape, modifier: Modifier, content: @Composable () -> Unit) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val still = LocalAppStill.current?.takeUnless { reduceDynamicBlur || !glassShaderSupported }
    if (still != null) {
        DisposableEffect(still) {
            still.acquire()
            onDispose { still.release() }
        }
    }
    val dark = glassIsDark()
    val floor = MaterialTheme.colorScheme.surface
    val ready = still?.backdrop?.hasStill == true
    val base = GlassOpticsPresets.surface(dark)
    val optics = base.copy(
        tint = if (ready) base.tint.copy(alpha = if (dark) 0.66f else 0.72f) else floor.copy(alpha = 0.97f),
        rim = 0.22f,
        topReflection = 0.04f,
        shadow = 0f,
    )
    // The still is of the page before the scrim went over it.
    val backdrop = if (ready) rememberDimmedBackdrop(still!!.backdrop, SCRIM_ALPHA) else null
    Box(modifier.glassPane(shape, optics, floor, backdrop).glassEdge(shape, dark).clip(shape)) {
        CompositionLocalProvider(
            LocalContentColor provides glassInk(),
            LocalGlassStage provides null,
            LocalGlassFloor provides null,
            LocalGlassFloorColor provides floor,
        ) {
            content()
        }
        GlassToastsOverWindow()
    }
}

/**
 * Whether a dialog or sheet will be drawn as glass right now — the callers that restructure
 * themselves for glass ask this, so the plain path stays the original code.
 */
@Composable
fun panelGlassActive(): Boolean {
    if (enhancedGlass()) return true
    if (!LocalLiquidGlassEnabled.current || !isGlassSupported()) return false
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    return !reduceDynamicBlur && LocalAppStill.current != null
}

/**
 * A small round control as glass over a [SnapshotBackdrop] still of what it sits on (the player's
 * buttons): blur and lens refraction of the still, the rim, no shadow. [fallback] is the control's
 * plain fill, worn while Liquid Glass is off and until the still is in.
 */
@Composable
fun Modifier.snapshotGlassDisc(
    backdrop: SnapshotBackdrop,
    shape: CornerBasedShape,
    fallback: Color,
): Modifier {
    if (enhancedGlass()) {
        val dark = glassIsDark()
        val still = backdrop.takeIf { it.hasStill && glassShaderSupported }
        val optics = GlassOpticsPresets.clear(dark).copy(tint = if (still != null) Color.White.copy(alpha = 0.12f) else fallback.takeIf { it.luminance() > 0.25f } ?: Color.White.copy(alpha = 0.16f), blurDp = 5f)
        return glassPane(shape, optics, Color(0xFF121214), still).clip(shape)
    }
    if (!LocalLiquidGlassEnabled.current || !isGlassSupported()) {
        return clip(shape).background(fallback)
    }
    val ready = backdrop.hasStill
    val density = LocalDensity.current
    val blurPx = with(density) { DISC_BLUR_DP.dp.toPx() } * DISC_SCALE
    val tint = if (ready) Color(0xFF121214).copy(alpha = 0.22f) else fallback
    val glass = remember(backdrop, shape, blurPx, tint) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                colorControls(saturation = 1.6f)
                blur(blurPx)
            },
            highlight = null,
            shadow = null,
            onDrawSurface = { drawRect(tint, size = size) },
            backdropScale = DISC_SCALE,
        )
    }
    return then(glass)
}

private const val DISC_SCALE = 0.5f
private const val DISC_BLUR_DP = 6f

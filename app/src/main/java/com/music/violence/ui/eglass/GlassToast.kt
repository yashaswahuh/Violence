/*
 * Enhanced Liquid Glass: toasts.
 *
 * A Compose port of GlassToaster and GlassToast of Liquid Glass UI
 * (https://github.com/bilalgursen/liquid-glass), Copyright (c) 2026 Bilal Abdullah Gürşen,
 * MIT License: the pile and the list it opens into, the arrival and the leaving, the swipe, the
 * types, the action and cancel pills and the promise. See NOTICE.
 */
package com.music.violence.ui.eglass

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.music.violence.R
import com.music.violence.data.settings.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

enum class GlassToastType { Default, Success, Error, Info, Warning, Loading }

class GlassToastAction(val label: String, val onClick: () -> Unit)

/** One toast. Its words and type may change while it is up (a loading one becoming a success). */
@Stable
class GlassToastData internal constructor(val id: Long, val key: String?) {
    var title by mutableStateOf("")
    var message by mutableStateOf<String?>(null)
    var type by mutableStateOf(GlassToastType.Default)
    var action by mutableStateOf<GlassToastAction?>(null)
    var cancel by mutableStateOf<GlassToastAction?>(null)

    /** How long it stays, ms; 0 or less: until dismissed. */
    var duration by mutableStateOf(0L)

    /** Time it has been up, ms. */
    internal var age = 0L
    internal var leaving by mutableStateOf(false)
    internal var arrived = false
}

object GlassToaster {
    private const val MOST = 5
    private val main = Handler(Looper.getMainLooper())
    private var next = 0L
    private var stages = mutableStateListOf<GlassStageState>()

    /** Newest first. */
    internal val toasts = mutableStateListOf<GlassToastData>()

    /** Counts toasts as they arrive: the page gathers towards each one. */
    internal var arrivals by mutableIntStateOf(0)
        private set

    /** Whether a window is on screen that can show a glass toast. */
    val onScreen: Boolean get() = stages.isNotEmpty()

    internal fun register(stage: GlassStageState) {
        stages.remove(stage)
        stages.add(stage)
    }

    internal fun unregister(stage: GlassStageState) {
        stages.remove(stage)
        // With nowhere to be seen, what had a time limit is gone; only work in progress waits.
        if (stages.isEmpty()) toasts.removeAll { it.leaving }
    }

    internal fun isTop(stage: GlassStageState): Boolean = stages.lastOrNull() === stage

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    /**
     * Puts a toast up. One shown with a [key] that is already up is changed in place instead, which
     * is how a flow (waiting for a phone, then sent) stays one toast.
     */
    fun show(
        title: String,
        message: String? = null,
        type: GlassToastType = GlassToastType.Default,
        action: GlassToastAction? = null,
        cancel: GlassToastAction? = null,
        duration: Long? = null,
        key: String? = null,
    ): Long {
        val existing = key?.let { k -> toasts.firstOrNull { it.key == k && !it.leaving } }
        val id = existing?.id ?: synchronized(this) { ++next }
        onMain {
            val toast = existing ?: GlassToastData(id, key)
            val changed = existing == null || toast.type != type || toast.title != title
            toast.title = title
            toast.message = message
            toast.type = type
            toast.action = action
            toast.cancel = cancel
            toast.duration = duration ?: when {
                type == GlassToastType.Loading -> 0L
                action != null -> 6500L
                type == GlassToastType.Error || type == GlassToastType.Warning -> 5000L
                else -> 3600L
            }
            toast.age = 0
            if (existing == null) {
                toasts.add(0, toast)
                while (toasts.size > MOST) {
                    val oldest = toasts.lastOrNull { it.type != GlassToastType.Loading } ?: toasts.last()
                    toasts.remove(oldest)
                }
            }
            if (changed) arrivals++
        }
        return id
    }

    fun success(title: String, message: String? = null, key: String? = null) = show(title, message, GlassToastType.Success, key = key)
    fun error(title: String, message: String? = null, key: String? = null) = show(title, message, GlassToastType.Error, key = key)
    fun info(title: String, message: String? = null, key: String? = null) = show(title, message, GlassToastType.Info, key = key)
    fun loading(title: String, message: String? = null, key: String? = null) = show(title, message, GlassToastType.Loading, key = key)

    /** One toast through the whole of [block]: loading, then what became of it. */
    suspend fun <T> promise(
        loading: String,
        success: (T) -> String,
        error: (Throwable) -> String,
        block: suspend () -> T,
    ): T {
        val key = "promise-${synchronized(this) { ++next }}"
        loading(loading, key = key)
        try {
            val result = block()
            success(success(result), key = key)
            return result
        } catch (e: CancellationException) {
            dismiss(key)
            throw e
        } catch (e: Throwable) {
            error(error(e), key = key)
            throw e
        }
    }

    fun dismiss(id: Long) = onMain { toasts.firstOrNull { it.id == id }?.let(::leave) }

    fun dismiss(key: String) = onMain { toasts.firstOrNull { it.key == key }?.let(::leave) }

    /** Takes down [key] only while it is still a warning. */
    internal fun dismissWarning(key: String) = onMain {
        toasts.firstOrNull { it.key == key && it.type == GlassToastType.Warning }?.let(::leave)
    }

    fun clear() = onMain { toasts.toList().forEach(::leave) }

    private fun leave(toast: GlassToastData) {
        if (stages.isEmpty()) toasts.remove(toast) else toast.leaving = true
    }

    internal fun remove(toast: GlassToastData) {
        toasts.remove(toast)
    }
}

/**
 * The app's one way of saying something short: a glass toast while Enhanced Liquid Glass is on and
 * the app is on screen, else Android's own.
 */
object AppToast {
    fun show(context: Context, text: CharSequence, duration: Int = Toast.LENGTH_SHORT, type: GlassToastType = GlassToastType.Default) {
        if (AppSettings.enhancedLiquidGlass.value && GlassToaster.onScreen) {
            GlassToaster.show(text.toString(), type = type, duration = if (duration == Toast.LENGTH_LONG) 5200L else 3200L)
        } else if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(context, text, duration).show()
        } else {
            val app = context.applicationContext
            Handler(Looper.getMainLooper()).post { Toast.makeText(app, text, duration).show() }
        }
    }

    fun show(context: Context, @StringRes text: Int, duration: Int = Toast.LENGTH_SHORT, type: GlassToastType = GlassToastType.Default) =
        show(context, context.getText(text), duration, type)
}

/* ------------------------------------------------------------------ The pile ---- */

private const val ARRIVE_WAIT_MS = 180L

/** Registers [stage] as a place toasts can show while it is on screen. */
@Composable
private fun ToastPlace(stage: GlassStageState) {
    LifecycleStartEffect(stage) {
        GlassToaster.register(stage)
        onStopOrDispose { GlassToaster.unregister(stage) }
    }
}

@Composable
internal fun GlassToastLayer(stage: GlassStageState) {
    ToastPlace(stage)
    if (!GlassToaster.isTop(stage) || GlassToaster.toasts.isEmpty()) return
    ToastPile(stage)
}

/**
 * For a dialog or a sheet, which is a window of its own over the app's stage: toasts shown while
 * it is up float over it, in a popup no taller than the pile.
 */
@Composable
fun GlassToastsOverWindow() {
    if (!enhancedGlass()) return
    val stage = remember { GlassStageState().also { it.floating = true } }
    ToastPlace(stage)
    if (!GlassToaster.isTop(stage) || GlassToaster.toasts.isEmpty()) return
    val atTop = remember {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
                IntOffset((windowSize.width - popupContentSize.width) / 2, 0)
        }
    }
    Popup(popupPositionProvider = atTop, properties = PopupProperties(focusable = false, clippingEnabled = false)) {
        ToastPile(stage)
    }
}

@Composable
private fun ToastPile(stage: GlassStageState) {
    val toasts = GlassToaster.toasts
    if (toasts.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    if (open && (toasts.size < 2 || stage.floating)) open = false
    val heights = remember { mutableStateMapOf<Long, Int>() }
    val density = LocalDensity.current

    // Time passes for the toasts only while the pile is closed.
    val paused by rememberUpdatedState(open)
    LaunchedEffect(Unit) {
        var last = System.nanoTime()
        while (true) {
            delay(100)
            val now = System.nanoTime()
            val passed = (now - last) / 1_000_000
            last = now
            if (paused) continue
            GlassToaster.toasts.toList().forEach { toast ->
                if (toast.duration > 0 && !toast.leaving) {
                    toast.age += passed
                    if (toast.age >= toast.duration) GlassToaster.dismiss(toast.id)
                }
            }
        }
    }

    val tall = with(density) { ((heights[toasts.first().id] ?: 0).toDp()) } + 64.dp
    Box(if (stage.floating) Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(tall) else Modifier.fillMaxSize()) {
        val haze = rememberGlassSpring(if (open) 1f else 0f, SpringSpec(18f, 1f))
        if (open) {
            BackHandler { open = false }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = haze.value.coerceIn(0f, 1f) }
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f))
                    .pointerInput(Unit) { detectTapGestures { open = false } },
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .then(if (stage.floating) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing))
                .padding(16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            val head = with(density) { 54.dp.toPx() }
            val gap = with(density) { 10.dp.toPx() }
            if (open) {
                ToastHeader(
                    modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().graphicsLayer { alpha = haze.value.coerceIn(0f, 1f) },
                    onLess = { open = false },
                    onClear = {
                        open = false
                        GlassToaster.clear()
                    },
                )
            }
            // Drawn oldest first, so the newest lies on top.
            for (index in toasts.indices.reversed()) {
                val toast = toasts.getOrNull(index) ?: continue
                key(toast.id) {
                    var above = 0f
                    if (open) {
                        above = head
                        for (i in 0 until index) above += (heights[toasts[i].id] ?: 0) + gap
                    }
                    ToastItem(
                        toast = toast,
                        index = index,
                        open = open,
                        targetY = if (open) above else min(index, 2) * gap,
                        frontHeight = toasts.firstOrNull()?.let { heights[it.id] },
                        onHeight = { heights[toast.id] = it },
                        stage = stage,
                        onPress = { if (!open && toasts.size > 1) open = true },
                        onGone = {
                            heights.remove(toast.id)
                            GlassToaster.remove(toast)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ToastHeader(modifier: Modifier, onLess: () -> Unit, onClear: () -> Unit) {
    var clearing by remember { mutableStateOf(false) }
    LaunchedEffect(clearing) {
        if (clearing) {
            delay(3000)
            clearing = false
        }
    }
    val dark = glassIsDark()
    val solid = if (dark) Color(0xFF2C2C2E) else Color.White
    Row(modifier.height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.eg_notifications),
            Modifier.weight(1f).padding(start = 6.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = glassInk(),
        )
        GlassSurfaceButton(onClick = onLess, tint = solid, minHeight = 32.dp, contentPadding = PaddingValues(horizontal = 14.dp)) {
            Text(stringResource(R.string.eg_show_less), fontSize = 13.sp)
        }
        Spacer(Modifier.width(8.dp))
        val clear = stringResource(R.string.eg_clear)
        // A cross that opens into the word before it does anything.
        GlassSurfaceButton(
            onClick = { if (clearing) onClear() else clearing = true },
            tint = solid,
            minHeight = 32.dp,
            minWidth = 32.dp,
            contentPadding = PaddingValues(horizontal = if (clearing) 14.dp else 0.dp),
            modifier = Modifier.animateContentSize().semantics { contentDescription = clear },
        ) {
            if (clearing) {
                Text(clear, fontSize = 13.sp)
            } else {
                Cross(LocalContentColor.current, Modifier.size(12.dp))
            }
        }
    }
}

@Composable
private fun ToastItem(
    toast: GlassToastData,
    index: Int,
    open: Boolean,
    targetY: Float,
    frontHeight: Int?,
    onHeight: (Int) -> Unit,
    stage: GlassStageState,
    onPress: () -> Unit,
    onGone: () -> Unit,
) {
    val reduce = reducedGlassMotion()
    val dark = glassIsDark()
    val floor = MaterialTheme.colorScheme.background
    val arrive = remember { GlassSpring(if (toast.arrived) 1f else 0f) }
    var gone by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        if (toast.arrived || reduce) {
            arrive.snap(1f)
        } else {
            delay(ARRIVE_WAIT_MS)
            arrive.animateTo(1f, SpringSpec(16f, 0.6f))
        }
        toast.arrived = true
    }
    val done by rememberUpdatedState(onGone)
    LaunchedEffect(toast.leaving) {
        if (!toast.leaving) return@LaunchedEffect
        var start = -1L
        while (gone < 1f && !reduce) {
            val now = withFrameNanos { it }
            if (start < 0) start = now
            gone = ((now - start) / 1.5e8f).coerceIn(0f, 1f)
        }
        done()
    }
    val behind = if (open) 0 else min(index, 2)
    val y = rememberGlassSpring(targetY, SpringSpec(17f, 0.82f))
    val scale = rememberGlassSpring(1f - 0.05f * behind, SpringSpec(17f, 0.82f))
    val shown = rememberGlassSpring(if (!open && index > 2) 0f else 1f, SpringSpec(18f, 1f))

    var swipe by remember { mutableStateOf(Offset.Zero) }
    var swiping by remember { mutableStateOf(false) }
    val settle = remember { GlassSpring(0f) }
    LaunchedEffect(swiping, toast.leaving) {
        if (!swiping && !toast.leaving && swipe != Offset.Zero) {
            val from = swipe
            settle.snap(1f)
            runFrames { dt ->
                val moving = settle.step(0f, SpringSpec(18f, 0.75f), dt)
                swipe = from * settle.value
                moving
            }
        }
    }
    val press by rememberUpdatedState(onPress)
    val front = index == 0 || open
    val shape = RoundedCornerShape(22.dp)
    val base = GlassOpticsPresets.surface(dark)
    val optics = base.copy(
        tint = if (stage.backdrop == null) base.tint.copy(alpha = 0.95f) else base.tint,
        shadow = 0.12f,
        rim = 0.25f,
        topReflection = 0.04f,
    )

    Box(
        Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .offset {
                val drop = (1f - arrive.value) * -(88.dp.toPx())
                // A leaving toast goes the way it was swiped.
                val flung = if (toast.leaving) swipe * (1f + gone * 2f) else swipe
                IntOffset(flung.x.roundToInt(), (y.value + drop + flung.y).roundToInt())
            }
            .graphicsLayer {
                val s = scale.value * lerp(0.8f, 1f, arrive.value) * (1f + 0.03f * gone)
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0.5f, 0f)
                val far = (abs(swipe.x) / (size.width.coerceAtLeast(1f))).coerceIn(0f, 1f)
                alpha = ((arrive.value * 2f).coerceIn(0f, 1f) * (1f - gone) * shown.value.coerceIn(0f, 1f) * (1f - far * 0.7f)).coerceIn(0f, 1f)
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
            .then(
                if (front && !toast.leaving) {
                    Modifier
                        .pointerInput(toast.id) {
                            detectDragGestures(
                                onDragStart = { swiping = true },
                                onDragEnd = {
                                    swiping = false
                                    if (abs(swipe.x) > 80.dp.toPx() || swipe.y < -36.dp.toPx()) GlassToaster.dismiss(toast.id)
                                },
                                onDragCancel = { swiping = false },
                            ) { change, amount ->
                                change.consume()
                                val next = swipe + amount
                                // Down is no way out: it gives a little and no more.
                                swipe = Offset(next.x, if (next.y > 0) rubberBand(next.y, 24.dp.toPx()) else next.y)
                            }
                        }
                        .pointerInput(toast.id) { detectTapGestures { press() } }
                } else {
                    Modifier
                },
            )
            .semantics {
                liveRegion = if (toast.type == GlassToastType.Error) LiveRegionMode.Assertive else LiveRegionMode.Polite
                dismiss {
                    GlassToaster.dismiss(toast.id)
                    true
                }
            }
            .glassLens(stage.backdrop, floor) { size -> shapeLens(shape, size, optics) }
            .clip(shape)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                onHeight(placeable.height)
                // Behind the front one, a toast is no taller than it.
                val height = if (!open && index > 0) frontHeight ?: placeable.height else placeable.height
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
    ) {
        val words = rememberGlassSpring(if (front) 1f else 0f, SpringSpec(18f, 1f))
        ToastContent(toast, Modifier.graphicsLayer { alpha = words.value.coerceIn(0f, 1f) }, front)
    }
}

@Composable
private fun ToastContent(toast: GlassToastData, modifier: Modifier, live: Boolean) {
    val ink = glassInk()
    Column(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (toast.type != GlassToastType.Default) {
                ToastIcon(toast.type)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(toast.title, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                toast.message?.let { Text(it, color = ink.copy(alpha = 0.68f), fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis) }
            }
            Spacer(Modifier.width(6.dp))
            val close = stringResource(R.string.eg_dismiss)
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(50))
                    .then(
                        if (live) {
                            Modifier.clickable(remember { MutableInteractionSource() }, GlassPressLight(glassIsDark())) { GlassToaster.dismiss(toast.id) }
                        } else {
                            Modifier
                        },
                    )
                    .semantics { contentDescription = close },
                contentAlignment = Alignment.Center,
            ) {
                Cross(ink.copy(alpha = 0.55f), Modifier.size(11.dp))
            }
        }
        val action = toast.action
        val cancel = toast.cancel
        if (action != null || cancel != null) {
            Row(Modifier.fillMaxWidth().padding(top = 2.dp, end = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                cancel?.let { pill ->
                    GlassSurfaceButton(
                        onClick = {
                            GlassToaster.dismiss(toast.id)
                            pill.onClick()
                        },
                        minHeight = 32.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    ) { Text(pill.label, fontSize = 13.sp, maxLines = 1) }
                }
                action?.let { pill ->
                    GlassSurfaceButton(
                        onClick = {
                            GlassToaster.dismiss(toast.id)
                            pill.onClick()
                        },
                        tint = MaterialTheme.colorScheme.primary,
                        minHeight = 32.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    ) { Text(pill.label, fontSize = 13.sp, maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun Cross(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = 1.8.dp.toPx()
        drawLine(color, Offset.Zero, Offset(size.width, size.height), w, StrokeCap.Round)
        drawLine(color, Offset(size.width, 0f), Offset(0f, size.height), w, StrokeCap.Round)
    }
}

@Composable
private fun ToastIcon(type: GlassToastType) {
    if (type == GlassToastType.Loading) {
        CircularProgressIndicator(Modifier.size(22.dp), color = glassInk(), strokeWidth = 2.2.dp)
        return
    }
    val color = when (type) {
        GlassToastType.Success -> Color(0xFF2FB457)
        GlassToastType.Error -> Color(0xFFE5484D)
        GlassToastType.Warning -> Color(0xFFF5A524)
        else -> GlassAccent
    }
    val drawn = remember { GlassSpring(0f) }
    LaunchedEffect(type) {
        drawn.snap(0f)
        delay(ARRIVE_WAIT_MS)
        drawn.animateTo(1f, SpringSpec(11f, 1f))
    }
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        drawCircle(color)
        val stroke = 2.2.dp.toPx()
        when (type) {
            GlassToastType.Success -> drawDrawnCheck(Color.White, drawn.value, stroke)
            GlassToastType.Error -> {
                drawLine(Color.White, Offset(w * 0.34f, w * 0.34f), Offset(w * 0.66f, w * 0.66f), stroke, StrokeCap.Round)
                drawLine(Color.White, Offset(w * 0.66f, w * 0.34f), Offset(w * 0.34f, w * 0.66f), stroke, StrokeCap.Round)
            }
            GlassToastType.Warning -> {
                drawLine(Color.White, Offset(w * 0.5f, w * 0.27f), Offset(w * 0.5f, w * 0.56f), stroke, StrokeCap.Round)
                drawCircle(Color.White, stroke * 0.62f, Offset(w * 0.5f, w * 0.73f))
            }
            else -> {
                drawCircle(Color.White, stroke * 0.62f, Offset(w * 0.5f, w * 0.29f))
                val stem = Path().apply {
                    moveTo(w * 0.5f, w * 0.46f)
                    lineTo(w * 0.5f, w * 0.73f)
                }
                drawPath(stem, Color.White, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

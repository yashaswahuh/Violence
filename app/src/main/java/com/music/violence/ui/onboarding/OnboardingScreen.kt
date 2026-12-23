package com.music.violence.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.violence.R
import com.music.violence.data.settings.AppSettings
import com.music.violence.data.settings.AudioQuality
import com.music.violence.data.settings.ThemeMode
import com.music.violence.sharedui.resources.Res
import com.music.violence.sharedui.resources.ic_google_g
import com.music.violence.sharedui.resources.ic_logo
import com.music.violence.ui.components.IosSwitch
import com.music.violence.ui.effects.BlurText
import com.music.violence.ui.effects.LocalUiEffects
import com.music.violence.ui.effects.shinyTextOverlay
import com.music.violence.ui.eglass.GlassOpticsPresets
import com.music.violence.ui.eglass.enhancedGlass
import com.music.violence.ui.eglass.glassEdge
import com.music.violence.ui.eglass.glassFloorColor
import com.music.violence.ui.eglass.glassPane
import com.music.violence.ui.icons.ViolenceIcons
import com.music.violence.ui.player.ThinSlider
import com.music.violence.ui.violencestyle.PixelfallLayout
import com.music.violence.ui.violencestyle.PixelfallPalette
import com.music.violence.ui.violencestyle.PixelfallSurface
import com.music.violence.ui.violencestyle.StyleIntensity
import com.music.violence.ui.violencestyle.StyleMotion
import com.music.violence.ui.violencestyle.ViolenceStyleSettings
import org.jetbrains.compose.resources.painterResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The welcome pages: party name, visual style (with live preview), audio setup (with live preview),
 * and optional YouTube sign-in.
 *
 * Shown once — to new installs and, because the flag it sets is new, to anyone
 * updating from a build without it. The sign-in page is skipped for an account
 * that is already signed in; asking somebody to connect what is connected
 * reads as the app having forgotten them.
 */
@Composable
fun OnboardingScreen(
    signedIn: Boolean,
    initialName: String,
    /** Saves the party name. Called on Next, before the second page. */
    onNameChosen: (String) -> Unit,
    /** Opens the Google sign-in. The caller finishes onboarding once it lands. */
    onSignIn: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableIntStateOf(PAGE_NAME) }
    var name by rememberSaveable { mutableStateOf(initialName) }
    val focusManager = LocalFocusManager.current

    val pixelfallOn by ViolenceStyleSettings.pixelfall.collectAsState()
    val styleOn by ViolenceStyleSettings.enabled.collectAsState()
    val selectedLook = when {
        pixelfallOn -> LOOK_PIXELFALL
        styleOn -> LOOK_FLOATING_GLOWS
        else -> LOOK_MINIMAL
    }

    BackHandler(enabled = page > PAGE_NAME) { page-- }
    // "Sign in with Google" goes through the app's own sign-in WebView, raised
    // over this page; the account landing is what ends the welcome.
    LaunchedEffect(signedIn, page) {
        if (signedIn && page == PAGE_CONNECT) onFinish()
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color(0xFF0A0712))
            // Swallows every touch the pages don't, so nothing reaches the app
            // laid out underneath — and a tap on the backdrop puts the keyboard
            // away, which is where a thumb goes to dismiss one.
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
    ) {
        OnboardingBackdrop(selectedLook = selectedLook)
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.24f),
                        0.50f to Color.Black.copy(alpha = 0.16f),
                        1f to Color.Black.copy(alpha = 0.62f),
                    ),
                ),
        )

        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState > initialState
                val slide = tween<IntOffset>(420)
                (slideInHorizontally(slide) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(320, 100)))
                    .togetherWith(
                        slideOutHorizontally(slide) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(200)),
                    )
            },
            label = "onboardingPage",
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding(),
        ) { shown ->
            OnboardingPage(currentStep = shown, totalSteps = if (signedIn) 3 else 4) {
                when (shown) {
                    PAGE_NAME -> NamePage(
                        name = name,
                        onNameChange = { name = it.take(NAME_LIMIT) },
                        onNext = next@{
                            val chosen = name.trim()
                            if (chosen.isEmpty()) return@next
                            focusManager.clearFocus()
                            onNameChosen(chosen)
                            page = PAGE_STYLE
                        },
                    )
                    PAGE_STYLE -> StylePage(
                        listenerName = name,
                        selectedLook = selectedLook,
                        onBack = { page = PAGE_NAME },
                        onNext = { page = PAGE_AUDIO },
                    )
                    PAGE_AUDIO -> AudioPage(
                        isLast = signedIn,
                        onBack = { page = PAGE_STYLE },
                        onNext = {
                            if (signedIn) onFinish() else page = PAGE_CONNECT
                        },
                    )
                    else -> ConnectPage(
                        onBack = { page = PAGE_AUDIO },
                        onSignIn = onSignIn,
                        onSkip = onFinish,
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingBackdrop(selectedLook: Int) {
    Crossfade(
        targetState = selectedLook,
        animationSpec = tween(durationMillis = 480),
        label = "onboardingBackdrop",
    ) { look ->
        when (look) {
            LOOK_PIXELFALL -> PixelfallSurface(
                palette = ONBOARDING_PIXELFALL_PALETTE,
                layout = PixelfallLayout.PAGE,
                motion = StyleMotion.SUBTLE,
                intensity = StyleIntensity.MEDIUM,
                running = true,
                playing = true,
                modifier = Modifier.fillMaxSize(),
            )
            LOOK_FLOATING_GLOWS -> FloatingGlowsBackdrop(Modifier.fillMaxSize())
            else -> Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xFF15151B),
                            0.6f to Color(0xFF0C0C10),
                            1f to Color(0xFF070709),
                        ),
                    ),
            )
        }
    }
}

@Composable
private fun FloatingGlowsBackdrop(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "onboardingGlows")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "glowPhase",
    )
    Canvas(modifier.background(Color(0xFF090810))) {
        val w = size.width
        val h = size.height
        val orbs = listOf(
            Triple(
                Offset(w * (0.28f + 0.14f * cos(phase)), h * (0.22f + 0.08f * sin(phase))),
                w * 0.85f,
                Color(0xFF7B4DFF).copy(alpha = 0.42f),
            ),
            Triple(
                Offset(w * (0.76f + 0.12f * sin(phase * 1.3f)), h * (0.38f + 0.10f * cos(phase * 0.9f))),
                w * 0.78f,
                Color(0xFFE056A8).copy(alpha = 0.30f),
            ),
            Triple(
                Offset(w * (0.42f + 0.16f * cos(phase * 0.8f)), h * (0.74f + 0.08f * sin(phase * 1.1f))),
                w * 0.92f,
                Color(0xFF2878FF).copy(alpha = 0.28f),
            ),
        )
        orbs.forEach { (center, radius, color) ->
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color, Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
}

/** The column every page is laid out in, capped so a tablet doesn't stretch it. */
@Composable
private fun OnboardingPage(
    currentStep: Int,
    totalSteps: Int,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .padding(horizontal = 28.dp),
        ) {
            Spacer(Modifier.height(14.dp))
            StepIndicator(current = currentStep, total = totalSteps)
            content()
        }
    }
}

@Composable
private fun StepIndicator(current: Int, total: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(total) { index ->
            val active = index <= current
            Box(
                Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (active) 0.92f else 0.22f)),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.NamePage(
    name: String,
    onNameChange: (String) -> Unit,
    onNext: () -> Unit,
) {
    val keyboardUp = WindowInsets.isImeVisible
    AnimatedVisibility(
        visible = !keyboardUp,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        Column {
            Spacer(Modifier.height(46.dp))
            Image(
                painter = painterResource(Res.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier.size(width = 46.dp, height = 30.dp),
            )
        }
    }
    Spacer(Modifier.height(22.dp))
    Title(stringResource(R.string.onboarding_title))

    AnimatedVisibility(
        visible = !keyboardUp,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        FlowRow(
            modifier = Modifier.padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FeatureHighlightChip(stringResource(R.string.onboarding_feature_lossless))
            FeatureHighlightChip(stringResource(R.string.onboarding_feature_lyrics))
            FeatureHighlightChip(stringResource(R.string.onboarding_feature_pixelfall))
            FeatureHighlightChip(stringResource(R.string.onboarding_feature_jam))
        }
    }

    Spacer(Modifier.weight(1f))

    Text(
        text = stringResource(R.string.onboarding_name_prompt),
        style = MaterialTheme.typography.titleMedium,
        fontSize = 17.sp,
        color = Color.White.copy(alpha = 0.82f),
        modifier = Modifier.padding(start = 4.dp),
    )
    Spacer(Modifier.height(12.dp))
    NameField(value = name, onValueChange = onNameChange, onDone = onNext)
    Spacer(Modifier.height(10.dp))
    Text(
        text = stringResource(R.string.onboarding_name_footer),
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.60f),
        modifier = Modifier.padding(horizontal = 4.dp),
    )
    Spacer(Modifier.height(26.dp))
    PillButton(
        label = stringResource(R.string.onboarding_next),
        onClick = onNext,
        enabled = name.isNotBlank(),
        primary = true,
    )
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun FeatureHighlightChip(label: String) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.90f),
            fontWeight = FontWeight.W600,
        )
    }
}

@Composable
private fun ColumnScope.StylePage(
    listenerName: String,
    selectedLook: Int,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val themeMode by AppSettings.themeMode.collectAsState()
    val enhancedGlassOn by AppSettings.enhancedLiquidGlass.collectAsState()

    Spacer(Modifier.height(14.dp))
    BackButton(onBack)
    Spacer(Modifier.height(16.dp))
    Title(stringResource(R.string.onboarding_style_title))
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.onboarding_style_body),
        style = MaterialTheme.typography.bodyLarge,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = Color.White.copy(alpha = 0.74f),
    )
    Spacer(Modifier.height(16.dp))

    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionLabel(stringResource(R.string.onboarding_preview_label))
        OnboardingStylePreviewCard(
            listenerName = listenerName,
            selectedLook = selectedLook,
            themeMode = themeMode,
            enhancedGlass = enhancedGlassOn,
        )

        SectionLabel(stringResource(R.string.onboarding_look_label))
        FrostedOptionChips(
            options = listOf(
                stringResource(R.string.onboarding_look_pixelfall),
                stringResource(R.string.onboarding_look_style),
                stringResource(R.string.onboarding_look_minimal),
            ),
            selectedIndex = selectedLook,
            onSelect = { idx ->
                when (idx) {
                    LOOK_PIXELFALL -> ViolenceStyleSettings.setPixelfall(true)
                    LOOK_FLOATING_GLOWS -> ViolenceStyleSettings.setEnabled(true)
                    else -> {
                        ViolenceStyleSettings.setPixelfall(false)
                        ViolenceStyleSettings.setEnabled(false)
                    }
                }
            },
        )

        SectionLabel(stringResource(R.string.onboarding_theme_label))
        val themes = ThemeMode.entries
        FrostedOptionChips(
            options = themes.map { it.label },
            selectedIndex = themes.indexOf(themeMode).coerceAtLeast(0),
            onSelect = { idx -> AppSettings.setThemeMode(themes[idx]) },
        )

        FrostedToggleRow(
            title = stringResource(R.string.eg_title),
            subtitle = stringResource(R.string.eg_subtitle),
            checked = enhancedGlassOn,
            onCheckedChange = AppSettings::setEnhancedLiquidGlass,
        )
    }

    Spacer(Modifier.height(14.dp))
    PillButton(
        label = stringResource(R.string.onboarding_next),
        onClick = onNext,
        primary = true,
    )
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun OnboardingStylePreviewCard(
    listenerName: String,
    selectedLook: Int,
    themeMode: ThemeMode,
    enhancedGlass: Boolean,
) {
    val systemDark = isSystemInDarkTheme()
    val darkPreview = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }
    val cardShape = RoundedCornerShape(22.dp)
    val cardGround = when {
        selectedLook == LOOK_PIXELFALL && darkPreview -> Color(0xFF0A0712)
        selectedLook == LOOK_PIXELFALL -> Color(0xFFF0EAFF)
        selectedLook == LOOK_FLOATING_GLOWS && darkPreview -> Color(0xFF080710)
        selectedLook == LOOK_FLOATING_GLOWS -> Color(0xFFF6ECFA)
        darkPreview -> Color(0xFF0E0E12)
        else -> Color(0xFFF5F5F8)
    }
    val ink = if (darkPreview) Color.White else Color(0xFF121216)
    val subInk = if (darkPreview) Color.White.copy(alpha = 0.64f) else Color(0xFF525260)
    val accent = when (selectedLook) {
        LOOK_PIXELFALL -> Color(0xFF8E5BFF)
        LOOK_FLOATING_GLOWS -> Color(0xFFE056A8)
        else -> if (darkPreview) Color(0xFFE4E4EC) else Color(0xFF202028)
    }
    val editorialSerif = remember { FontFamily(Font(R.font.vs_bodoni_moda_italic)) }
    val owner = listenerName.trim().ifBlank { "Your" }

    // Mini real-app viewport: actual backdrop + Home Top Picks heading + floating MiniPlayer bar.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardGround)
            .border(
                BorderStroke(
                    width = 1.dp,
                    color = ink.copy(alpha = 0.16f),
                ),
                cardShape,
            ),
    ) {
        when (selectedLook) {
            LOOK_PIXELFALL -> PixelfallSurface(
                palette = ONBOARDING_PIXELFALL_PALETTE,
                layout = if (darkPreview) PixelfallLayout.PAGE else PixelfallLayout.PAGE_LIGHT,
                motion = StyleMotion.SUBTLE,
                intensity = StyleIntensity.MEDIUM,
                running = true,
                playing = true,
                modifier = Modifier.matchParentSize(),
            )
            LOOK_FLOATING_GLOWS -> Canvas(Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF7B4DFF).copy(alpha = if (darkPreview) 0.45f else 0.28f), Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.15f),
                        radius = size.width * 0.72f,
                    ),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.15f, size.height * 0.15f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFE056A8).copy(alpha = if (darkPreview) 0.34f else 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.45f),
                        radius = size.width * 0.65f,
                    ),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * 0.88f, size.height * 0.45f),
                )
            }
            else -> Unit
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Actual Home section header style (editorial serif in Floating Glows, bold SF in Pixelfall/Minimal).
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = if (selectedLook == LOOK_FLOATING_GLOWS) "TOP PICKS " else "Top Picks ",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.W800,
                    letterSpacing = if (selectedLook == LOOK_FLOATING_GLOWS) 0.8.sp else (-0.3).sp,
                    color = ink,
                )
                Text(
                    text = "for You",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = if (selectedLook == LOOK_FLOATING_GLOWS) editorialSerif else MaterialTheme.typography.titleMedium.fontFamily,
                        fontWeight = if (selectedLook == LOOK_FLOATING_GLOWS) FontWeight.Normal else FontWeight.W700,
                    ),
                    color = if (selectedLook == LOOK_FLOATING_GLOWS) accent else subInk,
                )
            }

            // Two mini Top Picks shelf tiles.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf(
                    "$owner's Mix" to accent,
                    "On Repeat" to Color(0xFF3E7BFA),
                ).forEach { (title, tileAccent) ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ink.copy(alpha = if (darkPreview) 0.10f else 0.06f))
                            .border(
                                1.dp,
                                ink.copy(alpha = if (selectedLook == LOOK_PIXELFALL) 0.18f else 0.10f),
                                RoundedCornerShape(14.dp),
                            )
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Brush.linearGradient(listOf(tileAccent, tileAccent.copy(alpha = 0.45f)))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.W700,
                            color = ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Real floating MiniPlayer bar showing actual Enhanced Liquid Glass vs standard pill.
            val miniShape = CircleShape
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .then(
                        if (enhancedGlass) {
                            Modifier
                                .glassPane(miniShape, GlassOpticsPresets.surface(darkPreview), cardGround)
                                .glassEdge(miniShape, dark = darkPreview)
                                .clip(miniShape)
                        } else {
                            Modifier
                                .clip(miniShape)
                                .background(if (darkPreview) Color(0xFF1D1D24) else Color.White.copy(alpha = 0.92f))
                                .border(1.dp, ink.copy(alpha = 0.10f), miniShape)
                        },
                    )
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Brush.linearGradient(listOf(accent, Color(0xFFE056A8)))),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Now Playing",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.W700,
                        color = ink,
                        maxLines = 1,
                    )
                    Text(
                        text = "${themeMode.label} · " + if (enhancedGlass) "Enhanced Glass" else "Standard",
                        style = MaterialTheme.typography.labelSmall,
                        color = subInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (enhancedGlass) ink.copy(alpha = 0.16f) else accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (enhancedGlass) ink else Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.AudioPage(
    isLast: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val quality by AppSettings.audioQualityWifi.collectAsState()
    val syncedLyrics by AppSettings.syncedLyrics.collectAsState()
    val animatedCover by AppSettings.animatedCanvas.collectAsState()
    val qualities = AudioQuality.entries

    Spacer(Modifier.height(14.dp))
    BackButton(onBack)
    Spacer(Modifier.height(16.dp))
    Title(stringResource(R.string.onboarding_audio_title))
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.onboarding_audio_body),
        style = MaterialTheme.typography.bodyLarge,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = Color.White.copy(alpha = 0.74f),
    )
    Spacer(Modifier.height(16.dp))

    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionLabel(stringResource(R.string.onboarding_preview_label))
        OnboardingAudioPreviewCard(
            quality = quality,
            syncedLyrics = syncedLyrics,
            animatedCover = animatedCover,
        )

        SectionLabel(stringResource(R.string.onboarding_quality_label))
        qualities.forEach { entry ->
            val selected = entry == quality
            FrostedChoiceRow(
                title = entry.label,
                subtitle = entry.detail,
                badge = entry.hourly,
                selected = selected,
                onClick = {
                    AppSettings.setAudioQualityWifi(entry)
                    AppSettings.setAudioQualityCellular(entry)
                },
            )
        }

        FrostedToggleRow(
            title = stringResource(R.string.synced_lyrics),
            subtitle = stringResource(R.string.synced_lyrics_subtitle),
            checked = syncedLyrics,
            onCheckedChange = AppSettings::setSyncedLyrics,
        )

        FrostedToggleRow(
            title = stringResource(R.string.animated_cover_art),
            subtitle = stringResource(R.string.animated_cover_art_subtitle),
            checked = animatedCover,
            onCheckedChange = AppSettings::setAnimatedCanvas,
        )
    }

    Spacer(Modifier.height(14.dp))
    PillButton(
        label = stringResource(if (isLast) R.string.onboarding_finish else R.string.onboarding_next),
        onClick = onNext,
        primary = true,
    )
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun OnboardingAudioPreviewCard(
    quality: AudioQuality,
    syncedLyrics: Boolean,
    animatedCover: Boolean,
) {
    val shape = RoundedCornerShape(20.dp)
    val transition = rememberInfiniteTransition(label = "audioPreview")
    val previewProgress by transition.animateFloat(
        initialValue = 0.34f,
        targetValue = 0.66f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scrubberProgress",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.12f))
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (syncedLyrics) {
            Text(
                text = "Lights up word by word as it's sung ›",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.shinyTextOverlay(enabled = true),
            )
        }
        ThinSlider(
            value = previewProgress,
            onValueChange = {},
            bestPartWindow = 0.55f..0.72f,
            idleHeight = 6.dp,
            activeHeight = 6.dp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "1:24",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.HighQuality,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = quality.label.uppercase() + if (animatedCover) " · CANVAS" else "",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.W700,
                    color = Color.White.copy(alpha = 0.88f),
                )
            }
            Text(
                text = "-2:08",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = Color.White.copy(alpha = 0.74f),
        fontWeight = FontWeight.W600,
    )
}

@Composable
private fun FrostedOptionChips(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color.White else Color.White.copy(alpha = 0.14f))
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.W700,
                    color = if (selected) Color.Black else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun FrostedChoiceRow(
    title: String,
    subtitle: String,
    badge: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = if (selected) 0.22f else 0.10f))
            .border(
                BorderStroke(1.dp, Color.White.copy(alpha = if (selected) 0.75f else 0.14f)),
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.W700,
                color = Color.White,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = badge,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f),
            fontWeight = FontWeight.W600,
        )
    }
}

@Composable
private fun FrostedToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.12f))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.W700,
                color = Color.White,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.70f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IosSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun ColumnScope.ConnectPage(
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onSkip: () -> Unit,
) {
    Spacer(Modifier.height(16.dp))
    BackButton(onBack)
    Spacer(Modifier.height(20.dp))
    Title(stringResource(R.string.onboarding_connect_title))
    Spacer(Modifier.height(14.dp))
    Text(
        text = stringResource(R.string.onboarding_connect_body),
        style = MaterialTheme.typography.bodyLarge,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        color = Color.White.copy(alpha = 0.72f),
    )

    Spacer(Modifier.weight(1f))

    PillButton(
        label = stringResource(R.string.onboarding_sign_in_google),
        onClick = onSignIn,
        primary = true,
        leading = {
            Image(
                painter = painterResource(Res.drawable.ic_google_g),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
    )
    Spacer(Modifier.height(12.dp))
    PillButton(
        label = stringResource(R.string.onboarding_skip_sign_in),
        onClick = onSkip,
        primary = false,
    )
    Spacer(Modifier.height(16.dp))
}

/** Replay's heading, scaled up: the one line each page exists to say. */
@Composable
private fun Title(text: String) {
    val style = MaterialTheme.typography.displayLarge.copy(
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-1.2).sp,
    )
    if (LocalUiEffects.current.blurText) {
        BlurText(
            text = text,
            style = style,
            color = Color.White,
        )
    } else {
        Text(
            text = text,
            style = style,
            color = Color.White,
        )
    }
}

/**
 * The name, set in the heading's own face and weight so what you type reads
 * as part of the page rather than a form on top of it.
 */
@Composable
private fun NameField(value: String, onValueChange: (String) -> Unit, onDone: () -> Unit) {
    val style = MaterialTheme.typography.displayLarge.copy(
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.6).sp,
        color = Color.White,
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .then(
                if (enhancedGlass()) {
                    Modifier.glassPane(CircleShape, GlassOpticsPresets.clear(true), glassFloorColor())
                } else {
                    Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                },
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = stringResource(R.string.onboarding_name_hint),
                style = style,
                color = Color.White.copy(alpha = 0.38f),
                maxLines = 1,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { onDone() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * A full-width capsule. Primary is white on the backdrop; secondary is frosted white.
 */
@Composable
private fun PillButton(
    label: String,
    onClick: () -> Unit,
    primary: Boolean,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 900f), label = "pillScale")
    val alpha by animateFloatAsState(if (enabled) 1f else 0.4f, tween(180), label = "pillAlpha")
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .clip(CircleShape)
            .background(if (primary) Color.White else Color.White.copy(alpha = 0.16f))
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontSize = 17.sp,
            fontWeight = FontWeight.W700,
            color = if (primary) Color.Black else Color.White,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = ViolenceIcons.ChevronRight,
            contentDescription = stringResource(R.string.onboarding_back),
            tint = Color.White,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { scaleX = -1f },
        )
    }
}

private val ONBOARDING_PIXELFALL_PALETTE = PixelfallPalette(
    highlight = 0xFFE0B3FF.toInt(),
    soft = 0xFFB57BFF.toInt(),
    vivid = 0xFF7C4DFF.toInt(),
    deepGlow = 0xFF28124D.toInt(),
    floor = 0xFF0A0712.toInt(),
)

private const val LOOK_PIXELFALL = 0
private const val LOOK_FLOATING_GLOWS = 1
private const val LOOK_MINIMAL = 2

private const val PAGE_NAME = 0
private const val PAGE_STYLE = 1
private const val PAGE_AUDIO = 2
private const val PAGE_CONNECT = 3

/** Long enough for a full name; the party server keeps the first 80. */
private const val NAME_LIMIT = 40

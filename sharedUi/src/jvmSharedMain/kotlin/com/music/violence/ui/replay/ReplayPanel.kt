package com.music.violence.ui.replay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.violence.data.model.CARD_ART_PX
import com.music.violence.data.model.artworkAt
import com.music.violence.ui.components.ShimmerBox
import com.music.violence.ui.icons.ViolenceIcons
import com.music.violence.ui.violencestyle.PixelfallLayout
import com.music.violence.ui.violencestyle.PixelfallSurface
import com.music.violence.ui.violencestyle.StyleIntensity
import com.music.violence.ui.violencestyle.ViolencePixelfall
import com.music.violence.ui.violencestyle.pageGlass
import java.util.Locale

/** Who leads the listening, for the strip at the foot of the [ReplayPanel]. */
data class ReplayPanelLead(
    val title: String,
    val subtitle: String,
    /** The covers drawn overlapping beside the words, front to back; an artist's picture reads best first. */
    val covers: List<String?>,
    val onClick: () -> Unit,
)

/**
 * The way in to Replay at the head of the redesigned Library: the headline figure, itself made of
 * Pixelfall, over a strip naming who led the listening.
 *
 * It takes the place of a sideways row of cards, of which only the first was ever on screen.
 *
 * [pageFall] draws the Pixelfall already falling behind the page, in the root's coordinates, where
 * there is one. The card is then a pane of glass over it (see [pageGlass]), dark or pale with the
 * app's theme, and the number the same fall brought forward out of the pane: toward white on a dark
 * page and deepened on a light one, in the same place, at the same moment. Without it the card is
 * solid and dark whatever the theme, and the number gets a fall of its own, made from [pixelfall].
 */
@Composable
fun ReplayPanel(
    title: String,
    figure: String,
    caption: String,
    lead: ReplayPanelLead?,
    pixelfall: ViolencePixelfall,
    onClick: () -> Unit,
    onFigureClick: () -> Unit,
    modifier: Modifier = Modifier,
    pageFall: (DrawScope.() -> Unit)? = null,
) {
    // Only the pane over the page's fall follows the theme; the solid card is dark in both.
    val light = pageFall != null && MaterialTheme.colorScheme.onBackground.luminance() < 0.5f
    val ink = if (light) LightInk else Color.White
    Column(
        modifier
            .fillMaxWidth()
            .then(
                if (pageFall != null) {
                    Modifier.pageGlass(PanelShape, light)
                } else {
                    Modifier
                        .clip(PanelShape)
                        .background(PanelGround)
                        .border(1.dp, Color.White.copy(alpha = 0.12f), PanelShape)
                },
            )
            .clickable(onClick = onClick)
            .padding(PANEL_PADDING),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title.uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.W700,
                letterSpacing = 1.6.sp,
                color = ink.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = ViolenceIcons.ChevronRight,
                contentDescription = null,
                tint = ink.copy(alpha = 0.82f),
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        // The foot room keeps the rounded corner of the press area off the first letter of the caption.
        Column(Modifier.fillMaxWidth().clip(InnerShape).clickable(onClick = onFigureClick).padding(bottom = 6.dp)) {
            PixelFigure(
                text = com.music.violence.ui.effects.rememberNumberTickerText(figure),
                pixelfall = pixelfall,
                pageFall = pageFall,
                light = light,
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.bodyMedium,
                color = ink.copy(alpha = 0.86f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (lead != null) {
            Spacer(Modifier.height(12.dp))
            LeadStrip(lead, light)
        }
    }
}

/**
 * [text] as large as it comes, shrunk only if it would not fit across, with Pixelfall falling inside
 * the glyphs and nowhere else.
 *
 * The letters are drawn first, then the fall over them in a layer that keeps only what lands on ink
 * already there ([BlendMode.SrcIn]). Both happen in an off-screen layer of their own, so what is
 * "already there" is the letters and not the card behind them.
 *
 * With [pageFall] the fall is the page's, moved back by where the letters are, so that it stays put
 * while the page scrolls the card across it, then lifted toward white, or on a [light] page toward
 * black, to stand clear of the same fall seen through the glass around it. Otherwise it is a surface of the figure's own, in the
 * light page's toning, whose colours are lifted enough to read on the dark card from the top of a
 * glyph to its foot, and at full intensity: at this size anything gentler barely seems to move.
 */
@Composable
private fun PixelFigure(
    text: String,
    pixelfall: ViolencePixelfall,
    pageFall: (DrawScope.() -> Unit)?,
    light: Boolean,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val full = LocalTextStyle.current.merge(
            fontSize = FIGURE_SIZE,
            lineHeight = FIGURE_SIZE * 1.05f,
            fontWeight = FontWeight.W900,
            letterSpacing = FIGURE_TRACKING,
        )
        val measurer = rememberTextMeasurer()
        val width = remember(text, full, measurer) {
            measurer.measure(text, full, softWrap = false, maxLines = 1).size.width
        }
        val scale = if (width > 0) (constraints.maxWidth.toFloat() / width).coerceAtMost(1f) else 1f
        var position by remember { mutableStateOf(Offset.Zero) }
        Box(
            Modifier
                .onGloballyPositioned { position = it.positionInRoot() }
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            Text(
                text = text,
                style = full.copy(
                    fontSize = FIGURE_SIZE * scale,
                    lineHeight = FIGURE_SIZE * 1.05f * scale,
                    letterSpacing = FIGURE_TRACKING * scale,
                ),
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
            Box(
                Modifier.matchParentSize().drawWithContent {
                    drawIntoCanvas { canvas ->
                        canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { blendMode = BlendMode.SrcIn })
                        if (pageFall != null) {
                            translate(-position.x, -position.y) { pageFall() }
                            drawRect(if (light) FigureDeepen else FigureLift)
                        } else {
                            drawContent()
                        }
                        canvas.restore()
                    }
                },
            ) {
                if (pageFall == null) {
                    PixelfallSurface(
                        palette = pixelfall.palette,
                        layout = PixelfallLayout.PAGE_LIGHT,
                        motion = pixelfall.motion,
                        intensity = StyleIntensity.HIGH,
                        running = pixelfall.running,
                        playing = pixelfall.playing,
                        // Taller than the figure, so the coloured upper part of the fall is what fills it.
                        modifier = Modifier
                            .fillMaxWidth()
                            .wrapContentHeight(Alignment.Top, unbounded = true)
                            .height(FIGURE_FALL * scale),
                    )
                }
            }
        }
    }
}

/** The covers that led, overlapping, and whose they are. */
@Composable
private fun LeadStrip(lead: ReplayPanelLead, light: Boolean) {
    val ink = if (light) LightInk else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(StripShape)
            .background(Color.White.copy(alpha = if (light) 0.45f else 0.10f))
            .clickable(onClick = lead.onClick)
            .padding(10.dp),
    ) {
        Box(Modifier.size(width = COVER + COVER_STEP * (lead.covers.size - 1).coerceAtLeast(0), height = COVER)) {
            // Last drawn is on top: the row is laid back to front so that the first cover leads.
            lead.covers.indices.reversed().forEach { index ->
                Box(
                    Modifier
                        .offset(x = COVER_STEP * index)
                        .size(COVER)
                        .clip(CircleShape)
                        .background(Color(0xFF2A2A33))
                        .border(2.dp, if (light) Color.White else PanelGround.copy(alpha = 1f), CircleShape),
                ) {
                    AsyncImage(
                        model = lead.covers[index].artworkAt(CARD_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().padding(2.dp).clip(CircleShape),
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = lead.title,
                style = MaterialTheme.typography.titleSmall,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = lead.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ink.copy(alpha = 0.76f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Holds the panel's place while the listening history is still being read. */
@Composable
fun ReplayPanelSkeleton(modifier: Modifier = Modifier) {
    ShimmerBox(modifier = modifier.fillMaxWidth().height(SKELETON_HEIGHT), shape = PanelShape)
}

private val PanelShape = RoundedCornerShape(26.dp)
private val StripShape = RoundedCornerShape(18.dp)
private val InnerShape = RoundedCornerShape(12.dp)
private val PanelGround = Color(0xE6090910)

/** Type on the pale pane of a light page. */
private val LightInk = Color(0xFF15151B)

/** What parts the page's fall in the figure from the same fall behind the pane around it. */
private val FigureLift = Color.White.copy(alpha = 0.62f)
private val FigureDeepen = Color.Black.copy(alpha = 0.46f)
private val PANEL_PADDING = 20.dp
private val FIGURE_SIZE = 108.sp
private val FIGURE_TRACKING = (-5).sp

/** How tall the fall inside the figure is drawn, against a figure at its full size. */
private val FIGURE_FALL = 190.dp
private val COVER = 40.dp
private val COVER_STEP = 24.dp

/** About what a full panel measures, so the shelves under it do not jump when it lands. */
private val SKELETON_HEIGHT = 272.dp

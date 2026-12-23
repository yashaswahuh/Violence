package com.music.violence.ui.replay

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import com.music.violence.ui.eglass.DropdownMenu
import com.music.violence.ui.eglass.DropdownMenuItem
import com.music.violence.ui.eglass.GlassSurfaceButton
import com.music.violence.ui.eglass.enhancedGlass
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.violence.R
import com.music.violence.data.model.ROW_ART_PX
import com.music.violence.data.model.artworkAt
import com.music.violence.data.stats.MonthLeader
import com.music.violence.data.stats.ReplayPeriod
import com.music.violence.data.stats.ReplaySummary
import com.music.violence.ui.components.PAGE_GUTTER
import com.music.violence.ui.components.SparklingOcean
import com.music.violence.ui.icons.ViolenceIcons
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// The Replay page's pieces, laid out the way Apple Music lays out its own: a
// year to choose, a tab for each month of it, and each chart as a shelf.

// ── Which stretch ───────────────────────────────────────────────────────────

/** The years the Replay can be opened on, newest first. This year is always one. */
internal fun replayYears(months: List<YearMonth>, today: LocalDate): List<Int> =
    (months.map { it.year } + today.year).distinct().sortedDescending()

/** The months of [year] that get a tab: those with listening in them, and the current one. */
internal fun replayMonthTabs(months: List<YearMonth>, year: Int, today: LocalDate): List<YearMonth> =
    (months + YearMonth.from(today)).filter { it.year == year }.distinct().sorted()

/**
 * The date a pick of [month] is held as. Null for the current one, so that
 * "this month" still means this month after the calendar turns.
 */
internal fun monthAnchor(month: YearMonth, today: LocalDate): LocalDate? =
    if (month == YearMonth.from(today)) null else month.atDay(1)

/** As [monthAnchor], for a whole year. */
internal fun yearAnchor(year: Int, today: LocalDate): LocalDate? =
    if (year == today.year) null else LocalDate.of(year, 12, 31)

private val PAGE_EDGE = PAGE_GUTTER + 4.dp

@Composable
private fun pageLocale(): Locale = LocalContext.current.resources.configuration.locales[0]

private fun monthName(month: YearMonth, pattern: String, locale: Locale): String =
    DateTimeFormatter.ofPattern(pattern, locale).format(month.atDay(1))
        .replaceFirstChar { it.titlecase(locale) }

@Composable
internal fun ReplayHeader(
    state: ReplayState,
    onSelect: (ReplayPeriod, LocalDate?) -> Unit,
    dark: Boolean,
) {
    val textColor = if (dark) Color.White else Color.Black
    Column {
        Spacer(Modifier.height(48.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = PAGE_EDGE),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.replay),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.W800,
                color = textColor,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            ReplayScopeMenu(state, onSelect, textColor)
        }
        // A week and all time are not parts of a year, so they have no months.
        if (state.period == ReplayPeriod.THIS_YEAR || state.period == ReplayPeriod.THIS_MONTH) {
            Spacer(Modifier.height(8.dp))
            ReplayMonthStrip(state, onSelect, textColor)
        }
        Spacer(Modifier.height(18.dp))
    }
}

/** The pill beside the title: a year, or one of the two stretches that are not one. */
@Composable
private fun ReplayScopeMenu(
    state: ReplayState,
    onSelect: (ReplayPeriod, LocalDate?) -> Unit,
    textColor: Color,
) {
    var open by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val week = stringResource(R.string.replay_this_week)
    val allTime = stringResource(R.string.all_time)
    val currentLabel = when (state.period) {
        ReplayPeriod.THIS_WEEK -> week
        ReplayPeriod.ALL_TIME -> allTime
        else -> state.anchor.year.toString()
    }
    Box {
        if (enhancedGlass()) {
            GlassSurfaceButton(
                onClick = { open = true },
                contentColor = textColor,
                contentPadding = PaddingValues(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                minHeight = 36.dp,
            ) {
                Text(
                    text = currentLabel,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                )
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
            }
        } else {
            Row(
                Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(textColor.copy(alpha = 0.12f))
                    .clickable { open = true }
                    .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = currentLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor,
                    maxLines = 1,
                )
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = textColor)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun pick(period: ReplayPeriod, anchor: LocalDate?) {
                open = false
                onSelect(period, anchor)
            }
            replayYears(state.months, today).forEach { year ->
                DropdownMenuItem(
                    text = { Text(year.toString()) },
                    onClick = { pick(ReplayPeriod.THIS_YEAR, yearAnchor(year, today)) },
                )
            }
            DropdownMenuItem(text = { Text(week) }, onClick = { pick(ReplayPeriod.THIS_WEEK, null) })
            DropdownMenuItem(text = { Text(allTime) }, onClick = { pick(ReplayPeriod.ALL_TIME, null) })
        }
    }
}

/** "2026  Jan  Feb  …": the whole year, then each of its months. */
@Composable
private fun ReplayMonthStrip(
    state: ReplayState,
    onSelect: (ReplayPeriod, LocalDate?) -> Unit,
    textColor: Color,
) {
    val today = LocalDate.now()
    val locale = pageLocale()
    val year = state.anchor.year
    val months = replayMonthTabs(state.months, year, today)
    val selected = if (state.period == ReplayPeriod.THIS_YEAR) {
        0
    } else {
        months.indexOf(YearMonth.from(state.anchor)) + 1
    }
    val rowState = rememberLazyListState()
    // The chosen tab is kept in sight, with its neighbour showing before it.
    LaunchedEffect(year, selected, months.size) {
        rowState.animateScrollToItem((selected - 2).coerceAtLeast(0))
    }
    LazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = PAGE_EDGE - 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item("year") {
            ReplayTab(year.toString(), selected == 0, textColor) {
                onSelect(ReplayPeriod.THIS_YEAR, yearAnchor(year, today))
            }
        }
        itemsIndexed(months, key = { _, month -> month.toString() }) { index, month ->
            ReplayTab(monthName(month, "MMM", locale), selected == index + 1, textColor) {
                onSelect(ReplayPeriod.THIS_MONTH, monthAnchor(month, today))
            }
        }
    }
}

@Composable
private fun ReplayTab(label: String, selected: Boolean, textColor: Color, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = if (selected) FontWeight.W800 else FontWeight.W500,
        color = textColor.copy(alpha = if (selected) 1f else 0.5f),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    )
}

/** What the shelf titles call this stretch, or null where "of …" reads wrong. */
@Composable
internal fun replayPeriodName(summary: ReplaySummary): String? = when (summary.period) {
    ReplayPeriod.THIS_YEAR -> summary.anchor.year.toString()
    ReplayPeriod.THIS_MONTH -> monthName(
        YearMonth.from(summary.anchor),
        if (summary.anchor.year == LocalDate.now().year) "MMMM" else "MMMM yyyy",
        pageLocale(),
    )
    else -> null
}

// ── Hero ────────────────────────────────────────────────────────────────────

/** The card at the top of the page, which opens the stories. */
@Composable
internal fun ReplayHero(
    period: ReplayPeriod,
    /** Laid over what is behind the card in place of its orange, or null for the orange. */
    veil: Color? = null,
    onClick: () -> Unit,
) {
    val sentence = stringResource(
        when (period) {
            ReplayPeriod.THIS_WEEK -> R.string.replay_hero_week
            ReplayPeriod.THIS_MONTH -> R.string.replay_hero_month
            ReplayPeriod.THIS_YEAR -> R.string.replay_hero_year
            ReplayPeriod.ALL_TIME -> R.string.replay_hero_all
        },
    )
    val headline = buildAnnotatedString {
        append(sentence)
        val name = "Replay"
        val at = sentence.indexOf(name)
        if (at >= 0) {
            addStyle(SpanStyle(color = Color.White.copy(alpha = 0.72f)), 0, sentence.length)
            addStyle(SpanStyle(color = Color.White), at, at + name.length)
        }
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = PAGE_EDGE), Alignment.Center) {
        Box(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            // The card is the sea: the one place the page is allowed to be a picture, and the
            // first thing seen of your year. (Over Pixelfall it is a touch deeper so the fall
            // behind the page still reads as the page's, not the card's.)
            SparklingOcean(shade = if (veil == null) 0.30f else 0.42f, glitter = 0.9f)
            Column(
                Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.W800,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(percent = 50))
                        // On the veil a dark pill is lost against the fall, so it is a light one there.
                        .background(
                            if (veil == null) Color.Black.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.18f),
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(ViolenceIcons.Play, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.replay_highlight_reel),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

// ── Shelves ─────────────────────────────────────────────────────────────────

@Composable
internal fun ReplayShelfTitle(text: String, dark: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.W800,
        color = if (dark) Color.White else Color.Black,
        modifier = Modifier.padding(start = PAGE_EDGE, end = PAGE_EDGE, top = 28.dp, bottom = 14.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Shelf(
    state: LazyListState = rememberLazyListState(),
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = PAGE_EDGE),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
        content = content,
    )
}

@Composable
private fun ShelfArtwork(url: String?, title: String, size: Dp, shape: Shape) {
    if (url != null) {
        AsyncImage(
            model = url.artworkAt(if (size > 100.dp) SHELF_ART_PX else ROW_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(shape),
        )
    } else {
        InitialTile(title, size, shape)
    }
}

private fun minutesText(context: android.content.Context, ms: Long): String =
    context.resources.getQuantityString(
        R.plurals.replay_minutes_unit,
        (ms / 60_000).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        formatMinutes(ms),
    )

/** Tall portraits with the rank over them. */
@Composable
internal fun TopArtistShelf(rows: List<ReplayRow>, onClick: (ReplayRow) -> Unit) {
    val context = LocalContext.current
    Shelf {
        items(rows, key = { it.rank }) { row ->
            Box(
                Modifier
                    .width(228.dp)
                    .height(304.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF2A2A2E))
                    .clickable { onClick(row) },
            ) {
                if (row.artworkUrl != null) {
                    AsyncImage(
                        model = row.artworkUrl.artworkAt(SHELF_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // Ink at both ends, where the number and the name are.
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.3f to Color.Transparent,
                            0.6f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.75f),
                        ),
                    ),
                )
                Text(
                    text = row.rank.toString(),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.W800,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 8.dp),
                )
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = row.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.W700,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = minutesText(context, row.ms),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

/** Songs four to a column, paged sideways. */
@Composable
internal fun TopSongShelf(rows: List<ReplayRow>, dark: Boolean, onClick: (ReplayRow) -> Unit) {
    val context = LocalContext.current
    Shelf {
        items(rows.chunked(SONGS_PER_COLUMN), key = { it.first().rank }) { column ->
            Column(Modifier.fillParentMaxWidth(COLUMN_SHARE)) {
                column.forEach { row ->
                    ShelfSongRow(
                        artworkUrl = row.artworkUrl,
                        rank = row.rank,
                        eyebrow = null,
                        title = row.title,
                        detail = listOfNotNull(
                            row.subtitle,
                            context.replayCount(row.plays, R.plurals.replay_play_count),
                        ).joinToString(" • "),
                        dark = dark,
                    ) { onClick(row) }
                }
            }
        }
    }
}

@Composable
private fun ShelfSongRow(
    artworkUrl: String?,
    rank: Int?,
    eyebrow: String?,
    title: String,
    detail: String,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val textColor = if (dark) Color.White else Color.Black
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShelfArtwork(artworkUrl, title, 52.dp, RoundedCornerShape(6.dp))
        Spacer(Modifier.width(14.dp))
        if (rank != null) {
            Text(
                text = rank.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W700,
                color = textColor,
                modifier = Modifier.width(30.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            if (eyebrow != null) {
                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.W700,
                    color = textColor.copy(alpha = 0.5f),
                    maxLines = 1,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = textColor.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Square sleeves, each with its rank, name, artist and minutes under it. */
@Composable
internal fun TopAlbumShelf(rows: List<ReplayRow>, dark: Boolean, onClick: (ReplayRow) -> Unit) {
    val context = LocalContext.current
    val textColor = if (dark) Color.White else Color.Black
    Shelf {
        items(rows, key = { it.rank }) { row ->
            Column(
                Modifier
                    .width(ALBUM_COVER)
                    .clickable { onClick(row) },
            ) {
                ShelfArtwork(row.artworkUrl, row.title, ALBUM_COVER, RoundedCornerShape(8.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    text = row.rank.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.W700,
                    color = textColor,
                )
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                listOfNotNull(row.subtitle, minutesText(context, row.ms)).forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The leading genres in one dark card, each fainter than the one above. */
@Composable
internal fun TopGenresCard(rows: List<ReplayRow>) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_EDGE)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF161618))
            .background(Brush.linearGradient(0f to Color(0x99FF5A36), 0.5f to Color.Transparent)),
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
            rows.forEachIndexed { index, row ->
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.W800,
                    color = Color.White.copy(alpha = (1f - index * 0.17f).coerceAtLeast(0.25f)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Each month's most played artist, in a circle. */
@Composable
internal fun ArtistsByMonthShelf(
    leaders: List<MonthLeader>,
    dark: Boolean,
    onOpenArtist: (String?, String) -> Unit,
) {
    val locale = pageLocale()
    val textColor = if (dark) Color.White else Color.Black
    Shelf {
        items(leaders.filter { it.artist != null }, key = { it.month.toString() }) { leader ->
            val artist = leader.artist ?: return@items
            Column(
                Modifier
                    .width(ALBUM_COVER)
                    .clickable { onOpenArtist(artist.browseId, artist.title) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ShelfArtwork(artist.artworkUrl, artist.title, ALBUM_COVER, CircleShape)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = monthName(leader.month, "MMMM", locale).uppercase(locale),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.W700,
                    color = textColor.copy(alpha = 0.55f),
                )
                Text(
                    text = artist.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Each month's most played song. */
@Composable
internal fun SongsByMonthShelf(
    leaders: List<MonthLeader>,
    dark: Boolean,
    onPlay: (MonthLeader) -> Unit,
) {
    val locale = pageLocale()
    Shelf {
        items(leaders.chunked(MONTHS_PER_COLUMN), key = { it.first().month.toString() }) { column ->
            Column(Modifier.fillParentMaxWidth(COLUMN_SHARE)) {
                column.forEach { leader ->
                    ShelfSongRow(
                        artworkUrl = leader.song.song.thumbnailUrl,
                        rank = null,
                        eyebrow = monthName(leader.month, "MMMM", locale).uppercase(locale),
                        title = leader.song.song.title,
                        detail = leader.song.song.artist,
                        dark = dark,
                    ) { onPlay(leader) }
                }
            }
        }
    }
}

private val ALBUM_COVER = 164.dp
private const val SHELF_ART_PX = 600
private const val SONGS_PER_COLUMN = 4
private const val MONTHS_PER_COLUMN = 3

/** A column stops short of the edge, so the next one shows there is more. */
private const val COLUMN_SHARE = 0.9f

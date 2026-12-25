package com.ozyern.exhale.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.ui.AspectRatioFrameLayout
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.AlbumCanvasEnabledKey
import com.ozyern.exhale.constants.DataSaverEnabledKey
import com.ozyern.exhale.db.entities.Song
import com.ozyern.exhale.ui.component.LocalPageCovered
import com.ozyern.exhale.ui.component.NavigationTitle
import com.ozyern.exhale.ui.ios.compat.Icon
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.player.CanvasArtworkPlayer
import com.ozyern.exhale.ui.player.softened
import com.ozyern.exhale.ui.theme.LocalPageMetrics
import com.ozyern.exhale.ui.utils.plusStart
import com.ozyern.exhale.ui.utils.bleedStart
import com.ozyern.exhale.ui.utils.bounceClick
import com.ozyern.exhale.ui.utils.resize
import com.ozyern.exhale.ui.utils.sharedArtworkSource
import com.ozyern.exhale.utils.rememberPreference
import com.ozyern.exhale.viewmodels.TopPick
import com.ozyern.exhale.viewmodels.TopPickKind
import com.ozyern.exhale.viewmodels.TopPickMood
import kotlin.math.abs

/** Width over height: the cards are a 3:4 portrait. */
private const val CARD_RATIO = 0.75f

/** Share of the row a card takes, so the next one shows past it. */
private const val CARD_FRACTION = 0.60f
private val CardMaxWidth = 280.dp

/** The same measures for a row of [SongPickCard]s. */
internal const val SONG_PICK_FRACTION = CARD_FRACTION
internal val SongPickMaxWidth = CardMaxWidth

private val CardShape = RoundedCornerShape(12.dp)
private const val COVER_PX = 720
private const val FACE_PX = 480

/** The artist or release line on a photo card. */
private val PhotoEyebrow = Color.White.copy(alpha = 0.62f)

/** Home's lead row: a new release, stations, a mood and artists picked for this listener. */
internal fun LazyListScope.topPicksShelf(
    deps: HomeSectionDeps,
    title: String,
    picks: List<TopPick>,
    listenerName: String?,
    onPlay: (TopPick, String) -> Unit,
) {
    if (picks.isEmpty()) return
    item(key = "top_picks", contentType = "top_picks") {
        val row = rememberLazyListState()
        val outer = LocalArtworkScrolling.current
        val pageScrolling by rememberUpdatedState(deps.isScrolling)
        val scrolling = remember(row, outer) { { outer() || pageScrolling() || row.isScrollInProgress } }
        Column(Modifier.animateItem()) {
            CompositionLocalProvider(
                LocalPageMetrics provides LocalPageMetrics.current.copy(gutter = 20.dp, headerTop = 0.dp, headerBottom = 4.dp),
            ) {
                NavigationTitle(title = title)
            }
            BoxWithConstraints {
                val cardWidth = minOf(maxWidth * CARD_FRACTION, CardMaxWidth)
                CompositionLocalProvider(LocalArtworkScrolling provides scrolling) {
                    LazyRow(
                        state = row,
                        contentPadding = PaddingValues(horizontal = 20.dp).plusStart(deps.sideInset),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth().bleedStart(deps.sideInset),
                    ) {
                        itemsIndexed(
                            picks,
                            key = { index, pick -> "$index:${pick.kind}:${pick.title}" },
                            contentType = { _, pick -> pick.kind },
                        ) { _, pick ->
                            TopPick(pick, listenerName, cardWidth, deps, onPlay)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopPick(pick: TopPick, listenerName: String?, width: Dp, deps: HomeSectionDeps, onPlay: (TopPick, String) -> Unit) {
    val words = cardWords(pick, listenerName)
    val albumId = pick.albumId
    if (pick.kind == TopPickKind.LATEST_RELEASE && albumId != null) {
        val album = remember(pick) {
            AlbumItem(
                browseId = albumId,
                playlistId = pick.albumPlaylistId.orEmpty(),
                title = pick.title,
                artists = pick.artistName?.let { listOf(Artist(it, null)) },
                year = pick.subtitle.toIntOrNull(),
                thumbnail = pick.images.firstOrNull().orEmpty(),
            )
        }
        HomePopMenu(
            pop = HomePop.Yt(album),
            deps = deps,
            thumbnailUrl = album.thumbnail,
            title = pick.title,
            subtitle = pick.artistName.orEmpty(),
            onClick = { deps.openYtItem(album) },
        ) {
            TopPickCard(pick, words, Modifier.width(width))
        }
    } else {
        TopPickCard(pick, words, Modifier.width(width).bounceClick { onPlay(pick, words.title) })
    }
}

/** One song on a Top Picks card: its cover running on behind the artist, the title and the album. */
@Composable
internal fun SongPickCard(song: Song, modifier: Modifier = Modifier) {
    val artist = song.artists.firstOrNull()?.name.orEmpty()
    val pick = remember(song) {
        TopPick(
            kind = TopPickKind.NEW_RELEASE_MIX,
            title = song.song.title,
            artistName = artist,
            images = listOfNotNull(song.song.thumbnailUrl),
            albumId = song.album?.id,
        )
    }
    TopPickCard(pick, CardWords(artist, song.song.title, song.album?.title.orEmpty()), modifier)
}

/** What a card says: a small coloured line, the title, and an optional line under it. */
private class CardWords(val eyebrow: String, val title: String, val subtitle: String = "")

@Composable
private fun cardWords(pick: TopPick, listenerName: String?): CardWords {
    val artist = pick.artistName.orEmpty()
    return when (pick.kind) {
        TopPickKind.LATEST_RELEASE ->
            CardWords(stringResource(R.string.top_pick_new_from, artist), pick.title, pick.subtitle)
        TopPickKind.PERSONAL_STATION -> CardWords(
            stringResource(R.string.top_pick_made_for_you),
            listenerName?.substringBefore(' ')?.takeIf { it.isNotBlank() }
                ?.let { stringResource(R.string.top_pick_named_station, it) }
                ?: stringResource(R.string.top_pick_your_station),
        )
        TopPickKind.MOOD -> {
            val (name, line) = (pick.mood ?: TopPickMood.FEEL_GOOD).words()
            CardWords(stringResource(R.string.top_pick_mood_for_you), stringResource(name), stringResource(line))
        }
        TopPickKind.ARTIST_AND_SIMILAR ->
            CardWords(stringResource(R.string.top_pick_featuring, artist), stringResource(R.string.top_pick_and_similar, artist))
        TopPickKind.FEATURED_ARTIST ->
            CardWords(stringResource(R.string.top_pick_featuring, artist), pick.title, pick.subtitle)
        TopPickKind.NEW_RELEASE_MIX ->
            CardWords(stringResource(R.string.top_pick_made_for_you), pick.title, pick.subtitle)
        TopPickKind.DISCOVERY_STATION ->
            CardWords(stringResource(R.string.top_pick_made_for_you), stringResource(R.string.top_pick_discovery_station))
    }
}

internal fun TopPickMood.words(): Pair<Int, Int> = when (this) {
    TopPickMood.ENERGY -> R.string.mood_energy to R.string.mood_energy_line
    TopPickMood.RELAX -> R.string.mood_relax to R.string.mood_relax_line
    TopPickMood.FEELING_BLUE -> R.string.mood_feeling_blue to R.string.mood_feeling_blue_line
    TopPickMood.FEEL_GOOD -> R.string.mood_feel_good to R.string.mood_feel_good_line
    TopPickMood.FOCUS -> R.string.mood_focus to R.string.mood_focus_line
    TopPickMood.HEARTBREAK -> R.string.mood_heartbreak to R.string.mood_heartbreak_line
    TopPickMood.LOVE -> R.string.mood_love to R.string.mood_love_line
}

@Composable
private fun TopPickCard(pick: TopPick, words: CardWords, modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(CARD_RATIO)
            .clip(CardShape)
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), CardShape)
            .background(Color(0xFF1C1C1E)),
    ) {
        val eyebrow = when (pick.kind) {
            TopPickKind.PERSONAL_STATION -> {
                PersonalStationArt(Modifier.fillMaxSize())
                Color(0xFFFFD2DA)
            }
            TopPickKind.DISCOVERY_STATION -> {
                DiscoveryStationArt(Modifier.fillMaxSize())
                Color(0xFFCDBDFF)
            }
            TopPickKind.MOOD -> {
                val mood = pick.mood ?: TopPickMood.FEEL_GOOD
                MoodArt(mood, Modifier.fillMaxSize())
                mood.eyebrow
            }
            TopPickKind.ARTIST_AND_SIMILAR -> {
                val palette = collagePalette(pick.artistName.orEmpty())
                ArtistCollage(pick.images, palette, Modifier.fillMaxSize())
                palette.eyebrow
            }
            TopPickKind.LATEST_RELEASE, TopPickKind.NEW_RELEASE_MIX -> {
                ReleaseArt(pick)
                PhotoEyebrow
            }
            TopPickKind.FEATURED_ARTIST -> {
                AsyncImage(
                    model = pick.images.firstOrNull()?.croppedAt(COVER_PX * 3 / 4, COVER_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0.45f to Color.Transparent,
                            0.72f to Color.Black.copy(alpha = 0.45f),
                            1f to Color.Black.copy(alpha = 0.82f),
                        ),
                    ),
                )
                PhotoEyebrow
            }
        }
        if (pick.kind.drawn) {
            Icon(
                painter = painterResource(R.drawable.exhale_logo),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp).size(26.dp),
            )
        }
        Caption(words, eyebrow)
    }
}

/** A cover drawn by the app carries its mark; a photo or an album cover does not. */
private val TopPickKind.drawn: Boolean
    get() = this == TopPickKind.PERSONAL_STATION || this == TopPickKind.DISCOVERY_STATION ||
        this == TopPickKind.MOOD || this == TopPickKind.ARTIST_AND_SIMILAR

@Composable
private fun BoxScope.Caption(words: CardWords, eyebrow: Color) {
    Column(
        Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        CaptionLine(words.eyebrow, eyebrow, 13.sp, 16.sp, maxLines = 1)
        CaptionLine(words.title, Color.White, 17.sp, 21.sp, maxLines = 2, weight = FontWeight.SemiBold)
        if (words.subtitle.isNotBlank()) CaptionLine(words.subtitle, Color.White.copy(alpha = 0.86f), 13.sp, 16.sp, maxLines = 2)
    }
}

@Composable
private fun CaptionLine(text: String, color: Color, size: TextUnit, line: TextUnit, maxLines: Int, weight: FontWeight = FontWeight.Normal) =
    Text(
        text = text,
        color = color,
        fontSize = size,
        lineHeight = line,
        fontWeight = weight,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )

/**
 * A release: the cover whole, as a square at the top, its lower edge running on out of focus behind
 * the caption. Where the release has a moving cover it plays over the still.
 */
@Composable
private fun BoxScope.ReleaseArt(pick: TopPick) {
    val url = pick.images.firstOrNull()
    val context = LocalContext.current
    val backdrop = remember(url, context) {
        url?.let { ImageRequest.Builder(context).data(it.croppedAt(160)).transformations(CoverFoot).build() }
    }
    AsyncImage(
        model = backdrop,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.42f),
    )
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(0.6f to Color.Black.copy(alpha = 0.08f), 1f to Color.Black.copy(alpha = 0.38f)),
        ),
    )
    var moving by remember(pick) { mutableStateOf(false) }
    val covered by animateFloatAsState(if (moving) 1f else 0f, tween(500), label = "releaseMotion")
    AsyncImage(
        model = url?.croppedAt(COVER_PX),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .sharedArtworkSource(pick.albumId, url)
            .fillMaxWidth()
            .aspectRatio(1f)
            .footFade { 1f - covered },
    )
    if (pick.kind == TopPickKind.LATEST_RELEASE) {
        ReleaseMotion(pick, Modifier.fillMaxWidth().aspectRatio(1f).footFade { covered }, onMoving = { moving = it })
    }
}

/** Dissolves the last stretch of a cover into what is under it, instead of a hard line. */
private fun Modifier.footFade(alpha: () -> Float): Modifier = this
    .graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
        this.alpha = alpha()
    }
    .drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(0.78f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

/**
 * The release's moving cover. Its player is built only once the page is at rest and let go while the
 * player covers Home; a scroll just pauses it.
 */
@Composable
private fun ReleaseMotion(pick: TopPick, modifier: Modifier, onMoving: (Boolean) -> Unit) {
    val (enabled) = rememberPreference(AlbumCanvasEnabledKey, false)
    val (dataSaver) = rememberPreference(DataSaverEnabledKey, false)
    if (!enabled || dataSaver) return
    val canvas = rememberAlbumCanvas(pick.title, pick.artistName)
    val artwork = canvas.artwork ?: return
    val scrolling = LocalArtworkScrolling.current
    val covered = LocalPageCovered.current
    var mounted by remember { mutableStateOf(false) }
    LaunchedEffect(scrolling, covered) {
        snapshotFlow { covered() to scrolling() }.collect { (hidden, busy) ->
            if (hidden) {
                mounted = false
                onMoving(false)
            } else if (!busy) {
                mounted = true
            }
        }
    }
    if (!mounted) return
    CanvasArtworkPlayer(
        primaryUrl = artwork.animated,
        fallbackUrl = artwork.videoUrl,
        isPlaying = !scrolling(),
        onExhausted = { onMoving(false); canvas.onError() },
        onReady = { canvas.onReady(); onMoving(true) },
        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        modifier = modifier,
    )
}

private class CollagePalette(val top: Color, val bottom: Color, val eyebrow: Color)

private val CollagePalettes = listOf(
    CollagePalette(Color(0xFF8F3F00), Color(0xFFFF6A0F), Color(0xFFFFC48A)),
    CollagePalette(Color(0xFF2D8A20), Color(0xFF4FD22C), Color(0xFFCBFFA3)),
    CollagePalette(Color(0xFF173E9E), Color(0xFF2F7BFF), Color(0xFFC0D8FF)),
    CollagePalette(Color(0xFF4A1E99), Color(0xFF8A4BFF), Color(0xFFDCC8FF)),
    CollagePalette(Color(0xFF0B6E6E), Color(0xFF14B8A6), Color(0xFFB5FFF3)),
    CollagePalette(Color(0xFF8E1426), Color(0xFFF0364F), Color(0xFFFFC4CC)),
)

/** An artist keeps the same colours every day. */
private fun collagePalette(name: String): CollagePalette = CollagePalettes[abs(name.hashCode() % CollagePalettes.size)]

/** Centre x and y as shares of the card, and the diameter as a share of its width. */
private class Circle(val x: Float, val y: Float, val diameter: Float)

private val CollageSlots = listOf(
    listOf(Circle(0.5f, 0.34f, 0.66f)),
    listOf(Circle(0.40f, 0.28f, 0.60f), Circle(0.72f, 0.52f, 0.36f)),
    listOf(Circle(0.37f, 0.257f, 0.594f), Circle(0.76f, 0.48f, 0.333f), Circle(0.457f, 0.608f, 0.29f)),
)

/** The artist in a large circle with up to two related artists in smaller ones beneath it. */
@Composable
private fun ArtistCollage(images: List<String>, palette: CollagePalette, modifier: Modifier) {
    BoxWithConstraints(modifier.background(Brush.verticalGradient(listOf(palette.top, palette.bottom)))) {
        val slots = CollageSlots.getOrNull(images.size - 1) ?: return@BoxWithConstraints
        slots.zip(images).forEach { (slot, url) ->
            val diameter = maxWidth * slot.diameter
            AsyncImage(
                model = url.croppedAt(if (slot.diameter > 0.5f) COVER_PX else FACE_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset(x = maxWidth * slot.x - diameter / 2, y = maxHeight * slot.y - diameter / 2)
                    .size(diameter)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.18f)),
            )
        }
    }
}

private val GoogleSize = Regex("""=w\d+-h\d+[^/?]*$""")

/** Asks Google's image server to crop around the subject, which a centre crop of a wide banner misses. */
private fun String.croppedAt(width: Int, height: Int = width): String =
    if (GoogleSize.containsMatchIn(this)) replace(GoogleSize, "=w$width-h$height-p-l90-rj") else resize(width, height)

/** The lower part of a cover, shrunk and blurred once as it loads. */
private object CoverFoot : Transformation() {
    private const val STRIP = 0.4f
    private const val WIDTH = 48

    override val cacheKey = "coverFoot:$STRIP:$WIDTH"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val source = if (input.config == Bitmap.Config.HARDWARE) input.copy(Bitmap.Config.ARGB_8888, false) else input
        val top = (source.height * (1f - STRIP)).toInt().coerceIn(0, source.height - 1)
        val strip = Bitmap.createBitmap(source, 0, top, source.width, source.height - top)
        val height = (strip.height * WIDTH / source.width).coerceAtLeast(4)
        return softened(Bitmap.createScaledBitmap(strip, WIDTH, height, true), radius = 3, passes = 3)
    }
}

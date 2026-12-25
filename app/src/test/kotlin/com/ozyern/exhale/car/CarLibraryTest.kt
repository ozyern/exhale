package com.ozyern.exhale.car

import android.content.Context
import android.net.Uri
import androidx.car.app.model.Action
import androidx.car.app.model.GridSection
import androidx.car.app.model.RowSection
import androidx.car.app.model.SectionedItemTemplate
import androidx.car.app.model.Tab
import androidx.car.app.model.TabContents
import androidx.car.app.model.TabTemplate
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ozyern.exhale.R
import com.ozyern.exhale.db.InternalDatabase
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.db.entities.Event
import com.ozyern.exhale.db.entities.PlaylistEntity
import com.ozyern.exhale.db.entities.Song
import com.ozyern.exhale.extensions.metadata
import com.ozyern.exhale.extensions.toMediaItem
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.search.CatalogueSearch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CarLibraryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val database = MusicDatabase(Room.inMemoryDatabaseBuilder(context, InternalDatabase::class.java).allowMainThreadQueries().build())
    private val downloaded = HashSet<String>()
    private val library = CarLibrary(
        context,
        database,
        object : OfflineSongs {
            override fun downloadedIds() = downloaded
            override suspend fun cached() = emptyList<Song>()
        },
        CatalogueSearch(context, database),
    ) { false }
    private val voice = VoiceResolver(database, library)

    @After
    fun close() = database.close()

    private fun save(id: String, title: String, artist: String, liked: Boolean = false, played: Boolean = false) = runBlocking {
        val cover = "https://covers.example/$id.jpg"
        database.withTransaction {
            insert(MediaMetadata(id, title, listOf(MediaMetadata.Artist("artist-$artist", artist)), 200, thumbnailUrl = cover))
        }
        val song = database.song(id).first()!!.song
        val now = LocalDateTime.now()
        database.withTransaction {
            update(song.copy(inLibrary = now, liked = liked, likedDate = if (liked) now else null, totalPlayTime = if (played) 90_000 else 0))
            if (played) insert(Event(songId = id, timestamp = now.minusHours(1), playTime = 90_000))
        }
    }

    private fun children(id: String, queue: List<IndexedValue<MediaItem>> = emptyList()) =
        runBlocking { library.children(id) { queue } }

    private fun List<MediaItem>.titled(text: String) = single { it.mediaMetadata.title == text }

    private val MediaItem.group get() = mediaMetadata.extras?.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE)

    @Test
    fun fourTabsWithIcons() {
        val tabs = children(CarNodes.ROOT)
        assertEquals(listOf("home", "library", "downloads", "queue"), tabs.map { it.mediaId })
        tabs.forEach { tab ->
            val icon = tab.mediaMetadata.artworkUri!!
            assertEquals("android.resource", icon.scheme)
            assertNotEquals(0, context.resources.getIdentifier(icon.lastPathSegment, "drawable", context.packageName))
        }
    }

    @Test
    fun everyListAnswersWithNothingSavedAndNoSignal() {
        val lists = CarNodes.TABS + listOf("song", "album", "artist", "playlist", "playlist/LP_LIKED", "youtube_playlist/x", "search/abc", "gone", "")
        lists.forEach { id ->
            children(id).forEach { item ->
                assertNotNull(id, item.mediaMetadata.isBrowsable)
                assertNotNull(id, item.mediaMetadata.isPlayable)
                assertTrue(id, !item.mediaMetadata.title.isNullOrBlank())
            }
        }
        CarNodes.TABS.forEach { assertTrue(it, children(it).isNotEmpty()) }
        assertNull(runBlocking { library.selection("top_pick/0") })
        assertNull(runBlocking { voice.resolve(VoiceRequest.Anything) })
        assertNull(runBlocking { voice.resolve(VoiceRequest.Search("abc")) })
    }

    @Test
    fun homeLeadsWithShelvesThenRecentSongs() {
        save("a", "Numb", "Linkin Park", played = true)
        val home = children(CarNodes.HOME)
        val again = home.first { it.mediaId == "listen_again/a" }
        val recent = home.first { it.mediaId == "recent/a" }
        assertEquals(context.getString(R.string.home_listen_again), again.group)
        assertEquals(CarLibrary.GRID, again.mediaMetadata.extras!!.getInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM))
        assertEquals(CarLibrary.LIST, recent.mediaMetadata.extras!!.getInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM))
        assertEquals("content", again.mediaMetadata.artworkUri!!.scheme)
    }

    @Test
    fun favoritesOpenOnShuffleAndPlay() {
        save("a", "Numb", "Linkin Park", liked = true)
        save("b", "Faint", "Linkin Park", liked = true)
        save("c", "Other", "Someone")
        val node = "playlist/${PlaylistEntity.LIKED_PLAYLIST_ID}"
        val rows = children(node)
        assertEquals(listOf("$node/__shuffle__", "$node/__play__"), rows.take(2).map { it.mediaId })
        assertEquals(setOf("$node/a", "$node/b"), rows.drop(2).map { it.mediaId }.toSet())
        val picked = runBlocking { library.selection("$node/a", 5_000) }!!
        assertEquals("a", picked.items[picked.index].mediaId)
        assertEquals(5_000, picked.positionMs)
        assertNotNull(picked.items.first().metadata)
        assertEquals(2, runBlocking { library.selection("$node/__shuffle__") }!!.items.size)
    }

    @Test
    fun downloadsHoldWhatIsOnThePhone() {
        save("a", "Numb", "Linkin Park")
        save("b", "Faint", "Linkin Park")
        downloaded += "a"
        val rows = children(CarNodes.DOWNLOADS)
        assertEquals(listOf("downloads/__shuffle__", "downloads/__play__", "downloads/a"), rows.map { it.mediaId })
        assertEquals(
            MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED,
            rows.last().mediaMetadata.extras!!.getLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS),
        )
    }

    @Test
    fun queueRowsRememberTheirPlace() {
        save("a", "Numb", "Linkin Park")
        val song = runBlocking { database.song("a").first()!!.toMediaItem() }
        val rows = children(CarNodes.QUEUE, listOf(IndexedValue(4, song)))
        assertEquals("queue/4/a", rows.single().mediaId)
        assertEquals("4", CarNodes.parse("queue/4/a").container)
    }

    @Test
    fun voiceFindsTheLibraryWithNoSignal() = runBlocking {
        save("a", "Numb", "Linkin Park", liked = true)
        save("b", "Short n' Sweet", "Sabrina Carpenter")
        assertEquals("a", voice.resolve(VoiceRequest.parse("play my favorites on Exhale"))!!.items.single().mediaId)
        assertEquals("a", voice.resolve(VoiceRequest.parse("play Linkin Park"))!!.items.first().mediaId)
        assertEquals("b", voice.resolve(VoiceRequest.parse("play short n sweet on exhale"))!!.items.first().mediaId)
    }

    @Test
    fun searchIdsSurviveAnyWords() {
        val id = CarNodes.child(CarNodes.search("AC/DC & más"), "xyz")
        assertEquals(CarNode("search", "AC/DC & más", "xyz"), CarNodes.parse(id))
    }

    @Test
    fun coversAreUniqueAndSigned() {
        val a = CarArtwork.uri(context, "https://covers.example/a.jpg")!!
        val b = CarArtwork.uri(context, "https://covers.example/b.jpg")!!
        assertNotEquals(a, b)
        assertEquals("https://covers.example/a.jpg", CarArtwork.sourceOf(context, a))
        val forged = Uri.Builder().scheme("content").authority(a.authority)
            .appendPath(a.pathSegments[0]).appendPath(b.pathSegments[1]).build()
        assertNull(CarArtwork.sourceOf(context, forged))
        assertNull(CarArtwork.uri(context, null))
    }

    @Test
    fun strangersAreTurnedAway() {
        assertTrue(CarCallers.isTrusted(context, context.packageName, 12_345))
        assertEquals(false, CarCallers.isTrusted(context, "com.example.stranger", 12_345))
        assertEquals(false, CarCallers.isTrusted(context, "com.google.android.projection.gearhead", 12_345))
    }

    @Test
    fun strangersControlPlaybackButCannotBrowse() {
        val granted = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
        val stranger = CarCallers.sessionCommands(false, granted)
        assertEquals(granted, CarCallers.sessionCommands(true, granted))
        assertTrue(stranger.contains(SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT))
        listOf(
            SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN,
            SessionCommand.COMMAND_CODE_LIBRARY_GET_ITEM,
            SessionCommand.COMMAND_CODE_LIBRARY_SUBSCRIBE,
            SessionCommand.COMMAND_CODE_LIBRARY_SEARCH,
            SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT,
        ).forEach { assertEquals(false, stranger.contains(it)) }
    }

    @Test
    fun templatesAcceptEveryTab() {
        save("a", "Numb", "Linkin Park", liked = true, played = true)
        downloaded += "a"
        val items = CarItems(context) {}
        CarNodes.TABS.forEach { active ->
            val list = SectionedItemTemplate.Builder()
            items.sections(children(active)).forEach { list.addSection(it) }
            list.addAction(searchButton(context) {})
            val tabs = TabTemplate.Builder(object : TabTemplate.TabCallback {}).setHeaderAction(Action.APP_ICON)
            CarNodes.TABS.forEach {
                tabs.addTab(Tab.Builder().setContentId(it).setTitle(it).setIcon(carIcon(context, R.drawable.car_home)).build())
            }
            tabs.setActiveTabContentId(active).setTabContents(TabContents.Builder(list.build()).build()).build()
        }
        val home = items.sections(children(CarNodes.HOME))
        assertTrue(home.first() is GridSection)
        assertTrue(home.last() is RowSection)
        playerTemplate(context) {}
    }
}

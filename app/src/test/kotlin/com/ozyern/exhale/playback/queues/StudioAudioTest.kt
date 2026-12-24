package com.ozyern.exhale.playback.queues

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import com.ozyern.exhale.models.MediaMetadata
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioAudioTest {

    private fun video(title: String, artist: String = "Winter Choir", seconds: Int = 214) = MediaMetadata(
        id = "video000001", title = title, artists = listOf(MediaMetadata.Artist(null, artist)),
        duration = seconds, musicVideoType = "MUSIC_VIDEO_TYPE_OMV",
    )

    private fun song(title: String, artist: String = "Winter Choir", seconds: Int? = 213, type: String = "MUSIC_VIDEO_TYPE_ATV") =
        SongItem(
            id = "song0000001", title = title, artists = listOf(Artist(artist, null)),
            duration = seconds, musicVideoType = type, thumbnail = "",
        )

    @Test
    fun `finds the recording behind an official video`() {
        assertTrue(StudioAudio.matches(video("First Snow"), song("First Snow")))
        assertTrue(StudioAudio.matches(video("Winter Choir - First Snow (Official Video)"), song("First Snow")))
        assertTrue(StudioAudio.matches(video("First Snow", seconds = 300), song("First Snow", seconds = 213)))
    }

    @Test
    fun `leaves other recordings alone`() {
        assertFalse(StudioAudio.matches(video("First Snow (Live)"), song("First Snow")))
        assertFalse(StudioAudio.matches(video("First Snow"), song("First Snow (Remix)")))
        assertFalse(StudioAudio.matches(video("First Snow"), song("First Snow", artist = "Someone Else")))
        assertFalse(StudioAudio.matches(video("First Snow"), song("Last Snow")))
        assertFalse(StudioAudio.matches(video("First Snow"), song("First Snow", seconds = 420)))
        assertFalse(StudioAudio.matches(video("First Snow"), song("First Snow", type = "MUSIC_VIDEO_TYPE_OMV")))
    }
}

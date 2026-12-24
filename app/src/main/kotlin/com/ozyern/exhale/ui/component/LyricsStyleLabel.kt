package com.ozyern.exhale.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.LyricsAnimationStyle

@Composable
fun lyricsStyleLabel(style: LyricsAnimationStyle): String = when (style) {
    LyricsAnimationStyle.FLAMINGO -> stringResource(R.string.lyrics_style_flamingo)
    LyricsAnimationStyle.NONE -> stringResource(R.string.none)
    LyricsAnimationStyle.FADE -> stringResource(R.string.fade)
    LyricsAnimationStyle.GLOW -> stringResource(R.string.glow)
    LyricsAnimationStyle.SLIDE -> stringResource(R.string.slide)
    LyricsAnimationStyle.KARAOKE -> stringResource(R.string.karaoke)
    LyricsAnimationStyle.STUDIO -> stringResource(R.string.lyrics_style_studio)
    LyricsAnimationStyle.STUDIO_V2 -> stringResource(R.string.lyrics_style_studio_letter)
    LyricsAnimationStyle.STANDARD -> stringResource(R.string.lyrics_animation_standard)
    LyricsAnimationStyle.EXHALE_1 -> stringResource(R.string.exhale_1)
    LyricsAnimationStyle.LYRICS_V2 -> stringResource(R.string.lyrics_v2_fluid)
    LyricsAnimationStyle.METRO_LYRICS -> stringResource(R.string.lyrics_animation_metro)
    LyricsAnimationStyle.ARCHIVE_TUNE -> stringResource(R.string.lyrics_animation_karaoke_apple)
    LyricsAnimationStyle.STAR_CRAWL -> stringResource(R.string.lyrics_animation_star_crawl)
    LyricsAnimationStyle.MELODY -> "Melody"
    LyricsAnimationStyle.VINTAGE_VINYL -> stringResource(R.string.lyrics_style_vintage_vinyl)
}

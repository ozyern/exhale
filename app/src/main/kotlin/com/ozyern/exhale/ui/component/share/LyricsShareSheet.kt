/*
 * Adapted from BitChord (https://github.com/kushagrasinghx/BitChord), Copyright (c) kushagrasinghx, GPLv3
 *
 * Changes for Exhale (2026, ozyern, GPL-3.0): a dialog in Exhale's own surfaces rather than
 * BitChord's player drawer; the still card only, as Exhale's lyrics menu already offers a video;
 * Save goes to Pictures/Exhale.
 */

package com.ozyern.exhale.ui.component.share

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.LyricsCardLogoKey
import com.ozyern.exhale.utils.ComposeToImage
import com.ozyern.exhale.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The picked lines, drawn, with the two things you can do to the picture. Opens on the 9:16
 * story, which is what these are mostly made for; the card cut to its lines is one tap away.
 * The preview is the very bitmap Save and Share write, so what is sent is what was seen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsShareSheet(
    request: LyricsShareCardRequest,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var story by remember(request) { mutableStateOf(true) }
    // Remembered across shares: someone who takes the mark off wants it off.
    val (showLogo, setShowLogo) = rememberPreference(LyricsCardLogoKey, true)
    var image by remember(request) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(request) { mutableStateOf(false) }
    var saved by remember(request) { mutableStateOf(false) }
    var busy by remember(request) { mutableStateOf(false) }

    LaunchedEffect(request, story, showLogo) {
        image = null
        failed = false
        saved = false
        runCatching { renderLyricsShareCard(context, request, story, showLogo) }
            .onSuccess { image = it }
            .onFailure { failed = true }
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF1C1C1E))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.share_lyrics),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
            )

            // Story / Card.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PlainFill)
                    .padding(3.dp),
            ) {
                listOf(true to R.string.lyrics_share_story, false to R.string.lyrics_share_card).forEach { (isStory, label) ->
                    val selected = story == isStory
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                            .clickable { story = isStory }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(label), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // The card is only as tall as its lines, so the frame follows it.
            val bitmap = image
            val ratio = bitmap?.let { it.width.toFloat() / it.height } ?: (9f / 16f)
            val previewH = (LocalConfiguration.current.screenHeightDp * 0.42f).dp
            val preview = Modifier
                .fillMaxWidth()
                .wrapContentWidth()
                .height(previewH)
                .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                .clip(RoundedCornerShape(18.dp))
            if (bitmap == null) {
                Box(preview.background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
                    if (!failed) CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp, color = Color.White.copy(alpha = 0.75f))
                }
            } else {
                Image(bitmap = bitmap.asImageBitmap(), contentDescription = stringResource(R.string.share_as_image), modifier = preview)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(PlainFill)
                    .toggleable(value = showLogo, role = Role.Switch, onValueChange = setShowLogo)
                    .padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.lyrics_share_show_logo), color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Switch(checked = showLogo, onCheckedChange = null)
            }

            if (failed) {
                Text(
                    text = stringResource(R.string.lyrics_share_failed),
                    color = Color(0xFFFF6961),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SheetButton(
                    label = stringResource(if (saved) R.string.lyrics_share_saved else R.string.save),
                    enabled = bitmap != null && !busy && !saved,
                    accent = false,
                    modifier = Modifier.weight(1f),
                ) {
                    val drawn = bitmap ?: return@SheetButton
                    busy = true
                    scope.launch {
                        val done = runCatching {
                            withContext(Dispatchers.IO) {
                                ComposeToImage.saveBitmapAsFile(context, drawn, "exhale-lyrics-${System.currentTimeMillis()}")
                            }
                        }.isSuccess
                        busy = false
                        saved = done
                        failed = !done
                    }
                }
                SheetButton(
                    label = stringResource(R.string.share),
                    enabled = bitmap != null && !busy,
                    accent = true,
                    modifier = Modifier.weight(1f),
                ) {
                    val drawn = bitmap ?: return@SheetButton
                    busy = true
                    scope.launch {
                        val uri = runCatching {
                            withContext(Dispatchers.IO) {
                                ComposeToImage.saveBitmapAsFile(context, drawn, "exhale-lyrics-${System.currentTimeMillis()}")
                            }
                        }.getOrNull()
                        busy = false
                        if (uri == null) {
                            failed = true
                            return@launch
                        }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_lyrics)))
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetButton(label: String, enabled: Boolean, accent: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (accent) Color.White.copy(alpha = if (enabled) 1f else 0.4f) else PlainFill)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (accent) Color.Black else Color.White.copy(alpha = if (enabled) 1f else 0.5f),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** One fill for the sheet's plain controls. */
private val PlainFill = Color.White.copy(alpha = 0.10f)

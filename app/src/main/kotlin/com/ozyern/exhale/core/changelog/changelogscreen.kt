/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.core.changelog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.LocalPlayerAwareWindowInsets
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.component.ColorOsVersionText
import com.ozyern.exhale.ui.component.ExhaleGlowWordmark
import com.ozyern.exhale.ui.component.GlassCircleButton
import com.ozyern.exhale.ui.component.IosRefreshIndicator
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.UpdateArtwork
import com.ozyern.exhale.ui.component.frostedGlass
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.ios.compat.Text
import kotlinx.coroutines.launch

/**
 * What's new, as ColorOS 17 draws its update log: the Software Update page's artwork behind
 * everything (the GTA VI or gold one, with the icon), the glowing wordmark and the version, a row
 * of capsules for the earlier versions, and each part of the notes on its own pane of frosted
 * glass. The notes are the ones the app carries, so the page is whole offline; the copy on GitHub
 * replaces them when it arrives, and a pull fetches it again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogScreen(
    navController: NavController,
    @Suppress("UNUSED_PARAMETER") scrollBehavior: TopAppBarScrollBehavior,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val artwork = rememberLayerBackdrop()

    val versions = remember { ReleaseNotesSource.versions(context) }
    var selected by rememberSaveable {
        mutableStateOf(
            versions.firstOrNull { ReleaseNotesSource.compareVersions(it, ReleaseNotesSource.currentVersion) == 0 }
                ?: versions.firstOrNull(),
        )
    }
    // The notes per version: the bundled copy at once, the GitHub copy over it once fetched.
    val notes = remember { mutableStateMapOf<String, ReleaseNotes>() }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun refresh(version: String) {
        refreshing = true
        ReleaseNotesSource.remote(version)
            ?.let { ReleaseNotesParser.parse(version, it) }
            ?.takeIf { it.groups.isNotEmpty() }
            ?.let { notes[version] = it }
        refreshing = false
    }

    LaunchedEffect(selected) {
        val version = selected ?: return@LaunchedEffect
        if (version !in notes) {
            ReleaseNotesSource.bundled(context, version)?.let { notes[version] = ReleaseNotesParser.parse(version, it) }
            refresh(version)
        }
    }

    val pullState = rememberPullToRefreshState()
    val current = selected?.let { notes[it] }
    val bottomInset = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).asPaddingValues()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        UpdateArtwork(artwork, dim = 0.18f)
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassCircleButton(onClick = { navController.navigateUp() }, size = 44.dp) {
                    SymbolIcon(symbol = sf("chevron.left"), contentDescription = stringResource(R.string.back_content_desc))
                }
                Text(
                    stringResource(R.string.changelog_title),
                    color = Color.White,
                    fontFamily = OppoSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    modifier = Modifier.semantics { heading() },
                )
            }

            Box(
                Modifier.weight(1f).fillMaxWidth().pullToRefresh(
                    state = pullState,
                    isRefreshing = refreshing,
                    onRefresh = { selected?.let { scope.launch { refresh(it) } } },
                ),
            ) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + bottomInset.calculateBottomPadding()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    item(key = "header") { NotesHeader(selected ?: ReleaseNotesSource.currentVersion, current?.date) }
                    if (versions.size > 1) {
                        item(key = "versions") {
                            VersionCapsules(versions, selected) { selected = it }
                        }
                    }
                    when {
                        current == null -> item(key = "empty") {
                            GlassPane(artwork) {
                                Text(stringResource(R.string.error_loading_changelog), fontFamily = OppoSans, fontSize = 16.sp,
                                    color = Color.White.copy(alpha = 0.85f))
                            }
                        }
                        else -> {
                            current.intro?.let { intro ->
                                item(key = "intro-${current.version}") {
                                    GlassPane(artwork) {
                                        Text(richText(intro), fontFamily = OppoSans, fontSize = 17.sp, lineHeight = 25.sp,
                                            color = Color.White.copy(alpha = 0.92f))
                                    }
                                }
                            }
                            items(current.groups, key = { "${current.version}-${it.title}" }) { group ->
                                GroupPane(artwork, group)
                            }
                        }
                    }
                }
                IosRefreshIndicator(
                    state = pullState,
                    isRefreshing = refreshing,
                    color = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
    }
}

@Composable
private fun NotesHeader(version: String, date: String?) {
    Column(
        Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ExhaleGlowWordmark(fontSize = 56.sp)
        ColorOsVersionText(version, fontSize = 22.sp, modifier = Modifier.padding(top = 10.dp))
        if (date != null) {
            Text(date, fontFamily = OppoSans, fontSize = 14.sp, color = Color.White.copy(alpha = 0.62f),
                modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** The versions as ColorOS's capsule switch: the chosen one pale and solid, the rest clear glass. */
@Composable
private fun VersionCapsules(versions: List<String>, selected: String?, onSelect: (String) -> Unit) {
    LazyRow(
        Modifier.widthIn(max = 560.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
    ) {
        items(versions, key = { it }) { version ->
            val on = version == selected
            Box(
                Modifier
                    .height(36.dp)
                    .background(if (on) Color.White.copy(alpha = 0.86f) else Color.White.copy(alpha = 0.10f), CircleShape)
                    .then(if (on) Modifier else Modifier.border(0.6.dp, Color.White.copy(alpha = 0.22f), CircleShape))
                    .clickable { onSelect(version) }
                    .semantics { role = Role.RadioButton; this.selected = on }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(version, fontFamily = OppoSans, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = if (on) Color(0xFF141414) else Color.White)
            }
        }
    }
}

@Composable
private fun GlassPane(artwork: LayerBackdrop, content: @Composable () -> Unit) {
    Column(
        Modifier.widthIn(max = 560.dp).fillMaxWidth()
            .frostedGlass(artwork, RoundedCornerShape(28.dp))
            .padding(horizontal = 22.dp, vertical = 22.dp),
    ) { content() }
}

@Composable
private fun GroupPane(artwork: LayerBackdrop, group: NotesGroup) {
    GlassPane(artwork) {
        Text(group.title, fontFamily = OppoSans, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = Modifier.semantics { heading() })
        group.blocks.forEachIndexed { index, block ->
            when (block) {
                is NotesBlock.Heading -> Text(block.text, fontFamily = OppoSans, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White, modifier = Modifier.padding(top = if (index == 0) 12.dp else 18.dp))
                is NotesBlock.Paragraph -> Text(richText(block.text), fontFamily = OppoSans, fontSize = 15.sp, lineHeight = 22.sp,
                    color = Color.White.copy(alpha = 0.78f), modifier = Modifier.padding(top = 12.dp))
                is NotesBlock.Bullet -> Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.padding(top = 8.dp).size(5.dp).background(Color.White.copy(alpha = 0.7f), CircleShape))
                    Text(richText(block.text), fontFamily = OppoSans, fontSize = 15.sp, lineHeight = 22.sp,
                        color = Color.White.copy(alpha = 0.78f))
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

/** `**bold**` drawn as white semibold, the rest as is; backticks dropped. */
private fun richText(text: String): AnnotatedString = buildAnnotatedString {
    text.replace("`", "").split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Color.White)) { append(part) }
        else append(part)
    }
}

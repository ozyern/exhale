/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.R
import com.ozyern.exhale.rememberGlassConfigState
import com.ozyern.exhale.ui.component.LocalAppBackdrop
import com.ozyern.exhale.ui.component.LocalGlassEffectConfig
import com.ozyern.exhale.ui.component.OppoSans
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.backdrop.backdrops.layerBackdrop
import com.ozyern.exhale.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.theme.Doomsday
import kotlinx.coroutines.launch

/**
 * Setup, for a new install and once after an update: a welcome that asks for a name, starting from
 * [knownName], and one page with everything else.
 * [onFinished] gets the name and, when one was picked, the screen to open next.
 */
@Composable
fun SetupFlow(look: SetupLook, knownName: String, onFinished: (name: String, route: String?) -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf(knownName) }
    var next by rememberSaveable { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf(false) }
    val at = remember { Animatable(page.toFloat()) }
    val arrival = remember { Animatable(page.toFloat()) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    LaunchedEffect(page) {
        launch { at.animateTo(page.toFloat(), setupPageSpring()) }
        if (page == 1) arrival.animateTo(1f, spring(1f, 26f)) else arrival.snapTo(0f)
    }
    val finish: () -> Unit = {
        if (!leaving) {
            leaving = true
            focus.clearFocus()
            scope.launch {
                at.animateTo(2f, setupPageSpring())
                onFinished(name.trim(), next)
            }
        }
    }
    BackHandler(enabled = page == 1 && !leaving) { page = 0 }

    val welcomeShown by remember { derivedStateOf { at.value < 1f } }
    val choicesShown by remember { derivedStateOf { at.value > 0f } }
    CompositionLocalProvider(LocalGlassEffectConfig provides rememberGlassConfigState(artworkChromeDark = look.dark).config) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (welcomeShown || page == 0) {
                Box(Modifier.fillMaxSize().setupSlide(0) { at.value }) {
                    WelcomePage(look, name, { name = it }, onSkip = finish, onNext = {
                        focus.clearFocus()
                        page = 1
                    })
                }
            }
            if (choicesShown || page == 1) {
                Box(Modifier.fillMaxSize().setupSlide(1) { at.value }) {
                    ChoicesPage(look, arrival = { arrival.value }, next = next, onNext = { next = it }, onFinish = finish)
                }
            }
        }
    }
}

/** Page [index] of the stack: it comes in from the right with a rounded edge and gives a third of its way to the one after. */
private fun Modifier.setupSlide(index: Int, at: () -> Float): Modifier = graphicsLayer {
    val ahead = index - at()
    translationX = if (ahead > 0f) ahead * size.width else ahead * size.width / 3f
    if (ahead > 0.001f) {
        shape = RoundedCornerShape(topStart = 40.dp, bottomStart = 40.dp)
        clip = true
    }
}.drawWithContent {
    drawContent()
    val gone = (at() - index).coerceIn(0f, 1f)
    // What follows setup starts on black, so the last page goes down to it entirely.
    if (gone > 0f) drawRect(Color.Black, alpha = if (index == 1) gone else gone * 0.25f)
}

@Composable
private fun WelcomePage(look: SetupLook, name: String, onName: (String) -> Unit, onSkip: () -> Unit, onNext: () -> Unit) {
    val ink = AppTheme.colorScheme.onBackground
    val ground = rememberLayerBackdrop()
    val bloom = remember { Animatable(0f) }
    LaunchedEffect(Unit) { bloom.animateTo(1f, spring(1f, 18f)) }
    CompositionLocalProvider(LocalAppBackdrop provides ground) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().layerBackdrop(ground).background(if (look.dark) Color.Black else Color.White)) {
                SetupGround(look, welcome = true, Modifier.graphicsLayer { alpha = bloom.value })
            }
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = SetupInset)) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 150.dp, bottom = 140.dp)) {
                        Text(
                            stringResource(R.string.setup_wordmark),
                            fontFamily = OppoSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 78.sp,
                            lineHeight = 78.sp,
                            letterSpacing = (-1.5).sp,
                            color = ink.copy(alpha = if (look.dark) 0.46f else 0.34f),
                            modifier = Modifier.semantics { heading() },
                        )
                        Spacer(Modifier.height(36.dp))
                        NameField(name, onName, onNext)
                        Text(
                            stringResource(R.string.setup_privacy),
                            fontFamily = OppoSans,
                            fontSize = 14.sp,
                            lineHeight = 17.sp,
                            color = ink.copy(alpha = 0.6f),
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    SetupPill(stringResource(R.string.setup_skip), onSkip, Modifier.align(Alignment.TopEnd).padding(top = 22.dp), large = false)
                    SetupPill(
                        stringResource(R.string.get_started),
                        onNext,
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp).fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun NameField(name: String, onName: (String) -> Unit, onDone: () -> Unit) {
    val ink = AppTheme.colorScheme.onBackground
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(CircleShape)
            .background(AppTheme.colorScheme.primary.copy(alpha = 0.10f))
            .background(ink.copy(alpha = 0.05f))
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SymbolIcon(symbol = sf("person.fill"), contentDescription = null, size = 18.dp, tint = ink.copy(alpha = 0.5f))
        BasicTextField(
            value = name,
            onValueChange = { onName(it.take(MAX_NAME_LENGTH)) },
            singleLine = true,
            textStyle = TextStyle(fontFamily = OppoSans, fontSize = 17.sp, color = ink),
            cursorBrush = SolidColor(AppTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.weight(1f),
            decorationBox = { field ->
                if (name.isEmpty()) Text(stringResource(R.string.setup_name_hint), fontFamily = OppoSans, fontSize = 17.sp, color = ink.copy(alpha = 0.55f))
                field()
            },
        )
    }
}

private const val MAX_NAME_LENGTH = 40

@Composable
private fun ChoicesPage(
    look: SetupLook,
    arrival: () -> Float,
    next: String?,
    onNext: (String?) -> Unit,
    onFinish: () -> Unit,
) {
    val ink = AppTheme.colorScheme.onBackground
    val ground = rememberLayerBackdrop()
    val page = rememberLayerBackdrop()
    val scroll = rememberScrollState()
    val reveal = remember { SetupReveal() }
    Box(
        Modifier.fillMaxSize().pointerInput(reveal) {
            awaitEachGesture { reveal.origin = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position }
        },
    ) {
        // Cards lens the ground; Skip and Finish float higher and lens the cards as well.
        Box(Modifier.fillMaxSize().layerBackdrop(page), contentAlignment = Alignment.TopCenter) {
            SetupGround(look, welcome = false, Modifier.layerBackdrop(ground), reveal)
            CompositionLocalProvider(LocalAppBackdrop provides ground) {
                Column(
                    Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxSize()
                        .verticalScroll(scroll)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 64.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        stringResource(R.string.setup_theme),
                        fontFamily = OppoSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        lineHeight = 40.sp,
                        color = ink,
                        modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
                    )
                    Group(0, null, arrival) { ThemeGroup(look) }
                    Group(1, R.string.setup_glass, arrival) { GlassGroup(look.dark) }
                    Group(2, R.string.setup_accent_language, arrival) { AccentLanguageGroup(look) }
                    Group(3, R.string.setup_sources, arrival) { SourcesGroup() }
                    Group(4, R.string.setup_quality, arrival) { QualityGroup() }
                    Group(5, R.string.setup_permissions, arrival) { PermissionsGroup() }
                    Group(6, R.string.setup_extras, arrival) { ExtrasGroup(next, onNext) }
                }
            }
        }
        val shade = AppTheme.colorScheme.background.takeIf { look.dark } ?: Color(0xFFE6D3C7)
        Box(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    val held = (scroll.value / 48.dp.toPx()).coerceIn(0f, 1f)
                    drawRect(
                        Brush.verticalGradient(0f to shade, 0.68f to shade.copy(alpha = 0.93f), 1f to shade.copy(alpha = 0f)),
                        alpha = held,
                    )
                }
                .statusBarsPadding()
                .height(64.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.setup_theme),
                fontFamily = OppoSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                color = ink,
                modifier = Modifier.graphicsLayer { alpha = ((scroll.value - 40.dp.toPx()) / 24.dp.toPx()).coerceIn(0f, 1f) },
            )
        }
        CompositionLocalProvider(LocalAppBackdrop provides page) {
            SetupPill(
                stringResource(R.string.setup_skip),
                onFinish,
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 10.dp, end = 16.dp),
                large = false,
            )
            SetupPill(
                stringResource(R.string.setup_finish),
                onFinish,
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = SetupInset)
                    .padding(bottom = 18.dp)
                    .widthIn(max = 500.dp)
                    .fillMaxWidth(),
                tint = if (look.doomsday) Doomsday.EmeraldDeep.copy(alpha = 0.22f) else Color.Transparent,
            )
        }
    }
}

@Composable
private fun Group(index: Int, title: Int?, arrival: () -> Float, content: @Composable () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = SetupInset)
            .padding(top = if (title == null) 0.dp else 18.dp)
            .setupArrival(index, arrival),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (title != null) SetupLabel(stringResource(title), Modifier.semantics { heading() })
        content()
    }
}

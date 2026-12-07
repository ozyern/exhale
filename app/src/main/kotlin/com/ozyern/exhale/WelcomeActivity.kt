@file:OptIn(ExperimentalTextApi::class)

package com.ozyern.exhale

import com.ozyern.exhale.ui.component.sf
import com.ozyern.exhale.ui.component.SymbolIcon
import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Forum
import com.composables.sfsymbols.monochrome.SFEllipsisBubble
import com.ozyern.exhale.ui.ios.compat.Button
import androidx.compose.material3.ButtonDefaults
import com.ozyern.exhale.ui.ios.compat.Card
import androidx.compose.material3.CardDefaults
import com.ozyern.exhale.ui.ios.compat.Icon
import androidx.compose.material3.LargeFloatingActionButton
import com.ozyern.exhale.ui.ios.compat.ListItem
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.screens.onboarding.setupGlass
import com.ozyern.exhale.ui.ios.compat.Surface
import com.ozyern.exhale.ui.ios.compat.Switch
import com.ozyern.exhale.ui.ios.compat.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.ozyern.exhale.constants.IsFirstRunKey
import com.ozyern.exhale.ui.theme.ExhaleTheme
import com.ozyern.exhale.ui.utils.safeOpenUri
import com.ozyern.exhale.utils.dataStore
import com.ozyern.exhale.utils.get
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import androidx.datastore.preferences.core.edit

data class OnboardingPageInfo(
    val content: @Composable (onUpdateScrollState: (Boolean) -> Unit) -> Unit
)

class WelcomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Removed at once rather than faded: it is plain black, and so is the intro's first frame.
        installSplashScreen().setOnExitAnimationListener { it.remove() }
        super.onCreate(savedInstanceState)

        val isFirstRun = dataStore.get(IsFirstRunKey, true)
        val forceShow = intent.getBooleanExtra("FORCE_SHOW", false)

        if (!isFirstRun && !forceShow) {
            finishOnboarding()
            return
        }

        enableEdgeToEdge()
        setContent {
            ExhaleTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    com.ozyern.exhale.ui.screens.onboarding.SetupBackdrop()
                    WelcomePagerScreen(onFinished = {
                        lifecycleScope.launch {
                            dataStore.edit { it[IsFirstRunKey] = false }
                            if (forceShow) {
                                finish()
                            } else {
                                finishOnboarding()
                            }
                        }
                    })
                }
            }
        }
    }

    private fun finishOnboarding() {
        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_PLAY_INTRO, true))
        finish()
        // The intro picks up from the black splash; a window slide would break the handoff.
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}

@OptIn(ExperimentalTextApi::class)
val GoogleSansFlex = FontFamily(
    Font(
        resId = com.ozyern.exhale.R.font.google_sans_flex,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(400),
            FontVariation.width(100f),
            FontVariation.Setting("ROND", 100f)
        )
    )
)

@OptIn(ExperimentalTextApi::class)
@Composable
fun WelcomePagerScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    // Page changes travel on a spring with a little give, as ColorOS 17's "Living Flow" moves.
    val pageSpring = androidx.compose.animation.core.spring<Float>(
        dampingRatio = 0.82f,
        stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
    )

    val topCardShape =
        RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
    val middleCardShape = RoundedCornerShape(8.dp)
    val bottomCardShape =
        RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 24.dp, bottomEnd = 24.dp)


    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    var canInstallPackages by remember {
        mutableStateOf(
            if (BuildConfig.FLAVOR.contains("gms") && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
            } else true
        )
    }

    var isLastPageScrolledToEnd by remember { mutableStateOf(true) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    hasNotificationPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    canInstallPackages = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { isGranted ->
            hasNotificationPermission = isGranted
        }
    )

    val installParamsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canInstallPackages = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        }
    }

    val pages = listOf(
        OnboardingPageInfo(
            content = { _ ->
                WelcomeIntroPage()
            }
        ),
        OnboardingPageInfo(
            content = { _ ->
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.Start
                ) {
                    Spacer(modifier = Modifier.height(56.dp))

                    com.ozyern.exhale.ui.screens.onboarding.SetupHeader(
                        icon = rememberVectorPainter(Icons.Rounded.Notifications),
                        accent = Color(0xFFFF6B9A),
                        title = stringResource(com.ozyern.exhale.R.string.perm_required) + " " +
                            stringResource(com.ozyern.exhale.R.string.perm_permissions),
                        subtitle = stringResource(com.ozyern.exhale.R.string.perm_intro_text),
                    )

                    Spacer(modifier = Modifier.height(32.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        PermissionCard(
                            icon = rememberVectorPainter(Icons.Rounded.Notifications),
                            iconColor = Color(0xFFffaee4),
                            iconTint = Color(0xFF8d0053),
                            title = stringResource(com.ozyern.exhale.R.string.perm_notif_title),
                            description = stringResource(com.ozyern.exhale.R.string.perm_notif_desc),
                            shape = if (BuildConfig.FLAVOR.contains("gms", ignoreCase = true)) topCardShape else RoundedCornerShape(24.dp),
                            control = {
                                Switch(
                                    checked = hasNotificationPermission,
                                    onCheckedChange = {
                                        if (hasNotificationPermission) {
                                            val intent =
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                    putExtra(
                                                        Settings.EXTRA_APP_PACKAGE,
                                                        context.packageName
                                                    )
                                                }
                                            context.startActivity(intent)
                                        } else {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                        }
                                    }
                                )
                            },
                            onClick = {
                                if (hasNotificationPermission) {
                                    val intent =
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(
                                                Settings.EXTRA_APP_PACKAGE,
                                                context.packageName
                                            )
                                        }
                                    context.startActivity(intent)
                                } else {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                            }
                        )

                        if (BuildConfig.FLAVOR.contains("gms", ignoreCase = true)) {
                            Spacer(modifier = Modifier.height(2.dp))

                            PermissionCard(
                                icon = rememberVectorPainter(Icons.Rounded.SystemUpdate),
                                iconColor = Color(0xFFffb683),
                                iconTint = Color(0xFF753403),
                                title = stringResource(com.ozyern.exhale.R.string.perm_install_title),
                                description = stringResource(com.ozyern.exhale.R.string.perm_install_desc),
                                shape = bottomCardShape,
                                control = {
                                    SymbolIcon(symbol = if (canInstallPackages) sf("checkmark") else sf("chevron.right"), contentDescription = null, tint = if (canInstallPackages) AppTheme.colorScheme.primary else AppTheme.colorScheme.onSurfaceVariant)
                                },
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        val intent =
                                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                                                data = Uri.parse("package:${context.packageName}")
                                            }
                                        installParamsLauncher.launch(intent)
                                    }
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(100.dp))
                    }
                }
            }
        ),
        OnboardingPageInfo(
            content = { _ ->
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.Start
                ) {
                    Spacer(modifier = Modifier.height(56.dp))

                    com.ozyern.exhale.ui.screens.onboarding.SetupHeader(
                        icon = rememberVectorPainter(Icons.Rounded.Star),
                        accent = Color(0xFFFFC53D),
                        title = "Join our Community",
                        subtitle = "Exhale is open-source and depends on community support to grow. Your help makes a difference!",
                    )

                    Spacer(modifier = Modifier.height(32.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        PermissionCard(
                            icon = rememberVectorPainter(Icons.Rounded.Star),
                            iconColor = Color(0xFFfff1a8),
                            iconTint = Color(0xFF8d6e00),
                            title = "Star on GitHub",
                            description = "Help us reach more people by starring our repository.",
                            shape = RoundedCornerShape(24.dp),
                            control = {
                                SymbolIcon(symbol = sf("chevron.right"), contentDescription = null, tint = AppTheme.colorScheme.onSurfaceVariant)
                            },
                            onClick = {
                                uriHandler.safeOpenUri(context, "https://github.com/ozyern/exhale")
                            }
                        )

                        Spacer(modifier = Modifier.height(100.dp))
                    }
                }
            }
        ),
        OnboardingPageInfo(
            content = { onUpdateScroll ->
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.Start
                ) {
                    Spacer(modifier = Modifier.height(56.dp))

                    com.ozyern.exhale.ui.screens.onboarding.SetupHeader(
                        icon = rememberVectorPainter(Icons.Rounded.Lyrics),
                        accent = Color(0xFF7FA8FF),
                        title = stringResource(com.ozyern.exhale.R.string.feat_discover) + " " +
                            stringResource(com.ozyern.exhale.R.string.feat_features),
                        subtitle = stringResource(com.ozyern.exhale.R.string.feat_intro),
                        modifier = Modifier.padding(bottom = 24.dp),
                    )

                    Box(modifier = Modifier.weight(1f)) {
                        val scrollState = rememberScrollState()

                        val isAtBottom by remember {
                            derivedStateOf {
                                val layoutInfo = scrollState.maxValue
                                layoutInfo == 0 || scrollState.value >= (layoutInfo - 20)
                            }
                        }

                        LaunchedEffect(isAtBottom) {
                            onUpdateScroll(isAtBottom)
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                        ) {
                            FeatureCard(
                                icon = rememberVectorPainter(Icons.Rounded.Lyrics),
                                iconColor = Color(0xFFffaee4),
                                iconTint = Color(0xFF8d0053),
                                title = stringResource(com.ozyern.exhale.R.string.feat_lyrics_title),
                                description = stringResource(com.ozyern.exhale.R.string.feat_lyrics_desc),
                                shape = topCardShape
                            )

                            Spacer(modifier = Modifier.height(2.dp))

                            FeatureCard(
                                icon = rememberVectorPainter(Icons.Rounded.CloudDownload),
                                iconColor = Color(0xFF80da88),
                                iconTint = Color(0xFF00522c),
                                shape = middleCardShape,
                                title = stringResource(com.ozyern.exhale.R.string.feat_download_title),
                                description = stringResource(com.ozyern.exhale.R.string.feat_download_desc)
                            )

                            Spacer(modifier = Modifier.height(2.dp))

                            FeatureCard(
                                icon = rememberVectorPainter(Icons.Rounded.HighQuality),
                                iconColor = Color(0xFFffb683),
                                iconTint = Color(0xFF753403),
                                title = stringResource(com.ozyern.exhale.R.string.feat_quality_title),
                                description = stringResource(com.ozyern.exhale.R.string.feat_quality_desc),
                                shape = middleCardShape
                            )

                            Spacer(modifier = Modifier.height(2.dp))

                            FeatureCard(
                                icon = rememberVectorPainter(Icons.Rounded.BlurOn),
                                iconColor = Color(0xFFcabeff),
                                iconTint = Color(0xFF1c0062),
                                title = stringResource(com.ozyern.exhale.R.string.feat_glass_title),
                                description = stringResource(com.ozyern.exhale.R.string.feat_glass_desc),
                                shape = middleCardShape
                            )

                            Spacer(modifier = Modifier.height(2.dp))

                            FeatureCard(
                                icon = rememberVectorPainter(Icons.Rounded.Forum),
                                iconColor = Color(0xFF67d4ff),
                                iconTint = Color(0xFF004e5d),
                                title = stringResource(com.ozyern.exhale.R.string.feat_discord_title),
                                description = stringResource(com.ozyern.exhale.R.string.feat_discord_desc),
                                shape = middleCardShape
                            )

                            if (BuildConfig.FLAVOR.contains("gms", ignoreCase = true)) {
                                Spacer(modifier = Modifier.height(2.dp))

                                FeatureCard(
                                    icon = rememberVectorPainter(Icons.Rounded.SystemUpdate),
                                    iconColor = Color(0xFF67d4ff),
                                    iconTint = Color(0xFF004e5d),
                                    title = stringResource(com.ozyern.exhale.R.string.feat_update_title),
                                    description = stringResource(com.ozyern.exhale.R.string.feat_update_desc),
                                    shape = middleCardShape
                                )
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            FeatureCard(
                                icon = rememberVectorPainter(Icons.Rounded.Gavel),
                                iconColor = Color(0xFFb6c6ed),
                                iconTint = Color(0xFF001b3f),
                                title = stringResource(com.ozyern.exhale.R.string.feat_license_title),
                                description = stringResource(com.ozyern.exhale.R.string.feat_license_desc),
                                shape = middleCardShape
                            )

                            Spacer(modifier = Modifier.height(2.dp))

                            FeatureCard(
                                icon = rememberVectorPainter(Icons.Rounded.Terminal),
                                iconColor = Color(0xFFcabeff),
                                iconTint = Color(0xFF1c0062),
                                title = stringResource(com.ozyern.exhale.R.string.feat_github_title),
                                description = stringResource(com.ozyern.exhale.R.string.feat_github_desc),
                                shape = bottomCardShape
                            )

                            Spacer(modifier = Modifier.height(100.dp))
                        }
                    }
                }
            }
        )
    )

    val pagerState = rememberPagerState(pageCount = { pages.size })
    val isFirstPage = pagerState.currentPage == 0
    val isLastPage = pagerState.currentPage == pages.size - 1

    BackHandler(enabled = !isFirstPage) {
        scope.launch {
            pagerState.animateScrollToPage(
                pagerState.currentPage - 1,
                animationSpec = pageSpring
            )
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 700.dp)
                .fillMaxSize()
                .padding(24.dp)
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = false,
                // Four light pages: compose them all up front. With the default (0) the next
                // page is composed the moment the transition starts, on the UI thread, in the
                // middle of the animation.
                beyondViewportPageCount = pages.size - 1,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { index ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // iOS-style crossfade: the outgoing page shrinks slightly and
                            // slides out while the incoming page does the reverse, driven by
                            // the pager's own scroll so it plays during animateScrollToPage.
                            // No RenderEffect blur: a full-page blur per frame blows the budget.
                            val pageOffset = pagerState.getOffsetDistanceInPages(index)
                            val absOffset = pageOffset.absoluteValue.coerceIn(0f, 1f)
                            alpha = 1f - absOffset
                            translationX = pageOffset * size.width * 0.2f
                            scaleX = 1f - absOffset * 0.08f
                            scaleY = 1f - absOffset * 0.08f
                        }
                ) {
                    pages[index].content { scrolledToEnd ->
                        if (index == pages.size - 1) {
                            isLastPageScrolledToEnd = true
                        }
                    }
                }
            }

            com.ozyern.exhale.ui.screens.onboarding.SetupBottomBar(
                pageCount = pages.size,
                currentPage = pagerState.currentPage,
                nextLabel = if (isLastPage) stringResource(com.ozyern.exhale.R.string.get_started)
                    else stringResource(com.ozyern.exhale.R.string.next),
                backLabel = stringResource(com.ozyern.exhale.R.string.back_button_desc),
                nextEnabled = !isLastPage || isLastPageScrolledToEnd,
                backIcon = painterResource(com.ozyern.exhale.R.drawable.arrow_back),
                onBack = {
                    if (!isFirstPage) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1, animationSpec = pageSpring) }
                    }
                },
                onNext = {
                    if (isLastPage) {
                        if (isLastPageScrolledToEnd) onFinished()
                    } else {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1, animationSpec = pageSpring) }
                    }
                },
                modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
            )
        }
    }
}

/**
 * The first welcome page, as ColorOS 17 opens its setup: the app's icon in a glowing glass tile,
 * then its name and version and the gradient line under it, centred, in OPPO Sans, rising in on a
 * spring once when the page first appears.
 */
@Composable
private fun WelcomeIntroPage() {
    val reveal = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(1f, com.ozyern.exhale.ui.screens.onboarding.setupSpring())
    }
    val headline = TextStyle(
        fontFamily = com.ozyern.exhale.ui.component.OppoSans,
        fontWeight = FontWeight.Medium,
        fontSize = 34.sp,
        lineHeight = 42.sp,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
            .graphicsLayer {
                alpha = reveal.value.coerceIn(0f, 1f)
                translationY = (1f - reveal.value) * 32.dp.toPx()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(112.dp)
                .drawBehind {
                    drawCircle(
                        androidx.compose.ui.graphics.Brush.radialGradient(
                            listOf(Color(0xFFFA2D48).copy(alpha = 0.42f), Color.Transparent),
                        ),
                        radius = size.minDimension,
                    )
                }
                .setupGlass(RoundedCornerShape(30.dp), strong = true),
            contentAlignment = Alignment.Center,
        ) {
            // The Christmas icon render: a full-bleed picture, so it fills the tile, clipped to its corners.
            androidx.compose.foundation.Image(
                painter = painterResource(com.ozyern.exhale.R.drawable.welcome_icon_christmas),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)),
            )
        }
        Spacer(modifier = Modifier.height(32.dp))
        Text(
            text = stringResource(com.ozyern.exhale.R.string.welcome_brand_version, BuildConfig.VERSION_NAME),
            style = headline,
            color = AppTheme.colorScheme.onBackground,
        )
        // Wrapped text spans the full width, so the gradient ends where the longest line does.
        var taglineStart by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        var taglineEnd by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        val taglineBrush = remember(taglineStart, taglineEnd) {
            androidx.compose.ui.graphics.Brush.horizontalGradient(
                *WelcomeTaglineStops,
                startX = taglineStart,
                endX = if (taglineEnd > 0f) taglineEnd else Float.POSITIVE_INFINITY,
            )
        }
        Text(
            text = stringResource(com.ozyern.exhale.R.string.welcome_tagline),
            style = headline.copy(brush = taglineBrush),
            onTextLayout = { layout ->
                // Centred lines start part way in: the gradient spans the text, not the box.
                taglineStart = (0 until layout.lineCount).minOf { layout.getLineLeft(it) }
                taglineEnd = (0 until layout.lineCount).maxOf { layout.getLineRight(it) }
            },
        )
    }
}

/** Blue into violet into pink, left to right on every line. */
private val WelcomeTaglineStops = arrayOf(
    0f to Color(0xFF2E6BFF),
    0.45f to Color(0xFF3A2BE8),
    0.75f to Color(0xFF9B2BD9),
    1f to Color(0xFFE0389A),
)

@Composable
fun PermissionCard(
    icon: Painter,
    iconColor: Color,
    iconTint: Color,
    title: String,
    description: String,
    shape: Shape,
    control: @Composable () -> Unit,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressProgress by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = com.ozyern.exhale.ui.screens.onboarding.setupSpring(),
        label = "anim_shape"
    )

    val animatedShape = remember(shape, pressProgress) {
        if (shape is RoundedCornerShape) {
            object : Shape {
                override fun createOutline(
                    size: Size,
                    layoutDirection: LayoutDirection,
                    density: Density
                ): Outline {
                    val targetPx = with(density) { 20.dp.toPx() }
                    fun lerp(start: Float, stop: Float, fraction: Float) =
                        (1 - fraction) * start + fraction * stop

                    val ts = lerp(shape.topStart.toPx(size, density), targetPx, pressProgress)
                    val te = lerp(shape.topEnd.toPx(size, density), targetPx, pressProgress)
                    val bs = lerp(shape.bottomStart.toPx(size, density), targetPx, pressProgress)
                    val be = lerp(shape.bottomEnd.toPx(size, density), targetPx, pressProgress)

                    return Outline.Rounded(
                        androidx.compose.ui.geometry.RoundRect(
                            rect = androidx.compose.ui.geometry.Rect(
                                0f,
                                0f,
                                size.width,
                                size.height
                            ),
                            topLeft = androidx.compose.ui.geometry.CornerRadius(ts),
                            topRight = androidx.compose.ui.geometry.CornerRadius(te),
                            bottomRight = androidx.compose.ui.geometry.CornerRadius(be),
                            bottomLeft = androidx.compose.ui.geometry.CornerRadius(bs)
                        )
                    )
                }
            }
        } else shape
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .setupGlass(animatedShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null, 
                onClick = onClick
            ),
        shape = animatedShape,
        // ColorOS 17 glass: translucent over the glowing backdrop, a thin rim catching the light.
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        ListItem(
            headlineContent = {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontFamily = GoogleSansFlex
                )
            },
            supportingContent = {
                Text(
                    text = description,
                    fontFamily = GoogleSansFlex,
                    color = AppTheme.colorScheme.onSurfaceVariant
                )
            },
            leadingContent = {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = iconColor,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            painter = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            },
            trailingContent = control,
            colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

@Composable
fun FeatureCard(
    icon: Painter,
    iconColor: Color,
    iconTint: Color,
    title: String,
    description: String,
    shape: Shape
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .setupGlass(shape),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        ListItem(
            headlineContent = {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontFamily = GoogleSansFlex
                )
            },
            supportingContent = {
                Text(
                    text = description,
                    fontFamily = GoogleSansFlex,
                    color = AppTheme.colorScheme.onSurfaceVariant
                )
            },
            leadingContent = {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = iconColor,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            painter = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            },
            colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

@Composable
fun WelcomeExpressiveButton(
    text: String,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    isOutlined: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        label = "buttonScale"
    )

    Surface(
        onClick = onClick,
        modifier = modifier
            .clip(CircleShape)
            .then(if (isPressed) Modifier.rotate(0f) else Modifier), // placeholder for scale
        color = containerColor,
        contentColor = contentColor,
        border = if (isOutlined) androidx.compose.foundation.BorderStroke(1.dp, AppTheme.colorScheme.outline.copy(alpha = 0.3f)) else null,
        shape = CircleShape,
        interactionSource = interactionSource
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                fontWeight = FontWeight.Bold,
                fontFamily = GoogleSansFlex,
                fontSize = 18.sp
            )
        }
    }
}

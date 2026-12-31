package com.asciiwallpaper

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Theme-aware aliases. Every screen color resolves through MaterialTheme so
 * Android 12+ Monet palettes recolor the whole UI, while pre-12 devices get
 * the bundled fallback scheme below.
 */
private val AppBackground: Color
    @Composable get() = MaterialTheme.colorScheme.background
private val Panel: Color
    @Composable get() = MaterialTheme.colorScheme.surface
private val PanelBorder: Color
    @Composable get() = MaterialTheme.colorScheme.outlineVariant
private val AccentGreen: Color
    @Composable get() = MaterialTheme.colorScheme.primary
private val AccentGreenStrong: Color
    @Composable get() = MaterialTheme.colorScheme.primary
private val TextPrimary: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface
private val TextMuted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val Amber: Color
    @Composable get() = MaterialTheme.colorScheme.tertiary
private val OnAccent: Color
    @Composable get() = MaterialTheme.colorScheme.onPrimary
private val AccentContainer: Color
    @Composable get() = MaterialTheme.colorScheme.primaryContainer
private val OnAccentContainer: Color
    @Composable get() = MaterialTheme.colorScheme.onPrimaryContainer

private val GLYPH_COLOR_PRESETS = intArrayOf(
    0xFFFFFFFF.toInt(),
    0xFF6DFF82.toInt(),
    0xFFFFB23F.toInt(),
    0xFF6DE8FF.toInt(),
    0xFFFF8BCB.toInt(),
    0xFFB79CFF.toInt()
)

private val AI_PULSE_COLOR_PRESETS = intArrayOf(
    0xFF6DE8FF.toInt(),
    0xFF6DFF82.toInt(),
    0xFFFFB23F.toInt(),
    0xFFFF8BCB.toInt(),
    0xFFB79CFF.toInt(),
    0xFFFF6D6D.toInt(),
    0xFFFFFFFF.toInt()
)

private val BACKGROUND_COLOR_PRESETS = intArrayOf(
    0xFF000000.toInt(),
    0xFF0A0F0C.toInt(),
    0xFF101820.toInt(),
    0xFF18101E.toInt(),
    0xFF07131A.toInt(),
    0xFF20140A.toInt()
)

/** Material You 3 Expressive theme with Monet colors and a pre-Android 12 fallback. */
@Composable
fun AsciiWallpaperTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context)
    } else {
        FallbackDarkColorScheme
    }
    val base = Typography()
    val typography = base.copy(
        displaySmall = base.displaySmall.copy(
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.8).sp
        ),
        headlineMedium = base.headlineMedium.copy(
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp
        ),
        headlineSmall = base.headlineSmall.copy(
            fontWeight = FontWeight.Bold
        ),
        titleLarge = base.titleLarge.copy(
            fontWeight = FontWeight.Bold
        ),
        titleMedium = base.titleMedium.copy(
            fontWeight = FontWeight.SemiBold
        ),
        labelLarge = base.labelLarge.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp
        ),
        labelMedium = base.labelMedium.copy(
            fontWeight = FontWeight.SemiBold
        ),
        labelSmall = base.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.7.sp
        )
    )
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(10.dp),
            small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(22.dp),
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(36.dp)
        ),
        content = content
    )
}

private val FallbackDarkColorScheme = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC),
    onSecondary = Color(0xFF332D41),
    secondaryContainer = Color(0xFF4A4458),
    onSecondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFFEFB8C8),
    onTertiary = Color(0xFF4A2532),
    tertiaryContainer = Color(0xFF633B48),
    onTertiaryContainer = Color(0xFFFFD8E4),
    background = Color(0xFF141218),
    onBackground = Color(0xFFE6E0E9),
    surface = Color(0xFF1D1B20),
    onSurface = Color(0xFFE6E0E9),
    surfaceVariant = Color(0xFF49454F),
    onSurfaceVariant = Color(0xFFCAC4D0),
    outline = Color(0xFF938F99),
    outlineVariant = Color(0xFF49454F),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410)
)

/**
 * Compose settings screen. Style/color changes are committed immediately.
 * Slider values drive the preview live, and are committed when the user lifts
 * their finger; the wallpaper engine observes SharedPreferences and updates
 * its canvas without being restarted.
 */
@Composable
fun SettingsScreen(
    initialSettings: WallpaperSettings,
    onSettingsChanged: (WallpaperSettings) -> Unit,
    onInstallWallpaper: () -> Unit,
    onLanguageChanged: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    var styleValue by rememberSaveable { mutableStateOf(initialSettings.style.prefValue) }
    var symbolStyleValue by rememberSaveable {
        mutableStateOf(initialSettings.symbolStyle.prefValue)
    }
    var glyphColorValue by rememberSaveable {
        mutableIntStateOf(initialSettings.glyphColorArgb)
    }
    var glyphOpacity by rememberSaveable {
        mutableIntStateOf(initialSettings.glyphOpacityPercent)
    }
    var backgroundColorValue by rememberSaveable {
        mutableIntStateOf(initialSettings.backgroundColorArgb)
    }
    var columns by rememberSaveable { mutableStateOf(initialSettings.columns.toFloat()) }
    var speed by rememberSaveable { mutableStateOf(initialSettings.speedDegPerSec) }
    var waveBeat by rememberSaveable {
        mutableIntStateOf(initialSettings.waveBeatPercent)
    }
    var waveSpread by rememberSaveable {
        mutableIntStateOf(initialSettings.waveSpreadPercent)
    }
    var starCount by rememberSaveable {
        mutableIntStateOf(initialSettings.starCount)
    }
    var starSize by rememberSaveable {
        mutableIntStateOf(initialSettings.starSizePercent)
    }
    var starLifetime by rememberSaveable {
        mutableIntStateOf(initialSettings.starLifetimeSeconds)
    }
    var snowCount by rememberSaveable {
        mutableIntStateOf(initialSettings.snowCount)
    }
    var snowSize by rememberSaveable {
        mutableIntStateOf(initialSettings.snowSizePercent)
    }
    var snowSpeed by rememberSaveable {
        mutableIntStateOf(initialSettings.snowSpeedPercent)
    }
    var fogEnabled by rememberSaveable { mutableStateOf(initialSettings.fogEnabled) }
    var fogVisibility by rememberSaveable {
        mutableIntStateOf(initialSettings.fogVisibility)
    }
    var bubbleIntensity by rememberSaveable {
        mutableIntStateOf(initialSettings.bubbleIntensity)
    }
    var nothingWeightValue by rememberSaveable {
        mutableStateOf(initialSettings.nothingGlyphWeight.prefValue)
    }
    var nothingIdleModeValue by rememberSaveable {
        mutableStateOf(initialSettings.nothingIdleMode.prefValue)
    }
    var lockSceneValue by rememberSaveable {
        mutableStateOf(initialSettings.lockScene.prefValue)
    }
    var homeSceneValue by rememberSaveable {
        mutableStateOf(initialSettings.homeScene.prefValue)
    }
    var goonEnabled by rememberSaveable { mutableStateOf(initialSettings.goonEnabled) }
    var goonPosition by rememberSaveable {
        mutableIntStateOf(initialSettings.goonPosition)
    }
    var goonSizePercent by rememberSaveable {
        mutableIntStateOf(initialSettings.goonSizePercent)
    }
    var goonRevision by rememberSaveable {
        mutableIntStateOf(initialSettings.goonRevision)
    }
    var goonReady by rememberSaveable {
        mutableStateOf(GoonStore.hasImage(appContext))
    }
    var goonBusy by remember { mutableStateOf(false) }
    var goonError by remember { mutableStateOf(false) }
    var scenePickerTarget by rememberSaveable { mutableIntStateOf(-1) }
    var realSpectrum by rememberSaveable {
        mutableStateOf(initialSettings.realSpectrumEnabled)
    }
    var spectrumDenied by rememberSaveable { mutableStateOf(false) }
    var targetFps by rememberSaveable { mutableIntStateOf(initialSettings.targetFps) }
    var autoPerformance by rememberSaveable {
        mutableStateOf(initialSettings.autoPerformanceEnabled)
    }
    var lineWidth by rememberSaveable { mutableStateOf(initialSettings.lineWidth) }
    var unlockAnimationEnabled by rememberSaveable {
        mutableStateOf(initialSettings.unlockAnimationEnabled)
    }
    var photoFitValue by rememberSaveable {
        mutableStateOf(initialSettings.photoFit.prefValue)
    }
    var audioPermissionGranted by remember {
        mutableStateOf(hasAudioPermission(appContext))
    }
    var photoRevision by rememberSaveable {
        mutableIntStateOf(initialSettings.photoRevision)
    }
    var photoAnimated by rememberSaveable {
        mutableStateOf(initialSettings.photoAnimated)
    }
    var photoReady by rememberSaveable {
        mutableStateOf(MediaAsciiStore.hasVisual(appContext))
    }
    var photoBusy by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf(false) }
    var photoProgress by remember {
        mutableStateOf<MediaAsciiStore.ImportProgress?>(null)
    }
    var lockMediaRevision by rememberSaveable {
        mutableIntStateOf(initialSettings.lockMediaRevision)
    }
    var lockMediaAnimated by rememberSaveable {
        mutableStateOf(initialSettings.lockMediaAnimated)
    }
    var homeMediaRevision by rememberSaveable {
        mutableIntStateOf(initialSettings.homeMediaRevision)
    }
    var homeMediaAnimated by rememberSaveable {
        mutableStateOf(initialSettings.homeMediaAnimated)
    }
    var lockHomeTransitionMs by rememberSaveable {
        mutableIntStateOf(initialSettings.lockHomeTransitionMs)
    }
    var lockMediaReady by rememberSaveable {
        mutableStateOf(
            MediaAsciiStore.hasVisual(appContext, MediaSlot.LOCK)
        )
    }
    var homeMediaReady by rememberSaveable {
        mutableStateOf(
            MediaAsciiStore.hasVisual(appContext, MediaSlot.HOME)
        )
    }
    var lockMediaBusy by remember { mutableStateOf(false) }
    var homeMediaBusy by remember { mutableStateOf(false) }
    var lockMediaError by remember { mutableStateOf(false) }
    var homeMediaError by remember { mutableStateOf(false) }
    var lockMediaProgress by remember {
        mutableStateOf<MediaAsciiStore.ImportProgress?>(null)
    }
    var homeMediaProgress by remember {
        mutableStateOf<MediaAsciiStore.ImportProgress?>(null)
    }
    var showPhotoFitSheet by rememberSaveable { mutableStateOf(false) }
    var showGlyphColorPicker by rememberSaveable { mutableStateOf(false) }
    var showBackgroundColorPicker by rememberSaveable { mutableStateOf(false) }
    var showAiPulseColorPicker by rememberSaveable { mutableStateOf(false) }
    var showStaticWallpaperDialog by rememberSaveable { mutableStateOf(false) }
    var staticWallpaperBusy by remember { mutableStateOf(false) }
    var staticPickerBusy by remember { mutableStateOf(false) }
    var languageValue by rememberSaveable {
        mutableStateOf(initialSettings.appLanguage.prefValue)
    }
    var pixelFillEnabled by rememberSaveable {
        mutableStateOf(initialSettings.pixelFillEnabled)
    }
    var mediaColorEnabled by rememberSaveable {
        mutableStateOf(initialSettings.mediaColorEnabled)
    }
    var aiSparkCount by rememberSaveable {
        mutableIntStateOf(initialSettings.aiSparkCount)
    }
    var aiPulseColorValue by rememberSaveable {
        mutableIntStateOf(initialSettings.aiPulseColorArgb)
    }
    var musicMetadataEnabled by rememberSaveable {
        mutableStateOf(initialSettings.musicMetadataEnabled)
    }
    var lyricsEnabled by rememberSaveable {
        mutableStateOf(initialSettings.lyricsEnabled)
    }
    var lyricsOnLockScreen by rememberSaveable {
        mutableStateOf(initialSettings.lyricsOnLockScreen)
    }
    var lyricsOnHomeScreen by rememberSaveable {
        mutableStateOf(initialSettings.lyricsOnHomeScreen)
    }
    var handMediaRevision by rememberSaveable {
        mutableIntStateOf(initialSettings.handMediaRevision)
    }
    var handMediaAnimated by rememberSaveable {
        mutableStateOf(initialSettings.handMediaAnimated)
    }
    var handMediaReady by rememberSaveable {
        mutableStateOf(
            MediaAsciiStore.hasVisual(appContext, MediaSlot.HAND)
        )
    }
    var handMediaBusy by remember { mutableStateOf(false) }
    var handMediaError by remember { mutableStateOf(false) }
    var handMediaProgress by remember {
        mutableStateOf<MediaAsciiStore.ImportProgress?>(null)
    }
    var notificationAccess by remember {
        mutableStateOf(MusicNotificationListener.hasNotificationAccess(appContext))
    }
    val photoScope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val style = remember(styleValue) { ShapeStyle.fromValue(styleValue) }
    val symbolStyle = remember(symbolStyleValue) { SymbolStyle.fromValue(symbolStyleValue) }
    val photoFit = remember(photoFitValue) { PhotoFit.fromValue(photoFitValue) }
    val nothingWeight = remember(nothingWeightValue) {
        NothingGlyphWeight.fromValue(nothingWeightValue)
    }
    val nothingIdleMode = remember(nothingIdleModeValue) {
        NothingIdleMode.fromValue(nothingIdleModeValue)
    }
    val appLanguage = remember(languageValue) {
        AppLanguage.fromValue(languageValue)
    }
    val lockScene = remember(lockSceneValue) {
        ShapeStyle.fromValue(lockSceneValue)
    }
    val homeScene = remember(homeSceneValue) {
        ShapeStyle.fromValue(homeSceneValue)
    }
    val shownColumns = columns.roundToInt()
    val currentSettings = WallpaperSettings(
        style = style,
        columns = shownColumns,
        speedDegPerSec = speed,
        symbolStyle = symbolStyle,
        glyphColorArgb = glyphColorValue,
        glyphOpacityPercent = glyphOpacity,
        backgroundColorArgb = backgroundColorValue,
        targetFps = targetFps,
        autoPerformanceEnabled = autoPerformance,
        lineWidth = lineWidth,
        waveBeatPercent = waveBeat,
        waveSpreadPercent = waveSpread,
        starCount = starCount,
        starSizePercent = starSize,
        starLifetimeSeconds = starLifetime,
        snowCount = snowCount,
        snowSizePercent = snowSize,
        snowSpeedPercent = snowSpeed,
        realSpectrumEnabled = realSpectrum,
        unlockAnimationEnabled = unlockAnimationEnabled,
        photoRevision = photoRevision,
        photoFit = photoFit,
        photoAnimated = photoAnimated,
        lockMediaRevision = lockMediaRevision,
        lockMediaAnimated = lockMediaAnimated,
        homeMediaRevision = homeMediaRevision,
        homeMediaAnimated = homeMediaAnimated,
        lockHomeTransitionMs = lockHomeTransitionMs,
        fogEnabled = fogEnabled,
        fogVisibility = fogVisibility,
        bubbleIntensity = bubbleIntensity,
        nothingGlyphWeight = nothingWeight,
        nothingIdleMode = nothingIdleMode,
        lockScene = lockScene,
        homeScene = homeScene,
        goonEnabled = goonEnabled,
        goonPosition = goonPosition,
        goonSizePercent = goonSizePercent,
        goonRevision = goonRevision,
        appLanguage = appLanguage,
        pixelFillEnabled = pixelFillEnabled,
        mediaColorEnabled = mediaColorEnabled,
        aiSparkCount = aiSparkCount,
        aiPulseColorArgb = aiPulseColorValue,
        musicMetadataEnabled = musicMetadataEnabled,
        lyricsEnabled = lyricsEnabled,
        lyricsOnLockScreen = lyricsOnLockScreen,
        lyricsOnHomeScreen = lyricsOnHomeScreen,
        handMediaRevision = handMediaRevision,
        handMediaAnimated = handMediaAnimated
    ).sanitized()

    fun commit(updated: WallpaperSettings = currentSettings) {
        onSettingsChanged(updated.sanitized())
    }

    fun selectLanguage(language: AppLanguage) {
        if (language == appLanguage) return
        languageValue = language.prefValue
        commit(currentSettings.copy(appLanguage = language).sanitized())
        onLanguageChanged()
    }

    fun exportStaticWallpaper() {
        if (staticWallpaperBusy || staticPickerBusy) return
        showStaticWallpaperDialog = false
        staticWallpaperBusy = true
        val exportSettings = PerformancePolicy.effective(
            currentSettings,
            appContext
        )
        photoScope.launch {
            val result = withContext(Dispatchers.Default) {
                StaticWallpaper.export(appContext, exportSettings)
            }
            staticWallpaperBusy = false
            val message = result.fold(
                onSuccess = { context.getString(R.string.static_wallpaper_done) },
                onFailure = {
                    context.getString(
                        R.string.static_wallpaper_failed,
                        it.message ?: it.javaClass.simpleName
                    )
                }
            )
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    fun openSystemWallpaperPicker() {
        if (staticWallpaperBusy || staticPickerBusy) return
        staticPickerBusy = true
        val exportSettings = PerformancePolicy.effective(
            currentSettings,
            appContext
        )
        photoScope.launch {
            val renderResult = withContext(Dispatchers.Default) {
                StaticWallpaper.exportPng(appContext, exportSettings)
            }
            if (renderResult.isFailure) {
                staticPickerBusy = false
                val error = renderResult.exceptionOrNull()
                Toast.makeText(
                    context,
                    context.getString(
                        R.string.static_wallpaper_failed,
                        error?.message ?: error?.javaClass?.simpleName ?: "PNG"
                    ),
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }

            val launchResult = StaticWallpaper.openSystemPicker(context)
            staticPickerBusy = false
            val message = launchResult.fold(
                onSuccess = {
                    context.getString(R.string.static_wallpaper_picker_opened)
                },
                onFailure = {
                    context.getString(
                        R.string.static_wallpaper_failed,
                        it.message ?: it.javaClass.simpleName
                    )
                }
            )
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        photoBusy = true
        photoError = false
        photoProgress = MediaAsciiStore.ImportProgress(0, 0, 0)
        photoScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    MediaAsciiStore.import(appContext, uri) { progress ->
                        mainHandler.post {
                            if (photoBusy) photoProgress = progress
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            photoBusy = false
            photoProgress = null
            if (result == null) {
                photoError = true
            } else {
                val revision = when (result) {
                    is MediaAsciiStore.ImportResult.Still -> result.revision
                    is MediaAsciiStore.ImportResult.Animated -> result.revision
                }
                photoRevision = revision
                photoAnimated = result is MediaAsciiStore.ImportResult.Animated
                photoReady = true
                // Preserve whatever style/resolution is current. The user may
                // have switched away while the media was being processed.
                onSettingsChanged(
                    Prefs.load(appContext)
                        .copy(
                            photoRevision = revision,
                            photoAnimated = result is MediaAsciiStore.ImportResult.Animated
                        )
                        .sanitized()
                )
                showPhotoFitSheet = true
            }
        }
    }

    val lockMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        lockMediaBusy = true
        lockMediaError = false
        lockMediaProgress = MediaAsciiStore.ImportProgress(0, 0, 0)
        photoScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    MediaAsciiStore.import(
                        appContext,
                        uri,
                        MediaSlot.LOCK
                    ) { progress ->
                        mainHandler.post {
                            if (lockMediaBusy) lockMediaProgress = progress
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            lockMediaBusy = false
            lockMediaProgress = null
            if (result == null) {
                lockMediaError = true
            } else {
                val revision = when (result) {
                    is MediaAsciiStore.ImportResult.Still -> result.revision
                    is MediaAsciiStore.ImportResult.Animated -> result.revision
                }
                lockMediaRevision = revision
                lockMediaAnimated = result is MediaAsciiStore.ImportResult.Animated
                lockMediaReady = true
                onSettingsChanged(
                    Prefs.load(appContext)
                        .copy(
                            lockMediaRevision = revision,
                            lockMediaAnimated =
                                result is MediaAsciiStore.ImportResult.Animated
                        )
                        .sanitized()
                )
            }
        }
    }

    val homeMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        homeMediaBusy = true
        homeMediaError = false
        homeMediaProgress = MediaAsciiStore.ImportProgress(0, 0, 0)
        photoScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    MediaAsciiStore.import(
                        appContext,
                        uri,
                        MediaSlot.HOME
                    ) { progress ->
                        mainHandler.post {
                            if (homeMediaBusy) homeMediaProgress = progress
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            homeMediaBusy = false
            homeMediaProgress = null
            if (result == null) {
                homeMediaError = true
            } else {
                val revision = when (result) {
                    is MediaAsciiStore.ImportResult.Still -> result.revision
                    is MediaAsciiStore.ImportResult.Animated -> result.revision
                }
                homeMediaRevision = revision
                homeMediaAnimated = result is MediaAsciiStore.ImportResult.Animated
                homeMediaReady = true
                onSettingsChanged(
                    Prefs.load(appContext)
                        .copy(
                            homeMediaRevision = revision,
                            homeMediaAnimated =
                                result is MediaAsciiStore.ImportResult.Animated
                        )
                        .sanitized()
                )
            }
        }
    }

    val handMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        handMediaBusy = true
        handMediaError = false
        handMediaProgress = MediaAsciiStore.ImportProgress(0, 0, 0)
        photoScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    MediaAsciiStore.import(
                        appContext,
                        uri,
                        MediaSlot.HAND
                    ) { progress ->
                        mainHandler.post {
                            if (handMediaBusy) handMediaProgress = progress
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            handMediaBusy = false
            handMediaProgress = null
            if (result == null) {
                handMediaError = true
            } else {
                val revision = when (result) {
                    is MediaAsciiStore.ImportResult.Still -> result.revision
                    is MediaAsciiStore.ImportResult.Animated -> result.revision
                }
                handMediaRevision = revision
                handMediaAnimated = result is MediaAsciiStore.ImportResult.Animated
                handMediaReady = true
                onSettingsChanged(
                    Prefs.load(appContext)
                        .copy(
                            handMediaRevision = revision,
                            handMediaAnimated =
                                result is MediaAsciiStore.ImportResult.Animated
                        )
                        .sanitized()
                )
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        audioPermissionGranted = granted
        realSpectrum = granted
        spectrumDenied = !granted
        commit(currentSettings.copy(realSpectrumEnabled = granted))
    }

    val toggleRealSpectrum: (Boolean) -> Unit = { enabled ->
        when {
            !enabled -> {
                realSpectrum = false
                spectrumDenied = false
                commit(currentSettings.copy(realSpectrumEnabled = false))
            }

            audioPermissionGranted -> {
                realSpectrum = true
                spectrumDenied = false
                commit(currentSettings.copy(realSpectrumEnabled = true))
            }

            else -> audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // SAF document picker for Goon Corner. The image is copied immediately
    // into private app storage, so no persistent URI permission or external
    // storage permission is needed.
    val goonImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        goonBusy = true
        goonError = false
        photoScope.launch {
            val ok = try {
                withContext(Dispatchers.IO) {
                    GoonStore.import(appContext, uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            goonBusy = false
            if (!ok) {
                goonError = true
                return@launch
            }
            val revision = goonRevision + 1
            goonRevision = revision
            goonReady = true
            goonEnabled = true
            commit(
                Prefs.load(appContext)
                    .copy(goonEnabled = true, goonRevision = revision)
                    .sanitized()
            )
            Toast.makeText(
                context,
                context.getString(R.string.goon_imported),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, appContext, realSpectrum) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationAccess =
                    MusicNotificationListener.hasNotificationAccess(appContext)
                val granted = hasAudioPermission(appContext)
                audioPermissionGranted = granted
                if (!granted && realSpectrum) {
                    // The permission can be revoked from system settings while
                    // the feature is enabled. Keep the stored setting truthful
                    // so the wallpaper does not keep trying to start capture.
                    realSpectrum = false
                    spectrumDenied = true
                    onSettingsChanged(
                        Prefs.load(appContext)
                            .copy(realSpectrumEnabled = false)
                            .sanitized()
                    )
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun selectStyle(newStyle: ShapeStyle) {
        if (style == newStyle) return
        styleValue = newStyle.prefValue
        commit(currentSettings.copy(style = newStyle))
    }

    fun selectFps(fps: Int) {
        if (targetFps == fps) return
        targetFps = fps
        commit(currentSettings.copy(targetFps = fps))
    }

    fun selectSymbolStyle(newStyle: SymbolStyle) {
        if (symbolStyle == newStyle) return
        symbolStyleValue = newStyle.prefValue
        commit(currentSettings.copy(symbolStyle = newStyle))
    }

    fun selectGlyphColor(argb: Int) {
        val opaque = argb or 0xFF000000.toInt()
        glyphColorValue = opaque
        commit(currentSettings.copy(glyphColorArgb = opaque))
    }

    fun selectBackgroundColor(argb: Int) {
        val opaque = argb or 0xFF000000.toInt()
        backgroundColorValue = opaque
        commit(currentSettings.copy(backgroundColorArgb = opaque))
    }

    fun selectAiPulseColor(argb: Int) {
        val opaque = argb or 0xFF000000.toInt()
        aiPulseColorValue = opaque
        commit(currentSettings.copy(aiPulseColorArgb = opaque))
    }

    fun selectPhotoFit(fit: PhotoFit) {
        if (photoFit == fit) return
        photoFitValue = fit.prefValue
        commit(currentSettings.copy(photoFit = fit))
    }

    fun selectLockScene(scene: ShapeStyle) {
        lockSceneValue = scene.prefValue
        commit(currentSettings.copy(lockScene = scene))
    }

    fun selectHomeScene(scene: ShapeStyle) {
        homeSceneValue = scene.prefValue
        commit(currentSettings.copy(homeScene = scene))
    }

    fun selectScenePickerTarget(target: Int) {
        scenePickerTarget = target
    }

    fun setGoonEnabled(enabled: Boolean) {
        goonEnabled = enabled
        commit(currentSettings.copy(goonEnabled = enabled))
    }

    fun setGoonPosition(position: Int) {
        goonPosition = position.coerceIn(0, 3)
        commit(currentSettings.copy(goonPosition = goonPosition))
    }

    val scrollState = rememberScrollState()
    val background = MaterialTheme.colorScheme.background
    // Opaque equivalent of the old 42% surfaceVariant glow so the overlay can
    // completely mask settings while they scroll underneath the preview.
    val topGlow = lerp(
        background,
        MaterialTheme.colorScheme.surfaceVariant,
        0.42f
    )
    val configuration = LocalConfiguration.current
    val fontScale = LocalDensity.current.fontScale
    val screenHeightDp = configuration.screenHeightDp.takeIf { it > 0 } ?: 800
    val screenWidthDp = configuration.screenWidthDp.takeIf { it > 0 } ?: 400
    val compactPreview = screenHeightDp < 600 ||
        screenWidthDp < 340 ||
        fontScale > 1.15f
    val previewPhoneHeight =
        (screenHeightDp * 0.23f).coerceIn(84f, 190f).dp
    val previewPhoneWidth = previewPhoneHeight * (9f / 16f)
    val previewCardHeight = previewPhoneHeight + 30.dp
    val previewTopPadding = if (compactPreview) 8.dp else 12.dp
    val previewBottomPadding = if (compactPreview) 6.dp else 8.dp
    val previewAreaHeight =
        previewCardHeight + previewTopPadding + previewBottomPadding

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(background)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            // One full-height scroll container with no weighted child and no
            // BoxWithConstraints/SubcomposeLayout. The preview is an overlay
            // sibling and the scroll content starts with a matching spacer.
            // This is the same measurement path as the original scrolling
            // layout, which worked reliably on every device.
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                Spacer(Modifier.height(previewAreaHeight))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 20.dp,
                            end = 20.dp,
                            top = 8.dp,
                            bottom = 18.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Header()

                    SettingsCard {
                        SectionLabel(stringResource(R.string.section_shape))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.style_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        listOf(
                            ShapeStyle.BIG_CUBE,
                            ShapeStyle.DNA,
                            ShapeStyle.BLACK_HOLE,
                            ShapeStyle.DONUT,
                            ShapeStyle.COSMOS,
                            ShapeStyle.SNOW,
                            ShapeStyle.BUBBLES,
                            ShapeStyle.NOTHING_GLYPHS,
                            ShapeStyle.NOTHING_PUCK,
                            ShapeStyle.TESSERACT,
                            ShapeStyle.TUNNEL,
                            ShapeStyle.AI,
                            ShapeStyle.HAND,
                            ShapeStyle.FASTFETCH,
                            ShapeStyle.WAVES,
                            ShapeStyle.LOCK_HOME,
                            ShapeStyle.PHOTO,
                            ShapeStyle.SCENE_PAIR
                        ).forEach { option ->
                            StyleOption(
                                title = stringResource(sceneTitleRes(option)),
                                detail = stringResource(sceneDetailRes(option)),
                                tag = sceneTag(option),
                                selected = style == option,
                                onClick = { selectStyle(option) }
                            )
                        }

                        if (style == ShapeStyle.AI) {
                            Spacer(Modifier.height(20.dp))
                            Text(
                                text = stringResource(R.string.ai_settings_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.ai_settings_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                            Spacer(Modifier.height(14.dp))
                            ColorSettingRow(
                                title = stringResource(R.string.ai_pulse_color_title),
                                argb = aiPulseColorValue,
                                onEdit = { showAiPulseColorPicker = true }
                            )
                            Spacer(Modifier.height(14.dp))
                            LabelWithValue(
                                title = stringResource(R.string.ai_sparks_title),
                                value = stringResource(
                                    R.string.ai_sparks_value,
                                    aiSparkCount
                                )
                            )
                            ExpressiveSlider(
                                value = aiSparkCount.toFloat(),
                                onValueChange = { aiSparkCount = it.roundToInt() },
                                onValueChangeFinished = {
                                    commit(currentSettings.copy(
                                        aiSparkCount = aiSparkCount
                                    ))
                                },
                                valueRange =
                                    WallpaperSettings.MIN_AI_SPARK_COUNT.toFloat()..
                                        WallpaperSettings.MAX_AI_SPARK_COUNT.toFloat(),
                                steps = WallpaperSettings.MAX_AI_SPARK_COUNT -
                                    WallpaperSettings.MIN_AI_SPARK_COUNT - 1
                            )
                            SliderLimits(
                                start = stringResource(
                                    R.string.ai_sparks_low,
                                    WallpaperSettings.MIN_AI_SPARK_COUNT
                                ),
                                end = stringResource(
                                    R.string.ai_sparks_high,
                                    WallpaperSettings.MAX_AI_SPARK_COUNT
                                )
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.ai_sparks_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    }

                    if (style == ShapeStyle.COSMOS) {
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = stringResource(R.string.star_settings_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.star_settings_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(14.dp))
                        LabelWithValue(
                            title = stringResource(R.string.star_count_title),
                            value = stringResource(R.string.star_count_value, starCount)
                        )
                        ExpressiveSlider(
                            value = starCount.toFloat(),
                            onValueChange = { starCount = it.roundToInt() },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(starCount = starCount))
                            },
                            valueRange = WallpaperSettings.MIN_STAR_COUNT.toFloat()..
                                WallpaperSettings.MAX_STAR_COUNT.toFloat(),
                            steps = 27,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(
                                R.string.star_count_low,
                                WallpaperSettings.MIN_STAR_COUNT
                            ),
                            end = stringResource(
                                R.string.star_count_high,
                                WallpaperSettings.MAX_STAR_COUNT
                            )
                        )
                        Spacer(Modifier.height(16.dp))
                        LabelWithValue(
                            title = stringResource(R.string.star_size_title),
                            value = stringResource(R.string.star_size_value, starSize)
                        )
                        ExpressiveSlider(
                            value = starSize.toFloat(),
                            onValueChange = { starSize = it.roundToInt() },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(starSizePercent = starSize))
                            },
                            valueRange = WallpaperSettings.MIN_STAR_SIZE_PERCENT.toFloat()..
                                WallpaperSettings.MAX_STAR_SIZE_PERCENT.toFloat(),
                            steps = 19,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(R.string.star_size_low),
                            end = stringResource(R.string.star_size_high)
                        )
                        Spacer(Modifier.height(16.dp))
                        LabelWithValue(
                            title = stringResource(R.string.star_lifetime_title),
                            value = stringResource(
                                R.string.star_lifetime_value,
                                starLifetime
                            )
                        )
                        ExpressiveSlider(
                            value = starLifetime.toFloat(),
                            onValueChange = { starLifetime = it.roundToInt() },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(
                                    starLifetimeSeconds = starLifetime
                                ))
                            },
                            valueRange =
                                WallpaperSettings.MIN_STAR_LIFETIME_SECONDS.toFloat()..
                                    WallpaperSettings.MAX_STAR_LIFETIME_SECONDS.toFloat(),
                            steps = 28,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(
                                R.string.star_lifetime_low,
                                WallpaperSettings.MIN_STAR_LIFETIME_SECONDS
                            ),
                            end = stringResource(
                                R.string.star_lifetime_high,
                                WallpaperSettings.MAX_STAR_LIFETIME_SECONDS
                            )
                        )
                    }

                    if (style == ShapeStyle.SNOW) {
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = stringResource(R.string.snow_settings_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.snow_settings_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(14.dp))
                        LabelWithValue(
                            title = stringResource(R.string.snow_count_title),
                            value = stringResource(R.string.snow_count_value, snowCount)
                        )
                        ExpressiveSlider(
                            value = snowCount.toFloat(),
                            onValueChange = { snowCount = it.roundToInt() },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(snowCount = snowCount))
                            },
                            valueRange = WallpaperSettings.MIN_SNOW_COUNT.toFloat()..
                                WallpaperSettings.MAX_SNOW_COUNT.toFloat(),
                            steps = 27,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(
                                R.string.snow_count_low,
                                WallpaperSettings.MIN_SNOW_COUNT
                            ),
                            end = stringResource(
                                R.string.snow_count_high,
                                WallpaperSettings.MAX_SNOW_COUNT
                            )
                        )
                        Spacer(Modifier.height(16.dp))
                        LabelWithValue(
                            title = stringResource(R.string.snow_size_title),
                            value = stringResource(R.string.snow_size_value, snowSize)
                        )
                        ExpressiveSlider(
                            value = snowSize.toFloat(),
                            onValueChange = { snowSize = it.roundToInt() },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(
                                    snowSizePercent = snowSize
                                ))
                            },
                            valueRange = WallpaperSettings.MIN_SNOW_SIZE_PERCENT.toFloat()..
                                WallpaperSettings.MAX_SNOW_SIZE_PERCENT.toFloat(),
                            steps = 19,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(R.string.snow_size_low),
                            end = stringResource(R.string.snow_size_high)
                        )
                        Spacer(Modifier.height(16.dp))
                        LabelWithValue(
                            title = stringResource(R.string.snow_speed_title),
                            value = stringResource(R.string.snow_speed_value, snowSpeed)
                        )
                        ExpressiveSlider(
                            value = snowSpeed.toFloat(),
                            onValueChange = { snowSpeed = it.roundToInt() },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(
                                    snowSpeedPercent = snowSpeed
                                ))
                            },
                            valueRange = WallpaperSettings.MIN_SNOW_SPEED_PERCENT.toFloat()..
                                WallpaperSettings.MAX_SNOW_SPEED_PERCENT.toFloat(),
                            steps = 54,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(R.string.snow_speed_low),
                            end = stringResource(R.string.snow_speed_high)
                        )
                    }

                    if (style == ShapeStyle.BUBBLES) {
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = stringResource(R.string.bubble_settings_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.bubble_settings_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(14.dp))
                        LabelWithValue(
                            title = stringResource(R.string.bubble_intensity_title),
                            value = stringResource(
                                R.string.bubble_intensity_value,
                                bubbleIntensity
                            )
                        )
                        ExpressiveSlider(
                            value = bubbleIntensity.toFloat(),
                            onValueChange = { bubbleIntensity = it.roundToInt() },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(
                                    bubbleIntensity = bubbleIntensity
                                ))
                            },
                            valueRange =
                                WallpaperSettings.MIN_BUBBLE_INTENSITY.toFloat()..
                                    WallpaperSettings.MAX_BUBBLE_INTENSITY.toFloat(),
                            steps = 15,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(
                                R.string.bubble_intensity_low,
                                WallpaperSettings.MIN_BUBBLE_INTENSITY
                            ),
                            end = stringResource(
                                R.string.bubble_intensity_high,
                                WallpaperSettings.MAX_BUBBLE_INTENSITY
                            )
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.bubble_intensity_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }

                    val nothingPuckStyle = style == ShapeStyle.NOTHING_PUCK
                    if (style == ShapeStyle.NOTHING_GLYPHS || nothingPuckStyle) {
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = stringResource(
                                if (nothingPuckStyle) {
                                    R.string.nothing_puck_settings_title
                                } else {
                                    R.string.nothing_settings_title
                                }
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                if (nothingPuckStyle) {
                                    R.string.nothing_puck_settings_hint
                                } else {
                                    R.string.nothing_settings_hint
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(14.dp))
                        LabelWithValue(
                            title = stringResource(R.string.nothing_weight_title),
                            value = stringResource(
                                when (nothingWeight) {
                                    NothingGlyphWeight.THIN -> R.string.nothing_weight_thin
                                    NothingGlyphWeight.THICK -> R.string.nothing_weight_thick
                                    NothingGlyphWeight.EXTRA_THICK ->
                                        R.string.nothing_weight_extra_thick
                                }
                            )
                        )
                        Spacer(Modifier.height(8.dp))
                        val weightGroup = rememberExpressiveGroupState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SettingsChoice(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.nothing_weight_thin),
                                selected = nothingWeight == NothingGlyphWeight.THIN,
                                groupState = weightGroup,
                                index = 0,
                                onClick = {
                                    nothingWeightValue = NothingGlyphWeight.THIN.prefValue
                                    commit(currentSettings.copy(
                                        nothingGlyphWeight = NothingGlyphWeight.THIN
                                    ))
                                }
                            )
                            SettingsChoice(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.nothing_weight_thick),
                                selected = nothingWeight == NothingGlyphWeight.THICK,
                                groupState = weightGroup,
                                index = 1,
                                onClick = {
                                    nothingWeightValue = NothingGlyphWeight.THICK.prefValue
                                    commit(currentSettings.copy(
                                        nothingGlyphWeight = NothingGlyphWeight.THICK
                                    ))
                                }
                            )
                            SettingsChoice(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.nothing_weight_extra_thick),
                                selected = nothingWeight == NothingGlyphWeight.EXTRA_THICK,
                                groupState = weightGroup,
                                index = 2,
                                onClick = {
                                    nothingWeightValue =
                                        NothingGlyphWeight.EXTRA_THICK.prefValue
                                    commit(currentSettings.copy(
                                        nothingGlyphWeight = NothingGlyphWeight.EXTRA_THICK
                                    ))
                                }
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                if (nothingPuckStyle) {
                                    R.string.nothing_puck_weight_hint
                                } else {
                                    R.string.nothing_weight_hint
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(16.dp))
                        LabelWithValue(
                            title = stringResource(R.string.nothing_idle_title),
                            value = stringResource(
                                when (nothingIdleMode) {
                                    NothingIdleMode.CYCLE -> R.string.nothing_idle_cycle
                                    NothingIdleMode.WAVE -> R.string.nothing_idle_wave
                                    NothingIdleMode.BREATH -> R.string.nothing_idle_breath
                                    NothingIdleMode.REST -> R.string.nothing_idle_rest
                                }
                            )
                        )
                        Spacer(Modifier.height(8.dp))
                        val idleGroup = rememberExpressiveGroupState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            NothingIdleMode.entries.forEachIndexed { modeIndex, mode ->
                                SettingsChoice(
                                    modifier = Modifier.weight(1f),
                                    groupState = idleGroup,
                                    index = modeIndex,
                                    label = stringResource(
                                        when (mode) {
                                            NothingIdleMode.CYCLE ->
                                                R.string.nothing_idle_cycle_short
                                            NothingIdleMode.WAVE ->
                                                R.string.nothing_idle_wave_short
                                            NothingIdleMode.BREATH ->
                                                R.string.nothing_idle_breath_short
                                            NothingIdleMode.REST ->
                                                R.string.nothing_idle_rest_short
                                        }
                                    ),
                                    selected = nothingIdleMode == mode,
                                    onClick = {
                                        nothingIdleModeValue = mode.prefValue
                                        commit(currentSettings.copy(
                                            nothingIdleMode = mode
                                        ))
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                if (nothingPuckStyle) {
                                    R.string.nothing_puck_idle_hint
                                } else {
                                    R.string.nothing_idle_hint
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(
                                if (nothingPuckStyle) {
                                    R.string.nothing_puck_music_hint
                                } else {
                                    R.string.nothing_music_hint
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = AccentGreen.copy(alpha = 0.78f)
                        )
                        if (nothingPuckStyle) {
                            Spacer(Modifier.height(14.dp))
                            RealSpectrumRow(
                                checked = realSpectrum && audioPermissionGranted,
                                permissionDenied = spectrumDenied,
                                musicLoudnessMode = true,
                                onToggle = toggleRealSpectrum
                            )
                        } else {
                            Spacer(Modifier.height(18.dp))
                            LyricsSettingsBlock(
                                lyricsEnabled = lyricsEnabled,
                                notificationAccess = notificationAccess,
                                onToggle = { enabled ->
                                    lyricsEnabled = enabled
                                    commit(currentSettings.copy(
                                        lyricsEnabled = enabled
                                    ))
                                },
                                onOpenNotificationAccess = {
                                    openNotificationAccessSettings(context)
                                }
                            )
                        }
                    }

                    if (style == ShapeStyle.SCENE_PAIR) {
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = stringResource(R.string.scene_pair_settings_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.scene_pair_settings_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(12.dp))
                        SceneSlotRow(
                            title = stringResource(R.string.scene_pair_lock_title),
                            scene = lockScene,
                            onClick = { selectScenePickerTarget(0) }
                        )
                        Spacer(Modifier.height(8.dp))
                        SceneSlotRow(
                            title = stringResource(R.string.scene_pair_home_title),
                            scene = homeScene,
                            onClick = { selectScenePickerTarget(1) }
                        )
                    }
                }

                SettingsCard {
                    SectionLabel(stringResource(R.string.section_fog))
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.fog_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (fogEnabled) TextPrimary else TextMuted
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.fog_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        ExpressiveSwitch(
                            checked = fogEnabled,
                            onCheckedChange = { enabled ->
                                fogEnabled = enabled
                                commit(currentSettings.copy(fogEnabled = enabled))
                            }
                        )
                    }
                    if (fogEnabled) {
                        Spacer(Modifier.height(14.dp))
                        LabelWithValue(
                            title = stringResource(R.string.fog_visibility_title),
                            value = stringResource(
                                R.string.fog_visibility_value,
                                fogVisibility
                            )
                        )
                        ExpressiveSlider(
                            value = fogVisibility.toFloat(),
                            onValueChange = { fogVisibility = it.roundToInt() },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(
                                    fogVisibility = fogVisibility
                                ))
                            },
                            valueRange = WallpaperSettings.MIN_FOG_VISIBILITY.toFloat()..
                                WallpaperSettings.MAX_FOG_VISIBILITY.toFloat(),
                            steps = 15,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(R.string.fog_visibility_near),
                            end = stringResource(R.string.fog_visibility_far)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.fog_visibility_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }

                if (style == ShapeStyle.PHOTO) {
                    PhotoPickerCard(
                        ready = photoReady,
                        busy = photoBusy,
                        progress = photoProgress,
                        error = photoError,
                        fit = photoFit,
                        onPick = {
                            photoError = false
                            photoPicker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                )
                            )
                        },
                        onConfigureFit = { showPhotoFitSheet = true }
                    )
                } else if (style == ShapeStyle.LOCK_HOME) {
                    LockHomePickerCard(
                        lockReady = lockMediaReady,
                        homeReady = homeMediaReady,
                        lockBusy = lockMediaBusy,
                        homeBusy = homeMediaBusy,
                        lockProgress = lockMediaProgress,
                        homeProgress = homeMediaProgress,
                        lockError = lockMediaError,
                        homeError = homeMediaError,
                        fit = photoFit,
                        transitionMs = lockHomeTransitionMs,
                        onPickLock = {
                            lockMediaError = false
                            lockMediaPicker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                )
                            )
                        },
                        onPickHome = {
                            homeMediaError = false
                            homeMediaPicker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                )
                            )
                        },
                        onConfigureFit = { showPhotoFitSheet = true },
                        onTransitionChange = { lockHomeTransitionMs = it },
                        onTransitionFinished = {
                            commit(currentSettings.copy(
                                lockHomeTransitionMs = lockHomeTransitionMs
                            ))
                        }
                    )
                } else if (style == ShapeStyle.HAND) {
                    HandSettingsCard(
                        ready = handMediaReady,
                        busy = handMediaBusy,
                        progress = handMediaProgress,
                        error = handMediaError,
                        musicMetadataEnabled = musicMetadataEnabled,
                        lyricsEnabled = lyricsEnabled,
                        lyricsOnLockScreen = lyricsOnLockScreen,
                        lyricsOnHomeScreen = lyricsOnHomeScreen,
                        notificationAccess = notificationAccess,
                        onPick = {
                            handMediaError = false
                            handMediaPicker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                )
                            )
                        },
                        onToggleMusicMetadata = { enabled ->
                            musicMetadataEnabled = enabled
                            commit(currentSettings.copy(
                                musicMetadataEnabled = enabled
                            ))
                        },
                        onToggleLyrics = { enabled ->
                            lyricsEnabled = enabled
                            commit(currentSettings.copy(
                                lyricsEnabled = enabled
                            ))
                        },
                        onToggleLyricsOnLockScreen = { enabled ->
                            lyricsOnLockScreen = enabled
                            commit(currentSettings.copy(
                                lyricsOnLockScreen = enabled
                            ))
                        },
                        onToggleLyricsOnHomeScreen = { enabled ->
                            lyricsOnHomeScreen = enabled
                            commit(currentSettings.copy(
                                lyricsOnHomeScreen = enabled
                            ))
                        },
                        onOpenNotificationAccess = {
                            openNotificationAccessSettings(context)
                        }
                    )
                }

                run {
                    SettingsCard {
                        SectionLabel(
                            stringResource(
                                if (style == ShapeStyle.PHOTO) {
                                    R.string.section_resolution_photo
                                } else {
                                    R.string.section_resolution
                                }
                            )
                        )
                        Spacer(Modifier.height(10.dp))
                        LabelWithValue(
                            title = stringResource(
                                if (style == ShapeStyle.PHOTO) {
                                    R.string.photo_resolution_title
                                } else {
                                    R.string.resolution_title
                                }
                            ),
                            value = stringResource(R.string.resolution_value, shownColumns)
                        )
                        ExpressiveSlider(
                            value = columns,
                            onValueChange = { columns = it },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(columns = columns.roundToInt()))
                            },
                            valueRange = WallpaperSettings.MIN_COLUMNS.toFloat()..
                                WallpaperSettings.MAX_COLUMNS.toFloat(),
                            steps = 39,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = WallpaperSettings.MIN_COLUMNS.toString(),
                            end = WallpaperSettings.MAX_COLUMNS.toString()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                if (style == ShapeStyle.PHOTO) {
                                    R.string.photo_resolution_hint
                                } else {
                                    R.string.resolution_hint
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }

                if (style != ShapeStyle.PHOTO &&
                    style != ShapeStyle.FASTFETCH
                ) {
                    SettingsCard {
                        SectionLabel(stringResource(R.string.section_motion))
                        Spacer(Modifier.height(10.dp))
                        if (style != ShapeStyle.LOCK_HOME) {
                        LabelWithValue(
                            title = stringResource(R.string.speed_title),
                            value = stringResource(R.string.speed_value, speed.roundToInt())
                        )
                        ExpressiveSlider(
                            value = speed,
                            onValueChange = { speed = it },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(speedDegPerSec = speed))
                            },
                            valueRange = WallpaperSettings.MIN_SPEED..WallpaperSettings.MAX_SPEED,
                            steps = 39,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(R.string.speed_slow),
                            end = stringResource(R.string.speed_fast)
                        )
                        if (style == ShapeStyle.WAVES) {
                            Spacer(Modifier.height(16.dp))
                            LabelWithValue(
                                title = stringResource(R.string.wave_beat_title),
                                value = stringResource(
                                    R.string.wave_beat_value,
                                    waveBeat
                                )
                            )
                            ExpressiveSlider(
                                value = waveBeat.toFloat(),
                                onValueChange = { waveBeat = it.roundToInt() },
                                onValueChangeFinished = {
                                    commit(currentSettings.copy(
                                        waveBeatPercent = waveBeat
                                    ))
                                },
                                valueRange =
                                    WallpaperSettings.MIN_WAVE_BEAT_PERCENT.toFloat()..
                                        WallpaperSettings.MAX_WAVE_BEAT_PERCENT.toFloat(),
                                steps = 35,
                                colors = asciiSliderColors()
                            )
                            SliderLimits(
                                start = stringResource(R.string.wave_beat_low),
                                end = stringResource(R.string.wave_beat_high)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.wave_beat_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                            Spacer(Modifier.height(14.dp))
                            LabelWithValue(
                                title = stringResource(R.string.wave_spread_title),
                                value = stringResource(
                                    R.string.wave_spread_value,
                                    waveSpread
                                )
                            )
                            ExpressiveSlider(
                                value = waveSpread.toFloat(),
                                onValueChange = { waveSpread = it.roundToInt() },
                                onValueChangeFinished = {
                                    commit(currentSettings.copy(
                                        waveSpreadPercent = waveSpread
                                    ))
                                },
                                valueRange =
                                    WallpaperSettings.MIN_WAVE_SPREAD_PERCENT.toFloat()..
                                        WallpaperSettings.MAX_WAVE_SPREAD_PERCENT.toFloat(),
                                steps = 19,
                                colors = asciiSliderColors()
                            )
                            SliderLimits(
                                start = stringResource(R.string.wave_spread_low),
                                end = stringResource(R.string.wave_spread_high)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.wave_spread_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                            Spacer(Modifier.height(14.dp))
                            RealSpectrumRow(
                                checked = realSpectrum && audioPermissionGranted,
                                permissionDenied = spectrumDenied,
                                onToggle = toggleRealSpectrum
                            )
                        }
                        } // LOCK_HOME has no spinning object to tune.
                        Spacer(Modifier.height(16.dp))
                        LabelWithValue(
                            title = stringResource(R.string.fps_title),
                            value = stringResource(R.string.fps_value, targetFps)
                        )
                        Spacer(Modifier.height(8.dp))
                        val fpsGroup = rememberExpressiveGroupState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            WallpaperSettings.FPS_OPTIONS.forEachIndexed { fpsIndex, fps ->
                                FpsChoice(
                                    modifier = Modifier.weight(1f),
                                    fps = fps,
                                    selected = targetFps == fps,
                                    groupState = fpsGroup,
                                    index = fpsIndex,
                                    onClick = { selectFps(fps) }
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.fps_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(16.dp))
                        AutoPerformanceRow(
                            enabled = autoPerformance,
                            capped = PerformancePolicy.isCapped(
                                currentSettings,
                                appContext
                            ),
                            effectiveColumns = PerformancePolicy.effective(
                                currentSettings,
                                appContext
                            ).columns,
                            effectiveFps = PerformancePolicy.effective(
                                currentSettings,
                                appContext
                            ).targetFps,
                            onToggle = { enabled ->
                                autoPerformance = enabled
                                commit(
                                    currentSettings.copy(
                                        autoPerformanceEnabled = enabled
                                    )
                                )
                            }
                        )
                    }

                    if (style != ShapeStyle.LOCK_HOME) {
                    SettingsCard {
                        SectionLabel(stringResource(R.string.section_lines))
                        Spacer(Modifier.height(10.dp))
                        LabelWithValue(
                            title = stringResource(R.string.line_width_title),
                            value = stringResource(
                                R.string.line_width_value,
                                String.format(Locale.getDefault(), "%.1f", lineWidth)
                            )
                        )
                        ExpressiveSlider(
                            value = lineWidth,
                            onValueChange = { lineWidth = it },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(lineWidth = lineWidth))
                            },
                            valueRange = WallpaperSettings.MIN_LINE_WIDTH..
                                WallpaperSettings.MAX_LINE_WIDTH,
                            steps = 19,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(R.string.line_width_thin),
                            end = stringResource(R.string.line_width_thick)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.line_width_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    }

                    if (style != ShapeStyle.WAVES &&
                        style != ShapeStyle.LOCK_HOME
                    ) {
                        UnlockNoteCard(
                            enabled = unlockAnimationEnabled,
                            onToggle = { enabled ->
                                unlockAnimationEnabled = enabled
                                commit(currentSettings.copy(
                                    unlockAnimationEnabled = enabled
                                ))
                            }
                        )
                    }
                }

                SettingsCard {
                    SectionLabel(
                        stringResource(
                            if (style == ShapeStyle.PHOTO) {
                                R.string.section_symbols_color_photo
                            } else {
                                R.string.section_symbols_color
                            }
                        )
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.symbol_style_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.symbol_style_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(10.dp))
                    val symbolGroup = rememberExpressiveGroupState()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SymbolStyleChoice(
                            modifier = Modifier.weight(1f),
                            symbolStyle = SymbolStyle.ASCII,
                            selected = symbolStyle == SymbolStyle.ASCII,
                            glyphColor = glyphColorValue,
                            groupState = symbolGroup,
                            index = 0,
                            onClick = { selectSymbolStyle(SymbolStyle.ASCII) }
                        )
                        SymbolStyleChoice(
                            modifier = Modifier.weight(1f),
                            symbolStyle = SymbolStyle.NOTHING,
                            selected = symbolStyle == SymbolStyle.NOTHING,
                            glyphColor = glyphColorValue,
                            groupState = symbolGroup,
                            index = 1,
                            onClick = { selectSymbolStyle(SymbolStyle.NOTHING) }
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    ColorSettingRow(
                        title = stringResource(R.string.glyph_color_title),
                        argb = glyphColorValue,
                        onEdit = { showGlyphColorPicker = true }
                    )
                    Spacer(Modifier.height(8.dp))
                    ColorSettingRow(
                        title = stringResource(R.string.background_color_title),
                        argb = backgroundColorValue,
                        onEdit = { showBackgroundColorPicker = true }
                    )
                    Spacer(Modifier.height(14.dp))
                    LabelWithValue(
                        title = stringResource(R.string.glyph_opacity_title),
                        value = stringResource(
                            R.string.glyph_opacity_value,
                            glyphOpacity
                        )
                    )
                    ExpressiveSlider(
                        value = glyphOpacity.toFloat(),
                        onValueChange = { glyphOpacity = it.roundToInt() },
                        onValueChangeFinished = {
                            commit(currentSettings.copy(
                                glyphOpacityPercent = glyphOpacity
                            ))
                        },
                        valueRange = WallpaperSettings.MIN_GLYPH_OPACITY_PERCENT
                            .toFloat()..WallpaperSettings.MAX_GLYPH_OPACITY_PERCENT
                            .toFloat(),
                        steps = 8,
                        colors = asciiSliderColors()
                    )
                    SliderLimits(
                        start = stringResource(R.string.glyph_opacity_soft),
                        end = stringResource(R.string.glyph_opacity_solid)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.glyph_opacity_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.color_custom_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.color_system_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }

                SettingsCard {
                    SectionLabel(stringResource(R.string.section_fill))
                    Spacer(Modifier.height(10.dp))
                    ExpressiveToggleRow(
                        title = stringResource(R.string.pixel_fill_title),
                        detail = stringResource(R.string.pixel_fill_hint),
                        checked = pixelFillEnabled,
                        onCheckedChange = { enabled ->
                            pixelFillEnabled = enabled
                            commit(currentSettings.copy(
                                pixelFillEnabled = enabled
                            ))
                        },
                        toggleDescription = stringResource(
                            R.string.pixel_fill_toggle_description
                        )
                    )
                    Spacer(Modifier.height(16.dp))
                    ExpressiveToggleRow(
                        title = stringResource(R.string.media_color_title),
                        detail = stringResource(R.string.media_color_hint),
                        checked = mediaColorEnabled,
                        onCheckedChange = { enabled ->
                            mediaColorEnabled = enabled
                            commit(currentSettings.copy(
                                mediaColorEnabled = enabled
                            ))
                        },
                        toggleDescription = stringResource(
                            R.string.media_color_toggle_description
                        ),
                        statusText = if (style != ShapeStyle.PHOTO &&
                            style != ShapeStyle.LOCK_HOME &&
                            style != ShapeStyle.HAND
                        ) {
                            stringResource(R.string.media_color_unavailable)
                        } else {
                            null
                        }
                    )
                }

                run {
                    SettingsCard {
                        SectionLabel(stringResource(R.string.section_goon))
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.goon_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (goonEnabled) TextPrimary else TextMuted
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.goon_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            ExpressiveSwitch(
                                checked = goonEnabled,
                                onCheckedChange = ::setGoonEnabled
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        ExpressiveButton(
                            onClick = { goonImagePicker.launch(arrayOf("image/*")) },
                            enabled = !goonBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    when {
                                        goonBusy -> R.string.goon_importing
                                        goonReady -> R.string.goon_replace
                                        else -> R.string.goon_pick
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                when {
                                    goonError -> R.string.goon_import_failed
                                    goonReady -> R.string.goon_ready
                                    else -> R.string.goon_not_ready
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (goonError) Amber else TextMuted
                        )
                        Spacer(Modifier.height(16.dp))
                        LabelWithValue(
                            title = stringResource(R.string.goon_position_title),
                            value = stringResource(
                                when (goonPosition.coerceIn(0, 3)) {
                                    0 -> R.string.goon_position_top_left
                                    1 -> R.string.goon_position_top_right
                                    2 -> R.string.goon_position_bottom_left
                                    else -> R.string.goon_position_bottom_right
                                }
                            )
                        )
                        Spacer(Modifier.height(8.dp))
                        val goonPositionGroup = rememberExpressiveGroupState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                0 to R.string.goon_corner_tl,
                                1 to R.string.goon_corner_tr,
                                2 to R.string.goon_corner_bl,
                                3 to R.string.goon_corner_br
                            ).forEachIndexed { cornerIndex, (position, labelRes) ->
                                SettingsChoice(
                                    modifier = Modifier.weight(1f),
                                    groupState = goonPositionGroup,
                                    index = cornerIndex,
                                    label = stringResource(labelRes),
                                    selected = goonPosition.coerceIn(0, 3) == position,
                                    onClick = { setGoonPosition(position) }
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        LabelWithValue(
                            title = stringResource(R.string.goon_size_title),
                            value = stringResource(
                                R.string.goon_size_value,
                                goonSizePercent
                            )
                        )
                        ExpressiveSlider(
                            value = goonSizePercent.toFloat(),
                            onValueChange = { goonSizePercent = it.roundToInt() },
                            onValueChangeFinished = {
                                commit(currentSettings.copy(
                                    goonSizePercent = goonSizePercent
                                ))
                            },
                            valueRange =
                                WallpaperSettings.MIN_GOON_SIZE_PERCENT.toFloat()..
                                    WallpaperSettings.MAX_GOON_SIZE_PERCENT.toFloat(),
                            steps = 7,
                            colors = asciiSliderColors()
                        )
                        SliderLimits(
                            start = stringResource(R.string.goon_size_small),
                            end = stringResource(R.string.goon_size_large)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.goon_label_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.goon_ascii_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = AccentGreen.copy(alpha = 0.78f)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExpressiveButton(
                            onClick = {
                                commit()
                                onInstallWallpaper()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.install_wallpaper),
                                style = MaterialTheme.typography.labelLarge,
                                letterSpacing = 0.8.sp
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("→", fontSize = 22.sp, fontWeight = FontWeight.Black)
                        }
                        Text(
                            text = stringResource(R.string.install_hint),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            textAlign = TextAlign.Center
                        )
                        ExpressiveTextButton(
                            onClick = { showStaticWallpaperDialog = true },
                            enabled = !staticWallpaperBusy && !staticPickerBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(
                                    if (staticWallpaperBusy) {
                                        R.string.static_wallpaper_working
                                    } else {
                                        R.string.static_wallpaper_button
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (staticWallpaperBusy) TextMuted else AccentGreen
                            )
                        }
                        ExpressiveTextButton(
                            onClick = { openSystemWallpaperPicker() },
                            enabled = !staticWallpaperBusy && !staticPickerBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(
                                    if (staticPickerBusy) {
                                        R.string.static_wallpaper_picker_working
                                    } else {
                                        R.string.static_wallpaper_picker_button
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (staticPickerBusy) {
                                    TextMuted
                                } else {
                                    AccentGreen.copy(alpha = 0.86f)
                                }
                            )
                        }
                        Text(
                            text = stringResource(R.string.static_wallpaper_detail),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.static_wallpaper_picker_hint),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted.copy(alpha = 0.78f),
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(Modifier.height(16.dp))
                    SettingsCard {
                        SectionLabel(stringResource(R.string.section_language))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.language_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.language_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(10.dp))
                        val languageGroup = rememberExpressiveGroupState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SettingsChoice(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.language_russian),
                                selected = appLanguage == AppLanguage.RUSSIAN,
                                groupState = languageGroup,
                                index = 0,
                                onClick = { selectLanguage(AppLanguage.RUSSIAN) }
                            )
                            SettingsChoice(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.language_english),
                                selected = appLanguage == AppLanguage.ENGLISH,
                                groupState = languageGroup,
                                index = 1,
                                onClick = { selectLanguage(AppLanguage.ENGLISH) }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_live_note),
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentGreen.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.app_version_label),
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted.copy(alpha = 0.55f),
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Pinned preview overlay. The card is a plain Box without any
            // pointer-input modifier, so swipes that begin on the preview fall
            // through to the full-screen scroll column underneath. The opaque
            // gradient hides settings as they scroll behind the preview.
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to topGlow,
                            0.72f to background,
                            1f to background
                        )
                    )
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        top = previewTopPadding,
                        bottom = previewBottomPadding
                    )
            ) {
                AsciiPreviewCard(
                    settings = currentSettings,
                    columns = shownColumns,
                    photoReady = photoReady,
                    photoBusy = photoBusy,
                    photoProgress = photoProgress,
                    phoneWidth = previewPhoneWidth,
                    cardHeight = previewCardHeight,
                    compact = compactPreview,
                    previewPaused = scrollState.isScrollInProgress
                )
            }
        }
    }

    if (showPhotoFitSheet &&
        (photoReady ||
            (style == ShapeStyle.LOCK_HOME && (lockMediaReady || homeMediaReady)))
    ) {
        PhotoFitSheet(
            selectedFit = photoFit,
            onSelect = ::selectPhotoFit,
            onDismiss = { showPhotoFitSheet = false }
        )
    }

    if (scenePickerTarget >= 0) {
        ScenePickerSheet(
            selectedScene = if (scenePickerTarget == 0) lockScene else homeScene,
            onSelect = { scene ->
                if (scenePickerTarget == 0) {
                    selectLockScene(scene)
                } else {
                    selectHomeScene(scene)
                }
                scenePickerTarget = -1
            },
            onDismiss = { scenePickerTarget = -1 }
        )
    }

    if (showGlyphColorPicker) {
        ColorPickerDialog(
            title = stringResource(R.string.glyph_color_title),
            initialColor = glyphColorValue,
            presets = GLYPH_COLOR_PRESETS,
            onDismiss = { showGlyphColorPicker = false },
            onConfirm = { color ->
                selectGlyphColor(color)
                showGlyphColorPicker = false
            }
        )
    }

    if (showBackgroundColorPicker) {
        ColorPickerDialog(
            title = stringResource(R.string.background_color_title),
            initialColor = backgroundColorValue,
            presets = BACKGROUND_COLOR_PRESETS,
            onDismiss = { showBackgroundColorPicker = false },
            onConfirm = { color ->
                selectBackgroundColor(color)
                showBackgroundColorPicker = false
            }
        )
    }

    if (showAiPulseColorPicker) {
        ColorPickerDialog(
            title = stringResource(R.string.ai_pulse_color_title),
            initialColor = aiPulseColorValue,
            presets = AI_PULSE_COLOR_PRESETS,
            onDismiss = { showAiPulseColorPicker = false },
            onConfirm = { color ->
                selectAiPulseColor(color)
                showAiPulseColorPicker = false
            }
        )
    }

    if (showStaticWallpaperDialog) {
        AlertDialog(
            onDismissRequest = { showStaticWallpaperDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.static_wallpaper_confirm_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.static_wallpaper_confirm_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            },
            confirmButton = {
                ExpressiveTextButton(onClick = { exportStaticWallpaper() }) {
                    Text(
                        text = stringResource(R.string.static_wallpaper_confirm_yes),
                        color = AccentGreen
                    )
                }
            },
            dismissButton = {
                ExpressiveTextButton(onClick = { showStaticWallpaperDialog = false }) {
                    Text(
                        text = stringResource(R.string.static_wallpaper_cancel),
                        color = TextMuted
                    )
                }
            }
        )
    }
}

@Composable
private fun Header() {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "ASCII LIVE WALLPAPER",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.4.sp
            )
        }
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary
        )
    }
}

/**
 * Portrait phone mockup that renders the wallpaper directly at the mockup's
 * portrait proportions, fitted to its width and height without distortion.
 */
@Composable
private fun PhoneMockup(
    settings: WallpaperSettings,
    previewPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val phoneShape = RoundedCornerShape(30.dp)
    val screenShape = RoundedCornerShape(24.dp)
    val phoneDescription = stringResource(R.string.preview_phone_description)
    val bezel = MaterialTheme.colorScheme.surfaceVariant
    val rim = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    Box(
        modifier = modifier
            .aspectRatio(9f / 16f)
            .clip(phoneShape)
            .background(bezel)
            .border(1.5.dp, rim, phoneShape)
            .padding(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(screenShape)
                .background(Color.Black)
                .semantics {
                    contentDescription = phoneDescription
                }
        ) {
            LiveAsciiPreview(
                settings = settings,
                paused = previewPaused,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 5.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF111116))
                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            )
        }
    }
}

@Composable
private fun AsciiPreviewCard(
    settings: WallpaperSettings,
    columns: Int,
    photoReady: Boolean,
    photoBusy: Boolean,
    photoProgress: MediaAsciiStore.ImportProgress?,
    phoneWidth: Dp,
    cardHeight: Dp,
    compact: Boolean,
    previewPaused: Boolean
) {
    // Plain Box instead of a Material Card/Surface: Surface installs a
    // pointer-input blocker, and this card sits above the full-screen scroll
    // column. Without it, swipes that start on the preview still scroll.
    val previewShape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(cardHeight)
            .clip(previewShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(
                BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                ),
                previewShape
            )
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PhoneMockup(
                settings = settings,
                previewPaused = previewPaused,
                modifier = Modifier.width(phoneWidth)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clipToBounds(),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.preview_live),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            R.string.preview_stats,
                            columns,
                            settings.targetFps
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(if (compact) 5.dp else 8.dp))
                Text(
                    text = stringResource(sceneTitleRes(settings.style)),
                    style = if (compact) {
                        MaterialTheme.typography.titleMedium
                    } else {
                        MaterialTheme.typography.titleLarge
                    },
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!compact) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(sceneDetailRes(settings.style)),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.preview_fit_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (settings.style == ShapeStyle.PHOTO &&
                        (!photoReady || photoBusy)
                    ) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                if (photoBusy) {
                                    R.string.photo_preview_busy
                                } else {
                                    R.string.photo_preview_missing
                                }
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val progress = photoProgress
                        if (photoBusy && progress != null && progress.totalFrames > 0) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(
                                    R.string.photo_progress_percent,
                                    progress.percent
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HandSettingsCard(
    ready: Boolean,
    busy: Boolean,
    progress: MediaAsciiStore.ImportProgress?,
    error: Boolean,
    musicMetadataEnabled: Boolean,
    lyricsEnabled: Boolean,
    lyricsOnLockScreen: Boolean,
    lyricsOnHomeScreen: Boolean,
    notificationAccess: Boolean,
    onPick: () -> Unit,
    onToggleMusicMetadata: (Boolean) -> Unit,
    onToggleLyrics: (Boolean) -> Unit,
    onToggleLyricsOnLockScreen: (Boolean) -> Unit,
    onToggleLyricsOnHomeScreen: (Boolean) -> Unit,
    onOpenNotificationAccess: () -> Unit
) {
    SettingsCard {
        SectionLabel(stringResource(R.string.section_hand))
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.hand_media_title),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.hand_media_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
        Spacer(Modifier.height(12.dp))
        ExpressiveButton(
            onClick = onPick,
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Text(
                text = stringResource(
                    when {
                        busy -> R.string.hand_media_processing_button
                        ready -> R.string.hand_media_replace
                        else -> R.string.hand_media_pick
                    }
                ),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                busy -> stringResource(
                    R.string.hand_media_processing
                ) + (progress?.let { " " + it.percent + "%" } ?: "")
                error -> stringResource(R.string.hand_media_error)
                ready -> stringResource(R.string.hand_media_ready)
                else -> stringResource(R.string.hand_media_missing)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (error) {
                MaterialTheme.colorScheme.error
            } else {
                TextMuted
            }
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.hand_music_title),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.hand_music_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
        Spacer(Modifier.height(10.dp))
        ExpressiveToggleRow(
            title = stringResource(R.string.hand_music_title),
            detail = stringResource(R.string.hand_music_access_title),
            checked = musicMetadataEnabled,
            onCheckedChange = onToggleMusicMetadata,
            toggleDescription = stringResource(
                R.string.hand_music_toggle_description
            ),
            statusText = stringResource(
                if (notificationAccess) {
                    R.string.hand_music_access_granted
                } else {
                    R.string.hand_music_access_missing
                }
            ),
            statusColor = if (notificationAccess) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.tertiary
            }
        )
        if (musicMetadataEnabled && !notificationAccess) {
            Spacer(Modifier.height(8.dp))
            ExpressiveButton(
                onClick = onOpenNotificationAccess,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = stringResource(R.string.hand_music_open_access),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.hand_music_access_hint),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
        Spacer(Modifier.height(18.dp))
        LyricsSettingsBlock(
            lyricsEnabled = lyricsEnabled,
            notificationAccess = notificationAccess,
            onToggle = onToggleLyrics,
            onOpenNotificationAccess = onOpenNotificationAccess,
            lockScreenLyricsEnabled = lyricsOnLockScreen,
            onToggleLockScreenLyrics = onToggleLyricsOnLockScreen,
            homeScreenLyricsEnabled = lyricsOnHomeScreen,
            onToggleHomeScreenLyrics = onToggleLyricsOnHomeScreen
        )
    }
}

@Composable
private fun LyricsSettingsBlock(
    lyricsEnabled: Boolean,
    notificationAccess: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenNotificationAccess: () -> Unit,
    lockScreenLyricsEnabled: Boolean? = null,
    onToggleLockScreenLyrics: ((Boolean) -> Unit)? = null,
    homeScreenLyricsEnabled: Boolean? = null,
    onToggleHomeScreenLyrics: ((Boolean) -> Unit)? = null
) {
    Text(
        text = stringResource(R.string.lyrics_title),
        style = MaterialTheme.typography.titleLarge,
        color = TextPrimary
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = stringResource(R.string.lyrics_hint),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted
    )
    Spacer(Modifier.height(10.dp))
    ExpressiveToggleRow(
        title = stringResource(R.string.lyrics_toggle_title),
        detail = stringResource(R.string.lyrics_toggle_detail),
        checked = lyricsEnabled,
        onCheckedChange = onToggle,
        toggleDescription = stringResource(
            R.string.lyrics_toggle_description
        ),
        statusText = stringResource(
            if (notificationAccess) {
                R.string.lyrics_access_granted
            } else {
                R.string.lyrics_access_missing
            }
        ),
        statusColor = if (notificationAccess) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.tertiary
        }
    )
    if (lyricsEnabled && !notificationAccess) {
        Spacer(Modifier.height(8.dp))
        ExpressiveButton(
            onClick = onOpenNotificationAccess,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text(
                text = stringResource(R.string.hand_music_open_access),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.lyrics_access_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
    }
    if (lyricsEnabled && lockScreenLyricsEnabled != null &&
        onToggleLockScreenLyrics != null
    ) {
        Spacer(Modifier.height(12.dp))
        ExpressiveToggleRow(
            title = stringResource(R.string.lyrics_lockscreen_title),
            detail = stringResource(R.string.lyrics_lockscreen_detail),
            checked = lockScreenLyricsEnabled,
            onCheckedChange = onToggleLockScreenLyrics,
            toggleDescription = stringResource(
                R.string.lyrics_lockscreen_description
            )
        )
    }
    if (lyricsEnabled && homeScreenLyricsEnabled != null &&
        onToggleHomeScreenLyrics != null
    ) {
        Spacer(Modifier.height(12.dp))
        ExpressiveToggleRow(
            title = stringResource(R.string.lyrics_homescreen_title),
            detail = stringResource(R.string.lyrics_homescreen_detail),
            checked = homeScreenLyricsEnabled,
            onCheckedChange = onToggleHomeScreenLyrics,
            toggleDescription = stringResource(
                R.string.lyrics_homescreen_description
            )
        )
    }
}

@Composable
private fun LockHomePickerCard(
    lockReady: Boolean,
    homeReady: Boolean,
    lockBusy: Boolean,
    homeBusy: Boolean,
    lockProgress: MediaAsciiStore.ImportProgress?,
    homeProgress: MediaAsciiStore.ImportProgress?,
    lockError: Boolean,
    homeError: Boolean,
    fit: PhotoFit,
    transitionMs: Int,
    onPickLock: () -> Unit,
    onPickHome: () -> Unit,
    onConfigureFit: () -> Unit,
    onTransitionChange: (Int) -> Unit,
    onTransitionFinished: () -> Unit
) {
    SettingsCard {
        SectionLabel(stringResource(R.string.section_lock_home))
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.lock_home_title),
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.lock_home_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LockHomeSlotCard(
                modifier = Modifier.weight(1f),
                title = stringResource(R.string.lock_home_lock),
                icon = "◐",
                ready = lockReady,
                busy = lockBusy,
                progress = lockProgress,
                error = lockError,
                onClick = onPickLock
            )
            LockHomeSlotCard(
                modifier = Modifier.weight(1f),
                title = stringResource(R.string.lock_home_home),
                icon = "▣",
                ready = homeReady,
                busy = homeBusy,
                progress = homeProgress,
                error = homeError,
                onClick = onPickHome
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f))
                .border(1.dp, PanelBorder, RoundedCornerShape(12.dp))
                .padding(start = 12.dp, top = 7.dp, bottom = 7.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.photo_fit_row_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentGreen
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.photo_fit_current,
                        stringResource(
                            if (fit == PhotoFit.CONTAIN) {
                                R.string.photo_fit_row_contain
                            } else {
                                R.string.photo_fit_row_cover
                            }
                        )
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary
                )
            }
            ExpressiveTextButton(
                onClick = onConfigureFit,
                enabled = lockReady || homeReady
            ) {
                Text(
                    text = stringResource(R.string.photo_fit_change),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (lockReady || homeReady) AccentGreen else TextMuted
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        LabelWithValue(
            title = stringResource(R.string.lock_home_transition_title),
            value = stringResource(
                R.string.lock_home_transition_value,
                String.format(Locale.getDefault(), "%.1f", transitionMs / 1000f)
            )
        )
        ExpressiveSlider(
            value = transitionMs / 1000f,
            onValueChange = { onTransitionChange((it * 1000f).roundToInt()) },
            onValueChangeFinished = onTransitionFinished,
            valueRange = WallpaperSettings.MIN_LOCK_HOME_TRANSITION_MS / 1000f..
                WallpaperSettings.MAX_LOCK_HOME_TRANSITION_MS / 1000f,
            steps = 26,
            colors = asciiSliderColors()
        )
        SliderLimits(
            start = stringResource(R.string.lock_home_transition_fast),
            end = stringResource(R.string.lock_home_transition_slow)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.lock_home_transition_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
    }
}

@Composable
private fun LockHomeSlotCard(
    modifier: Modifier = Modifier,
    title: String,
    icon: String,
    ready: Boolean,
    busy: Boolean,
    progress: MediaAsciiStore.ImportProgress?,
    error: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val visibleProgress = progress?.takeIf {
        busy && it.totalFrames > 0
    }
    Column(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f))
            .border(
                1.dp,
                if (error) MaterialTheme.colorScheme.error else PanelBorder,
                shape
            )
            .padding(10.dp)
    ) {
        Text(
            text = icon,
            style = MaterialTheme.typography.headlineMedium,
            color = if (ready) AccentGreen else TextMuted
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(
                when {
                    busy -> R.string.photo_processing_button
                    error -> R.string.lock_home_slot_error
                    ready -> R.string.lock_home_slot_ready
                    else -> R.string.lock_home_slot_empty
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = when {
                error -> MaterialTheme.colorScheme.error
                ready || busy -> AccentGreen
                else -> TextMuted
            }
        )
        if (visibleProgress != null) {
            // The gauge and frame counter are fed by the decoder; they show
            // actual sampled frames, not a timer.
            ImportProgressBar(
                progress = visibleProgress,
                modifier = Modifier.padding(top = 6.dp)
            )
            Text(
                text = stringResource(
                    R.string.photo_progress_compact,
                    visibleProgress.percent,
                    visibleProgress.completedFrames,
                    visibleProgress.totalFrames
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        ExpressiveButton(
            onClick = onClick,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = 6.dp,
                vertical = 7.dp
            )
        ) {
            Text(
                text = stringResource(
                    if (ready) R.string.lock_home_replace else R.string.lock_home_pick
                ),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun ImportProgressBar(
    progress: MediaAsciiStore.ImportProgress,
    modifier: Modifier = Modifier
) {
    val fraction = progress.percent.coerceIn(0, 100) / 100f
    val trackColor = PanelBorder
    val fillColor = AccentGreenStrong
    val dotColor = AccentGreen
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(16.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
            }
    ) {
        val stroke = 4.dp.toPx()
        val radius = stroke / 2f
        val centerY = size.height / 2f
        val startX = radius
        val endX = (size.width - radius).coerceAtLeast(startX)
        drawLine(
            color = trackColor,
            start = Offset(startX, centerY),
            end = Offset(endX, centerY),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        val filledEnd = startX + (endX - startX) * fraction
        if (fraction > 0f) {
            drawLine(
                color = fillColor,
                start = Offset(startX, centerY),
                end = Offset(filledEnd, centerY),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
        drawCircle(
            color = dotColor,
            radius = 4.dp.toPx(),
            center = Offset(filledEnd, centerY)
        )
    }
}

@Composable
private fun PhotoPickerCard(
    ready: Boolean,
    busy: Boolean,
    progress: MediaAsciiStore.ImportProgress?,
    error: Boolean,
    fit: PhotoFit,
    onPick: () -> Unit,
    onConfigureFit: () -> Unit
) {
    val fitShape = RoundedCornerShape(12.dp)
    val visibleProgress = progress?.takeIf {
        busy && it.totalFrames > 0
    }
    SettingsCard {
        SectionLabel(stringResource(R.string.section_photo))
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.photo_title),
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(
                when {
                    busy -> R.string.photo_processing
                    error -> R.string.photo_error
                    ready -> R.string.photo_ready
                    else -> R.string.photo_missing
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = when {
                error -> MaterialTheme.colorScheme.error
                ready -> AccentGreen
                else -> TextMuted
            }
        )
        if (visibleProgress != null) {
            ImportProgressBar(
                progress = visibleProgress,
                modifier = Modifier.padding(top = 10.dp)
            )
            Text(
                text = stringResource(
                    R.string.photo_progress_frames,
                    visibleProgress.percent,
                    visibleProgress.completedFrames,
                    visibleProgress.totalFrames
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                modifier = Modifier.padding(top = 5.dp)
            )
        }
        if (ready) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fitShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f))
                    .border(1.dp, PanelBorder, fitShape)
                    .padding(start = 12.dp, top = 7.dp, bottom = 7.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.photo_fit_row_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentGreen
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            R.string.photo_fit_current,
                            stringResource(
                                if (fit == PhotoFit.CONTAIN) {
                                    R.string.photo_fit_row_contain
                                } else {
                                    R.string.photo_fit_row_cover
                                }
                            )
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                }
                ExpressiveTextButton(onClick = onConfigureFit) {
                    Text(
                        text = stringResource(R.string.photo_fit_change),
                        style = MaterialTheme.typography.labelLarge,
                        color = AccentGreen
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        ExpressiveButton(
            onClick = onPick,
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = stringResource(
                    when {
                        busy -> R.string.photo_processing_button
                        ready -> R.string.photo_replace
                        else -> R.string.photo_pick
                    }
                ),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.photo_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
    }
}

@Composable
private fun SettingsChoice(
    modifier: Modifier,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    groupState: ExpressiveGroupState? = null,
    index: Int = 0
) {
    ExpressiveChoice(
        modifier = modifier,
        label = label,
        selected = selected,
        onClick = onClick,
        groupState = groupState,
        index = index
    )
}

@Composable
private fun SceneSlotRow(
    title: String,
    scene: ShapeStyle,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(1.dp, PanelBorder, shape)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = AccentGreen
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(sceneTitleRes(scene)),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        }
        Text(
            text = stringResource(R.string.scene_pair_change),
            modifier = Modifier.padding(horizontal = 10.dp),
            style = MaterialTheme.typography.labelLarge,
            color = AccentGreen
        )
    }
}

private fun sceneTitleRes(scene: ShapeStyle): Int = when (scene) {
    ShapeStyle.BIG_CUBE -> R.string.style_big_cube
    ShapeStyle.DNA -> R.string.style_dna
    ShapeStyle.BLACK_HOLE -> R.string.style_black_hole
    ShapeStyle.DONUT -> R.string.style_donut
    ShapeStyle.COSMOS -> R.string.style_cosmos
    ShapeStyle.SNOW -> R.string.style_snow
    ShapeStyle.FASTFETCH -> R.string.style_fastfetch
    ShapeStyle.WAVES -> R.string.style_waves
    ShapeStyle.LOCK_HOME -> R.string.style_lock_home
    ShapeStyle.PHOTO -> R.string.style_photo
    ShapeStyle.BUBBLES -> R.string.style_bubbles
    ShapeStyle.NOTHING_GLYPHS -> R.string.style_nothing
    ShapeStyle.NOTHING_PUCK -> R.string.style_nothing_puck
    ShapeStyle.TESSERACT -> R.string.style_tesseract
    ShapeStyle.SCENE_PAIR -> R.string.style_scene_pair
    ShapeStyle.TUNNEL -> R.string.style_tunnel
    ShapeStyle.AI -> R.string.style_ai
    ShapeStyle.HAND -> R.string.style_hand
}

private fun sceneDetailRes(scene: ShapeStyle): Int = when (scene) {
    ShapeStyle.BIG_CUBE -> R.string.style_big_cube_detail
    ShapeStyle.DNA -> R.string.style_dna_detail
    ShapeStyle.BLACK_HOLE -> R.string.style_black_hole_detail
    ShapeStyle.DONUT -> R.string.style_donut_detail
    ShapeStyle.COSMOS -> R.string.style_cosmos_detail
    ShapeStyle.SNOW -> R.string.style_snow_detail
    ShapeStyle.FASTFETCH -> R.string.style_fastfetch_detail
    ShapeStyle.WAVES -> R.string.style_waves_detail
    ShapeStyle.LOCK_HOME -> R.string.style_lock_home_detail
    ShapeStyle.PHOTO -> R.string.style_photo_detail
    ShapeStyle.BUBBLES -> R.string.style_bubbles_detail
    ShapeStyle.NOTHING_GLYPHS -> R.string.style_nothing_detail
    ShapeStyle.NOTHING_PUCK -> R.string.style_nothing_puck_detail
    ShapeStyle.TESSERACT -> R.string.style_tesseract_detail
    ShapeStyle.SCENE_PAIR -> R.string.style_scene_pair_detail
    ShapeStyle.TUNNEL -> R.string.style_tunnel_detail
    ShapeStyle.AI -> R.string.style_ai_detail
    ShapeStyle.HAND -> R.string.style_hand_detail
}

private fun sceneTag(scene: ShapeStyle): String = when (scene) {
    ShapeStyle.BIG_CUBE -> "BIG CUBE"
    ShapeStyle.DNA -> "DNA"
    ShapeStyle.BLACK_HOLE -> "BLACK HOLE"
    ShapeStyle.DONUT -> "3D DONUT"
    ShapeStyle.COSMOS -> "COSMOS"
    ShapeStyle.SNOW -> "SNOW"
    ShapeStyle.FASTFETCH -> "SYSINFO"
    ShapeStyle.WAVES -> "AUDIO"
    ShapeStyle.LOCK_HOME -> "LOCK / HOME"
    ShapeStyle.PHOTO -> "MEDIA"
    ShapeStyle.BUBBLES -> "BUBBLES"
    ShapeStyle.NOTHING_GLYPHS -> "NOTHING"
    ShapeStyle.NOTHING_PUCK -> "NOTHING 2a/3a"
    ShapeStyle.TESSERACT -> "4D CUBE"
    ShapeStyle.SCENE_PAIR -> "SCENES"
    ShapeStyle.TUNNEL -> "TUNNEL"
    ShapeStyle.AI -> "WIRES"
    ShapeStyle.HAND -> "HANDS"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScenePickerSheet(
    selectedScene: ShapeStyle,
    onSelect: (ShapeStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val sheetScrollState = rememberScrollState()

    fun hideSheet() {
        scope.launch {
            sheetState.hide()
        }.invokeOnCompletion {
            if (!sheetState.isVisible) onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
        contentColor = TextPrimary,
        scrimColor = Color.Black.copy(alpha = 0.66f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(sheetScrollState)
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            SectionLabel(stringResource(R.string.scene_pair_sheet_label))
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.scene_pair_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.scene_pair_sheet_hint),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
            Spacer(Modifier.height(10.dp))
            ShapeStyle.scenePickerOptions.forEach { scene ->
                StyleOption(
                    title = stringResource(sceneTitleRes(scene)),
                    detail = stringResource(sceneDetailRes(scene)),
                    tag = sceneTag(scene),
                    selected = selectedScene == scene,
                    onClick = {
                        onSelect(scene)
                        hideSheet()
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            ExpressiveTextButton(
                onClick = ::hideSheet,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = stringResource(R.string.scene_pair_cancel),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextMuted
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoFitSheet(
    selectedFit: PhotoFit,
    onSelect: (PhotoFit) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val sheetScrollState = rememberScrollState()

    fun hideSheet() {
        scope.launch {
            sheetState.hide()
        }.invokeOnCompletion {
            if (!sheetState.isVisible) onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
        contentColor = TextPrimary,
        scrimColor = Color.Black.copy(alpha = 0.66f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(sheetScrollState)
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            SectionLabel(stringResource(R.string.photo_fit_sheet_label))
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.photo_fit_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.photo_fit_sheet_hint),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
            Spacer(Modifier.height(14.dp))
            StyleOption(
                title = stringResource(R.string.photo_fit_contain_title),
                detail = stringResource(R.string.photo_fit_contain_detail),
                tag = "FIT",
                selected = selectedFit == PhotoFit.CONTAIN,
                onClick = {
                    onSelect(PhotoFit.CONTAIN)
                    hideSheet()
                }
            )
            StyleOption(
                title = stringResource(R.string.photo_fit_cover_title),
                detail = stringResource(R.string.photo_fit_cover_detail),
                tag = "FULL",
                selected = selectedFit == PhotoFit.COVER,
                onClick = {
                    onSelect(PhotoFit.COVER)
                    hideSheet()
                }
            )
            Spacer(Modifier.height(8.dp))
            ExpressiveTextButton(
                onClick = ::hideSheet,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = stringResource(R.string.photo_fit_close),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextMuted
                )
            }
        }
    }
}

private const val PREVIEW_MAX_FPS = 30
private const val PREVIEW_SUPERSAMPLE = 2f
private const val PREVIEW_BUFFER_COUNT = 3

private class PreviewFrameBuffer(
    val bitmap: Bitmap,
    val canvas: AndroidCanvas
)

/**
 * Small triple-buffered set of software bitmaps for the settings preview.
 * Frames are rendered on a dedicated worker thread, while Compose only
 * presents the latest finished bitmap. Three buffers make sure the worker
 * never overwrites the bitmap currently being presented.
 */
private class PreviewFrameBuffers {
    private var width = 0
    private var height = 0
    private var nextIndex = 0
    private var buffers: List<PreviewFrameBuffer> = emptyList()

    fun nextForRender(
        avoid: Bitmap?,
        renderWidth: Int,
        renderHeight: Int
    ): PreviewFrameBuffer {
        if (buffers.isEmpty() || width != renderWidth || height != renderHeight) {
            width = renderWidth
            height = renderHeight
            buffers = List(PREVIEW_BUFFER_COUNT) {
                val bitmap = Bitmap.createBitmap(
                    renderWidth,
                    renderHeight,
                    Bitmap.Config.ARGB_8888
                )
                PreviewFrameBuffer(bitmap, AndroidCanvas(bitmap))
            }
            nextIndex = 0
        }
        var buffer = buffers[nextIndex]
        nextIndex = (nextIndex + 1) % buffers.size
        if (buffer.bitmap === avoid) {
            buffer = buffers[nextIndex]
            nextIndex = (nextIndex + 1) % buffers.size
        }
        return buffer
    }
}

private fun previewNeedsContinuousLoop(settings: WallpaperSettings): Boolean {
    // A still photo, a still hand composition and a static lock/home pair are
    // complete after their first draw. A still preview renders one frame per
    // settings change instead of running a permanent frame loop.
    return !((settings.style == ShapeStyle.PHOTO &&
            !settings.photoAnimated) ||
        (settings.style == ShapeStyle.HAND &&
            !settings.handMediaAnimated &&
            !settings.musicMetadataEnabled &&
            !settings.lyricsEnabled) ||
        (settings.style == ShapeStyle.LOCK_HOME &&
            !settings.lockMediaAnimated &&
            !settings.homeMediaAnimated))
}

private fun previewFpsFor(settings: WallpaperSettings): Int = when (settings.style) {
    ShapeStyle.FASTFETCH -> 4
    ShapeStyle.PHOTO -> 12
    ShapeStyle.LOCK_HOME -> 12
    ShapeStyle.HAND -> 12
    // The preview is a small decorative card, not the full wallpaper. Running
    // it at 60/90/120 Hz competed with Compose for the UI thread and caused
    // the settings screen to lag; 30 fps stays smooth for the mockup.
    else -> settings.targetFps.coerceIn(1, PREVIEW_MAX_FPS)
}

@Composable
private fun LiveAsciiPreview(
    settings: WallpaperSettings,
    paused: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val renderedSettings = remember(settings) {
        PerformancePolicy.effective(settings, appContext)
    }
    val latestSettings by rememberUpdatedState(renderedSettings)
    val renderer = remember(context) {
        AsciiRenderer(appContext)
    }
    val renderExecutor = remember {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "ascii-preview").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY - 1
            }
        }
    }
    val renderDispatcher = remember(renderExecutor) {
        renderExecutor.asCoroutineDispatcher()
    }
    val frameBuffers = remember { PreviewFrameBuffers() }
    val bitmapPaint = remember {
        AndroidPaint().apply {
            isFilterBitmap = true
            isDither = true
        }
    }
    var frameBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var viewWidthPx by remember { mutableIntStateOf(0) }
    var viewHeightPx by remember { mutableIntStateOf(0) }
    DisposableEffect(renderer, renderExecutor) {
        onDispose {
            try {
                renderExecutor.execute { renderer.release() }
            } catch (_: Throwable) {
                renderer.release()
            }
            renderExecutor.shutdown()
        }
    }
    val continuous = previewNeedsContinuousLoop(renderedSettings)
    // Continuous styles follow live setting changes inside the single loop;
    // static styles restart once so their single frame reflects the change.
    val staticSettingsKey: Any = if (continuous) Unit else renderedSettings
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(
        lifecycleOwner,
        paused,
        viewWidthPx,
        viewHeightPx,
        continuous,
        staticSettingsKey
    ) {
        // While the settings list is being scrolled the pinned preview is
        // frozen: the scroll runs on the UI thread and should never compete
        // with an ASCII frame. It resumes with a fresh frame as soon as the
        // finger leaves the screen.
        if (paused) return@LaunchedEffect
        if (viewWidthPx <= 1 || viewHeightPx <= 1) return@LaunchedEffect
        val renderWidth = (viewWidthPx * PREVIEW_SUPERSAMPLE)
            .roundToInt().coerceAtLeast(2)
        val renderHeight = (viewHeightPx * PREVIEW_SUPERSAMPLE)
            .roundToInt().coerceAtLeast(2)

        suspend fun renderOneFrame(timeNanos: Long) {
            val settingsNow = latestSettings
            val avoid = frameBitmap
            val bitmap = try {
                withContext(renderDispatcher) {
                    renderer.setLocked(settingsNow.style == ShapeStyle.HAND)
                    val buffer = frameBuffers.nextForRender(
                        avoid,
                        renderWidth,
                        renderHeight
                    )
                    try {
                        renderer.renderFrame(
                            canvas = buffer.canvas,
                            width = renderWidth,
                            height = renderHeight,
                            timeNanos = timeNanos,
                            newSettings = settingsNow
                        )
                        buffer.bitmap
                    } catch (t: Throwable) {
                        Log.w("LivePreview", "Preview frame skipped", t)
                        null
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.w("LivePreview", "Preview render unavailable", t)
                null
            }
            if (bitmap != null) {
                frameBitmap = bitmap
            }
        }

        if (!continuous) {
            renderOneFrame(System.nanoTime())
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var nextFrameAtNanos = 0L
            while (isActive) {
                val frameTime = System.nanoTime()
                renderOneFrame(frameTime)
                val intervalNanos = 1_000_000_000L /
                    previewFpsFor(latestSettings).coerceAtLeast(1)
                if (nextFrameAtNanos == 0L) nextFrameAtNanos = frameTime
                nextFrameAtNanos += intervalNanos
                val now = System.nanoTime()
                if (nextFrameAtNanos <= now) {
                    nextFrameAtNanos = now + intervalNanos
                }
                val waitMs = ((nextFrameAtNanos - now) / 1_000_000L)
                    .coerceAtLeast(1L)
                delay(waitMs)
            }
        }
    }

    Canvas(
        modifier = modifier.onSizeChanged { size ->
            viewWidthPx = size.width
            viewHeightPx = size.height
        }
    ) {
        // Only the latest finished preview bitmap is drawn here; all heavy
        // ASCII rasterisation happens on the dedicated worker thread.
        val bitmap = frameBitmap ?: return@Canvas
        if (bitmap.isRecycled) return@Canvas
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val viewWidth = size.width
            val viewHeight = size.height
            if (viewWidth <= 1f || viewHeight <= 1f) return@drawIntoCanvas
            try {
                native.drawBitmap(
                    bitmap,
                    null,
                    RectF(0f, 0f, viewWidth, viewHeight),
                    bitmapPaint
                )
            } catch (t: Throwable) {
                Log.w("LivePreview", "Preview bitmap skipped", t)
            }
        }
    }
}

private fun openNotificationAccessSettings(context: Context) {
    val opened = try {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        true
    } catch (_: Throwable) {
        false
    }
    if (!opened) {
        Toast.makeText(
            context,
            R.string.hand_music_access_hint,
            Toast.LENGTH_LONG
        ).show()
    }
}

private fun hasAudioPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

@Composable
private fun SettingsCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 18.dp,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(modifier = Modifier.padding(contentPadding)) {
            content()
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = AccentGreen,
        letterSpacing = 1.4.sp
    )
}

@Composable
private fun StyleOption(
    title: String,
    detail: String,
    tag: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val transform = rememberExpressivePressTransform(
        interactionSource = interactionSource,
        pressedScale = 0.975f
    )
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .graphicsLayer {
                scaleX = transform.scale
                scaleY = transform.scale
                translationY = with(density) { transform.translationY.dp.toPx() }
            }
            .clip(shape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
                }
            )
            .border(
                width = 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                },
                shape = shape
            )
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                    alpha = 0.65f
                )
            )
        )
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    TextPrimary
                }
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                } else {
                    TextMuted
                }
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(
                    if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                )
                .padding(horizontal = 7.dp, vertical = 3.dp)
        ) {
            Text(
                text = tag,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 8.sp,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    TextMuted
                }
            )
        }
    }
}

@Composable
private fun LabelWithValue(title: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun SliderLimits(start: String, end: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(start, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(end, style = MaterialTheme.typography.labelSmall, color = TextMuted)
    }
}

@Composable
private fun asciiSliderColors() = SliderDefaults.colors(
    thumbColor = MaterialTheme.colorScheme.primary,
    activeTrackColor = MaterialTheme.colorScheme.primary,
    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
    activeTickColor = MaterialTheme.colorScheme.onPrimary,
    inactiveTickColor = MaterialTheme.colorScheme.outline
)

@Composable
private fun SymbolStyleChoice(
    modifier: Modifier,
    symbolStyle: SymbolStyle,
    selected: Boolean,
    glyphColor: Int,
    onClick: () -> Unit,
    groupState: ExpressiveGroupState? = null,
    index: Int = 0
) {
    val interactionSource = remember { MutableInteractionSource() }
    val transform = rememberExpressivePressTransform(
        interactionSource = interactionSource,
        groupState = groupState,
        index = index
    )
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shape = RoundedCornerShape(22.dp)
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val dotColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        Color(glyphColor)
    }
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = transform.scale
                scaleY = transform.scale
                translationX = with(density) { transform.translationX.dp.toPx() }
                translationY = with(density) { transform.translationY.dp.toPx() }
            }
            .clip(shape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
                }
            )
            .border(
                width = 1.dp,
                color = if (selected) accent.copy(alpha = 0.8f) else PanelBorder,
                shape = shape
            )
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (symbolStyle == SymbolStyle.ASCII) {
            Text(
                text = "A@#",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    TextPrimary
                }
            )
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth(0.74f)
                    .height(28.dp)
            ) {
                val radii = floatArrayOf(0.11f, 0.18f, 0.25f, 0.18f, 0.11f)
                radii.forEachIndexed { dotIndex, radius ->
                    drawCircle(
                        color = dotColor,
                        radius = size.minDimension * radius,
                        center = Offset(
                            x = size.width * (0.10f + dotIndex * 0.20f),
                            y = size.height * 0.5f
                        )
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(
                if (symbolStyle == SymbolStyle.ASCII) {
                    R.string.symbol_ascii
                } else {
                    R.string.symbol_nothing
                }
            ),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                TextPrimary
            }
        )
        Text(
            text = stringResource(
                if (symbolStyle == SymbolStyle.ASCII) {
                    R.string.symbol_ascii_detail
                } else {
                    R.string.symbol_nothing_detail
                }
            ),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
            } else {
                TextMuted
            },
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun ColorSettingRow(
    title: String,
    argb: Int,
    onEdit: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val transform = rememberExpressivePressTransform(
        interactionSource = interactionSource,
        pressedScale = 0.975f
    )
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = transform.scale
                scaleY = transform.scale
            }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f))
            .border(1.dp, PanelBorder, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onEdit
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = colorHex(argb),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontFamily = FontFamily.Monospace
            )
        }
        Text(
            text = stringResource(R.string.color_palette),
            style = MaterialTheme.typography.labelLarge,
            color = AccentGreen
        )
    }
}

@Composable
private fun ColorPickerDialog(
    title: String,
    initialColor: Int,
    presets: IntArray,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val initialHsv = remember(initialColor) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColor, it) }
    }
    var hue by remember(initialColor) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(initialColor) { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember(initialColor) { mutableFloatStateOf(initialHsv[2]) }
    var selectedColor by remember(initialColor) { mutableIntStateOf(initialColor) }

    fun updateColor(
        newHue: Float = hue,
        newSaturation: Float = saturation,
        newBrightness: Float = brightness
    ) {
        selectedColor = AndroidColor.HSVToColor(
            floatArrayOf(
                newHue.coerceIn(0f, 360f),
                newSaturation.coerceIn(0f, 1f),
                newBrightness.coerceIn(0f, 1f)
            )
        )
    }

    fun changeHue(newHue: Float) {
        hue = newHue
        // Moving away from white should produce a colour immediately, and
        // moving away from black should not stay invisible.
        if (saturation < 0.05f) saturation = 0.65f
        if (brightness < 0.03f) brightness = 0.55f
        updateColor()
    }

    fun changeSaturation(newSaturation: Float) {
        saturation = newSaturation
        if (brightness < 0.03f) brightness = 0.55f
        updateColor()
    }

    fun applyPreset(color: Int) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(color, hsv)
        hue = hsv[0]
        saturation = hsv[1]
        brightness = hsv[2]
        selectedColor = color
    }

    val hueBrush = Brush.horizontalGradient(
        listOf(
            Color(0xFFFF3B30),
            Color(0xFFFFCC00),
            Color(0xFF34C759),
            Color(0xFF32ADE6),
            Color(0xFF5856D6),
            Color(0xFFFF2D55),
            Color(0xFFFF3B30)
        )
    )
    val saturationBrush = Brush.horizontalGradient(
        listOf(
            Color(
                AndroidColor.HSVToColor(
                    floatArrayOf(hue, 0f, brightness.coerceAtLeast(0.30f))
                )
            ),
            Color(
                AndroidColor.HSVToColor(
                    floatArrayOf(hue, 1f, brightness.coerceAtLeast(0.30f))
                )
            )
        )
    )
    val brightnessBrush = Brush.horizontalGradient(
        listOf(
            Color.Black,
            Color(AndroidColor.HSVToColor(floatArrayOf(hue, saturation, 1f)))
        )
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
                border = androidx.compose.foundation.BorderStroke(1.dp, PanelBorder)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.color_picker_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Color(selectedColor))
                                .border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.45f),
                                    CircleShape
                                )
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = colorHex(selectedColor),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = stringResource(R.string.color_preview),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    ColorChannelSlider(
                        label = stringResource(R.string.color_hue),
                        valueLabel = stringResource(
                            R.string.color_degrees_value,
                            hue.roundToInt()
                        ),
                        value = hue,
                        valueRange = 0f..360f,
                        gradient = hueBrush,
                        onValueChange = ::changeHue
                    )
                    ColorChannelSlider(
                        label = stringResource(R.string.color_saturation),
                        valueLabel = stringResource(
                            R.string.color_percent_value,
                            (saturation * 100f).roundToInt()
                        ),
                        value = saturation,
                        valueRange = 0f..1f,
                        gradient = saturationBrush,
                        onValueChange = ::changeSaturation
                    )
                    ColorChannelSlider(
                        label = stringResource(R.string.color_brightness),
                        valueLabel = stringResource(
                            R.string.color_percent_value,
                            (brightness * 100f).roundToInt()
                        ),
                        value = brightness,
                        valueRange = 0f..1f,
                        gradient = brightnessBrush,
                        onValueChange = {
                            brightness = it
                            updateColor()
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.color_quick_presets),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.forEach { preset ->
                            val selected = selectedColor == preset
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .background(Color(preset))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) {
                                            AccentGreenStrong
                                        } else {
                                            Color.White.copy(alpha = 0.28f)
                                        },
                                        shape = CircleShape
                                    )
                                    .clickable { applyPreset(preset) }
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExpressiveTextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(R.string.color_cancel),
                                color = TextMuted,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        ExpressiveButton(
                            onClick = { onConfirm(selectedColor) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.color_apply),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorChannelSlider(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    gradient: Brush,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelSmall,
                color = AccentGreen,
                fontFamily = FontFamily.Monospace
            )
        }
        ExpressiveSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth(),
            gradient = gradient
        )
    }
}

private fun colorHex(argb: Int): String =
    String.format(Locale.US, "#%06X", argb and 0xFFFFFF)

@Composable
private fun FpsChoice(
    modifier: Modifier,
    fps: Int,
    selected: Boolean,
    onClick: () -> Unit,
    groupState: ExpressiveGroupState? = null,
    index: Int = 0
) {
    ExpressiveChoice(
        modifier = modifier,
        label = fps.toString(),
        selected = selected,
        onClick = onClick,
        groupState = groupState,
        index = index
    )
}

@Composable
private fun AutoPerformanceRow(
    enabled: Boolean,
    capped: Boolean,
    effectiveColumns: Int,
    effectiveFps: Int,
    onToggle: (Boolean) -> Unit
) {
    val toggleDescription = stringResource(
        R.string.auto_performance_toggle_description
    )
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.auto_performance_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) TextPrimary else TextMuted
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.auto_performance_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
            Spacer(Modifier.width(10.dp))
            ExpressiveSwitch(
                checked = enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.semantics {
                    contentDescription = toggleDescription
                }
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                !enabled -> stringResource(R.string.auto_performance_off)
                capped -> stringResource(
                    R.string.auto_performance_capped,
                    effectiveColumns,
                    effectiveFps
                )
                else -> stringResource(R.string.auto_performance_normal)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (enabled && capped) AccentGreen.copy(alpha = 0.82f) else TextMuted
        )
    }
}

@Composable
private fun RealSpectrumRow(
    checked: Boolean,
    permissionDenied: Boolean,
    musicLoudnessMode: Boolean = false,
    onToggle: (Boolean) -> Unit
) {
    val toggleDescription = stringResource(
        if (musicLoudnessMode) {
            R.string.music_loudness_toggle_description
        } else {
            R.string.real_spectrum_toggle_description
        }
    )
    val title = stringResource(
        if (musicLoudnessMode) R.string.music_loudness_title else R.string.real_spectrum_title
    )
    val detail = stringResource(
        if (musicLoudnessMode) R.string.music_loudness_detail else R.string.real_spectrum_detail
    )
    val status = stringResource(
        when {
            permissionDenied && musicLoudnessMode -> R.string.music_loudness_denied
            permissionDenied -> R.string.real_spectrum_denied
            musicLoudnessMode -> R.string.music_loudness_fallback
            else -> R.string.real_spectrum_fallback
        }
    )
    val hint = stringResource(
        if (musicLoudnessMode) {
            R.string.music_loudness_hint
        } else {
            R.string.real_spectrum_echo_hint
        }
    )
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (checked) TextPrimary else TextMuted
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
            Spacer(Modifier.width(10.dp))
            ExpressiveSwitch(
                checked = checked,
                onCheckedChange = onToggle,
                modifier = Modifier.semantics {
                    contentDescription = toggleDescription
                }
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = status,
            style = MaterialTheme.typography.bodySmall,
            color = if (permissionDenied) Amber else TextMuted
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = AccentGreen.copy(alpha = 0.78f)
        )
    }
}

@Composable
private fun UnlockNoteCard(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val toggleDescription = stringResource(R.string.unlock_toggle_description)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f)),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "↻",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 25.sp,
                color = AccentGreen
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.unlock_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) TextPrimary else TextMuted
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.unlock_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
            Spacer(Modifier.width(8.dp))
            ExpressiveSwitch(
                checked = enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.semantics {
                    contentDescription = toggleDescription
                }
            )
        }
    }
}

package com.asciiwallpaper

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale

/** The procedural ASCII scenes supported by the wallpaper. */
enum class ShapeStyle(val prefValue: String) {
    BIG_CUBE("big_cube"),
    DNA("dna"),
    BLACK_HOLE("black_hole"),
    DONUT("donut"),
    COSMOS("cosmos"),
    SNOW("snow"),
    FASTFETCH("fastfetch"),
    WAVES("waves"),
    LOCK_HOME("lock_home"),
    PHOTO("photo"),
    BUBBLES("bubbles"),
    NOTHING_GLYPHS("nothing_glyphs"),
    NOTHING_PUCK("nothing_puck"),
    TESSERACT("tesseract"),
    SCENE_PAIR("scene_pair"),
    TUNNEL("tunnel"),
    AI("ai"),
    HAND("hand");

    /**
     * The old paired-corner styles (Fusilli and Cubes) were removed in 1.11.
     * The property stays false so older call sites remain harmless.
     */
    val usesCornerSwap: Boolean
        get() = false

    companion object {
        /** Animated styles that can be assigned to the lock and home sides. */
        val scenePickerOptions: List<ShapeStyle> = listOf(
            BIG_CUBE,
            DNA,
            BLACK_HOLE,
            DONUT,
            COSMOS,
            SNOW,
            WAVES,
            BUBBLES,
            NOTHING_GLYPHS,
            NOTHING_PUCK,
            TESSERACT,
            TUNNEL,
            AI
        )

        fun fromValue(value: String?): ShapeStyle = when (value) {
            // Removed styles migrate to the nearest surviving scene instead
            // of silently falling back to an unrelated first item.
            "fusilli", "cubes", "duck" -> BIG_CUBE
            "aquarium" -> BUBBLES
            "android_logo", "android_3d" -> FASTFETCH
            else -> entries.firstOrNull { it.prefValue == value } ?: BIG_CUBE
        }
    }
}

/**
 * Three intentionally different stroke weights for the Nothing glyphs.
 *
 * THIN is the original outline. THICK is 1.5x THIN and EXTRA_THICK is 2x
 * THIN; the glyphs of either Nothing scene always use the selected weight
 * together.
 */
/** Interface language selected at the bottom of the settings screen. */
enum class AppLanguage(val prefValue: String, val locale: Locale) {
    RUSSIAN("ru", Locale("ru", "RU")),
    ENGLISH("en", Locale.ENGLISH);

    companion object {
        fun fromValue(value: String?): AppLanguage =
            entries.firstOrNull { it.prefValue == value } ?: RUSSIAN
    }
}

enum class NothingGlyphWeight(val prefValue: String) {
    THIN("thin"),
    THICK("thick"),
    EXTRA_THICK("extra_thick");

    companion object {
        fun fromValue(value: String?): NothingGlyphWeight =
            entries.firstOrNull { it.prefValue == value } ?: THIN
    }
}

/** Selectable idle animation for the Nothing glyph scene. */
enum class NothingIdleMode(val prefValue: String) {
    CYCLE("cycle"),
    WAVE("wave"),
    BREATH("breath"),
    REST("rest");

    companion object {
        fun fromValue(value: String?): NothingIdleMode =
            entries.firstOrNull { it.prefValue == value } ?: CYCLE
    }
}

/**
 * How the luminance grid is turned into visible marks.
 *
 * ASCII uses the classic monospace ramp. NOTHING uses a dot matrix: bright
 * cells become large round dots, dark cells become small dots, and black
 * cells stay empty.
 */
enum class SymbolStyle(val prefValue: String) {
    ASCII("ascii"),
    NOTHING("nothing");

    companion object {
        fun fromValue(value: String?): SymbolStyle =
            entries.firstOrNull { it.prefValue == value } ?: ASCII
    }
}

/**
 * How the imported photo is fitted into the wallpaper surface.
 *
 * CONTAIN keeps the complete image visible and adds letterbox bars when the
 * aspect ratios differ. COVER fills the screen without distorting the photo,
 * cropping the overflowing edges instead.
 */
enum class PhotoFit(val prefValue: String) {
    CONTAIN("contain"),
    COVER("cover");

    companion object {
        fun fromValue(value: String?): PhotoFit =
            entries.firstOrNull { it.prefValue == value } ?: CONTAIN
    }
}

/** Storage slot for imported media. MAIN is the original single-photo style. */
enum class MediaSlot(val suffix: String) {
    MAIN(""),
    LOCK("_lock"),
    HOME("_home"),
    HAND("_hand")
}

/** Immutable snapshot of everything the wallpaper renderer needs. */
data class WallpaperSettings(
    val style: ShapeStyle = ShapeStyle.BIG_CUBE,
    val columns: Int = 96,
    val speedDegPerSec: Float = 9f,
    val symbolStyle: SymbolStyle = SymbolStyle.ASCII,
    val glyphColorArgb: Int = DEFAULT_GLYPH_COLOR,
    /** 10-100 % opacity for ASCII glyphs and Nothing dots. */
    val glyphOpacityPercent: Int = DEFAULT_GLYPH_OPACITY_PERCENT,
    val backgroundColorArgb: Int = DEFAULT_BACKGROUND_COLOR,
    val targetFps: Int = DEFAULT_FPS,
    /**
     * On low-end devices, cap the rendered grid and FPS without changing the
     * values shown in the settings. This keeps the launcher responsive on
     * Snapdragon 425-class hardware while leaving fast phones untouched.
     */
    val autoPerformanceEnabled: Boolean = true,
    val lineWidth: Float = 1f,
    /**
     * Vertical "beat" (oscillation amplitude) of the idle waves, as a
     * percentage of the original hand-tuned range. It only affects the plain
     * WAVES state; music and the charging battery meter keep their own
     * geometry.
     */
    val waveBeatPercent: Int = DEFAULT_WAVE_BEAT_PERCENT,
    /**
     * Vertical distance between the three idle ribbons, as a percentage of
     * the original hand-tuned offsets. The anchors at both screen edges stay
     * shared.
     */
    val waveSpreadPercent: Int = DEFAULT_WAVE_SPREAD_PERCENT,
    /** Number of stars in the Cosmos scene. */
    val starCount: Int = DEFAULT_STAR_COUNT,
    /** Star radius, where 100 % is the hand-tuned default. */
    val starSizePercent: Int = DEFAULT_STAR_SIZE_PERCENT,
    /**
     * How long one star stays in place before it fades out and respawns
     * elsewhere. The default is one minute.
     */
    val starLifetimeSeconds: Int = DEFAULT_STAR_LIFETIME_SECONDS,
    /** Fill the cell behind every visible glyph according to its brightness. */
    val pixelFillEnabled: Boolean = false,
    /** Use the original colours of imported image/video media for glyphs and fills. */
    val mediaColorEnabled: Boolean = false,
    /** Number of travelling pulses in the AI wire-tangle scene (5..50). */
    val aiSparkCount: Int = DEFAULT_AI_SPARK_COUNT,
    /** Colour of the coloured pieces running along the AI wires. */
    val aiPulseColorArgb: Int = DEFAULT_AI_PULSE_COLOR,
    /** Opt-in album art and track metadata for the HAND style. */
    val musicMetadataEnabled: Boolean = false,
    /**
     * Opt-in online synced-lyrics subtitles for the HAND and NOTHING (main
     * glyph) styles. Only active while music metadata and playback position
     * are available from the notification listener.
     */
    val lyricsEnabled: Boolean = false,
    /**
     * Allow HAND subtitles on the lock screen. Off by default: the locked
     * HAND stays in its tilted corner composition until the user opts in.
     * NOTHING (main glyph) always shows subtitles on the lock screen when
     * [lyricsEnabled] is on and playback is running.
     */
    val lyricsOnLockScreen: Boolean = false,
    /**
     * Show HAND subtitles on the home screen (unlocked). On by default.
     * When off, unlocking hides the subtitle block and lets the hands and
     * cover glide smoothly back to their normal centred composition.
     * NOTHING (main glyph) is unaffected by this toggle.
     */
    val lyricsOnHomeScreen: Boolean = true,
    /** Number of falling snowflakes in the Snow scene. */
    val snowCount: Int = DEFAULT_SNOW_COUNT,
    /** Snowflake radius, where 100 % is the hand-tuned default. */
    val snowSizePercent: Int = DEFAULT_SNOW_SIZE_PERCENT,
    /** Snowfall speed, where 100 % is the hand-tuned default. */
    val snowSpeedPercent: Int = DEFAULT_SNOW_SPEED_PERCENT,
    /**
     * Opt-in real audio analysis. It uses Android's Visualizer effect on the
     * global output mix: normalized FFT bands for WAVES and volume-compensated
     * RMS/loudness for the Nothing 2a/3a right arc. RECORD_AUDIO is required by
     * the platform, but no microphone samples are recorded; if the permission
     * or device support is missing the renderer keeps its fallback animation.
     */
    val realSpectrumEnabled: Boolean = false,
    val unlockAnimationEnabled: Boolean = true,
    /**
     * Bumped whenever a new photo or animated media clip is imported. The
     * renderer uses it to reload the cached source without doing IO on every
     * frame.
     */
    val photoRevision: Int = 0,
    val photoFit: PhotoFit = PhotoFit.CONTAIN,
    /** True while the current photo revision is a GIF/video frame set. */
    val photoAnimated: Boolean = false,
    /** Independent media used by the "lock screen / home screen" style. */
    val lockMediaRevision: Int = 0,
    val lockMediaAnimated: Boolean = false,
    val homeMediaRevision: Int = 0,
    val homeMediaAnimated: Boolean = false,
    /** Full-colour centre image used by the HAND style. */
    val handMediaRevision: Int = 0,
    val handMediaAnimated: Boolean = false,
    /**
     * Duration of the unlock transition in the lock/home style. The source
     * is first reduced to a coarse pixel grid and then grows back into the
     * home image.
     */
    val lockHomeTransitionMs: Int = DEFAULT_LOCK_HOME_TRANSITION_MS,
    /** Radial fog overlay. It is applied after the scene and before Goon Corner. */
    val fogEnabled: Boolean = false,
    val fogVisibility: Int = DEFAULT_FOG_VISIBILITY,
    /** Number of rising bubbles in the Bubbles scene. */
    val bubbleIntensity: Int = DEFAULT_BUBBLE_INTENSITY,
    val nothingGlyphWeight: NothingGlyphWeight = NothingGlyphWeight.THIN,
    val nothingIdleMode: NothingIdleMode = NothingIdleMode.CYCLE,
    /** Procedural scenes shown on the keyguard and launcher by SCENE_PAIR. */
    val lockScene: ShapeStyle = ShapeStyle.BLACK_HOLE,
    val homeScene: ShapeStyle = ShapeStyle.BIG_CUBE,
    /** Optional full-colour photo pinned to a screen corner. */
    val goonEnabled: Boolean = false,
    /** 0 = top-left, 1 = top-right, 2 = bottom-left, 3 = bottom-right. */
    val goonPosition: Int = 0,
    val goonSizePercent: Int = DEFAULT_GOON_SIZE_PERCENT,
    val goonRevision: Int = 0,
    /** Language of the settings interface. */
    val appLanguage: AppLanguage = AppLanguage.RUSSIAN
) {
    fun sanitized(): WallpaperSettings = copy(
        columns = columns.coerceIn(MIN_COLUMNS, MAX_COLUMNS),
        speedDegPerSec = speedDegPerSec.coerceIn(MIN_SPEED, MAX_SPEED),
        glyphColorArgb = glyphColorArgb or ALPHA_OPAQUE,
        glyphOpacityPercent = glyphOpacityPercent.coerceIn(
            MIN_GLYPH_OPACITY_PERCENT,
            MAX_GLYPH_OPACITY_PERCENT
        ),
        backgroundColorArgb = backgroundColorArgb or ALPHA_OPAQUE,
        targetFps = if (targetFps in FPS_OPTIONS) targetFps else DEFAULT_FPS,
        lineWidth = lineWidth.coerceIn(MIN_LINE_WIDTH, MAX_LINE_WIDTH),
        waveBeatPercent = waveBeatPercent.coerceIn(
            MIN_WAVE_BEAT_PERCENT,
            MAX_WAVE_BEAT_PERCENT
        ),
        waveSpreadPercent = waveSpreadPercent.coerceIn(
            MIN_WAVE_SPREAD_PERCENT,
            MAX_WAVE_SPREAD_PERCENT
        ),
        starCount = starCount.coerceIn(MIN_STAR_COUNT, MAX_STAR_COUNT),
        starSizePercent = starSizePercent.coerceIn(
            MIN_STAR_SIZE_PERCENT,
            MAX_STAR_SIZE_PERCENT
        ),
        starLifetimeSeconds = starLifetimeSeconds.coerceIn(
            MIN_STAR_LIFETIME_SECONDS,
            MAX_STAR_LIFETIME_SECONDS
        ),
        snowCount = snowCount.coerceIn(MIN_SNOW_COUNT, MAX_SNOW_COUNT),
        snowSizePercent = snowSizePercent.coerceIn(
            MIN_SNOW_SIZE_PERCENT,
            MAX_SNOW_SIZE_PERCENT
        ),
        snowSpeedPercent = snowSpeedPercent.coerceIn(
            MIN_SNOW_SPEED_PERCENT,
            MAX_SNOW_SPEED_PERCENT
        ),
        aiSparkCount = aiSparkCount.coerceIn(
            MIN_AI_SPARK_COUNT,
            MAX_AI_SPARK_COUNT
        ),
        aiPulseColorArgb = aiPulseColorArgb or ALPHA_OPAQUE,
        lockHomeTransitionMs = lockHomeTransitionMs.coerceIn(
            MIN_LOCK_HOME_TRANSITION_MS,
            MAX_LOCK_HOME_TRANSITION_MS
        ),
        fogVisibility = fogVisibility.coerceIn(
            MIN_FOG_VISIBILITY,
            MAX_FOG_VISIBILITY
        ),
        bubbleIntensity = bubbleIntensity.coerceIn(
            MIN_BUBBLE_INTENSITY,
            MAX_BUBBLE_INTENSITY
        ),
        lockScene = if (lockScene in ShapeStyle.scenePickerOptions) {
            lockScene
        } else {
            ShapeStyle.BLACK_HOLE
        },
        homeScene = if (homeScene in ShapeStyle.scenePickerOptions) {
            homeScene
        } else {
            ShapeStyle.BIG_CUBE
        },
        goonPosition = goonPosition.coerceIn(0, 3),
        goonSizePercent = goonSizePercent.coerceIn(
            MIN_GOON_SIZE_PERCENT,
            MAX_GOON_SIZE_PERCENT
        )
    )

    companion object {
        const val MIN_COLUMNS = 40
        const val MAX_COLUMNS = 200
        const val MIN_SPEED = 5f
        const val MAX_SPEED = 45f
        const val MIN_LINE_WIDTH = 0.5f
        const val MAX_LINE_WIDTH = 2.5f
        const val MIN_WAVE_BEAT_PERCENT = 20
        const val MAX_WAVE_BEAT_PERCENT = 200
        const val DEFAULT_WAVE_BEAT_PERCENT = 100
        const val MIN_WAVE_SPREAD_PERCENT = 50
        const val MAX_WAVE_SPREAD_PERCENT = 150
        const val DEFAULT_WAVE_SPREAD_PERCENT = 100
        const val MIN_STAR_COUNT = 20
        const val MAX_STAR_COUNT = 300
        const val DEFAULT_STAR_COUNT = 100
        const val MIN_STAR_SIZE_PERCENT = 50
        const val MAX_STAR_SIZE_PERCENT = 250
        const val DEFAULT_STAR_SIZE_PERCENT = 100
        const val MIN_STAR_LIFETIME_SECONDS = 10
        const val MAX_STAR_LIFETIME_SECONDS = 300
        const val DEFAULT_STAR_LIFETIME_SECONDS = 60
        const val MIN_AI_SPARK_COUNT = 5
        const val MAX_AI_SPARK_COUNT = 50
        const val DEFAULT_AI_SPARK_COUNT = 20

        /** Electric cyan. */
        const val DEFAULT_AI_PULSE_COLOR = -9574145
        const val MIN_SNOW_COUNT = 20
        const val MAX_SNOW_COUNT = 300
        const val DEFAULT_SNOW_COUNT = 100
        const val MIN_SNOW_SIZE_PERCENT = 50
        const val MAX_SNOW_SIZE_PERCENT = 250
        const val DEFAULT_SNOW_SIZE_PERCENT = 100
        const val MIN_SNOW_SPEED_PERCENT = 25
        const val MAX_SNOW_SPEED_PERCENT = 300
        const val DEFAULT_SNOW_SPEED_PERCENT = 100
        const val MIN_GLYPH_OPACITY_PERCENT = 10
        const val MAX_GLYPH_OPACITY_PERCENT = 100
        const val DEFAULT_GLYPH_OPACITY_PERCENT = 100
        const val MIN_LOCK_HOME_TRANSITION_MS = 300
        const val MAX_LOCK_HOME_TRANSITION_MS = 3000
        const val DEFAULT_LOCK_HOME_TRANSITION_MS = 900
        const val MIN_FOG_VISIBILITY = 20
        const val MAX_FOG_VISIBILITY = 100
        const val DEFAULT_FOG_VISIBILITY = 65
        const val MIN_BUBBLE_INTENSITY = 20
        const val MAX_BUBBLE_INTENSITY = 100
        const val DEFAULT_BUBBLE_INTENSITY = 60
        const val MIN_GOON_SIZE_PERCENT = 20
        const val MAX_GOON_SIZE_PERCENT = 60
        const val DEFAULT_GOON_SIZE_PERCENT = 32
        const val DEFAULT_FPS = 60

        /** Opaque white. */
        const val DEFAULT_GLYPH_COLOR = -1

        /** Opaque black. */
        const val DEFAULT_BACKGROUND_COLOR = -0x1000000

        private const val ALPHA_OPAQUE = -0x1000000

        val FPS_OPTIONS = listOf(30, 45, 60, 90, 120)
    }
}

/**
 * SharedPreferences is deliberately used instead of DataStore here:
 * a WallpaperService can register a regular OnSharedPreferenceChangeListener
 * and update the live canvas immediately, without an async collection scope.
 */
object Prefs {
    const val FILE_NAME = "ascii_live_wallpaper"

    private const val KEY_STYLE = "shape_style"
    private const val KEY_COLUMNS = "ascii_columns"
    private const val KEY_SPEED = "rotation_speed"
    private const val KEY_SYMBOL_STYLE = "symbol_style"
    private const val KEY_GLYPH_COLOR = "glyph_color"
    private const val KEY_GLYPH_OPACITY = "glyph_opacity_percent"
    private const val KEY_BACKGROUND_COLOR = "background_color"
    private const val KEY_LEGACY_COLOR = "ascii_color"
    private const val KEY_TARGET_FPS = "target_fps"
    private const val KEY_AUTO_PERFORMANCE = "auto_performance"
    private const val KEY_LINE_WIDTH = "line_width"
    // Keep the old key so the value chosen in 1.4.0 survives the rename from
    // "wave height" to "wave beat".
    private const val KEY_WAVE_BEAT = "wave_height_percent"
    private const val KEY_WAVE_SPREAD = "wave_spread_percent"
    private const val KEY_STAR_COUNT = "star_count"
    private const val KEY_STAR_SIZE_PERCENT = "star_size_percent"
    private const val KEY_STAR_LIFETIME_SECONDS = "star_lifetime_seconds"
    private const val KEY_SNOW_COUNT = "snow_count"
    private const val KEY_SNOW_SIZE_PERCENT = "snow_size_percent"
    private const val KEY_SNOW_SPEED_PERCENT = "snow_speed_percent"
    private const val KEY_REAL_SPECTRUM = "real_spectrum_enabled"
    private const val KEY_UNLOCK_ANIMATION = "unlock_animation"
    private const val KEY_PHOTO_REVISION = "photo_revision"
    private const val KEY_PHOTO_FIT = "photo_fit"
    private const val KEY_PHOTO_ANIMATED = "photo_animated"
    private const val KEY_LOCK_MEDIA_REVISION = "lock_media_revision"
    private const val KEY_LOCK_MEDIA_ANIMATED = "lock_media_animated"
    private const val KEY_HOME_MEDIA_REVISION = "home_media_revision"
    private const val KEY_HOME_MEDIA_ANIMATED = "home_media_animated"
    private const val KEY_HAND_MEDIA_REVISION = "hand_media_revision"
    private const val KEY_HAND_MEDIA_ANIMATED = "hand_media_animated"
    private const val KEY_PIXEL_FILL = "pixel_fill_enabled"
    private const val KEY_MEDIA_COLOR = "media_color_enabled"
    private const val KEY_AI_SPARK_COUNT = "ai_spark_count"
    private const val KEY_AI_PULSE_COLOR = "ai_pulse_color"
    private const val KEY_MUSIC_METADATA = "music_metadata_enabled"
    private const val KEY_LYRICS = "lyrics_enabled"
    private const val KEY_LYRICS_ON_LOCK_SCREEN = "lyrics_on_lock_screen"
    private const val KEY_LYRICS_ON_HOME_SCREEN = "lyrics_on_home_screen"
    private const val KEY_LOCK_HOME_TRANSITION_MS = "lock_home_transition_ms"
    private const val KEY_FOG_ENABLED = "fog_enabled"
    private const val KEY_FOG_VISIBILITY = "fog_visibility"
    private const val KEY_BUBBLE_INTENSITY = "bubble_intensity"
    private const val KEY_NOTHING_GLYPH_WEIGHT = "nothing_glyph_weight"
    private const val KEY_NOTHING_IDLE_MODE = "nothing_idle_mode"
    private const val KEY_LOCK_SCENE = "lock_scene"
    private const val KEY_HOME_SCENE = "home_scene"
    private const val KEY_GOON_ENABLED = "goon_enabled"
    private const val KEY_GOON_POSITION = "goon_position"
    private const val KEY_GOON_SIZE_PERCENT = "goon_size_percent"
    private const val KEY_GOON_REVISION = "goon_revision"
    private const val KEY_APP_LANGUAGE = "app_language"
    private const val KEY_CORNER_PHASE = "corner_phase"

    /** Preference keys that affect the renderer. Corner state is intentionally excluded. */
    val wallpaperKeys: Set<String> = setOf(
        KEY_STYLE,
        KEY_COLUMNS,
        KEY_SPEED,
        KEY_SYMBOL_STYLE,
        KEY_GLYPH_COLOR,
        KEY_GLYPH_OPACITY,
        KEY_BACKGROUND_COLOR,
        KEY_TARGET_FPS,
        KEY_AUTO_PERFORMANCE,
        KEY_LINE_WIDTH,
        KEY_WAVE_BEAT,
        KEY_WAVE_SPREAD,
        KEY_STAR_COUNT,
        KEY_STAR_SIZE_PERCENT,
        KEY_STAR_LIFETIME_SECONDS,
        KEY_SNOW_COUNT,
        KEY_SNOW_SIZE_PERCENT,
        KEY_SNOW_SPEED_PERCENT,
        KEY_REAL_SPECTRUM,
        KEY_UNLOCK_ANIMATION,
        KEY_PHOTO_REVISION,
        KEY_PHOTO_FIT,
        KEY_PHOTO_ANIMATED,
        KEY_LOCK_MEDIA_REVISION,
        KEY_LOCK_MEDIA_ANIMATED,
        KEY_HOME_MEDIA_REVISION,
        KEY_HOME_MEDIA_ANIMATED,
        KEY_HAND_MEDIA_REVISION,
        KEY_HAND_MEDIA_ANIMATED,
        KEY_PIXEL_FILL,
        KEY_MEDIA_COLOR,
        KEY_AI_SPARK_COUNT,
        KEY_AI_PULSE_COLOR,
        KEY_MUSIC_METADATA,
        KEY_LYRICS,
        KEY_LYRICS_ON_LOCK_SCREEN,
        KEY_LYRICS_ON_HOME_SCREEN,
        KEY_LOCK_HOME_TRANSITION_MS,
        KEY_FOG_ENABLED,
        KEY_FOG_VISIBILITY,
        KEY_BUBBLE_INTENSITY,
        KEY_NOTHING_GLYPH_WEIGHT,
        KEY_NOTHING_IDLE_MODE,
        KEY_LOCK_SCENE,
        KEY_HOME_SCENE,
        KEY_GOON_ENABLED,
        KEY_GOON_POSITION,
        KEY_GOON_SIZE_PERCENT,
        KEY_GOON_REVISION
    )

    fun sharedPreferences(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): WallpaperSettings {
        val p = sharedPreferences(context)
        val glyphColor = if (p.contains(KEY_GLYPH_COLOR)) {
            p.getInt(KEY_GLYPH_COLOR, WallpaperSettings.DEFAULT_GLYPH_COLOR)
        } else {
            // 1.2.4 and older stored one of three named palettes. Keep a
            // user's green/amber choice, while the old soft-white preset is
            // promoted to the new pure-white default.
            when (p.getString(KEY_LEGACY_COLOR, null)) {
                "terminal_green" -> 0xFF6DFF82.toInt()
                "amber" -> 0xFFFFB23F.toInt()
                else -> WallpaperSettings.DEFAULT_GLYPH_COLOR
            }
        }
        return WallpaperSettings(
            style = ShapeStyle.fromValue(p.getString(KEY_STYLE, null)),
            columns = p.getInt(KEY_COLUMNS, 96),
            speedDegPerSec = p.getFloat(KEY_SPEED, 9f),
            symbolStyle = SymbolStyle.fromValue(p.getString(KEY_SYMBOL_STYLE, null)),
            glyphColorArgb = glyphColor,
            glyphOpacityPercent = p.getInt(
                KEY_GLYPH_OPACITY,
                WallpaperSettings.DEFAULT_GLYPH_OPACITY_PERCENT
            ),
            backgroundColorArgb = p.getInt(
                KEY_BACKGROUND_COLOR,
                WallpaperSettings.DEFAULT_BACKGROUND_COLOR
            ),
            targetFps = p.getInt(KEY_TARGET_FPS, WallpaperSettings.DEFAULT_FPS),
            autoPerformanceEnabled = p.getBoolean(KEY_AUTO_PERFORMANCE, true),
            lineWidth = p.getFloat(KEY_LINE_WIDTH, 1f),
            waveBeatPercent = p.getInt(
                KEY_WAVE_BEAT,
                WallpaperSettings.DEFAULT_WAVE_BEAT_PERCENT
            ),
            waveSpreadPercent = p.getInt(
                KEY_WAVE_SPREAD,
                WallpaperSettings.DEFAULT_WAVE_SPREAD_PERCENT
            ),
            starCount = p.getInt(
                KEY_STAR_COUNT,
                WallpaperSettings.DEFAULT_STAR_COUNT
            ),
            starSizePercent = p.getInt(
                KEY_STAR_SIZE_PERCENT,
                WallpaperSettings.DEFAULT_STAR_SIZE_PERCENT
            ),
            starLifetimeSeconds = p.getInt(
                KEY_STAR_LIFETIME_SECONDS,
                WallpaperSettings.DEFAULT_STAR_LIFETIME_SECONDS
            ),
            snowCount = p.getInt(
                KEY_SNOW_COUNT,
                WallpaperSettings.DEFAULT_SNOW_COUNT
            ),
            snowSizePercent = p.getInt(
                KEY_SNOW_SIZE_PERCENT,
                WallpaperSettings.DEFAULT_SNOW_SIZE_PERCENT
            ),
            snowSpeedPercent = p.getInt(
                KEY_SNOW_SPEED_PERCENT,
                WallpaperSettings.DEFAULT_SNOW_SPEED_PERCENT
            ),
            realSpectrumEnabled = p.getBoolean(KEY_REAL_SPECTRUM, false),
            unlockAnimationEnabled = p.getBoolean(KEY_UNLOCK_ANIMATION, true),
            photoRevision = p.getInt(KEY_PHOTO_REVISION, 0),
            photoFit = PhotoFit.fromValue(p.getString(KEY_PHOTO_FIT, null)),
            photoAnimated = p.getBoolean(KEY_PHOTO_ANIMATED, false),
            lockMediaRevision = p.getInt(KEY_LOCK_MEDIA_REVISION, 0),
            lockMediaAnimated = p.getBoolean(KEY_LOCK_MEDIA_ANIMATED, false),
            homeMediaRevision = p.getInt(KEY_HOME_MEDIA_REVISION, 0),
            homeMediaAnimated = p.getBoolean(KEY_HOME_MEDIA_ANIMATED, false),
            handMediaRevision = p.getInt(KEY_HAND_MEDIA_REVISION, 0),
            handMediaAnimated = p.getBoolean(KEY_HAND_MEDIA_ANIMATED, false),
            pixelFillEnabled = p.getBoolean(KEY_PIXEL_FILL, false),
            mediaColorEnabled = p.getBoolean(KEY_MEDIA_COLOR, false),
            aiSparkCount = p.getInt(
                KEY_AI_SPARK_COUNT,
                WallpaperSettings.DEFAULT_AI_SPARK_COUNT
            ),
            aiPulseColorArgb = p.getInt(
                KEY_AI_PULSE_COLOR,
                WallpaperSettings.DEFAULT_AI_PULSE_COLOR
            ),
            musicMetadataEnabled = p.getBoolean(KEY_MUSIC_METADATA, false),
            lyricsEnabled = p.getBoolean(KEY_LYRICS, false),
            lyricsOnLockScreen = p.getBoolean(
                KEY_LYRICS_ON_LOCK_SCREEN,
                false
            ),
            lyricsOnHomeScreen = p.getBoolean(
                KEY_LYRICS_ON_HOME_SCREEN,
                true
            ),
            lockHomeTransitionMs = p.getInt(
                KEY_LOCK_HOME_TRANSITION_MS,
                WallpaperSettings.DEFAULT_LOCK_HOME_TRANSITION_MS
            ),
            fogEnabled = p.getBoolean(KEY_FOG_ENABLED, false),
            fogVisibility = p.getInt(
                KEY_FOG_VISIBILITY,
                WallpaperSettings.DEFAULT_FOG_VISIBILITY
            ),
            bubbleIntensity = p.getInt(
                KEY_BUBBLE_INTENSITY,
                WallpaperSettings.DEFAULT_BUBBLE_INTENSITY
            ),
            nothingGlyphWeight = NothingGlyphWeight.fromValue(
                p.getString(KEY_NOTHING_GLYPH_WEIGHT, null)
            ),
            nothingIdleMode = NothingIdleMode.fromValue(
                p.getString(KEY_NOTHING_IDLE_MODE, null)
            ),
            lockScene = ShapeStyle.fromValue(
                p.getString(KEY_LOCK_SCENE, ShapeStyle.BLACK_HOLE.prefValue)
            ),
            homeScene = ShapeStyle.fromValue(
                p.getString(KEY_HOME_SCENE, ShapeStyle.BIG_CUBE.prefValue)
            ),
            goonEnabled = p.getBoolean(KEY_GOON_ENABLED, false),
            goonPosition = p.getInt(KEY_GOON_POSITION, 0),
            goonSizePercent = p.getInt(
                KEY_GOON_SIZE_PERCENT,
                WallpaperSettings.DEFAULT_GOON_SIZE_PERCENT
            ),
            goonRevision = p.getInt(KEY_GOON_REVISION, 0),
            appLanguage = AppLanguage.fromValue(
                p.getString(KEY_APP_LANGUAGE, null)
            )
        ).sanitized()
    }

    fun save(context: Context, settings: WallpaperSettings) {
        val clean = settings.sanitized()
        sharedPreferences(context).edit()
            .putString(KEY_STYLE, clean.style.prefValue)
            .putInt(KEY_COLUMNS, clean.columns)
            .putFloat(KEY_SPEED, clean.speedDegPerSec)
            .putString(KEY_SYMBOL_STYLE, clean.symbolStyle.prefValue)
            .putInt(KEY_GLYPH_COLOR, clean.glyphColorArgb)
            .putInt(KEY_GLYPH_OPACITY, clean.glyphOpacityPercent)
            .putInt(KEY_BACKGROUND_COLOR, clean.backgroundColorArgb)
            .putInt(KEY_TARGET_FPS, clean.targetFps)
            .putBoolean(KEY_AUTO_PERFORMANCE, clean.autoPerformanceEnabled)
            .putFloat(KEY_LINE_WIDTH, clean.lineWidth)
            .putInt(KEY_WAVE_BEAT, clean.waveBeatPercent)
            .putInt(KEY_WAVE_SPREAD, clean.waveSpreadPercent)
            .putInt(KEY_STAR_COUNT, clean.starCount)
            .putInt(KEY_STAR_SIZE_PERCENT, clean.starSizePercent)
            .putInt(KEY_STAR_LIFETIME_SECONDS, clean.starLifetimeSeconds)
            .putInt(KEY_SNOW_COUNT, clean.snowCount)
            .putInt(KEY_SNOW_SIZE_PERCENT, clean.snowSizePercent)
            .putInt(KEY_SNOW_SPEED_PERCENT, clean.snowSpeedPercent)
            .putBoolean(KEY_REAL_SPECTRUM, clean.realSpectrumEnabled)
            .putBoolean(KEY_UNLOCK_ANIMATION, clean.unlockAnimationEnabled)
            .putInt(KEY_PHOTO_REVISION, clean.photoRevision)
            .putString(KEY_PHOTO_FIT, clean.photoFit.prefValue)
            .putBoolean(KEY_PHOTO_ANIMATED, clean.photoAnimated)
            .putInt(KEY_LOCK_MEDIA_REVISION, clean.lockMediaRevision)
            .putBoolean(KEY_LOCK_MEDIA_ANIMATED, clean.lockMediaAnimated)
            .putInt(KEY_HOME_MEDIA_REVISION, clean.homeMediaRevision)
            .putBoolean(KEY_HOME_MEDIA_ANIMATED, clean.homeMediaAnimated)
            .putInt(KEY_HAND_MEDIA_REVISION, clean.handMediaRevision)
            .putBoolean(KEY_HAND_MEDIA_ANIMATED, clean.handMediaAnimated)
            .putBoolean(KEY_PIXEL_FILL, clean.pixelFillEnabled)
            .putBoolean(KEY_MEDIA_COLOR, clean.mediaColorEnabled)
            .putInt(KEY_AI_SPARK_COUNT, clean.aiSparkCount)
            .putInt(KEY_AI_PULSE_COLOR, clean.aiPulseColorArgb)
            .putBoolean(KEY_MUSIC_METADATA, clean.musicMetadataEnabled)
            .putBoolean(KEY_LYRICS, clean.lyricsEnabled)
            .putBoolean(KEY_LYRICS_ON_LOCK_SCREEN, clean.lyricsOnLockScreen)
            .putBoolean(KEY_LYRICS_ON_HOME_SCREEN, clean.lyricsOnHomeScreen)
            .putInt(KEY_LOCK_HOME_TRANSITION_MS, clean.lockHomeTransitionMs)
            .putBoolean(KEY_FOG_ENABLED, clean.fogEnabled)
            .putInt(KEY_FOG_VISIBILITY, clean.fogVisibility)
            .putInt(KEY_BUBBLE_INTENSITY, clean.bubbleIntensity)
            .putString(KEY_NOTHING_GLYPH_WEIGHT, clean.nothingGlyphWeight.prefValue)
            .putString(KEY_NOTHING_IDLE_MODE, clean.nothingIdleMode.prefValue)
            .putString(KEY_LOCK_SCENE, clean.lockScene.prefValue)
            .putString(KEY_HOME_SCENE, clean.homeScene.prefValue)
            .putBoolean(KEY_GOON_ENABLED, clean.goonEnabled)
            .putInt(KEY_GOON_POSITION, clean.goonPosition)
            .putInt(KEY_GOON_SIZE_PERCENT, clean.goonSizePercent)
            .putInt(KEY_GOON_REVISION, clean.goonRevision)
            .putString(KEY_APP_LANGUAGE, clean.appLanguage.prefValue)
            .apply()
    }

    /** 0 = A(top-left) / B(bottom-right), 1 = A(bottom-left) / B(top-right). */
    fun cornerPhase(context: Context): Int =
        sharedPreferences(context).getInt(KEY_CORNER_PHASE, 0) and 1

    fun saveCornerPhase(context: Context, phase: Int) {
        sharedPreferences(context).edit()
            .putInt(KEY_CORNER_PHASE, phase and 1)
            .apply()
    }
}

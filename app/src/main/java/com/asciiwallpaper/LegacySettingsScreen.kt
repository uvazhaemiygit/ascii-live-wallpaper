package com.asciiwallpaper

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/**
 * Classic View settings for Android 4.4 (API 19) and 4.4W.
 *
 * Compose itself requires API 21, so the modern screen is started on 5.0+.
 * This screen intentionally uses only platform widgets and covers the core
 * renderer settings: style, density, FPS, speed, waves, glyph/background
 * colours, opacity, Auto performance, the live-wallpaper picker and the
 * static wallpaper export. Photo/video import and separate lock/home media
 * remain available on Android 5.0+.
 */
class LegacySettingsScreen(private val activity: Activity) {
    private var current = Prefs.load(activity)
    private lateinit var autoStatus: TextView

    /** Persists the values currently displayed by the sliders. */
    fun persist() {
        save()
    }

    fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        if (requestCode != REQUEST_GOON_IMAGE || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        Toast.makeText(
            activity,
            R.string.goon_importing,
            Toast.LENGTH_SHORT
        ).show()
        Thread {
            val ok = GoonStore.import(activity.applicationContext, uri)
            activity.runOnUiThread {
                if (ok) {
                    current = current.copy(
                        goonEnabled = true,
                        goonRevision = current.goonRevision + 1
                    ).sanitized()
                    save()
                    Toast.makeText(
                        activity,
                        R.string.goon_imported,
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        activity,
                        R.string.goon_import_failed,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    fun create(): View {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(40))
            setBackgroundColor(Color.rgb(4, 7, 5))
        }
        rootView = root

        root.addView(title(activity.getString(R.string.settings_title)))
        root.addView(
            body(
                activity.getString(R.string.legacy_note),
                top = 12,
                color = Color.rgb(255, 178, 63)
            )
        )

        root.addView(section(activity.getString(R.string.section_shape)))
        val styles = ShapeStyle.entries
        var lyricsBlock: View? = null
        var lockLyricsBlock: View? = null
        var homeLyricsBlock: View? = null
        fun lyricsEligible(style: ShapeStyle): Boolean =
            style == ShapeStyle.HAND || style == ShapeStyle.NOTHING_GLYPHS
        fun updateLyricsVisibility() {
            lyricsBlock?.visibility = if (lyricsEligible(current.style)) {
                View.VISIBLE
            } else {
                View.GONE
            }
            val handLyricsToggle = if (
                current.style == ShapeStyle.HAND && current.lyricsEnabled
            ) {
                View.VISIBLE
            } else {
                View.GONE
            }
            lockLyricsBlock?.visibility = handLyricsToggle
            homeLyricsBlock?.visibility = handLyricsToggle
        }
        styleSpinner(
            title = activity.getString(R.string.style_title),
            items = styles.map(::styleLabel),
            selected = styles.indexOf(current.style).coerceAtLeast(0)
        ) { index ->
            current = current.copy(style = styles[index]).sanitized()
            save()
            updateLyricsVisibility()
        }
        val lyricsToggle = checkbox(
            title = activity.getString(R.string.lyrics_toggle_title),
            detail = activity.getString(R.string.lyrics_toggle_detail) + " " +
                activity.getString(R.string.lyrics_access_hint),
            checked = current.lyricsEnabled
        ) { enabled ->
            current = current.copy(lyricsEnabled = enabled).sanitized()
            save()
            updateLyricsVisibility()
        }
        lyricsBlock = lyricsToggle
        val lockLyricsToggle = checkbox(
            title = activity.getString(R.string.lyrics_lockscreen_title),
            detail = activity.getString(R.string.lyrics_lockscreen_detail),
            checked = current.lyricsOnLockScreen
        ) { enabled ->
            current = current.copy(lyricsOnLockScreen = enabled).sanitized()
            save()
        }
        lockLyricsBlock = lockLyricsToggle
        val homeLyricsToggle = checkbox(
            title = activity.getString(R.string.lyrics_homescreen_title),
            detail = activity.getString(R.string.lyrics_homescreen_detail),
            checked = current.lyricsOnHomeScreen
        ) { enabled ->
            current = current.copy(lyricsOnHomeScreen = enabled).sanitized()
            save()
        }
        homeLyricsBlock = homeLyricsToggle
        updateLyricsVisibility()

        root.addView(section(activity.getString(R.string.section_resolution)))
        slider(
            title = activity.getString(R.string.resolution_title),
            min = WallpaperSettings.MIN_COLUMNS,
            max = WallpaperSettings.MAX_COLUMNS,
            value = current.columns,
            format = { activity.getString(R.string.resolution_value, it) },
            onChange = { current = current.copy(columns = it).sanitized() },
            onCommit = { save() }
        )

        root.addView(section(activity.getString(R.string.section_motion)))
        slider(
            title = activity.getString(R.string.speed_title),
            min = WallpaperSettings.MIN_SPEED.toInt(),
            max = WallpaperSettings.MAX_SPEED.toInt(),
            value = current.speedDegPerSec.toInt(),
            format = { activity.getString(R.string.speed_value, it) },
            onChange = {
                current = current.copy(speedDegPerSec = it.toFloat()).sanitized()
            },
            onCommit = { save() }
        )

        val fpsOptions = listOf(30, 45, 60, 90, 120)
        spinner(
            title = activity.getString(R.string.fps_title),
            items = fpsOptions.map { activity.getString(R.string.fps_value, it) },
            selected = fpsOptions.indexOf(current.targetFps).coerceAtLeast(0)
        ) { index ->
            current = current.copy(targetFps = fpsOptions[index]).sanitized()
            save()
            updateAutoStatus()
        }
        root.addView(
            body(
                activity.getString(R.string.fps_hint),
                top = 4
            )
        )

        slider(
            title = activity.getString(R.string.wave_beat_title),
            min = WallpaperSettings.MIN_WAVE_BEAT_PERCENT,
            max = WallpaperSettings.MAX_WAVE_BEAT_PERCENT,
            value = current.waveBeatPercent,
            format = { activity.getString(R.string.wave_beat_value, it) },
            onChange = {
                current = current.copy(waveBeatPercent = it).sanitized()
            },
            onCommit = { save() }
        )
        slider(
            title = activity.getString(R.string.wave_spread_title),
            min = WallpaperSettings.MIN_WAVE_SPREAD_PERCENT,
            max = WallpaperSettings.MAX_WAVE_SPREAD_PERCENT,
            value = current.waveSpreadPercent,
            format = { activity.getString(R.string.wave_spread_value, it) },
            onChange = {
                current = current.copy(waveSpreadPercent = it).sanitized()
            },
            onCommit = { save() }
        )
        root.addView(
            body(
                activity.getString(R.string.legacy_scene_settings_hint),
                top = 14
            )
        )
        slider(
            title = activity.getString(R.string.star_count_title),
            min = WallpaperSettings.MIN_STAR_COUNT,
            max = WallpaperSettings.MAX_STAR_COUNT,
            value = current.starCount,
            format = { activity.getString(R.string.star_count_value, it) },
            onChange = {
                current = current.copy(starCount = it).sanitized()
            },
            onCommit = { save() }
        )
        slider(
            title = activity.getString(R.string.star_size_title),
            min = WallpaperSettings.MIN_STAR_SIZE_PERCENT,
            max = WallpaperSettings.MAX_STAR_SIZE_PERCENT,
            value = current.starSizePercent,
            format = { activity.getString(R.string.star_size_value, it) },
            onChange = {
                current = current.copy(starSizePercent = it).sanitized()
            },
            onCommit = { save() }
        )
        slider(
            title = activity.getString(R.string.star_lifetime_title),
            min = WallpaperSettings.MIN_STAR_LIFETIME_SECONDS,
            max = WallpaperSettings.MAX_STAR_LIFETIME_SECONDS,
            value = current.starLifetimeSeconds,
            format = { activity.getString(R.string.star_lifetime_value, it) },
            onChange = {
                current = current.copy(starLifetimeSeconds = it).sanitized()
            },
            onCommit = { save() }
        )
        slider(
            title = activity.getString(R.string.snow_count_title),
            min = WallpaperSettings.MIN_SNOW_COUNT,
            max = WallpaperSettings.MAX_SNOW_COUNT,
            value = current.snowCount,
            format = { activity.getString(R.string.snow_count_value, it) },
            onChange = {
                current = current.copy(snowCount = it).sanitized()
            },
            onCommit = { save() }
        )
        slider(
            title = activity.getString(R.string.snow_size_title),
            min = WallpaperSettings.MIN_SNOW_SIZE_PERCENT,
            max = WallpaperSettings.MAX_SNOW_SIZE_PERCENT,
            value = current.snowSizePercent,
            format = { activity.getString(R.string.snow_size_value, it) },
            onChange = {
                current = current.copy(snowSizePercent = it).sanitized()
            },
            onCommit = { save() }
        )
        slider(
            title = activity.getString(R.string.snow_speed_title),
            min = WallpaperSettings.MIN_SNOW_SPEED_PERCENT,
            max = WallpaperSettings.MAX_SNOW_SPEED_PERCENT,
            value = current.snowSpeedPercent,
            format = { activity.getString(R.string.snow_speed_value, it) },
            onChange = {
                current = current.copy(snowSpeedPercent = it).sanitized()
            },
            onCommit = { save() }
        )

        slider(
            title = activity.getString(R.string.ai_sparks_title),
            min = WallpaperSettings.MIN_AI_SPARK_COUNT,
            max = WallpaperSettings.MAX_AI_SPARK_COUNT,
            value = current.aiSparkCount,
            format = { activity.getString(R.string.ai_sparks_value, it) },
            onChange = {
                current = current.copy(aiSparkCount = it).sanitized()
            },
            onCommit = { save() }
        )
        colorSpinner(
            title = activity.getString(R.string.ai_pulse_color_title),
            value = current.aiPulseColorArgb,
            presets = glyphColors()
        ) { argb ->
            current = current.copy(
                aiPulseColorArgb = argb or 0xFF000000.toInt()
            ).sanitized()
            save()
        }

        root.addView(section(activity.getString(R.string.legacy_section_scenes_fog)))
        slider(
            title = activity.getString(R.string.bubble_intensity_title),
            min = WallpaperSettings.MIN_BUBBLE_INTENSITY,
            max = WallpaperSettings.MAX_BUBBLE_INTENSITY,
            value = current.bubbleIntensity,
            format = { activity.getString(R.string.bubble_intensity_value, it) },
            onChange = {
                current = current.copy(bubbleIntensity = it).sanitized()
            },
            onCommit = { save() }
        )
        val weights = NothingGlyphWeight.entries
        spinner(
            title = activity.getString(R.string.nothing_weight_title),
            items = weights.map {
                activity.getString(
                    when (it) {
                        NothingGlyphWeight.THIN -> R.string.nothing_weight_thin
                        NothingGlyphWeight.THICK -> R.string.nothing_weight_thick
                        NothingGlyphWeight.EXTRA_THICK ->
                            R.string.nothing_weight_extra_thick
                    }
                )
            },
            selected = weights.indexOf(current.nothingGlyphWeight).coerceAtLeast(0)
        ) { index ->
            current = current.copy(nothingGlyphWeight = weights[index]).sanitized()
            save()
        }
        val idleModes = NothingIdleMode.entries
        spinner(
            title = activity.getString(R.string.nothing_idle_title),
            items = idleModes.map {
                activity.getString(
                    when (it) {
                        NothingIdleMode.CYCLE -> R.string.nothing_idle_cycle
                        NothingIdleMode.WAVE -> R.string.nothing_idle_wave
                        NothingIdleMode.BREATH -> R.string.nothing_idle_breath
                        NothingIdleMode.REST -> R.string.nothing_idle_rest
                    }
                )
            },
            selected = idleModes.indexOf(current.nothingIdleMode).coerceAtLeast(0)
        ) { index ->
            current = current.copy(nothingIdleMode = idleModes[index]).sanitized()
            save()
        }
        val sceneOptions = ShapeStyle.scenePickerOptions
        spinner(
            title = activity.getString(R.string.scene_pair_lock_title),
            items = sceneOptions.map(::styleLabel),
            selected = sceneOptions.indexOf(current.lockScene).coerceAtLeast(0)
        ) { index ->
            current = current.copy(lockScene = sceneOptions[index]).sanitized()
            save()
        }
        spinner(
            title = activity.getString(R.string.scene_pair_home_title),
            items = sceneOptions.map(::styleLabel),
            selected = sceneOptions.indexOf(current.homeScene).coerceAtLeast(0)
        ) { index ->
            current = current.copy(homeScene = sceneOptions[index]).sanitized()
            save()
        }
        checkbox(
            title = activity.getString(R.string.fog_title),
            detail = activity.getString(R.string.fog_hint),
            checked = current.fogEnabled
        ) { enabled ->
            current = current.copy(fogEnabled = enabled).sanitized()
            save()
        }
        slider(
            title = activity.getString(R.string.fog_visibility_title),
            min = WallpaperSettings.MIN_FOG_VISIBILITY,
            max = WallpaperSettings.MAX_FOG_VISIBILITY,
            value = current.fogVisibility,
            format = { activity.getString(R.string.fog_visibility_value, it) },
            onChange = {
                current = current.copy(fogVisibility = it).sanitized()
            },
            onCommit = { save() }
        )

        checkbox(
            title = activity.getString(R.string.pixel_fill_title),
            detail = activity.getString(R.string.pixel_fill_hint),
            checked = current.pixelFillEnabled
        ) { enabled ->
            current = current.copy(pixelFillEnabled = enabled).sanitized()
            save()
        }

        root.addView(section(activity.getString(R.string.legacy_section_goon)))
        checkbox(
            title = activity.getString(R.string.goon_title),
            detail = activity.getString(R.string.goon_hint),
            checked = current.goonEnabled
        ) { enabled ->
            current = current.copy(goonEnabled = enabled).sanitized()
            save()
        }
        button(activity.getString(R.string.goon_pick), secondary = true) {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_OPEN_DOCUMENT
            ).apply {
                addCategory(android.content.Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }
            try {
                activity.startActivityForResult(intent, REQUEST_GOON_IMAGE)
            } catch (_: Throwable) {
                Toast.makeText(
                    activity,
                    R.string.goon_import_failed,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        val goonPositions = listOf(
            R.string.goon_position_top_left,
            R.string.goon_position_top_right,
            R.string.goon_position_bottom_left,
            R.string.goon_position_bottom_right
        )
        spinner(
            title = activity.getString(R.string.goon_position_title),
            items = goonPositions.map { activity.getString(it) },
            selected = current.goonPosition.coerceIn(0, 3)
        ) { index ->
            current = current.copy(goonPosition = index).sanitized()
            save()
        }
        slider(
            title = activity.getString(R.string.goon_size_title),
            min = WallpaperSettings.MIN_GOON_SIZE_PERCENT,
            max = WallpaperSettings.MAX_GOON_SIZE_PERCENT,
            value = current.goonSizePercent,
            format = { activity.getString(R.string.goon_size_value, it) },
            onChange = {
                current = current.copy(goonSizePercent = it).sanitized()
            },
            onCommit = { save() }
        )

        root.addView(section(activity.getString(R.string.legacy_section_performance)))
        checkbox(
            title = activity.getString(R.string.auto_performance_title),
            detail = activity.getString(R.string.auto_performance_detail),
            checked = current.autoPerformanceEnabled
        ) { enabled ->
            current = current.copy(autoPerformanceEnabled = enabled)
            save()
            updateAutoStatus()
        }
        autoStatus = body("", top = 6, color = Color.rgb(149, 247, 164))
        root.addView(autoStatus)
        updateAutoStatus()

        root.addView(section(activity.getString(R.string.section_lines)))
        slider(
            title = activity.getString(R.string.line_width_title),
            min = (WallpaperSettings.MIN_LINE_WIDTH * 10).toInt(),
            max = (WallpaperSettings.MAX_LINE_WIDTH * 10).toInt(),
            value = (current.lineWidth * 10).toInt(),
            format = {
                activity.getString(
                    R.string.line_width_value,
                    String.format(Locale.US, "%.1f", it / 10f)
                )
            },
            onChange = {
                current = current.copy(lineWidth = it / 10f).sanitized()
            },
            onCommit = { save() }
        )

        root.addView(section(activity.getString(R.string.legacy_section_symbols)))
        val symbols = SymbolStyle.entries
        spinner(
            title = activity.getString(R.string.symbol_style_title),
            items = symbols.map(::symbolLabel),
            selected = symbols.indexOf(current.symbolStyle).coerceAtLeast(0)
        ) { index ->
            current = current.copy(symbolStyle = symbols[index])
            save()
        }

        colorSpinner(
            title = activity.getString(R.string.glyph_color_title),
            value = current.glyphColorArgb,
            presets = glyphColors()
        ) { argb ->
            current = current.copy(glyphColorArgb = argb).sanitized()
            save()
        }
        colorSpinner(
            title = activity.getString(R.string.background_color_title),
            value = current.backgroundColorArgb,
            presets = backgroundColors()
        ) { argb ->
            current = current.copy(backgroundColorArgb = argb).sanitized()
            save()
        }
        slider(
            title = activity.getString(R.string.glyph_opacity_title),
            min = WallpaperSettings.MIN_GLYPH_OPACITY_PERCENT,
            max = WallpaperSettings.MAX_GLYPH_OPACITY_PERCENT,
            value = current.glyphOpacityPercent,
            format = { activity.getString(R.string.glyph_opacity_value, it) },
            onChange = {
                current = current.copy(glyphOpacityPercent = it).sanitized()
            },
            onCommit = { save() }
        )

        checkbox(
            title = activity.getString(R.string.real_spectrum_title),
            detail = activity.getString(R.string.real_spectrum_detail),
            checked = current.realSpectrumEnabled
        ) { enabled ->
            current = current.copy(realSpectrumEnabled = enabled)
            save()
        }
        checkbox(
            title = activity.getString(R.string.unlock_title),
            detail = activity.getString(R.string.unlock_detail),
            checked = current.unlockAnimationEnabled
        ) { enabled ->
            current = current.copy(unlockAnimationEnabled = enabled)
            save()
        }

        root.addView(section(activity.getString(R.string.legacy_section_wallpaper)))
        button(activity.getString(R.string.install_wallpaper)) {
            WallpaperPicker.open(activity)
        }
        root.addView(
            body(
                activity.getString(R.string.install_hint),
                top = 6,
                gravity = Gravity.CENTER
            )
        )
        button(
            activity.getString(R.string.static_wallpaper_button),
            secondary = true
        ) {
            confirmStaticWallpaper()
        }
        root.addView(
            body(
                activity.getString(R.string.static_wallpaper_detail),
                top = 6,
                gravity = Gravity.CENTER
            )
        )
        button(
            activity.getString(R.string.static_wallpaper_picker_button),
            secondary = true
        ) {
            openSystemWallpaperPicker()
        }
        root.addView(
            body(
                activity.getString(R.string.static_wallpaper_picker_hint),
                top = 6,
                gravity = Gravity.CENTER
            )
        )
        root.addView(
            body(
                activity.getString(R.string.settings_live_note),
                top = 18,
                gravity = Gravity.CENTER,
                color = Color.rgb(145, 167, 148)
            )
        )

        root.addView(section(activity.getString(R.string.section_language)))
        val languages = AppLanguage.entries
        spinner(
            title = activity.getString(R.string.language_title),
            items = languages.map(::languageLabel),
            selected = languages.indexOf(current.appLanguage).coerceAtLeast(0)
        ) { index ->
            current = current.copy(appLanguage = languages[index]).sanitized()
            save()
            activity.recreate()
        }
        root.addView(
            body(
                activity.getString(R.string.language_hint),
                top = 4
            )
        )

        return ScrollView(activity).apply {
            isFillViewport = true
            addView(
                root,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
    }

    private fun save() {
        Prefs.save(activity.applicationContext, current)
    }

    private fun updateAutoStatus() {
        if (!::autoStatus.isInitialized) return
        val effective = PerformancePolicy.effective(current, activity)
        autoStatus.text = when {
            !current.autoPerformanceEnabled ->
                activity.getString(R.string.auto_performance_off)
            effective != current ->
                activity.getString(
                    R.string.auto_performance_capped,
                    effective.columns,
                    effective.targetFps
                )
            else -> activity.getString(R.string.auto_performance_normal)
        }
    }

    private fun confirmStaticWallpaper() {
        AlertDialog.Builder(activity)
            .setTitle(R.string.static_wallpaper_confirm_title)
            .setMessage(R.string.static_wallpaper_confirm_message)
            .setNegativeButton(R.string.static_wallpaper_cancel, null)
            .setPositiveButton(R.string.static_wallpaper_confirm_yes) { _, _ ->
                exportStaticWallpaper()
            }
            .show()
    }

    private fun exportStaticWallpaper() {
        val settings = PerformancePolicy.effective(current, activity)
        Toast.makeText(
            activity,
            R.string.static_wallpaper_working,
            Toast.LENGTH_SHORT
        ).show()
        Thread {
            val result = StaticWallpaper.export(activity.applicationContext, settings)
            activity.runOnUiThread {
                val message = result.fold(
                    onSuccess = {
                        activity.getString(R.string.static_wallpaper_done)
                    },
                    onFailure = {
                        activity.getString(
                            R.string.static_wallpaper_failed,
                            it.message ?: it.javaClass.simpleName
                        )
                    }
                )
                Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun openSystemWallpaperPicker() {
        val settings = PerformancePolicy.effective(current, activity)
        Toast.makeText(
            activity,
            R.string.static_wallpaper_picker_working,
            Toast.LENGTH_SHORT
        ).show()
        Thread {
            val renderResult = StaticWallpaper.exportPng(
                activity.applicationContext,
                settings
            )
            activity.runOnUiThread {
                if (renderResult.isFailure) {
                    val error = renderResult.exceptionOrNull()
                    Toast.makeText(
                        activity,
                        activity.getString(
                            R.string.static_wallpaper_failed,
                            error?.message
                                ?: error?.javaClass?.simpleName
                                ?: "PNG"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                    return@runOnUiThread
                }

                val launchResult = StaticWallpaper.openSystemPicker(
                    activity.applicationContext
                )
                val message = launchResult.fold(
                    onSuccess = {
                        activity.getString(R.string.static_wallpaper_picker_opened)
                    },
                    onFailure = {
                        activity.getString(
                            R.string.static_wallpaper_failed,
                            it.message ?: it.javaClass.simpleName
                        )
                    }
                )
                Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun title(text: String): TextView = TextView(activity).apply {
        this.text = text
        setTextColor(Color.rgb(227, 239, 228))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setPadding(0, 0, 0, dp(4))
    }

    private fun section(text: String): TextView = TextView(activity).apply {
        this.text = text
        setTextColor(Color.rgb(149, 247, 164))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setPadding(0, dp(24), 0, dp(8))
    }

    private fun body(
        text: String,
        top: Int = 0,
        gravity: Int = Gravity.START,
        color: Int = Color.rgb(145, 167, 148)
    ): TextView = TextView(activity).apply {
        this.text = text
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        this.gravity = gravity
        setLineSpacing(0f, 1.12f)
        setPadding(0, dp(top), 0, 0)
    }

    private fun label(text: String): TextView = TextView(activity).apply {
        this.text = text
        setTextColor(Color.rgb(227, 239, 228))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    private fun styleSpinner(
        title: String,
        items: List<String>,
        selected: Int,
        onSelected: (Int) -> Unit
    ) = spinner(title, items, selected, onSelected)

    private fun spinner(
        title: String,
        items: List<String>,
        selected: Int,
        onSelected: (Int) -> Unit
    ) {
        val block = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        block.addView(label(title))
        val spinner = Spinner(activity).apply {
            adapter = ArrayAdapter(
                activity,
                android.R.layout.simple_spinner_item,
                items
            ).apply {
                setDropDownViewResource(
                    android.R.layout.simple_spinner_dropdown_item
                )
            }
            setSelection(selected, false)
            setPadding(0, dp(6), 0, dp(4))
        }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            var lastSelected = selected

            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                if (position != lastSelected) {
                    lastSelected = position
                    onSelected(position)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        block.addView(spinner)
        activityRoot().addView(block)
    }

    private fun slider(
        title: String,
        min: Int,
        max: Int,
        value: Int,
        format: (Int) -> String,
        onChange: (Int) -> Unit,
        onCommit: () -> Unit
    ) {
        val block = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            label(title),
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )
        val valueText = TextView(activity).apply {
            text = format(value)
            setTextColor(Color.rgb(149, 247, 164))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.END
        }
        header.addView(valueText)
        block.addView(header)

        val seek = SeekBar(activity).apply {
            this.max = (max - min).coerceAtLeast(1)
            progress = (value - min).coerceIn(0, this.max)
            setPadding(0, dp(6), 0, dp(2))
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                bar: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                val actual = min + progress
                valueText.text = format(actual)
                if (fromUser) onChange(actual)
            }

            override fun onStartTrackingTouch(bar: SeekBar?) = Unit

            override fun onStopTrackingTouch(bar: SeekBar?) {
                onCommit()
                updateAutoStatus()
            }
        })
        block.addView(seek)
        activityRoot().addView(block)
    }

    private fun checkbox(
        title: String,
        detail: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): View {
        val block = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        val check = CheckBox(activity).apply {
            text = title
            isChecked = checked
            setTextColor(Color.rgb(227, 239, 228))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        check.setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        block.addView(check)
        block.addView(body(detail, top = 0))
        activityRoot().addView(block)
        return block
    }

    private fun colorSpinner(
        title: String,
        value: Int,
        presets: List<Pair<String, Int>>,
        onSelected: (Int) -> Unit
    ) {
        val options = presets.toMutableList()
        val currentIndex = options.indexOfFirst { it.second == value }
        val selected = if (currentIndex >= 0) {
            currentIndex
        } else {
            options.add(
                activity.getString(R.string.color_custom_value, hex(value)) to value
            )
            options.lastIndex
        }
        spinner(
            title = title,
            items = options.map { it.first },
            selected = selected
        ) { index ->
            onSelected(options[index].second)
        }
    }

    private fun button(
        text: String,
        secondary: Boolean = false,
        onClick: () -> Unit
    ) {
        val button = Button(activity).apply {
            this.text = text
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(
                if (secondary) Color.rgb(149, 247, 164) else Color.rgb(4, 16, 7)
            )
            setBackgroundColor(
                if (secondary) Color.rgb(15, 32, 20) else Color.rgb(109, 255, 130)
            )
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { onClick() }
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.topMargin = dp(16)
        activityRoot().addView(button, params)
    }

    private var rootView: LinearLayout? = null

    private fun activityRoot(): LinearLayout {
        rootView?.let { return it }
        error("LegacySettingsScreen root is not ready")
    }

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    private fun hex(argb: Int): String =
        String.format(Locale.US, "#%06X", argb and 0xFFFFFF)

    private fun styleLabel(style: ShapeStyle): String = activity.getString(
        when (style) {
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
    )

    private fun symbolLabel(symbol: SymbolStyle): String = activity.getString(
        when (symbol) {
            SymbolStyle.ASCII -> R.string.symbol_ascii
            SymbolStyle.NOTHING -> R.string.symbol_nothing
        }
    )

    private fun glyphColors(): List<Pair<String, Int>> = listOf(
        activity.getString(R.string.color_white) to 0xFFFFFFFF.toInt(),
        activity.getString(R.string.color_green) to 0xFF6DFF82.toInt(),
        activity.getString(R.string.color_amber) to 0xFFFFB23F.toInt(),
        activity.getString(R.string.color_cyan) to 0xFF6DE8FF.toInt(),
        activity.getString(R.string.color_pink) to 0xFFFF8BCB.toInt(),
        activity.getString(R.string.color_violet) to 0xFFB79CFF.toInt()
    )

    private fun backgroundColors(): List<Pair<String, Int>> = listOf(
        activity.getString(R.string.color_black) to 0xFF000000.toInt(),
        activity.getString(R.string.color_dark_gray) to 0xFF0A0F0C.toInt(),
        activity.getString(R.string.color_dark_blue) to 0xFF101820.toInt(),
        activity.getString(R.string.color_dark_green) to 0xFF07131A.toInt(),
        activity.getString(R.string.color_dark_violet) to 0xFF18101E.toInt(),
        activity.getString(R.string.color_dark_brown) to 0xFF20140A.toInt()
    )

    private fun languageLabel(language: AppLanguage): String = activity.getString(
        when (language) {
            AppLanguage.RUSSIAN -> R.string.language_russian
            AppLanguage.ENGLISH -> R.string.language_english
        }
    )

    private companion object {
        const val REQUEST_GOON_IMAGE = 7401
    }
}

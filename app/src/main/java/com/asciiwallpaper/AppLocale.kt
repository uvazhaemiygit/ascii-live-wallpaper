package com.asciiwallpaper

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Applies the language selected at the bottom of the settings screen.
 *
 * The project avoids AppCompat, so there is no AppCompatDelegate locale API.
 * Wrapping the activity base context is enough for every resource lookup while
 * preserving the normal Android 4.4+ behaviour. The saved choice is read before
 * the activity creates its views, and the activity is recreated when the user
 * switches languages.
 */
object AppLocale {
    fun wrapWithSaved(base: Context): Context =
        wrap(base, Prefs.load(base).appLanguage)

    fun wrap(base: Context, language: AppLanguage): Context {
        val locale = language.locale
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        return base.createConfigurationContext(configuration)
    }
}

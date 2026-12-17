package org.partituras.app

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/** Per-app language selection with no remote service or additional AndroidX runtime. */
object AppLanguages {
    private const val PREFS = "pentario_language"
    private const val KEY = "selected"
    val supported = listOf("auto", "es", "en", "fr", "de", "it", "pt")

    fun selected(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            val locale = context.getSystemService(LocaleManager::class.java)?.applicationLocales
                ?.takeIf { !it.isEmpty }?.get(0)
            if (locale != null) return locale.language.takeIf { it in supported } ?: "auto"
            return "auto"
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "auto")?.takeIf { it in supported } ?: "auto"
    }

    /** On Android 8-12 wrap the activity's resources before Compose is created. */
    fun configurationContext(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val code = selected(base)
        if (code == "auto") return base
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(code))
        return base.createConfigurationContext(configuration)
    }

    fun change(activity: Activity, code: String) {
        require(code in supported)
        if (Build.VERSION.SDK_INT >= 33) {
            val locales = if (code == "auto") LocaleList.getEmptyLocaleList()
                else LocaleList.forLanguageTags(code)
            activity.getSystemService(LocaleManager::class.java).applicationLocales = locales
        } else {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY, code).apply()
            activity.recreate()
        }
    }
}

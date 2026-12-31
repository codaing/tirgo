package app.tirgo

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import app.tirgo.engine.Settings
import java.util.Locale

/** The context with the app's own language (system language when supported, English otherwise). */
fun Context.inAppLanguage(): Context {
    val locale = Locale.forLanguageTag(Settings(this).ui)
    return createConfigurationContext(Configuration(resources.configuration).apply { setLocales(LocaleList(locale)); setLayoutDirection(locale) })
}

package app.taxicom.commandos

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import app.taxicom.commandos.data.AppLanguage
import java.util.Locale

object LocaleHelper {
    fun apply(language: AppLanguage) {
        // Do not call AppCompatDelegate.setApplicationLocales here.
        // On API 33+ that recreates the activity and the app looks closed.
        Locale.setDefault(localeOf(language))
    }

    /** Context whose Resources resolve EN / RU / PL strings for Compose. */
    fun wrap(context: Context, language: AppLanguage): Context {
        val locale = localeOf(language)
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocales(LocaleList(locale))
        val localized = context.createConfigurationContext(config)
        return object : ContextWrapper(context) {
            override fun getResources(): Resources = localized.resources
            override fun getAssets() = localized.assets
        }
    }

    private fun localeOf(language: AppLanguage): Locale {
        if (language == AppLanguage.SYSTEM || language.tag.isNullOrBlank()) {
            return Resources.getSystem().configuration.locales[0]
        }
        return Locale.forLanguageTag(language.tag)
    }
}

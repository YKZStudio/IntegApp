package io.integapp.android

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

internal enum class AppLanguage(val tag: String?, @get:StringRes val label: Int) {
    System(null, R.string.appearance_system),
    Chinese("zh-CN", R.string.language_simplified_chinese),
    English("en", R.string.language_english);

    companion object {
        const val PreferenceKey = "language"

        fun fromPreference(value: String?): AppLanguage = entries.find { it.name == value } ?: System
    }
}

abstract class LocalizedActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences("host", Context.MODE_PRIVATE)
        val language = AppLanguage.fromPreference(prefs.getString(AppLanguage.PreferenceKey, null))
        super.attachBaseContext(newBase.withLanguage(language))
    }
}

internal fun Context.withLanguage(language: AppLanguage): Context {
    val tag = language.tag ?: return this
    val config = Configuration(resources.configuration)
    config.setLocales(LocaleList(Locale.forLanguageTag(tag)))
    return createConfigurationContext(config)
}

internal data class UiText(@get:StringRes val id: Int, val arguments: List<Any>) {
    fun resolve(resources: Resources): String {
        if (arguments.isEmpty()) return resources.getString(id)
        val resolved = arguments.map { if (it is UiText) it.resolve(resources) else it }
        return resources.getString(id, *resolved.toTypedArray())
    }

    fun resolve(context: Context): String = resolve(context.resources)

    @Composable
    fun resolve(): String = resolve(LocalContext.current)
}

internal fun message(@StringRes id: Int, vararg arguments: Any) = UiText(id, arguments.toList())

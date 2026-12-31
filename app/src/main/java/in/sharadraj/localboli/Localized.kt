package `in`.sharadraj.localboli

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.StringRes
import java.io.IOException
import java.util.Locale

/** An error the user can read, in the app's language. */
class Problem(@param:StringRes val id: Int, vararg val args: Any) : IOException()

fun Throwable.explain(context: Context): String =
    if (this is Problem) context.localized().getString(id, *args) else message ?: context.localized().getString(R.string.error_unknown)

/** The app is translated into these. "" follows the phone. */
val APP_LANGUAGES = listOf("", "en", "hi", "es", "pt", "fr", "de", "ru")

/** The app's own language, "" for the phone's. Android keeps it since version 13; before that it is a setting here. */
var Context.appLanguage: String
    get() = if (Build.VERSION.SDK_INT >= 33) getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags() else app.settings.now.appLanguage
    set(tag) {
        if (Build.VERSION.SDK_INT >= 33) getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        else app.settings.update { it.copy(appLanguage = tag) }
    }

/** A context whose texts are in the app's language. */
fun Context.localized(): Context {
    if (Build.VERSION.SDK_INT >= 33) return this
    val tag = (applicationContext as? App)?.settings?.now?.appLanguage.orEmpty()
    if (tag.isEmpty()) return this
    return createConfigurationContext(Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })
}

package com.noty.app.utils

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import com.noty.app.R
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

/**
 * The app's language, picked in Settings. A null tag follows the device.
 *
 * - **Android 13 and later** store the language of each app. The system's per-app language
 *   setting changes the same value, so the system is the only store, and the two cannot differ.
 *   The system applies it to the whole app and recreates the Activity when it changes.
 * - **Android 12 and earlier** have no store. This object keeps the tag in shared preferences.
 *   [overrideConfiguration] gives the Activity that locale before it reads a resource, and
 *   [localized] gives it to text built outside the Activity: notifications, the foreground
 *   service, the Quick Settings tile. The application context itself keeps the device language.
 *
 * Below 13 the locale is an override configuration, never `Resources.updateConfiguration`,
 * which is deprecated and which the system resets.
 */
object AppLanguage {

    private const val PREFERENCES_NAME = "app_language"
    private const val KEY_TAG = "tag"
    private const val KEY_NOTIFICATION_LOCALES = "notification_locales"
    private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

    /**
     * The translated locales, the default locale first.
     *
     * Read from the locale config that `generateLocaleConfig` builds from the `res/values-*`
     * folders, which system settings also reads. A new translation needs only its folder.
     */
    fun tags(context: Context): List<String> {
        val tags = mutableListOf<String>()
        context.resources.getXml(R.xml._generated_res_locale_config).use { parser ->
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "locale") {
                    parser.getAttributeValue(ANDROID_NAMESPACE, "name")?.let(tags::add)
                }
            }
        }
        return tags
    }

    /** The picked tag, one of [tags], or null when the app follows the device. */
    fun current(context: Context): String? {
        val tag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.localeManager.applicationLocales.get(0)?.toLanguageTag()
        } else {
            context.languagePreferences.getString(KEY_TAG, null)
        }
        return tag?.let { matchTag(it, tags(context)) }
    }

    /** Applies [tag], or the device language for null, and recreates the Activity. */
    fun select(activity: Activity, tag: String?) {
        if (tag == current(activity)) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.localeManager.applicationLocales = tag.toLocaleList()
        } else {
            activity.languagePreferences.edit { if (tag == null) remove(KEY_TAG) else putString(KEY_TAG, tag) }
            activity.recreate()
        }
    }

    /**
     * The configuration an Activity applies in `attachBaseContext`, below Android 13. Null when
     * there is nothing to apply.
     *
     * Also sets the process's default locale, as Android 13 does, so that text formatted with the
     * default locale, such as relative times, uses the same language.
     */
    fun overrideConfiguration(base: Context): Configuration? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return null
        }
        val tag = base.languagePreferences.getString(KEY_TAG, null)
        val locales = tag?.toLocaleList() ?: Resources.getSystem().configuration.locales
        LocaleList.setDefault(locales)
        return tag?.let {
            Configuration().apply {
                // An override replaces only the fields it sets. A font scale of 0 leaves the
                // user's font size alone.
                fontScale = 0f
                setLocales(locales)
            }
        }
    }

    /**
     * [context] in the app's language, for text built outside an Activity. Below Android 13 that
     * takes a context of its own; Android 13 and later already apply the language to every
     * context of the app.
     */
    fun localized(context: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return context
        }
        val tag = context.languagePreferences.getString(KEY_TAG, null) ?: return context
        val configuration = Configuration(context.resources.configuration).apply {
            setLocales(tag.toLocaleList())
        }
        return context.createConfigurationContext(configuration)
    }

    /**
     * Whether the app's language changed since notifications were last posted, which records the
     * new one. A posted notification keeps the text it was built with, so a change means posting
     * it again. The first call only records the language: what is posted already matches it.
     */
    fun notificationLanguageChanged(context: Context): Boolean {
        val locales = localized(context).resources.configuration.locales.toLanguageTags()
        val preferences = context.languagePreferences
        val previous = preferences.getString(KEY_NOTIFICATION_LOCALES, null)
        if (previous == locales) {
            return false
        }
        preferences.edit { putString(KEY_NOTIFICATION_LOCALES, locales) }
        return previous != null
    }

    /**
     * Gives a language picked below Android 13 to the system, after the device updates to 13.
     * The system then recreates the Activity once.
     */
    fun moveToSystem(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return
        }
        val preferences = context.languagePreferences
        val tag = preferences.getString(KEY_TAG, null) ?: return
        val localeManager = context.localeManager
        if (localeManager.applicationLocales.isEmpty) {
            localeManager.applicationLocales = tag.toLocaleList()
        }
        preferences.edit { remove(KEY_TAG) }
    }

    /** The name of [tag] in its own language, such as "Deutsch". */
    fun displayName(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
    }

    /** The entry of [tags] for a tag the system reports: the same tag, or the same language. */
    internal fun matchTag(tag: String, tags: List<String>): String? {
        val language = Locale.forLanguageTag(tag).language
        return tags.firstOrNull { it == tag }
            ?: tags.firstOrNull { Locale.forLanguageTag(it).language == language }
    }

    private fun String?.toLocaleList(): LocaleList =
        if (this == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(this)

    private val Context.languagePreferences: SharedPreferences
        get() = getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    private val Context.localeManager: LocaleManager
        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        get() = getSystemService(LocaleManager::class.java)
}

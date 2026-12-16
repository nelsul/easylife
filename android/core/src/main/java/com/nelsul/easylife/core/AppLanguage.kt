package com.nelsul.easylife.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * The app's language: the phone's, or one chosen in Settings (iOS `AppLanguage`). Unlike iOS it
 * applies at once: [chosen] is a StateFlow, and the app's root recomposes everything when it changes.
 * The app shows itself in Portuguese (pt-BR) or English, nothing else.
 */
enum class AppLanguage(val id: String) {
	System("system"),
	Portuguese("pt-BR"),
	English("en");

	companion object {
		private const val KEY = "appLanguage"
		private var prefs: SharedPreferences? = null
		private val state = MutableStateFlow(System)

		/** What the person chose (System until they choose). */
		val chosen: StateFlow<AppLanguage> = state.asStateFlow()

		/** Reads the saved choice. Called once, from the Application. */
		fun init(context: Context) {
			prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
			state.value = prefs?.getString(KEY, null)?.let { id -> entries.firstOrNull { it.id == id } } ?: System
		}

		fun choose(language: AppLanguage) {
			prefs?.edit()?.putString(KEY, language.id)?.apply()
			state.value = language
		}

		/** The phone's own language is Portuguese. */
		val systemIsPortuguese: Boolean get() = Locale.getDefault().language == "pt"

		/** The language the app is showing now: [Portuguese] or [English]. */
		val inUse: AppLanguage
			get() = when (val c = state.value) {
				System -> if (systemIsPortuguese) Portuguese else English
				else -> c
			}

		/** Whether the app is showing itself in Portuguese (iOS `Lang.portuguese`). */
		val portuguese: Boolean get() = inUse == Portuguese

		/**
		 * The locale for numbers and dates: the language on screen with the phone's region, like iOS
		 * (an English app on a Brazilian phone formats as en-BR).
		 */
		val locale: Locale
			get() {
				val region = Locale.getDefault().country
				val lang = if (portuguese) "pt" else "en"
				return if (region.isEmpty()) Locale.forLanguageTag(if (portuguese) "pt-BR" else "en") else Locale.Builder().setLanguage(lang).setRegion(region).build()
			}

		/** The language the API should answer in (`Accept-Language`). */
		val acceptLanguage: String get() = if (portuguese) "pt-BR" else "en"
	}
}

package com.nelsul.easylife.core

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/**
 * The text people read, from one source shared with iOS: `ios/EasyLife/Resources/Localizable.xcstrings`
 * (and the kit's), turned into `assets/strings.json` by `android/scripts/sync-strings.py`.
 *
 * Code uses the iOS key verbatim, format specifiers included (`%@`, `%lld`), and gets the text in the
 * app's language: `t("Hi, %@", name)`. A key missing from the table shows as itself (formatted), as
 * English, like iOS does.
 */
object Strings {
	/** One entry of the table. */
	sealed interface Entry {
		data class Text(val value: String) : Entry

		/** The whole string varies by a count: `one`/`other` (maybe `zero`, `few`, `many`). */
		data class Plural(val forms: Map<String, String>) : Entry

		/** Some arguments vary by count: `%#@name@` in [format] is replaced by [subs]' form. */
		data class Substitutions(val format: String, val subs: Map<String, Sub>) : Entry
	}

	/** A substitution: the plural forms of argument [arg] (1-based). */
	data class Sub(val arg: Int, val forms: Map<String, String>)

	private var pt: Map<String, Entry> = emptyMap()
	private var en: Map<String, Entry> = emptyMap()

	/** Loads the table from the app's assets. Called once, from the Application. */
	fun init(context: Context) {
		load(context.assets.open("strings.json").bufferedReader().use { it.readText() })
	}

	/** Loads a table in the format sync-strings.py writes: `{"pt-BR": {key: entry}, "en": {key: entry}}`. */
	fun load(json: String) {
		val root = Json.parseToJsonElement(json).jsonObject
		pt = root["pt-BR"]?.jsonObject?.let(::entries) ?: emptyMap()
		en = root["en"]?.jsonObject?.let(::entries) ?: emptyMap()
	}

	private fun entries(o: JsonObject): Map<String, Entry> = o.mapValues { (_, v) ->
		when {
			v is JsonPrimitive -> Entry.Text(v.content)
			"format" in v.jsonObject -> {
				val obj = v.jsonObject
				val subs = obj["subs"]?.jsonObject?.mapValues { (_, s) ->
					val so = s.jsonObject
					Sub(so["arg"]?.jsonPrimitive?.int ?: 1, so.filterKeys { it != "arg" }.mapValues { it.value.jsonPrimitive.content })
				} ?: emptyMap()
				Entry.Substitutions(obj["format"]!!.jsonPrimitive.content, subs)
			}
			else -> Entry.Plural(v.jsonObject.mapValues { it.value.jsonPrimitive.content })
		}
	}

	/**
	 * The text of [key] in Portuguese or English, with [args] put in. [count] picks the plural form of
	 * a whole-string plural; without it, the first whole-number argument does.
	 */
	fun translate(key: String, portuguese: Boolean, locale: Locale, args: Array<out Any?>, count: Long? = null): String {
		val entry = (if (portuguese) pt[key] else en[key]) ?: Entry.Text(convert(key))
		val text = when (entry) {
			is Entry.Text -> entry.value
			is Entry.Plural -> {
				val n = count ?: args.firstNotNullOfOrNull { wholeNumber(it) } ?: 0L
				pick(entry.forms, n, portuguese)
			}
			is Entry.Substitutions -> entry.subs.entries.fold(entry.format) { acc, (name, sub) ->
				val n = args.getOrNull(sub.arg - 1)?.let { wholeNumber(it) } ?: count ?: 0L
				acc.replace("%#@$name@", pick(sub.forms, n, portuguese))
			}
		}
		if (args.isEmpty()) return text
		return try {
			String.format(locale, text, *args)
		} catch (_: java.util.IllegalFormatException) {
			text
		}
	}

	/** The plural form for [n]: Portuguese says "one" for 0 and 1, English for 1 only (CLDR). */
	fun pluralCategory(n: Long, portuguese: Boolean): String = when {
		portuguese && (n == 0L || n == 1L) -> "one"
		!portuguese && n == 1L -> "one"
		else -> "other"
	}

	private fun pick(forms: Map<String, String>, n: Long, portuguese: Boolean): String {
		if (n == 0L) forms["zero"]?.let { return it }
		return forms[pluralCategory(n, portuguese)] ?: forms["other"] ?: forms.values.firstOrNull() ?: ""
	}

	private fun wholeNumber(v: Any?): Long? = when (v) {
		is Int -> v.toLong()
		is Long -> v
		is Short -> v.toLong()
		is Byte -> v.toLong()
		else -> null
	}

	private val specifier = Regex("""%(\d+\$)?(@|ll?d|ld|d|lf|f)""")

	/** iOS format specifiers to Java's: `%@` → `%s`, `%lld` → `%d`, `%1$@` → `%1$s`. */
	fun convert(s: String): String = specifier.replace(s) { m ->
		val pos = m.groupValues[1]
		when (m.groupValues[2]) {
			"@" -> "%${pos}s"
			"lf", "f" -> "%${pos}f"
			else -> "%${pos}d"
		}
	}
}

/**
 * The text of an iOS string key in the app's language: `t("Hi, %@", name)`, `t("%lld items", 3)`.
 * Plurals pick their form by the first whole-number argument.
 */
fun t(key: String, vararg args: Any?): String =
	Strings.translate(key, AppLanguage.portuguese, AppLanguage.locale, args)

/** Like [t], with the plural form picked by [count] (for keys whose count isn't the first number). */
fun tPlural(key: String, count: Number, vararg args: Any?): String =
	Strings.translate(key, AppLanguage.portuguese, AppLanguage.locale, args, count.toLong())

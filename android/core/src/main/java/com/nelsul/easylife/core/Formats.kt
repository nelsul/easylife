package com.nelsul.easylife.core

import android.text.format.DateFormat
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAccessor
import java.util.Currency
import java.util.Locale

/** Numbers, money, amounts and dates as people read them, in the app's language (iOS `money`, `amount`). */
object Formats {
	/** Reais, as people read them: "R$ 12,90" (Portuguese) or "R$12.90" (English). */
	fun money(value: Double, portuguese: Boolean = AppLanguage.portuguese): String {
		val f = NumberFormat.getCurrencyInstance(if (portuguese) Locale.forLanguageTag("pt-BR") else Locale.US)
		f.currency = Currency.getInstance("BRL")
		return f.format(value)
	}

	/** A number with up to two decimals ("1,5"), grouped like the locale ("1.500") unless [grouping] is off. */
	fun number(value: Double, locale: Locale = AppLanguage.locale, grouping: Boolean = true): String {
		val f = NumberFormat.getNumberInstance(locale)
		f.minimumFractionDigits = 0
		f.maximumFractionDigits = 2
		f.isGroupingUsed = grouping
		return f.format(value)
	}

	/** "2 L", "500 g", "1 pc", "3": an item's amount, or null without a quantity. */
	fun amount(quantity: Double?, unit: ItemUnit?, portuguese: Boolean = AppLanguage.portuguese, locale: Locale = AppLanguage.locale): String? {
		if (quantity == null) return null
		val n = number(quantity, locale)
		if (unit == null) return n
		val short = when (unit) {
			ItemUnit.G -> "g"
			ItemUnit.Kg -> "kg"
			ItemUnit.Ml -> "ml"
			ItemUnit.L -> "L"
			ItemUnit.Un -> if (portuguese) "un" else if (quantity == 1.0) "pc" else "pcs"
			ItemUnit.Pack -> if (portuguese) "pct" else "pk"
			ItemUnit.Box -> if (portuguese) "cx" else "box"
			ItemUnit.Dozen -> if (portuguese) "dz" else "doz"
			ItemUnit.Can -> if (portuguese) "lata" else "can"
			ItemUnit.Bottle -> if (portuguese) "gf" else "btl"
		}
		return "$n $short"
	}

	/** "R$ 4,29/L", or the line's total when the unit price is unknown (iOS `unitPrice`). */
	fun unitPrice(p: PricePoint): String {
		val up = p.unitPrice ?: return money(p.totalPrice)
		val unit = p.unit
		if (unit == null || unit == ItemUnit.Un) return money(up)
		return "${money(up)}/${if (unit == ItemUnit.L) "L" else unit.raw}"
	}

	/**
	 * A date or time by an ICU skeleton, in the app's language: "dMMM" → "12 de dez." / "Dec 12",
	 * "MMMM" → "dezembro", "yMMMd" (iOS `.abbreviated`), "yMMMdjmm" (abbreviated with the time).
	 */
	fun date(value: TemporalAccessor, skeleton: String, locale: Locale = AppLanguage.locale): String {
		val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
		val v = if (value is Instant) value.atZone(ZoneId.systemDefault()) else value
		return DateTimeFormatter.ofPattern(pattern, locale).format(v)
	}

	/** iOS `.dateTime.day().month(.abbreviated)`: "12 de dez." / "Dec 12". */
	fun dayMonth(value: TemporalAccessor): String = date(value, "dMMM")

	/** iOS `.dateTime.month(.wide)`: "dezembro" / "December". */
	fun monthName(value: TemporalAccessor): String = date(value, "LLLL")

	/** iOS `formatted(date: .abbreviated, time: .omitted)`: "12 de dez. de 2026" / "Dec 12, 2026". */
	fun abbreviatedDate(value: TemporalAccessor): String = date(value, "yMMMd")

	/** iOS `formatted(date: .abbreviated, time: .shortened)`. */
	fun abbreviatedDateTime(value: TemporalAccessor): String = date(value, "yMMMdjmm")

	/** iOS `formatted(date: .long, time: .shortened)`. */
	fun longDateTime(value: TemporalAccessor): String = date(value, "yMMMMdjmm")
}

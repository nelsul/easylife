package com.nelsul.easylife.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class FormatsTest {
	private val pt = Locale.forLanguageTag("pt-BR")
	private val en = Locale.US

	@Test
	fun amounts() {
		assertNull(Formats.amount(null, ItemUnit.Kg, true, pt))
		assertEquals("3", Formats.amount(3.0, null, true, pt))
		assertEquals("1,5 kg", Formats.amount(1.5, ItemUnit.Kg, true, pt))
		assertEquals("1.5 kg", Formats.amount(1.5, ItemUnit.Kg, false, en))
		assertEquals("1 pc", Formats.amount(1.0, ItemUnit.Un, false, en))
		assertEquals("2 pcs", Formats.amount(2.0, ItemUnit.Un, false, en))
		assertEquals("2 un", Formats.amount(2.0, ItemUnit.Un, true, pt))
		assertEquals("2 L", Formats.amount(2.0, ItemUnit.L, true, pt))
		assertEquals("0,33 pct", Formats.amount(1.0 / 3, ItemUnit.Pack, true, pt))
		assertEquals("1.500 g", Formats.amount(1500.0, ItemUnit.G, true, pt))
	}

	@Test
	fun numbersWithoutGrouping() {
		assertEquals("1500", Formats.number(1500.0, pt, grouping = false))
		assertEquals("2,25", Formats.number(2.25, pt, grouping = false))
	}

	@Test
	fun money() {
		// The JVM puts a no-break space after R$ in Portuguese, like iOS.
		assertEquals("R$ 12,90", Formats.money(12.9, portuguese = true).replace(' ', ' '))
		assertEquals("R$12.90", Formats.money(12.9, portuguese = false))
	}
}

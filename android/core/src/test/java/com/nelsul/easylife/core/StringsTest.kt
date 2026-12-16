package com.nelsul.easylife.core

import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.util.Locale

class StringsTest {
	companion object {
		@BeforeClass
		@JvmStatic
		fun loadTable() {
			// The table sync-strings.py wrote, the one the app ships.
			Strings.load(File("src/main/assets/strings.json").readText())
		}
	}

	private val pt = Locale.forLanguageTag("pt-BR")
	private val en = Locale.US

	private fun pt(key: String, vararg args: Any?) = Strings.translate(key, true, pt, args)
	private fun en(key: String, vararg args: Any?) = Strings.translate(key, false, en, args)

	@Test
	fun convertsIosSpecifiers() {
		assertEquals("Hi, %s", Strings.convert("Hi, %@"))
		assertEquals("%d items", Strings.convert("%lld items"))
		assertEquals("%1\$s · %2\$d item", Strings.convert("%1\$@ · %2\$lld item"))
		assertEquals("%d and %d", Strings.convert("%ld and %d"))
	}

	@Test
	fun plainText() {
		assertEquals("Oi, Ana", pt("Hi, %@", "Ana"))
		assertEquals("Hi, Ana", en("Hi, %@", "Ana"))
		assertEquals("Enviamos um código para ana@example.test. Digite aqui.", pt("We sent a code to %@. Type it here.", "ana@example.test"))
	}

	@Test
	fun missingKeyShowsItself() {
		assertEquals("Nothing like this 3 here", pt("Nothing like this %lld here", 3L))
		assertEquals("Mercado do Zé", en("Mercado do Zé"))
	}

	@Test
	fun wholeStringPlurals() {
		assertEquals("1 item", en("%lld items", 1L))
		assertEquals("2 items", en("%lld items", 2L))
		assertEquals("0 items", en("%lld items", 0L))
		assertEquals("1 item", pt("%lld items", 1L))
		assertEquals("0 item", pt("%lld items", 0L))
		assertEquals("5 itens", pt("%lld items", 5))
		// The count is the first whole number, even when a text comes first.
		assertEquals("Feira · 1 item", pt("%@ · %lld items", "Feira", 1L))
		assertEquals("Feira · 3 itens", pt("%@ · %lld items", "Feira", 3L))
	}

	@Test
	fun substitutions() {
		assertEquals("2 de 1 item", pt("%lld of %lld items", 2L, 1L))
		assertEquals("2 of 5 items", en("%lld of %lld items", 2L, 5L))
		assertEquals("1 compra em 3 mercados", pt("%lld purchases at %lld markets", 1L, 3L))
		assertEquals("4 purchases at 1 market", en("%lld purchases at %lld markets", 4L, 1L))
	}

	@Test
	fun explicitCount() {
		assertEquals("Pôr o item no estoque?", Strings.translate("Put the %lld items in the stock?", true, pt, arrayOf(1L), 1L))
	}

	@Test
	fun pluralCategories() {
		assertEquals("one", Strings.pluralCategory(0, true))
		assertEquals("other", Strings.pluralCategory(0, false))
		assertEquals("one", Strings.pluralCategory(1, false))
		assertEquals("other", Strings.pluralCategory(2, true))
	}
}

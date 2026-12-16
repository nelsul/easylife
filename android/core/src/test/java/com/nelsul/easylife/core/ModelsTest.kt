package com.nelsul.easylife.core

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ModelsTest {
	private inline fun <reified T> decode(s: String): T = Http.json.decodeFromString(s)

	@Test
	fun house() {
		val h = decode<House>("""{"id":"h1","name":"Casa","role":"owner","member_count":2,"created_at":"2026-12-01T10:00:00.123456Z","new_field":1}""")
		assertEquals(Role.Owner, h.role)
		assertEquals(2, h.memberCount)
		assertNull(h.expiringDays)
		assertEquals(Instant.parse("2026-12-01T10:00:00.123456Z"), h.createdAt)
		// Without fractional seconds, and with an offset.
		val h2 = decode<House>("""{"id":"h1","name":"Casa","role":"member","member_count":1,"created_at":"2026-12-01T07:00:00-03:00","expiring_days":5}""")
		assertEquals(Instant.parse("2026-12-01T10:00:00Z"), h2.createdAt)
		assertEquals(5, h2.expiringDays)
	}

	@Test
	fun stockItemFlattensItsFields() {
		val item = decode<StockItem>(
			"""{"id":"s1","name":"Leite","category":"dairy_eggs","icon":"icon:milk","quantity":2,"unit":"l",
			"location_id":"loc","expires_on":"2026-12-20","min_quantity":null,"marked_low":false,"low":true,"expiring":false,"expired":false,"updated_at":"2026-12-01T10:00:00Z"}""",
		)
		assertEquals("Leite", item.fields.name)
		assertEquals(ItemCategory.DairyEggs, item.fields.category)
		assertEquals(ItemIcon.Symbol("milk"), item.fields.itemIcon)
		assertEquals(2.0, item.fields.quantity!!, 0.0)
		assertEquals(ItemUnit.L, item.fields.unit)
		assertEquals(LocalDate.of(2026, 12, 20), item.expiryDate)
		assertTrue(item.low)

		val out = Http.json.encodeToJsonElement(StockItem.serializer(), item).jsonObject
		assertEquals("\"Leite\"", out["name"].toString())
		assertEquals("\"l\"", out["unit"].toString())
		assertEquals("\"dairy_eggs\"", out["category"].toString())
		assertFalse("fields" in out)
	}

	@Test
	fun unknownCategoryAndEmptyUnit() {
		val item = decode<ListItem>("""{"id":"l1","name":"Coisa","category":"toys","icon":"","quantity":null,"unit":"","in_cart":true,"stock_item_id":null,"added_by":{"id":"u1","name":"Ana Lima","handle":"ana","avatar_url":""}}""")
		assertEquals(ItemCategory.Other, item.fields.category)
		assertNull(item.fields.unit)
		assertEquals(ItemIcon.None, item.fields.itemIcon)
		assertTrue(item.inCart)
		assertEquals("Ana", item.addedBy?.firstName)
	}

	@Test
	fun itemIcons() {
		assertEquals(ItemIcon.Emoji("🍕"), ItemIcon.parse("emoji:🍕"))
		assertEquals(ItemIcon.Photo("p1"), ItemIcon.parse("photo:p1"))
		assertEquals(ItemIcon.None, ItemIcon.parse("weird"))
		assertEquals("icon:milk", ItemIcon.Symbol("milk").raw)
		assertEquals("dairy_eggs", ItemCategory.DairyEggs.raw)
		assertEquals(ItemUnit.Kg, ItemUnit.of("kg"))
	}

	@Test
	fun draftAndLines() {
		val d = decode<ReceiptDraft>(
			"""{"id":"d1","source":"photo","market":{"cnpj":"","name":"Feira"},"purchased_at":null,"total":12.5,"has_access_key":false,"has_photo":true,
			"lines":[{"raw_name":"LEITE INT 1L","name":"Leite integral 1 L","category":"dairy_eggs","icon":"icon:milk","quantity":1,"unit":"l","unit_price":4.5,"total_price":4.5,"to_stock":true}],
			"created_by":{"id":"u1","name":"Ana","handle":"ana","avatar_url":""},"created_at":"2026-12-01T10:00:00Z"}""",
		)
		assertNull(d.market.id)
		assertNull(d.purchasedAt)
		assertEquals("Leite integral 1 L", d.lines[0].fields.name)
		assertEquals(4.5, d.lines[0].unitPrice!!, 0.0)
		assertTrue(d.lines[0].id.isNotEmpty())
	}

	@Test
	fun recipeFlattensItsFields() {
		val r = decode<Recipe>(
			"""{"id":"r1","title":"Bolo","summary":"Fofo","servings":8,"minutes":null,"ingredients":[{"name":"Ovos","amount":"3"}],"steps":["Misture"],
			"photos":["p1"],"author":{"id":"u1","name":"Ana","handle":"ana","avatar_url":""},"status":"approved","by_ai":true,"mine":true}""",
		)
		assertEquals("Bolo", r.fields.title)
		assertEquals(8, r.fields.servings)
		assertFalse(r.fields.ingredients[0].optional)
		assertEquals(RecipeStatus.Approved, r.status)
		assertTrue(r.byAI)
		assertEquals("", r.declineNote)
	}

	@Test
	fun statusFeed() {
		val f = decode<StatusFeed>(
			"""{"mine":[],"friends":[{"person":{"id":"u2","name":"Bruno","handle":"bruno","avatar_url":""},"unseen":1,
			"posts":[{"id":"p1","author":{"id":"u2","name":"Bruno","handle":"bruno","avatar_url":""},"caption":"","recipe":{"id":"r1","title":"Bolo"},
			"created_at":"2026-12-01T10:00:00Z","expires_at":"2026-12-02T10:00:00Z","seen":false,"reaction":""}]}]}""",
		)
		assertEquals("Bolo", f.friends[0].posts[0].recipe?.title)
		assertNull(f.friends[0].posts[0].viewCount)
	}

	@Test
	fun listPrices() {
		val p = decode<ListPrices>(
			"""{"estimate":10.5,"covered":1,"of":2,"items":[{"item_id":"l1","product":"Leite","cost":4.5,"markets":[{"market":{"id":"m1","name":"Feira"},"price":4.5,"unit":"l","samples":3}]}],
			"markets":[{"market":{"id":"m1","name":"Feira"},"total":4.5,"covered":1}]}""",
		)
		assertEquals("Feira", p.item("l1")?.markets?.first()?.market?.name)
	}

	@Test
	fun joinCodes() {
		assertEquals("abc123", joinCode("easylife://join/ABC123"))
		assertEquals("abc123", joinCode("https://easylife.nelsul.com/join/abc123"))
		assertNull(joinCode("easylife://join/ab"))
		assertNull(joinCode("easylife://open/list"))
		assertNull(joinCode("https://easylife.nelsul.com/other/abc123"))
		assertEquals("list", openTarget("easylife://open/list"))
		assertEquals("home", openTarget("easylife://open/home"))
		assertNull(openTarget("easylife://join/abc123"))
	}
}

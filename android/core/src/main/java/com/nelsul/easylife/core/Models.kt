@file:OptIn(ExperimentalSerializationApi::class)

package com.nelsul.easylife.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

// The shapes of api/API.md, 1:1 with ios/EasyLifeKit. JSON names are the API's; fields the API may
// leave out have defaults; unknown fields are ignored (apps on phones run older versions).

/** A person, as the EasyLife API shows them (api/API.md, "Person"). */
@Serializable
data class Person(
	val id: String = "",
	val name: String = "",
	val handle: String = "",
	@SerialName("avatar_url") val avatarUrl: String = "",
) {
	/** The first name, for greetings. */
	val firstName: String get() = name.split(" ").firstOrNull { it.isNotEmpty() } ?: handle
}

@Serializable
enum class Role {
	@SerialName("owner") Owner,
	@SerialName("member") Member,
}

/** A house the caller is in (api/API.md, "House"). */
@Serializable
data class House(
	val id: String,
	val name: String = "",
	val role: Role = Role.Member,
	@SerialName("member_count") val memberCount: Int = 0,
	@Serializable(InstantSerializer::class) @SerialName("created_at") val createdAt: Instant = Instant.EPOCH,
	/** How many days before its expiry date an item counts as expiring (missing from older APIs). */
	@SerialName("expiring_days") val expiringDays: Int? = null,
)

/** Someone in a house (api/API.md, "Member"). */
@Serializable
data class Member(
	val id: String,
	val name: String = "",
	val handle: String = "",
	@SerialName("avatar_url") val avatarUrl: String = "",
	val role: Role = Role.Member,
	@Serializable(InstantSerializer::class) @SerialName("joined_at") val joinedAt: Instant = Instant.EPOCH,
)

// Joining

/** Where someone stands with a house (api/API.md, "Joining"). */
@Serializable
enum class JoinState {
	@SerialName("none") None,
	@SerialName("invited") Invited,
	@SerialName("requested") Requested,
	@SerialName("member") Member,
}

/** What someone outside a house may see of it: on an invite, or behind a link. */
@Serializable
data class HouseCard(
	val id: String,
	val name: String = "",
	val owner: Person = Person(),
	@SerialName("member_count") val memberCount: Int = 0,
)

/** One of the owner's friends, with where they stand with the house. */
@Serializable
data class Friend(
	@SerialName("account_id") val accountId: String,
	val name: String = "",
	val handle: String = "",
	@SerialName("avatar_url") val avatarUrl: String = "",
	val state: JoinState = JoinState.None,
) {
	val id: String get() = accountId
}

/** Someone invited to a house, or asking to join it. */
@Serializable
data class WaitingPerson(
	val id: String,
	val name: String = "",
	val handle: String = "",
	@SerialName("avatar_url") val avatarUrl: String = "",
	@Serializable(InstantSerializer::class) @SerialName("created_at") val createdAt: Instant = Instant.EPOCH,
)

@Serializable
data class Waiting(val invites: List<WaitingPerson> = emptyList(), val requests: List<WaitingPerson> = emptyList())

/** A house the person was invited to. */
@Serializable
data class HouseInvite(
	val house: HouseCard,
	@SerialName("invited_by") val invitedBy: Person = Person(),
	@Serializable(InstantSerializer::class) @SerialName("created_at") val createdAt: Instant = Instant.EPOCH,
) {
	val id: String get() = house.id
}

/** A house's join link. It works for 7 days, or until the owner makes a new one. */
@Serializable
data class HouseLink(
	val code: String,
	val url: String = "",
	@Serializable(InstantSerializer::class) @SerialName("expires_at") val expiresAt: Instant = Instant.EPOCH,
)

/** A link's house, and where the person stands with it. */
@Serializable
data class JoinPreview(val house: HouseCard, val state: JoinState = JoinState.None)

// Stock and the shopping list

/** The aisles items are grouped by (api/API.md, "Stock and the shopping list"). Unknown ones read as [Other]. */
@Serializable
enum class ItemCategory {
	@SerialName("produce") Produce,
	@SerialName("dairy_eggs") DairyEggs,
	@SerialName("meat_fish") MeatFish,
	@SerialName("pantry") Pantry,
	@SerialName("drinks") Drinks,
	@SerialName("cleaning") Cleaning,
	@SerialName("hygiene") Hygiene,
	@SerialName("other") Other;

	/** The API's name ("dairy_eggs"). */
	val raw: String get() = serializer().descriptor.getElementName(ordinal)

	/** The name people read. */
	val title: String
		get() = when (this) {
			Produce -> t("Produce")
			DairyEggs -> t("Dairy and eggs")
			MeatFish -> t("Meat and fish")
			Pantry -> t("Pantry")
			Drinks -> t("Drinks")
			Cleaning -> t("Cleaning")
			Hygiene -> t("Hygiene")
			Other -> t("Other")
		}
}

/** How an item's quantity is counted. Empty or unknown reads as none (null). */
@Serializable
enum class ItemUnit {
	@SerialName("un") Un,
	@SerialName("g") G,
	@SerialName("kg") Kg,
	@SerialName("ml") Ml,
	@SerialName("l") L,
	@SerialName("pack") Pack,
	@SerialName("box") Box,
	@SerialName("dozen") Dozen,
	@SerialName("can") Can,
	@SerialName("bottle") Bottle;

	/** The API's name ("kg"). */
	val raw: String get() = serializer().descriptor.getElementName(ordinal)

	/** The unit as the unit picker shows it ("units", "kg", "packs"). */
	val title: String
		get() = when (this) {
			Un -> t("units")
			G -> t("g")
			Kg -> t("kg")
			Ml -> t("ml")
			L -> t("L")
			Pack -> t("packs")
			Box -> t("boxes")
			Dozen -> t("dozen")
			Can -> t("cans")
			Bottle -> t("bottles")
		}

	companion object {
		fun of(raw: String?): ItemUnit? = entries.firstOrNull { it.raw == raw }
	}
}

/** An item's picture: one of the app's food icons, an emoji, or a photo the person took. */
sealed interface ItemIcon {
	data object None : ItemIcon
	data class Symbol(val name: String) : ItemIcon
	data class Emoji(val emoji: String) : ItemIcon
	data class Photo(val id: String) : ItemIcon

	/** As the API writes it: `icon:<name>`, `emoji:<e>`, `photo:<id>` or empty. */
	val raw: String
		get() = when (this) {
			None -> ""
			is Symbol -> "icon:$name"
			is Emoji -> "emoji:$emoji"
			is Photo -> "photo:$id"
		}

	companion object {
		fun parse(raw: String): ItemIcon {
			val i = raw.indexOf(':')
			if (i < 0 || i == raw.length - 1) return None
			val value = raw.substring(i + 1)
			return when (raw.substring(0, i)) {
				"icon" -> Symbol(value)
				"emoji" -> Emoji(value)
				"photo" -> Photo(value)
				else -> None
			}
		}
	}
}

/**
 * Where items are kept. The fridge, freezer and pantry come with every house (named by the app);
 * people add their own places.
 */
@Serializable
data class Location(val id: String, val kind: Kind = Kind.Custom, val name: String = "") {
	@Serializable
	enum class Kind {
		@SerialName("fridge") Fridge,
		@SerialName("freezer") Freezer,
		@SerialName("pantry") Pantry,
		@SerialName("custom") Custom,
	}

	/** The name people read: the built-in places in the app's language, the others as typed. */
	val title: String
		get() = when (kind) {
			Kind.Fridge -> t("Fridge")
			Kind.Freezer -> t("Freezer")
			Kind.Pantry -> t("Pantry")
			Kind.Custom -> t(name)
		}
}

/** What people type for a stock or list item; every field but the name is optional. */
@Serializable
data class ItemFields(
	val name: String = "",
	val category: ItemCategory = ItemCategory.Other,
	val icon: String = "",
	val quantity: Double? = null,
	val unit: ItemUnit? = null,
) {
	constructor(name: String, category: ItemCategory, icon: ItemIcon, quantity: Double? = null, unit: ItemUnit? = null) :
		this(name, category, icon.raw, quantity, unit)

	val itemIcon: ItemIcon get() = ItemIcon.parse(icon)

	fun withIcon(icon: ItemIcon): ItemFields = copy(icon = icon.raw)

	companion object {
		/** The JSON keys these fields have at the top of an item. */
		val KEYS = setOf("name", "category", "icon", "quantity", "unit")
	}
}

/** Something the house has. A new item (before it's sent) has an empty [id]. */
@KeepGeneratedSerializer
@Serializable(StockItem.Flat::class)
data class StockItem(
	val id: String = "",
	val fields: ItemFields = ItemFields(),
	@SerialName("location_id") val locationId: String? = null,
	/** The expiry day, as the API writes it: "YYYY-MM-DD". */
	@SerialName("expires_on") val expiresOn: String? = null,
	@SerialName("min_quantity") val minQuantity: Double? = null,
	@SerialName("marked_low") val markedLow: Boolean = false,
	val low: Boolean = false,
	val expiring: Boolean = false,
	val expired: Boolean = false,
) {
	/** The expiry day as a date. */
	val expiryDate: LocalDate? get() = expiresOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

	fun withExpiry(date: LocalDate?): StockItem = copy(expiresOn = date?.toString())

	object Flat : FlatFieldsSerializer<StockItem>(generatedSerializer(), "fields", ItemFields.KEYS)
}

/** Something to buy. A new item (before it's sent) has an empty [id]. */
@KeepGeneratedSerializer
@Serializable(ListItem.Flat::class)
data class ListItem(
	val id: String = "",
	val fields: ItemFields = ItemFields(),
	@SerialName("in_cart") val inCart: Boolean = false,
	@SerialName("stock_item_id") val stockItemId: String? = null,
	@SerialName("added_by") val addedBy: Person? = null,
) {
	object Flat : FlatFieldsSerializer<ListItem>(generatedSerializer(), "fields", ItemFields.KEYS)
}

/** The house's stock and its warning before expiry. */
@Serializable
data class StockList(val items: List<StockItem> = emptyList(), @SerialName("expiring_days") val expiringDays: Int = 3)

/** An item seen in a photo, ready to add: [inStockId] is the stock item with the same name. */
@KeepGeneratedSerializer
@Serializable(StockSuggestion.Flat::class)
data class StockSuggestion(
	val fields: ItemFields = ItemFields(),
	@SerialName("location_id") val locationId: String? = null,
	@SerialName("in_stock_id") val inStockId: String? = null,
	/** Suggestions have no id of their own; the app keeps one while choosing. */
	@Transient val id: String = UUID.randomUUID().toString(),
) {
	object Flat : FlatFieldsSerializer<StockSuggestion>(generatedSerializer(), "fields", ItemFields.KEYS)
}

// Receipts, purchases and prices

/** A shop, known by its CNPJ when the receipt has one. */
@Serializable
data class Market(val id: String? = null, val cnpj: String = "", val name: String = "")

/** One item bought, as read from a receipt; the person reviews it before confirming. */
@KeepGeneratedSerializer
@Serializable(ReceiptLine.Flat::class)
data class ReceiptLine(
	@SerialName("raw_name") val rawName: String = "",
	val fields: ItemFields = ItemFields(),
	@SerialName("unit_price") val unitPrice: Double? = null,
	@SerialName("total_price") val totalPrice: Double = 0.0,
	@SerialName("to_stock") val toStock: Boolean = true,
	/** Lines have no id of their own; the app keeps one while editing. */
	@Transient val id: String = UUID.randomUUID().toString(),
) {
	object Flat : FlatFieldsSerializer<ReceiptLine>(generatedSerializer(), "fields", ItemFields.KEYS)
}

/** A receipt read and waiting for review (api/API.md, "Receipts"). */
@Serializable
data class ReceiptDraft(
	val id: String,
	val source: String = "",
	val market: Market = Market(),
	@Serializable(InstantSerializer::class) @SerialName("purchased_at") val purchasedAt: Instant? = null,
	val total: Double? = null,
	@SerialName("has_photo") val hasPhoto: Boolean = false,
	val lines: List<ReceiptLine> = emptyList(),
	@SerialName("created_by") val createdBy: Person = Person(),
	@Serializable(InstantSerializer::class) @SerialName("created_at") val createdAt: Instant = Instant.EPOCH,
)

/** A confirmed receipt. */
@Serializable
data class Purchase(
	val id: String,
	val source: String = "",
	val market: Market = Market(),
	@Serializable(InstantSerializer::class) @SerialName("purchased_at") val purchasedAt: Instant = Instant.EPOCH,
	val total: Double = 0.0,
	@SerialName("item_count") val itemCount: Int = 0,
	@SerialName("created_by") val createdBy: Person = Person(),
)

/** One line of a purchase. */
@KeepGeneratedSerializer
@Serializable(PurchaseItem.Flat::class)
data class PurchaseItem(
	@SerialName("raw_name") val rawName: String = "",
	val fields: ItemFields = ItemFields(),
	@SerialName("unit_price") val unitPrice: Double? = null,
	@SerialName("total_price") val totalPrice: Double = 0.0,
) {
	val id: String get() = rawName + fields.name + totalPrice

	object Flat : FlatFieldsSerializer<PurchaseItem>(generatedSerializer(), "fields", ItemFields.KEYS)
}

/** What a product cost in one purchase. */
@Serializable
data class PricePoint(
	@SerialName("purchase_id") val purchaseId: String,
	val market: Market = Market(),
	@Serializable(InstantSerializer::class) @SerialName("purchased_at") val purchasedAt: Instant = Instant.EPOCH,
	val quantity: Double? = null,
	val unit: ItemUnit? = null,
	@SerialName("unit_price") val unitPrice: Double? = null,
	@SerialName("total_price") val totalPrice: Double = 0.0,
) {
	val id: String get() = purchaseId + (market.id ?: market.name)
}

/** A product the house bought, with its latest price at each market (cheapest first). */
@Serializable
data class ProductPrices(
	val name: String,
	val category: ItemCategory = ItemCategory.Other,
	val icon: String = "",
	val markets: List<PricePoint> = emptyList(),
) {
	val id: String get() = name.lowercase()
}

/** What the house spent in a month. */
@Serializable
data class Spending(val month: String = "", val total: Double = 0.0, val purchases: Int = 0, val markets: Int = 0)

/**
 * The shopping list priced from the price base (api/API.md, "The price base"): where each item is
 * cheapest, what the list costs at each market, and the estimate.
 */
@Serializable
data class ListPrices(
	/** The cost buying each item where it's cheapest, for the [covered] items of [of]. */
	val estimate: Double = 0.0,
	val covered: Int = 0,
	val of: Int = 0,
	val items: List<Item> = emptyList(),
	/** The best single market first: the most items, then the lowest total. */
	val markets: List<Total> = emptyList(),
) {
	@Serializable
	data class Market(val id: String? = null, val name: String = "")

	@Serializable
	data class Price(val market: Market = Market(), val price: Double = 0.0, val unit: String = "", val samples: Int = 0)

	@Serializable
	data class Item(
		@SerialName("item_id") val itemId: String,
		val product: String = "",
		/** The estimated cost of the amount on the list, at the cheapest market. */
		val cost: Double = 0.0,
		/** Cheapest first. */
		val markets: List<Price> = emptyList(),
	) {
		val id: String get() = itemId
	}

	@Serializable
	data class Total(val market: Market = Market(), val total: Double = 0.0, val covered: Int = 0)

	fun item(id: String): Item? = items.firstOrNull { it.itemId == id }
}

// Recipes

/** Where a recipe stands with the admins (api/API.md, "Recipes"). */
@Serializable
enum class RecipeStatus {
	@SerialName("pending") Pending,
	@SerialName("approved") Approved,
	@SerialName("declined") Declined,
}

/** One line of a recipe: [amount] of [name]. */
@Serializable
data class Ingredient(val name: String = "", val amount: String = "", val optional: Boolean = false)

/** What the author writes. */
@Serializable
data class RecipeFields(
	val title: String = "",
	val summary: String = "",
	val servings: Int? = null,
	val minutes: Int? = null,
	val ingredients: List<Ingredient> = emptyList(),
	val steps: List<String> = emptyList(),
) {
	companion object {
		val KEYS = setOf("title", "summary", "servings", "minutes", "ingredients", "steps")
	}
}

/** A recipe from the base, with its author and where it stands. */
@KeepGeneratedSerializer
@Serializable(Recipe.Flat::class)
data class Recipe(
	val id: String,
	val fields: RecipeFields = RecipeFields(),
	val photos: List<String> = emptyList(),
	val author: Person = Person(),
	val status: RecipeStatus = RecipeStatus.Pending,
	@SerialName("by_ai") val byAI: Boolean = false,
	@SerialName("decline_note") val declineNote: String = "",
	/** The person asking wrote it (or asked the AI for it). */
	val mine: Boolean = false,
) {
	object Flat : FlatFieldsSerializer<Recipe>(generatedSerializer(), "fields", RecipeFields.KEYS)
}

/** A recipe and how it fits the house's stock. */
@Serializable
data class RecipeSuggestion(val recipe: Recipe, val have: List<String> = emptyList(), val missing: List<String> = emptyList()) {
	val id: String get() = recipe.id
}

/** A recipe admin. Configured ones come from the server's settings and can't be removed. */
@Serializable
data class RecipeAdmin(val person: Person, val configured: Boolean = false) {
	val id: String get() = person.id
}

// Food status

/** A food status: a photo friends see for 24 hours (api/API.md, "Food status"). */
@Serializable
data class StatusPost(
	val id: String,
	val author: Person = Person(),
	val caption: String = "",
	val recipe: RecipeLink? = null,
	@Serializable(InstantSerializer::class) @SerialName("created_at") val createdAt: Instant = Instant.EPOCH,
	@Serializable(InstantSerializer::class) @SerialName("expires_at") val expiresAt: Instant = Instant.EPOCH,
	val seen: Boolean = false,
	val reaction: String = "",
	/** How many friends viewed it; only on the person's own posts. */
	@SerialName("view_count") val viewCount: Int? = null,
) {
	@Serializable
	data class RecipeLink(val id: String, val title: String = "")
}

/** A friend's live posts, oldest first. */
@Serializable
data class FriendStatus(val person: Person, val posts: List<StatusPost> = emptyList(), val unseen: Int = 0) {
	val id: String get() = person.id
}

@Serializable
data class StatusFeed(val mine: List<StatusPost> = emptyList(), val friends: List<FriendStatus> = emptyList())

/** Who sees a person's posts: all friends, all but [people], or only [people] (account ids). */
@Serializable
data class StatusAudience(val mode: Mode = Mode.All, val people: List<String> = emptyList()) {
	@Serializable
	enum class Mode {
		@SerialName("all") All,
		@SerialName("except") Except,
		@SerialName("only") Only,
	}
}

/** A friend from the account service, as the audience lists them. */
@Serializable
data class StatusFriend(@SerialName("account_id") val accountId: String, val name: String = "", val handle: String = "") {
	val id: String get() = accountId
}

/** Who viewed the author's post (with reactions) and the replies. */
@Serializable
data class StatusActivity(val views: List<View> = emptyList(), val replies: List<Reply> = emptyList()) {
	@Serializable
	data class View(val person: Person, @Serializable(InstantSerializer::class) val at: Instant = Instant.EPOCH, val reaction: String = "")

	@Serializable
	data class Reply(val id: String, val person: Person, val text: String = "", @Serializable(InstantSerializer::class) val at: Instant = Instant.EPOCH)
}

// The account service

/** The signed-in person, as the account service has them. */
@Serializable
data class AccountMe(
	val id: String,
	val email: String = "",
	val name: String = "",
	val handle: String = "",
	@SerialName("avatar_url") val avatarUrl: String = "",
)

/** Someone else, as the account service shows them. */
@Serializable
data class PublicUser(
	val id: String,
	val name: String = "",
	val handle: String = "",
	@SerialName("avatar_url") val avatarUrl: String = "",
)

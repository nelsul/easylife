package com.nelsul.easylife.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * The EasyLife API (api/API.md), 1:1 with `ios/EasyLifeKit` (`API`): the same calls, named the same,
 * with house ids last like iOS's `in:`/`of:` labels. Every call throws [ApiError] with a message ready
 * to show, or a CancellationException when its screen went away.
 */
object Api {
	/** `https://easylife.nelsul.com/api`, or the local stack's in debug builds. */
	val base: String get() = Endpoints.api + "/api"

	private fun req(method: String, path: String, query: Map<String, String?> = emptyMap(), body: okhttp3.RequestBody? = null) =
		Http.request(base, method, path, query, body)

	private suspend inline fun <reified T> get(path: String, query: Map<String, String?> = emptyMap()): T = Http.json(req("GET", path, query))

	private suspend inline fun <reified B, reified T> send(method: String, path: String, body: B, timeout: Long? = null): T =
		Http.json(req(method, path, body = Http.body(body)), timeout)

	private suspend inline fun <reified T> sendEmpty(method: String, path: String): T = Http.json(req(method, path))

	private suspend fun call(method: String, path: String) { Http.send(req(method, path)) }

	private suspend inline fun <reified B> call(method: String, path: String, body: B) { Http.send(req(method, path, body = Http.body(body))) }

	// The person and their houses

	@Serializable private data class Name(val name: String)
	@Serializable private data class Houses(val houses: List<House> = emptyList())
	@Serializable private data class Members(val members: List<Member> = emptyList())

	suspend fun me(): Person = get("me")

	suspend fun houses(): List<House> = get<Houses>("houses").houses

	suspend fun createHouse(name: String): House = send("POST", "houses", Name(name))

	suspend fun renameHouse(id: String, name: String): House = send("PATCH", "houses/$id", Name(name))

	suspend fun deleteHouse(id: String) = call("DELETE", "houses/$id")

	suspend fun members(houseId: String): List<Member> = get<Members>("houses/$houseId/members").members

	/** Leaves a house (with your own id) or, for the owner, removes someone. */
	suspend fun removeMember(userId: String, houseId: String) = call("DELETE", "houses/$houseId/members/$userId")

	/** Tells the API to stop trusting the session at once, on logout (and after a profile change). */
	suspend fun forgetSession() {
		runCatching { Http.send(req("POST", "session/forget")) }
	}

	@Serializable private data class Device(val token: String, val sandbox: Boolean)

	/** A phone gets the person's push notifications (the API sends through APNs: iOS only for now). */
	suspend fun addDevice(token: String, sandbox: Boolean) = call("POST", "me/devices", Device(token, sandbox))

	suspend fun removeDevice(token: String) = call("DELETE", "me/devices/$token")

	// Places

	@Serializable private data class Locations(val locations: List<Location> = emptyList())
	@Serializable private data class Low(val low: Boolean)
	@Serializable private data class InCart(@SerialName("in_cart") val inCart: Boolean)
	@Serializable private data class ToStock(@SerialName("to_stock") val toStock: Boolean)
	@Serializable private data class Finished(val finished: Int = 0)
	@Serializable private data class ExpiringDays(@SerialName("expiring_days") val expiringDays: Int)
	@Serializable private data class Icon(val icon: String = "")
	@Serializable private data class ListItems(val items: List<ListItem> = emptyList())
	@Serializable private data class Suggestions(val items: List<StockSuggestion> = emptyList())
	@Serializable private data class Batch(val items: List<StockItem>)

	suspend fun locations(houseId: String): List<Location> = get<Locations>("houses/$houseId/locations").locations

	suspend fun addLocation(name: String, houseId: String): Location = send("POST", "houses/$houseId/locations", Name(name))

	suspend fun renameLocation(id: String, houseId: String, name: String) = call("PATCH", "houses/$houseId/locations/$id", Name(name))

	suspend fun deleteLocation(id: String, houseId: String) = call("DELETE", "houses/$houseId/locations/$id")

	// Stock

	suspend fun stock(houseId: String): StockList = get("houses/$houseId/stock")

	suspend fun addStock(item: StockItem, houseId: String): StockItem = send("POST", "houses/$houseId/stock", item)

	suspend fun updateStock(item: StockItem, houseId: String): StockItem = send("PUT", "houses/$houseId/stock/${item.id}", item)

	suspend fun markLow(itemId: String, low: Boolean, houseId: String): StockItem = send("POST", "houses/$houseId/stock/$itemId/low", Low(low))

	suspend fun deleteStock(itemId: String, houseId: String) = call("DELETE", "houses/$houseId/stock/$itemId")

	suspend fun stockToList(itemId: String, houseId: String): ListItem = sendEmpty("POST", "houses/$houseId/stock/$itemId/to-list")

	/** Finds the items in a photo of the fridge, the pantry or the groceries. Adds nothing. */
	suspend fun suggestStock(jpeg: ByteArray, houseId: String): List<StockSuggestion> =
		Http.json<Suggestions>(req("POST", "houses/$houseId/stock/photo", body = Http.bytes(jpeg, "image/jpeg")), 90).items

	/** Adds several stock items at once. */
	suspend fun addStock(items: List<StockItem>, houseId: String) = call("POST", "houses/$houseId/stock/batch", Batch(items))

	// The shopping list

	suspend fun list(houseId: String): List<ListItem> = get<ListItems>("houses/$houseId/list").items

	suspend fun addToList(item: ListItem, houseId: String): ListItem = send("POST", "houses/$houseId/list", item)

	suspend fun updateListItem(item: ListItem, houseId: String): ListItem = send("PUT", "houses/$houseId/list/${item.id}", item)

	suspend fun setInCart(itemId: String, inCart: Boolean, houseId: String) = call("POST", "houses/$houseId/list/$itemId/cart", InCart(inCart))

	suspend fun deleteListItem(itemId: String, houseId: String) = call("DELETE", "houses/$houseId/list/$itemId")

	/** Takes the cart off the list; with [toStock], its items also go into the stock. Answers how many. */
	suspend fun finishShopping(houseId: String, toStock: Boolean): Int = send<ToStock, Finished>("POST", "houses/$houseId/list/finish", ToStock(toStock)).finished

	/** Changes how many days before its expiry an item counts as expiring. Owner only. */
	suspend fun setExpiringDays(days: Int, houseId: String): House = send("PATCH", "houses/$houseId", ExpiringDays(days))

	// Item photos

	/** Stores a JPEG (at most 1 MB; the app sends 512 px) and answers the icon that shows it. */
	suspend fun uploadPhoto(jpeg: ByteArray, houseId: String): ItemIcon =
		ItemIcon.parse(Http.json<Icon>(req("POST", "houses/$houseId/photos", body = Http.bytes(jpeg, "image/jpeg")), 60).icon)

	/** A photo's bytes. The API answers with a short-lived link, which OkHttp follows. */
	suspend fun photo(photoId: String, houseId: String): ByteArray = Http.send(req("GET", "houses/$houseId/photos/$photoId"))

	/** The address of an item photo, for the photo loader (it adds the session for this host). */
	fun photoUrl(photoId: String, houseId: String): String = "$base/houses/$houseId/photos/$photoId"

	// Joining: the owner's side

	@Serializable private data class Friends(val friends: List<Friend> = emptyList())
	@Serializable private data class AccountId(@SerialName("account_id") val accountId: String)
	@Serializable private data class State(val state: JoinState = JoinState.None)
	@Serializable private data class LinkOut(val link: HouseLink? = null)
	@Serializable private data class Invites(val invites: List<HouseInvite> = emptyList())

	suspend fun friends(houseId: String): List<Friend> = get<Friends>("houses/$houseId/friends").friends

	suspend fun invite(accountId: String, houseId: String): JoinState = send<AccountId, State>("POST", "houses/$houseId/invites", AccountId(accountId)).state

	suspend fun cancelInvite(userId: String, houseId: String) = call("DELETE", "houses/$houseId/invites/$userId")

	suspend fun waiting(houseId: String): Waiting = get("houses/$houseId/waiting")

	suspend fun approve(userId: String, houseId: String) = call("POST", "houses/$houseId/requests/$userId/approve")

	suspend fun declineRequest(userId: String, houseId: String) = call("DELETE", "houses/$houseId/requests/$userId")

	/** The house's link, or null when it has none (or it expired). */
	suspend fun link(houseId: String): HouseLink? = get<LinkOut>("houses/$houseId/link").link

	/** A new link; the old one stops working. */
	suspend fun newLink(houseId: String): HouseLink = sendEmpty("POST", "houses/$houseId/link")

	suspend fun deleteLink(houseId: String) = call("DELETE", "houses/$houseId/link")

	// Joining: the other side

	suspend fun myInvites(): List<HouseInvite> = get<Invites>("invites").invites

	suspend fun acceptInvite(houseId: String): House = sendEmpty("POST", "invites/$houseId/accept")

	suspend fun declineInvite(houseId: String) = call("DELETE", "invites/$houseId")

	suspend fun previewJoin(code: String): JoinPreview = get("join/$code")

	/** Asks to join the house of a link (or joins at once, when already invited). */
	suspend fun requestJoin(code: String): JoinPreview = sendEmpty("POST", "join/$code")

	suspend fun withdrawRequest(houseId: String) = call("DELETE", "requests/$houseId")

	// Receipts

	@Serializable private data class Url(val url: String)
	@Serializable private data class Drafts(val drafts: List<ReceiptDraft> = emptyList())
	@Serializable private data class Purchases(val purchases: List<Purchase> = emptyList())
	@Serializable private data class PurchaseOut(val purchase: Purchase, val items: List<PurchaseItem> = emptyList())
	@Serializable private data class Products(val products: List<ProductPrices> = emptyList())
	@Serializable private data class Prices(val prices: List<PricePoint> = emptyList())
	@Serializable private data class Confirm(
		@SerialName("market_name") val marketName: String,
		@SerialName("purchased_at") val purchasedAt: String?,
		val lines: List<ReceiptLine>,
	)

	/** Sends a receipt photo (a JPEG of at most 4 MB, about 1600 px) to be read. Takes a few seconds. */
	suspend fun readReceipt(photo: ByteArray, houseId: String): ReceiptDraft =
		Http.json(req("POST", "houses/$houseId/receipts/photo", body = Http.bytes(photo, "image/jpeg")), 90)

	/** Reads the receipt behind an NFC-e QR code (its link). */
	suspend fun readReceipt(nfce: String, houseId: String): ReceiptDraft = send("POST", "houses/$houseId/receipts/nfce", Url(nfce), 90)

	suspend fun receiptDrafts(houseId: String): List<ReceiptDraft> = get<Drafts>("houses/$houseId/receipts").drafts

	/** The photo of a draft still waiting for review. */
	suspend fun receiptPhoto(draftId: String, houseId: String): ByteArray = Http.send(req("GET", "houses/$houseId/receipts/$draftId/photo"))

	/** The address of a draft's photo, for the photo loader. */
	fun receiptPhotoUrl(draftId: String, houseId: String): String = "$base/houses/$houseId/receipts/$draftId/photo"

	suspend fun discardReceipt(draftId: String, houseId: String) = call("DELETE", "houses/$houseId/receipts/$draftId")

	/**
	 * Confirms a reviewed draft: it becomes a purchase, and its lines marked "to stock" go into the
	 * stock and leave the shopping list.
	 */
	suspend fun confirmReceipt(draftId: String, houseId: String, marketName: String, purchasedAt: Instant?, lines: List<ReceiptLine>): Purchase =
		send("POST", "houses/$houseId/receipts/$draftId/confirm", Confirm(marketName, purchasedAt?.let { DateTimeFormatter.ISO_INSTANT.format(it) }, lines))

	suspend fun purchases(houseId: String): List<Purchase> = get<Purchases>("houses/$houseId/purchases").purchases

	suspend fun purchase(id: String, houseId: String): Pair<Purchase, List<PurchaseItem>> =
		get<PurchaseOut>("houses/$houseId/purchases/$id").let { it.purchase to it.items }

	suspend fun products(houseId: String, query: String = ""): List<ProductPrices> = get<Products>("houses/$houseId/prices", mapOf("q" to query)).products

	suspend fun priceHistory(name: String, houseId: String): List<PricePoint> = get<Prices>("houses/$houseId/prices/history", mapOf("name" to name)).prices

	/** What the house spent in [month] ("YYYY-MM"). */
	suspend fun spending(houseId: String, month: YearMonth = YearMonth.now()): Spending = get("houses/$houseId/spending", mapOf("month" to month.toString()))

	/** The shopping list priced from the price base. */
	suspend fun listPrices(houseId: String): ListPrices = get("houses/$houseId/list/prices")

	// Recipes

	@Serializable private data class Recipes(val recipes: List<Recipe> = emptyList())
	@Serializable private data class RecipeSuggestions(val suggestions: List<RecipeSuggestion> = emptyList())
	@Serializable private data class Hint(val hint: String)
	@Serializable private data class Note(val note: String)
	@Serializable private data class Handle(val handle: String)
	@Serializable private data class Admins(val admins: List<RecipeAdmin> = emptyList())
	@Serializable private data class AdminOut(@SerialName("recipe_admin") val recipeAdmin: Boolean? = null)
	@Serializable private class Empty

	suspend fun recipes(query: String = ""): List<Recipe> = get<Recipes>("recipes", mapOf("q" to query.ifEmpty { null })).recipes

	suspend fun recipe(id: String): Recipe = get("recipes/$id")

	/** A new recipe, waiting for the admins' approval. */
	suspend fun createRecipe(fields: RecipeFields): Recipe = send("POST", "recipes", fields)

	/** Changes a recipe of the person's; it goes back to approval. */
	suspend fun updateRecipe(id: String, fields: RecipeFields): Recipe = send("PUT", "recipes/$id", fields)

	suspend fun deleteRecipe(id: String) = call("DELETE", "recipes/$id")

	suspend fun addRecipePhoto(jpeg: ByteArray, id: String): Recipe = Http.json(req("POST", "recipes/$id/photos", body = Http.bytes(jpeg, "image/jpeg")), 60)

	suspend fun deleteRecipePhoto(photoId: String, id: String) = call("DELETE", "recipes/$id/photos/$photoId")

	/** A recipe photo (WebP): the full picture, or the 400 px thumbnail for lists. */
	suspend fun recipePhoto(photoId: String, id: String, thumb: Boolean = false): ByteArray =
		Http.send(req("GET", "recipes/$id/photos/$photoId", mapOf("size" to if (thumb) "thumb" else null)))

	fun recipePhotoUrl(photoId: String, id: String, thumb: Boolean = false): String = "$base/recipes/$id/photos/$photoId" + if (thumb) "?size=thumb" else ""

	/** The recipes that fit the house's stock best first, each with what's in hand and missing. */
	suspend fun recipeSuggestions(houseId: String): List<RecipeSuggestion> = get<RecipeSuggestions>("houses/$houseId/recipes/suggestions").suggestions

	/** Asks the AI for a recipe with what the house has. It is the person's, waiting for approval. */
	suspend fun generateRecipe(houseId: String, hint: String): Recipe = send("POST", "houses/$houseId/recipes/generate", Hint(hint), 90)

	/** Whether the person reviews recipes. */
	suspend fun isRecipeAdmin(): Boolean = get<AdminOut>("me").recipeAdmin ?: false

	/** The admins' queue: recipes waiting for approval, oldest first. */
	suspend fun recipeQueue(): List<Recipe> = get<Recipes>("recipes/review").recipes

	suspend fun approveRecipe(id: String): Recipe = send("POST", "recipes/$id/approve", Empty())

	suspend fun declineRecipe(id: String, note: String): Recipe = send("POST", "recipes/$id/decline", Note(note))

	suspend fun recipeAdmins(): List<RecipeAdmin> = get<Admins>("recipes/admins").admins

	suspend fun addRecipeAdmin(handle: String): Person = send("POST", "recipes/admins", Handle(handle))

	suspend fun removeRecipeAdmin(userId: String) = call("DELETE", "recipes/admins/$userId")

	// Food status

	/** The emoji a friend can react with (the API refuses others). */
	val statusReactions = listOf("😋", "❤️", "🔥", "👏", "😂", "😮")

	@Serializable private data class AudienceOut(
		val mode: StatusAudience.Mode = StatusAudience.Mode.All,
		val people: List<String> = emptyList(),
		val friends: List<StatusFriend> = emptyList(),
	)
	@Serializable private data class Emoji(val emoji: String)
	@Serializable private data class Text(val text: String)

	suspend fun statusFeed(): StatusFeed = get("status")

	/** Shares a photo for 24 hours. [audience] is for this post only; null uses the saved one. */
	suspend fun postStatus(jpeg: ByteArray, caption: String, recipeId: String?, audience: StatusAudience?): StatusPost {
		val body = MultipartBody.Builder().setType(MultipartBody.FORM)
			.addFormDataPart("photo", "photo.jpg", jpeg.toRequestBody("image/jpeg".toMediaType()))
			.apply {
				if (caption.isNotEmpty()) addFormDataPart("caption", caption)
				if (recipeId != null) addFormDataPart("recipe_id", recipeId)
				if (audience != null) addFormDataPart("audience", Http.json.encodeToString(audience))
			}
			.build()
		return Http.json(req("POST", "status", body = body), 60)
	}

	/** The saved audience and the person's friends. */
	suspend fun statusAudience(): Pair<StatusAudience, List<StatusFriend>> =
		get<AudienceOut>("status/audience").let { StatusAudience(it.mode, it.people) to it.friends }

	suspend fun setStatusAudience(audience: StatusAudience) = call("PUT", "status/audience", audience)

	/** A status photo (WebP): the full picture, or the 400 px thumbnail for circles. */
	suspend fun statusPhoto(id: String, thumb: Boolean = false): ByteArray = Http.send(req("GET", "status/$id/photo", mapOf("size" to if (thumb) "thumb" else null)))

	fun statusPhotoUrl(id: String, thumb: Boolean = false): String = "$base/status/$id/photo" + if (thumb) "?size=thumb" else ""

	suspend fun markStatusSeen(id: String) = call("POST", "status/$id/seen", Empty())

	/** Reacts to a friend's post; "" takes the reaction back. */
	suspend fun reactToStatus(id: String, emoji: String) = call("PUT", "status/$id/reaction", Emoji(emoji))

	suspend fun replyToStatus(id: String, text: String) = call("POST", "status/$id/replies", Text(text))

	suspend fun statusActivity(id: String): StatusActivity = get("status/$id/activity")

	suspend fun deleteStatus(id: String) = call("DELETE", "status/$id")
}

/** Login and profiles at the account service (github.com/nelsul/accounts), the same for every nelsul.com app. */
object Accounts {
	val base: String get() = Endpoints.accounts + "/api"

	@Serializable private data class CodeRequest(val email: String, val app: String = "easylife")
	@Serializable private data class Verify(val email: String, val code: String)
	@Serializable private data class Verified(@SerialName("session_token") val sessionToken: String? = null)

	suspend fun requestCode(email: String) {
		Http.send(Http.request(base, "POST", "auth/request-code", body = Http.body(CodeRequest(email.trim()))))
	}

	/** Checks the code and keeps the session. */
	suspend fun verify(email: String, code: String) {
		val out: Verified = Http.json(Http.request(base, "POST", "auth/verify", body = Http.body(Verify(email.trim(), code.trim()))))
		val token = out.sessionToken
		if (token.isNullOrEmpty()) throw ApiError(0, null, t("The sign-in didn't return a session. Update the app."))
		TokenStore.save(token)
	}

	/** Ends the session at the account service and here. */
	suspend fun logout() {
		Api.forgetSession()
		runCatching { Http.send(Http.request(base, "POST", "auth/logout")) }
		TokenStore.clear()
	}

	/** The signed-in person as the account service has them (with their email). */
	suspend fun me(): AccountMe = Http.json(Http.request(base, "GET", "me"))

	/** The person's friends at the account service. */
	suspend fun friends(): List<PublicUser> = Http.json(Http.request(base, "GET", "friends"))

	/**
	 * A new profile photo (a JPEG) at the account service, the same in every nelsul.com app. The service
	 * resizes it.
	 */
	suspend fun setAvatar(jpeg: ByteArray) {
		val body = MultipartBody.Builder().setType(MultipartBody.FORM)
			.addFormDataPart("file", "avatar.jpg", jpeg.toRequestBody("image/jpeg".toMediaType()))
			.build()
		Http.send(Http.request(base, "POST", "me/avatar", body = body), 60)
		Api.forgetSession() // so EasyLife's copy of the profile picks the new photo up
	}

	/** Back to the initial on a coloured circle. */
	suspend fun removeAvatar() {
		Http.send(Http.request(base, "DELETE", "me/avatar"))
		Api.forgetSession()
	}
}

package com.nelsul.easylife.shared

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.House
import com.nelsul.easylife.core.ItemIcon
import com.nelsul.easylife.core.ListItem
import com.nelsul.easylife.core.Location
import com.nelsul.easylife.core.ReceiptDraft
import com.nelsul.easylife.core.Spending
import com.nelsul.easylife.core.StockItem
import com.nelsul.easylife.core.houseEvents
import com.nelsul.easylife.core.messageToShow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * The open house's places, stock and shopping list, kept current (iOS `HouseStore`): it listens to the
 * house's live changes and reloads the part that changed. The [AppModel] makes one per open house
 * (`model.store`); screens get it as a parameter, like iOS's `@ObservedObject var store`. Properties
 * are Compose state; actions are suspend functions that answer whether they worked (errors land in
 * [error]).
 */
class HouseStore(val house: House, private val scope: CoroutineScope) {
	var locations by mutableStateOf<List<Location>>(emptyList())
		private set
	var stock by mutableStateOf<List<StockItem>>(emptyList())
		private set
	var list by mutableStateOf<List<ListItem>>(emptyList())
		private set
	var expiringDays by mutableStateOf(house.expiringDays ?: 3)
		private set
	var loaded by mutableStateOf(false)
		private set

	/** Receipts read but not yet reviewed. */
	var drafts by mutableStateOf<List<ReceiptDraft>>(emptyList())
		private set

	/** This month's spending. */
	var spending by mutableStateOf<Spending?>(null)
		private set
	var error by mutableStateOf<String?>(null)

	private var listening: Job? = null

	/** What changed, for the app's widgets and shopping notification (iOS `WidgetSync`, `LiveShopping`). */
	enum class Change {
		/** Stock, places, receipts or spending were reloaded. */
		Reloaded,

		/** The shopping list was reloaded (with or without the rest). */
		ListReloaded,

		/** The person just put an item in the cart on this phone. */
		PutInCart,

		/** The person is finishing the shopping trip on this phone. */
		FinishingShopping,
	}

	companion object {
		/** Told on the main thread after a store's data changed. Set once by the app (`:app`). */
		var onChange: ((HouseStore, Change) -> Unit)? = null
	}

	val houseId: String get() = house.id
	val lowOrExpiring: List<StockItem> get() = stock.filter { it.low || it.expiring }
	val toBuy: List<ListItem> get() = list.filter { !it.inCart }
	val inCart: List<ListItem> get() = list.filter { it.inCart }

	suspend fun load() {
		reload("all")
		loaded = true
	}

	/** Starts following the house's live changes (while the app is in front). */
	fun listen() {
		if (listening != null) return
		listening = scope.launch { houseEvents(houseId).collect { reload(it) } }
	}

	fun stopListening() {
		listening?.cancel()
		listening = null
	}

	private suspend fun reload(topic: String) {
		try {
			when (topic) {
				"stock" -> loadStock()
				"list" -> list = Api.list(houseId)
				"purchases" -> loadReceipts()
				else -> coroutineScope {
					val l = async { Api.locations(houseId) }
					val s = async { Api.stock(houseId) }
					val b = async { Api.list(houseId) }
					val st = s.await()
					locations = l.await()
					stock = st.items
					expiringDays = st.expiringDays
					list = b.await()
					loadReceipts()
				}
			}
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
		onChange?.invoke(this, if (topic == "list" || topic == "all") Change.ListReloaded else Change.Reloaded)
	}

	private suspend fun loadReceipts() = coroutineScope {
		val d = async { Api.receiptDrafts(houseId) }
		val s = async { Api.spending(houseId) }
		drafts = d.await()
		spending = s.await()
	}

	/** After a receipt is confirmed or discarded: drafts, spending, stock and list all moved. */
	suspend fun receiptsChanged() = reload("all")

	private suspend fun loadStock() = coroutineScope {
		val l = async { Api.locations(houseId) }
		val s = async { Api.stock(houseId) }
		val st = s.await()
		locations = l.await()
		stock = st.items
		expiringDays = st.expiringDays
	}

	/**
	 * Runs a change and reloads what it touched. The live event would too, a moment later; this keeps
	 * the screen right even without it.
	 */
	suspend fun run(topic: String, work: suspend () -> Unit): Boolean {
		error = null
		return try {
			work()
			reload(topic)
			true
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
			false
		}
	}

	// Stock

	suspend fun save(item: StockItem): Boolean = run("stock") {
		if (item.id.isEmpty()) Api.addStock(item, houseId) else Api.updateStock(item, houseId)
	}

	suspend fun setLow(item: StockItem, low: Boolean) = run("stock") { Api.markLow(item.id, low, houseId) }

	suspend fun delete(item: StockItem) = run("stock") { Api.deleteStock(item.id, houseId) }

	suspend fun putOnList(item: StockItem) = run("list") { Api.stockToList(item.id, houseId) }

	suspend fun putOnList(items: List<StockItem>) = run("list") { items.forEach { Api.stockToList(it.id, houseId) } }

	/** Is this stock item already on the list? */
	fun isOnList(item: StockItem): Boolean = list.any { it.stockItemId == item.id }

	// The shopping list

	suspend fun save(item: ListItem): Boolean = run("list") {
		if (item.id.isEmpty()) Api.addToList(item, houseId) else Api.updateListItem(item, houseId)
	}

	/** Ticks an item at once on screen, then tells the API. */
	suspend fun toggleCart(item: ListItem) {
		list = list.map { if (it.id == item.id) it.copy(inCart = !it.inCart) else it }
		if (!item.inCart) onChange?.invoke(this, Change.PutInCart)
		run("list") { Api.setInCart(item.id, !item.inCart, houseId) }
	}

	suspend fun delete(item: ListItem) = run("list") { Api.deleteListItem(item.id, houseId) }

	suspend fun finishShopping(toStock: Boolean): Boolean {
		onChange?.invoke(this, Change.FinishingShopping)
		return run(if (toStock) "all" else "list") { Api.finishShopping(houseId, toStock) }
	}

	// Places and settings

	suspend fun addLocation(name: String): Boolean = run("stock") { Api.addLocation(name, houseId) }

	suspend fun rename(location: Location, name: String) = run("stock") { Api.renameLocation(location.id, houseId, name) }

	suspend fun delete(location: Location) = run("stock") { Api.deleteLocation(location.id, houseId) }

	suspend fun setExpiringDays(days: Int) = run("stock") { Api.setExpiringDays(days, houseId) }

	suspend fun uploadPhoto(jpeg: ByteArray): ItemIcon = Api.uploadPhoto(jpeg, houseId)
}

package com.nelsul.easylife.widgets

import android.content.Context
import com.nelsul.easylife.shared.HouseStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * What the widgets show (iOS `ios/Shared/WidgetData.swift`), written by the app whenever the open house
 * changes: the widgets never call the API or hold the session.
 */
@Serializable
data class WidgetSnapshot(
	val houseName: String,
	/** Still to buy, in the list's order (the first few). */
	val toBuy: List<Item>,
	val toBuyCount: Int,
	val inCartCount: Int,
	/** Expiring or expired, soonest first (the first few). */
	val expiring: List<Item>,
	val expiringCount: Int,
	val spendingTotal: Double? = null,
	val purchases: Int = 0,
	/** When it was written (milliseconds since 1970). */
	val updatedAt: Long = 0,
) {
	@Serializable
	data class Item(
		val name: String,
		/** The item's icon as the API writes it ("icon:milk", "emoji:🍓", "photo:…"). */
		val icon: String,
		/** ItemCategory's raw value ("dairy_eggs"). */
		val category: String,
		/** The expiry date (YYYY-MM-DD), for expiring items. */
		val expiresOn: String? = null,
		val expired: Boolean = false,
	)
}

/**
 * Keeps the widgets' snapshot of the open house current (iOS `WidgetSync` and `SharedStore`): a JSON file
 * in the app's private storage, and the same snapshot in memory for widgets drawn while the app runs.
 */
object WidgetSync {
	private const val FILE = "widget-snapshot.json"
	private val json = Json { ignoreUnknownKeys = true }
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private val writing = Mutex()
	private var state: MutableStateFlow<WidgetSnapshot?>? = null

	/** The snapshot, read from the file the first time. */
	fun snapshot(context: Context): StateFlow<WidgetSnapshot?> = flow(context)

	private fun flow(context: Context): MutableStateFlow<WidgetSnapshot?> = synchronized(this) {
		state ?: MutableStateFlow(read(context)).also { state = it }
	}

	/** After the open house's data changed. */
	fun save(context: Context, store: HouseStore) {
		val toBuy = store.toBuy
		val expiring = store.stock.filter { it.expiring }.sortedBy { it.expiresOn ?: "" }
		val snapshot = WidgetSnapshot(
			houseName = store.house.name,
			toBuy = toBuy.take(8).map { WidgetSnapshot.Item(it.fields.name, it.fields.icon, it.fields.category.raw) },
			toBuyCount = toBuy.size,
			inCartCount = store.inCart.size,
			expiring = expiring.take(6).map {
				WidgetSnapshot.Item(it.fields.name, it.fields.icon, it.fields.category.raw, it.expiresOn, it.expired)
			},
			expiringCount = expiring.size,
			spendingTotal = store.spending?.total,
			purchases = store.spending?.purchases ?: 0,
			updatedAt = System.currentTimeMillis(),
		)
		write(context.applicationContext, snapshot)
	}

	/** On sign-out the widgets show nothing of the house. */
	fun clear(context: Context) = write(context.applicationContext, null)

	/** Draws the widgets again (the language changed, or a new day began). */
	fun refresh(context: Context) {
		val app = context.applicationContext
		scope.launch { EasyLifeWidgets.updateAll(app) }
	}

	private fun write(context: Context, snapshot: WidgetSnapshot?) {
		val flow = flow(context)
		// The house reloads often; the widgets are drawn again only when what they show changed.
		if (flow.value?.copy(updatedAt = 0) == snapshot?.copy(updatedAt = 0)) return
		flow.value = snapshot
		scope.launch {
			writing.withLock {
				val file = File(context.filesDir, FILE)
				runCatching {
					if (snapshot == null) {
						file.delete()
					} else {
						val tmp = File(context.filesDir, "$FILE.tmp")
						tmp.writeText(json.encodeToString(WidgetSnapshot.serializer(), snapshot))
						tmp.renameTo(file)
					}
				}
			}
			EasyLifeWidgets.updateAll(context)
		}
	}

	private fun read(context: Context): WidgetSnapshot? = runCatching {
		val file = File(context.filesDir, FILE)
		if (file.exists()) json.decodeFromString(WidgetSnapshot.serializer(), file.readText()) else null
	}.getOrNull()
}

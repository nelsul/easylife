package com.nelsul.easylife.feature.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.ItemCategory
import com.nelsul.easylife.core.ListItem
import com.nelsul.easylife.core.ListPrices
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.EmptyState
import com.nelsul.easylife.shared.ErrorText
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.ItemIconView
import com.nelsul.easylife.shared.LargeTitle
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PrimaryButton
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.shared.TabBarClearance
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** The house's shopping list, by aisle, shared live: what one person ticks, the others see (iOS `ShoppingListView`). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingListView(store: HouseStore) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	// Kept as a state object so the open "Where to buy" screen follows new prices, like iOS's sheet.
	val prices = remember { mutableStateOf<ListPrices?>(null) }
	var finishing by remember { mutableStateOf(false) }
	var refreshing by remember { mutableStateOf(false) }

	// What the prices depend on: the items and their amounts.
	val priceKey = store.list.map { "${it.id}|${it.fields.name}|${it.fields.quantity ?: 0}|${it.fields.unit?.raw ?: ""}" }
	LaunchedEffect(priceKey) {
		if (store.list.isEmpty()) {
			prices.value = null
			return@LaunchedEffect
		}
		delay(400)
		try {
			prices.value = Api.listPrices(store.houseId)
		} catch (e: Exception) {
			if (e is CancellationException) throw e
		}
	}

	// The items still to buy, grouped by category in the order of the aisles.
	val groups = ItemCategory.entries.mapNotNull { c ->
		val here = store.toBuy.filter { it.fields.category == c }
		if (here.isEmpty()) null else c to here
	}
	val inCart = store.inCart
	val adding = { nav.open(Route.ListItemEditor(null)) }
	val receipt = { nav.open(Route.ReceiptScanner) }

	Column(Modifier.fillMaxSize().background(Theme.bg).statusBarsPadding()) {
		// The navigation bar: "+" on the right; the large title scrolls with the list.
		Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp)) {
			val label = t("Add item")
			Box(
				Modifier
					.align(Alignment.CenterEnd)
					.size(44.dp)
					.pressable(pressedAlpha = 0.6f, onClick = adding)
					.semantics { contentDescription = label },
				contentAlignment = Alignment.Center,
			) {
				// iOS's toolbar button: the icon on a round glass button.
				Box(Modifier.size(36.dp).background(Theme.card, CircleShape), contentAlignment = Alignment.Center) {
					Icon(AppIcons.plus, contentDescription = null, tint = Theme.accent, modifier = Modifier.size(20.dp))
				}
			}
		}
		PullToRefreshBox(
			isRefreshing = refreshing,
			onRefresh = {
				scope.launch {
					refreshing = true
					store.load()
					refreshing = false
				}
			},
			modifier = Modifier.fillMaxSize(),
		) {
			LazyColumn(Modifier.fillMaxSize()) {
				item("title") { LargeTitle(t("Shopping list"), Modifier.padding(horizontal = ListMargin)) }
				item("receipt") {
					Row(
						Modifier.padding(top = 15.dp, bottom = 4.dp).padding(horizontal = ListMargin),
						horizontalArrangement = Arrangement.spacedBy(12.dp),
					) {
						ReceiptButton(t("Receipt photo"), AppIcons.camera, Theme.mint, Theme.mintInk, receipt, Modifier.weight(1f))
						ReceiptButton(t("NFC-e QR code"), AppIcons.qr, Theme.sky, Theme.skyInk, receipt, Modifier.weight(1f))
					}
				}
				val current = prices.value
				if (current != null && current.covered > 0) {
					item("prices") {
						ListPricesCard(current, Modifier.padding(top = 41.dp, bottom = 4.dp).padding(horizontal = ListMargin)) {
							nav.present { prices.value?.let { ListPricesView(it, names(store.list)) } }
						}
					}
				}
				if (store.loaded && store.list.isEmpty()) {
					item("empty") {
						Box(Modifier.padding(top = 37.dp).padding(horizontal = ListMargin)) {
							EmptyState(t("The list is empty"), t("Add what you need, or send items running low from the stock."), adding)
						}
					}
				}
				groups.forEach { (category, items) ->
					section(category.raw, category.title) {
						items.forEachIndexed { i, item ->
							if (i > 0) RowDivider(start = RowTextStart, end = 16.dp)
							ItemRow(store, item, prices)
						}
					}
				}
				if (inCart.isNotEmpty()) {
					section("cart", t("In the cart")) {
						inCart.forEachIndexed { i, item ->
							if (i > 0) RowDivider(start = RowTextStart, end = 16.dp)
							ItemRow(store, item, prices)
						}
					}
					item("finish") {
						PrimaryButton(t("Finish shopping"), { finishing = true }, Modifier.padding(vertical = 8.dp).padding(horizontal = ListMargin))
					}
				}
				store.error?.let { error ->
					item("error") { ErrorText(error, Modifier.padding(top = 24.dp).padding(horizontal = ListMargin + 16.dp)) }
				}
				item("clearance") { TabBarClearance() }
			}
		}
	}

	if (finishing) {
		FinishDialog(
			count = inCart.size,
			choose = { toStock -> scope.launch { store.finishShopping(toStock) } },
			dismiss = { finishing = false },
		)
	}
}

/** Where a row's text starts (after the tick, the icon and their spacing): the hairlines start there too. */
private val RowTextStart = (6 + 44 + 10 + 40 + 12).dp

/** The list item id → name, for the prices screen (the first wins, like iOS's `uniquingKeysWith`). */
private fun names(list: List<ListItem>): Map<String, String> = buildMap { list.forEach { if (it.id !in this) put(it.id, it.fields.name) } }

/** A titled section of rows in a card, spaced from the one above like iOS's inset grouped sections. */
private fun LazyListScope.section(key: String, title: String, rows: @Composable () -> Unit) {
	item("section-$key") {
		Column(Modifier.padding(top = 30.dp)) {
			SectionTitle(title)
			Spacer(Modifier.height(10.dp))
			SectionCard { rows() }
		}
	}
}

/** "Receipt photo" and "NFC-e QR code": both open the receipt reader. */
@Composable
private fun ReceiptButton(title: String, icon: ImageVector, background: Color, ink: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
	val shape = RoundedCornerShape(22.dp)
	Column(
		modifier
			.heightIn(min = 84.dp)
			.clip(shape)
			.background(background, shape)
			.pressable(onClick = onClick)
			.padding(14.dp),
		verticalArrangement = Arrangement.SpaceBetween,
	) {
		Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(26.dp))
		Spacer(Modifier.height(8.dp))
		Text(title, style = Type.display(16), color = ink)
	}
}

/** "≈ R$ 9,78 at Bairro"; by the kilo or litre when the list doesn't say how much. */
private fun priceHint(priced: ListPrices.Item, best: ListPrices.Price, item: ListItem): String {
	var amount = Formats.money(priced.cost)
	if (item.fields.quantity == null && (best.unit == "kg" || best.unit == "l")) {
		amount = t(if (best.unit == "kg") "%@ / kg" else "%@ / l", Formats.money(best.price))
	}
	return t("≈ %@ at %@", amount, best.market.name)
}

/** One item: the tick (in or out of the cart), then its icon, name, price hint and amount, which open the editor. */
@Composable
private fun ItemRow(store: HouseStore, item: ListItem, prices: MutableState<ListPrices?>) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	SwipeToDelete(delete = { store.delete(item) }) {
		Row(
			Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 6.dp, end = 16.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			val tickLabel = t(if (item.inCart) "Take out of the cart" else "Put in the cart")
			Box(
				Modifier
					.size(44.dp)
					.pressable(pressedAlpha = 0.6f) { scope.launch { store.toggleCart(item) } }
					.semantics { contentDescription = tickLabel },
				contentAlignment = Alignment.Center,
			) {
				if (item.inCart) {
					Icon(ListIcons.circleFill, contentDescription = null, tint = Theme.accent, modifier = Modifier.size(24.dp))
					Icon(ListIcons.tick, contentDescription = null, tint = Theme.card, modifier = Modifier.size(24.dp))
				} else {
					Icon(ListIcons.circle, contentDescription = null, tint = Theme.muted.copy(alpha = 0.6f), modifier = Modifier.size(24.dp))
				}
			}
			Spacer(Modifier.width(10.dp))
			Row(
				Modifier.weight(1f).heightIn(min = 52.dp).pressable(pressedAlpha = 0.6f) { nav.open(Route.ListItemEditor(item)) },
				verticalAlignment = Alignment.CenterVertically,
			) {
				ItemIconView(item.fields.itemIcon, item.fields.category, store.houseId, 40.dp)
				Spacer(Modifier.width(12.dp))
				Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
					Text(
						item.fields.name,
						style = Type.text(16, FontWeight.Medium).copy(textDecoration = if (item.inCart) TextDecoration.LineThrough else null),
						color = if (item.inCart) Theme.muted else Theme.text,
					)
					val priced = prices.value?.item(item.id)
					val best = priced?.markets?.firstOrNull()
					val by = item.addedBy
					if (priced != null && best != null && !item.inCart) {
						Text(
							priceHint(priced, best, item),
							style = Type.text(12, FontWeight.Medium),
							color = Theme.accent,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					} else if (by != null) {
						Text(t("Added by %@", by.firstName), style = Type.text(12), color = Theme.muted)
					}
				}
				Formats.amount(item.fields.quantity, item.fields.unit)?.let {
					Spacer(Modifier.width(8.dp))
					Text(it, style = Type.text(14), color = Theme.muted)
				}
			}
		}
	}
}

/** "Put the 3 items in the stock?": into the stock, only off the list, or not yet (iOS's confirmation dialog). */
@Composable
private fun FinishDialog(count: Int, choose: (Boolean) -> Unit, dismiss: () -> Unit) {
	AlertDialog(
		onDismissRequest = dismiss,
		containerColor = Theme.card,
		title = { Text(t("Put the %lld items in the stock?", count), style = Type.display(19), color = Theme.text) },
		confirmButton = {
			Column(horizontalAlignment = Alignment.End) {
				TextButton(onClick = { dismiss(); choose(true) }) {
					Text(t("Yes, put them in the stock"), style = Type.text(16, FontWeight.SemiBold), color = Theme.accent)
				}
				TextButton(onClick = { dismiss(); choose(false) }) {
					Text(t("No, just take them off the list"), style = Type.text(16, FontWeight.Medium), color = Theme.accent)
				}
				TextButton(onClick = dismiss) {
					Text(t("Cancel"), style = Type.text(16, FontWeight.Medium), color = Theme.accent)
				}
			}
		},
	)
}

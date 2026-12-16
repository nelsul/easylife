package com.nelsul.easylife.feature.receipts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.ItemIcon
import com.nelsul.easylife.core.PricePoint
import com.nelsul.easylife.core.ProductPrices
import com.nelsul.easylife.core.Purchase
import com.nelsul.easylife.core.PurchaseItem
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.ItemIconView
import com.nelsul.easylife.shared.LargeTitle
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.Presentation
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException

/**
 * What the house spent and what things cost: the month's total, the purchases, and each product's
 * latest price at every market, with its history (iOS `PricesView`). Shown as `Route.Prices`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PricesView(store: HouseStore) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	var tab by remember { mutableStateOf(0) }
	var purchases by remember { mutableStateOf<List<Purchase>>(emptyList()) }
	var products by remember { mutableStateOf<List<ProductPrices>>(emptyList()) }
	var query by remember { mutableStateOf("") }
	var error by remember { mutableStateOf<String?>(null) }
	var refreshing by remember { mutableStateOf(false) }
	val list = rememberLazyListState()
	val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }

	suspend fun loadProducts() {
		try {
			products = Api.products(store.houseId, query)
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
	}

	suspend fun loadPurchases() {
		try {
			purchases = Api.purchases(store.houseId)
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
	}

	LaunchedEffect(query) {
		// While typing, wait for a pause before asking.
		if (query.isNotEmpty()) delay(250)
		loadProducts()
	}
	LaunchedEffect(Unit) { loadPurchases() }

	SheetScaffold(
		if (scrolled) t("Prices and spending") else "",
		leading = null,
		trailing = BarButton(t("Done"), bold = true) { nav.back() },
	) {
		PullToRefreshBox(
			isRefreshing = refreshing,
			onRefresh = {
				refreshing = true
				scope.launch {
					loadPurchases()
					loadProducts()
					store.receiptsChanged()
					refreshing = false
				}
			},
			modifier = Modifier.fillMaxWidth().weight(1f),
		) {
			LazyColumn(
				Modifier.fillMaxSize(),
				state = list,
				contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
			) {
				item(key = "title") {
					LargeTitle(t("Prices and spending"), Modifier.padding(start = 4.dp, bottom = 10.dp))
				}
				item(key = "search") {
					SearchField(query, { query = it }, t("Search a product"))
				}
				item(key = "spending") {
					Column(
						Modifier
							.padding(top = 20.dp)
							.fillMaxWidth()
							.background(Theme.mint, RoundedCornerShape(20.dp))
							.padding(horizontal = 16.dp, vertical = 16.dp),
						verticalArrangement = Arrangement.spacedBy(4.dp),
					) {
						Text(t("Spent in %@", Formats.monthName(LocalDate.now())), style = Type.text(14, FontWeight.SemiBold), color = Theme.mintInk)
						Text(Formats.money(store.spending?.total ?: 0.0), style = Type.display(34), color = Theme.text)
						store.spending?.let { s ->
							Text(t("%lld purchases at %lld markets", s.purchases, s.markets), style = Type.text(13), color = Theme.mintInk)
						}
					}
				}
				item(key = "tabs") {
					Segmented(listOf(t("Prices"), t("Purchases")), tab, { tab = it }, Modifier.padding(top = 20.dp, bottom = 12.dp))
				}
				if (tab == 0) {
					if (products.isEmpty()) {
						item(key = "empty") {
							Text(t("Prices show up here once you add receipts."), style = Type.text(15), color = Theme.muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
						}
					}
					rows(products, { "p-" + it.id }, divider = 68.dp) { p ->
						Link({ nav.present(Presentation.Push) { PriceHistoryView(store, p) } }) { ProductRow(p, store.houseId) }
					}
				} else {
					rows(purchases, { "b-" + it.id }) { p ->
						Link({ nav.present(Presentation.Push) { PurchaseDetail(store, p) } }) { PurchaseRow(p) }
					}
				}
				error?.let { msg ->
					item(key = "error") {
						Text(msg, style = Type.text(14, FontWeight.Medium), color = Theme.warn, modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp))
					}
				}
			}
		}
	}
}

/** Rows drawn one by one as one card (an iOS List section). */
private fun <T> LazyListScope.rows(items: List<T>, key: (T) -> String, divider: Dp = 16.dp, row: @Composable (T) -> Unit) {
	itemsIndexed(items, key = { _, it -> key(it) }) { i, it ->
		GroupRow(first = i == 0, last = i == items.lastIndex, divider = divider) { row(it) }
	}
}

/** A row that opens another screen, with the chevron iOS draws on a `NavigationLink`. */
@Composable
private fun Link(onClick: () -> Unit, content: @Composable () -> Unit) {
	Row(
		Modifier.fillMaxWidth().pressable(pressedAlpha = 0.6f, onClick = onClick).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Box(Modifier.weight(1f)) { content() }
		Spacer(Modifier.width(8.dp))
		Icon(AppIcons.chevron, null, tint = Theme.muted.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
	}
}

/** The search field under the title (iOS `.searchable`). */
@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String) {
	val text = Theme.text
	val muted = Theme.muted
	BasicTextField(
		value = value,
		onValueChange = onChange,
		singleLine = true,
		textStyle = Type.text(17).copy(color = text),
		cursorBrush = SolidColor(Theme.accent),
		keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
		modifier = Modifier.fillMaxWidth(),
		decorationBox = { inner ->
			Row(
				Modifier.fillMaxWidth().heightIn(min = 44.dp).background(Theme.field, RoundedCornerShape(22.dp)).padding(horizontal = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Icon(AppIcons.search, null, tint = muted, modifier = Modifier.size(18.dp))
				Spacer(Modifier.width(8.dp))
				Box(Modifier.weight(1f)) {
					if (value.isEmpty()) Text(placeholder, style = Type.text(17), color = muted, maxLines = 1)
					inner()
				}
				if (value.isNotEmpty()) {
					Box(Modifier.size(36.dp).pressable(pressedAlpha = 0.6f) { onChange("") }, contentAlignment = Alignment.Center) {
						Icon(AppIcons.close, null, tint = muted, modifier = Modifier.size(16.dp))
					}
				}
			}
		},
	)
}

/** A product, with where it was cheapest last time. */
@Composable
private fun ProductRow(product: ProductPrices, houseId: String) {
	Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
		ItemIconView(ItemIcon.parse(product.icon), product.category, houseId, 40.dp)
		Spacer(Modifier.width(12.dp))
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(product.name, style = Type.text(16, FontWeight.Medium), color = Theme.text)
			product.markets.firstOrNull()?.let { best ->
				Text("${Formats.unitPrice(best)} · ${best.market.name}", style = Type.text(13), color = Theme.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
			}
		}
		if (product.markets.size > 1) {
			Spacer(Modifier.width(8.dp))
			Text(
				t("%lld markets", product.markets.size),
				style = Type.text(12, FontWeight.SemiBold),
				color = Theme.skyInk,
				modifier = Modifier.background(Theme.sky, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
			)
		}
	}
}

@Composable
private fun PurchaseRow(purchase: Purchase) {
	Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(purchase.market.name, style = Type.text(16, FontWeight.Medium), color = Theme.text)
			Text(t("%@ · %lld items", Formats.abbreviatedDateTime(purchase.purchasedAt), purchase.itemCount), style = Type.text(13), color = Theme.muted)
		}
		Spacer(Modifier.width(8.dp))
		Text(Formats.money(purchase.total), style = Type.text(16, FontWeight.SemiBold), color = Theme.text)
	}
}

/** A pushed screen's list: the large title first, then [content]; the bar shows the title once it scrolls away. */
@Composable
private fun PushedList(title: String, content: LazyListScope.() -> Unit) {
	val list = rememberLazyListState()
	val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
	PushScaffold(title, showTitle = scrolled) {
		LazyColumn(
			Modifier.fillMaxSize(),
			state = list,
			contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(24.dp),
		) {
			item(key = "title") { LargeTitle(title, Modifier.padding(start = 4.dp)) }
			content()
		}
	}
}

/** What a product cost over time, at each market. */
@Composable
private fun PriceHistoryView(store: HouseStore, product: ProductPrices) {
	var points by remember { mutableStateOf<List<PricePoint>>(emptyList()) }
	LaunchedEffect(product.name) {
		points = try {
			Api.priceHistory(product.name, store.houseId)
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			emptyList()
		}
	}
	PushedList(product.name) {
		if (points.size > 1) {
			item(key = "chart") {
				ListSection { PriceChart(points.filter { it.unitPrice != null }, Modifier.padding(16.dp)) }
			}
		}
		item(key = "latest") {
			ListSection(header = t("Latest at each market"), largeHeader = true) {
				product.markets.forEachIndexed { i, p ->
					if (i > 0) RowDivider()
					FormRow(minHeight = 52.dp) {
						Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
							Text(p.market.name, style = Type.text(15, FontWeight.Medium), color = Theme.text)
							Text(Formats.abbreviatedDate(p.purchasedAt), style = Type.text(12), color = Theme.muted)
						}
						Text(Formats.unitPrice(p), style = Type.text(15, FontWeight.SemiBold), color = Theme.text)
					}
				}
			}
		}
		item(key = "every") {
			ListSection(header = t("Every purchase"), largeHeader = true) {
				points.forEachIndexed { i, p ->
					if (i > 0) RowDivider()
					FormRow(minHeight = 52.dp) {
						Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
							Text(p.market.name, style = Type.text(15), color = Theme.text)
							Text(Formats.abbreviatedDate(p.purchasedAt), style = Type.text(12), color = Theme.muted)
						}
						Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
							Text(Formats.unitPrice(p), style = Type.text(15, FontWeight.Medium), color = Theme.text)
							Formats.amount(p.quantity, p.unit)?.let { Text(it, style = Type.text(12), color = Theme.muted) }
						}
					}
				}
			}
		}
	}
}

/** One purchase, line by line. */
@Composable
private fun PurchaseDetail(store: HouseStore, purchase: Purchase) {
	var items by remember { mutableStateOf<List<PurchaseItem>>(emptyList()) }
	LaunchedEffect(purchase.id) {
		items = try {
			Api.purchase(purchase.id, store.houseId).second
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			emptyList()
		}
	}
	PushedList(purchase.market.name) {
		item(key = "about") {
			ListSection {
				LabeledRow(t("Date"), Formats.longDateTime(purchase.purchasedAt))
				RowDivider()
				LabeledRow(t("Total"), Formats.money(purchase.total))
				RowDivider()
				LabeledRow(t("Added by"), purchase.createdBy.name)
			}
		}
		if (items.isNotEmpty()) {
			item(key = "items") {
				ListSection {
					items.forEachIndexed { i, it ->
						if (i > 0) RowDivider(64.dp)
						FormRow(minHeight = 52.dp) {
							ItemIconView(it.fields.itemIcon, it.fields.category, store.houseId, 36.dp)
							Spacer(Modifier.width(12.dp))
							Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
								Text(it.fields.name, style = Type.text(15, FontWeight.Medium), color = Theme.text)
								val detail = listOfNotNull(it.rawName, Formats.amount(it.fields.quantity, it.fields.unit)).filter { s -> s.isNotEmpty() }.joinToString(" · ")
								Text(detail, style = Type.text(12), color = Theme.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
							}
							Spacer(Modifier.width(8.dp))
							Text(Formats.money(it.totalPrice), style = Type.text(15), color = Theme.text)
						}
					}
				}
			}
		}
	}
}

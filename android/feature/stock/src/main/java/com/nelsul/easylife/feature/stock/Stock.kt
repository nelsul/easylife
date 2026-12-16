package com.nelsul.easylife.feature.stock

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nelsul.easylife.core.ItemCategory
import com.nelsul.easylife.core.ItemIcon
import com.nelsul.easylife.core.ListItem
import com.nelsul.easylife.core.StockItem
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.ComingSoon
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.SheetScaffold

// PLACEHOLDERS with their final signatures, until `:feature:stock` is ported from ios/EasyLife/Features/Stock.

/** The stock tab: items by place and category, running low and expiring (iOS `StockView`). */
@Composable
fun StockView(store: HouseStore) {
	Box(Modifier.fillMaxSize()) { ComingSoon(t("Stock")) }
}

/** Adding or changing a stock item (null: a new one). Shown as `Route.StockItemEditor`. iOS `ItemEditor(store:stock:)`. */
@Composable
fun ItemEditor(store: HouseStore, stock: StockItem?) {
	SheetScaffold(if (stock == null) t("New item") else t("Edit item")) { ComingSoon(t("Stock")) }
}

/** Adding or changing a shopping list item (null: a new one). Shown as `Route.ListItemEditor`. iOS `ItemEditor(store:list:)`. */
@Composable
fun ItemEditor(store: HouseStore, list: ListItem?) {
	SheetScaffold(if (list == null) t("New item") else t("Edit item")) { ComingSoon(t("Shopping list")) }
}

/**
 * Choosing an item's picture: a food icon, an emoji or a photo (iOS `IconPicker`). Shown as
 * `Route.IconPicker`; [onChosen] gets the icon and category, then the picker goes back.
 */
@Composable
fun IconPicker(store: HouseStore, icon: ItemIcon, category: ItemCategory, onChosen: (ItemIcon, ItemCategory) -> Unit) {
	SheetScaffold(t("Icon")) { ComingSoon(t("Icon")) }
}

/** Adding to the stock from a photo read by AI (iOS `StockPhotoView`). Opened from the stock tab. */
@Composable
fun StockPhotoView(store: HouseStore) {
	SheetScaffold(t("From a photo")) { ComingSoon(t("From a photo")) }
}

/** The house's places and its warning before expiry (iOS `PlacesView`). Opened from the stock tab. */
@Composable
fun PlacesView(store: HouseStore) {
	SheetScaffold(t("Places")) { ComingSoon(t("Places")) }
}

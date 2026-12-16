package com.nelsul.easylife.feature.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nelsul.easylife.core.ListPrices
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.ComingSoon
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.SheetScaffold

// PLACEHOLDERS with their final signatures, until `:feature:list` is ported from ios/EasyLife/Features/List.

/** The shopping list tab, live between the house's people (iOS `ShoppingListView`). */
@Composable
fun ShoppingListView(store: HouseStore) {
	Box(Modifier.fillMaxSize()) { ComingSoon(t("Shopping list")) }
}

/** The list priced from the price base, by market (iOS `ListPricesView`). [names]: list item id → name. */
@Composable
fun ListPricesView(prices: ListPrices, names: Map<String, String>) {
	SheetScaffold(t("Prices")) { ComingSoon(t("Prices")) }
}

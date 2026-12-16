package com.nelsul.easylife

import androidx.compose.runtime.Composable
import com.nelsul.easylife.feature.houses.JoinView
import com.nelsul.easylife.feature.houses.NewHouseView
import com.nelsul.easylife.feature.houses.PeopleView
import com.nelsul.easylife.feature.receipts.PricesView
import com.nelsul.easylife.feature.receipts.ReceiptReview
import com.nelsul.easylife.feature.receipts.ReceiptScanner
import com.nelsul.easylife.feature.recipes.RecipeDetailView
import com.nelsul.easylife.feature.settings.SettingsView
import com.nelsul.easylife.feature.stock.IconPicker
import com.nelsul.easylife.feature.stock.ItemEditor
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.NoHouse
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.shared.SheetScaffold

/** Each [Route] as its feature's screen. The ones about the stock need the open house. */
@Composable
fun RouteScreen(route: Route) {
	val model = LocalAppModel.current
	val nav = LocalNavigator.current
	val store = model.store
	when (route) {
		Route.NewHouse -> NewHouseView()
		is Route.Join -> JoinView(route.code)
		is Route.People -> PeopleView(route.house)
		Route.Settings -> SettingsView()
		is Route.RecipeDetail -> RecipeDetailView(route.recipeId, missing = null, store = null, isAdmin = false, changed = {})
		is Route.Custom -> route.content()
		else -> if (store == null) {
			SheetScaffold("") { NoHouse() }
		} else {
			when (route) {
				Route.ReceiptScanner -> ReceiptScanner(store)
				is Route.ReceiptReview -> ReceiptReview(store, route.draft) { nav.back() }
				Route.Prices -> PricesView(store)
				is Route.StockItemEditor -> ItemEditor(store, stock = route.item)
				is Route.ListItemEditor -> ItemEditor(store, list = route.item)
				is Route.IconPicker -> IconPicker(store, route.icon, route.category, route.onChosen)
			}
		}
	}
}

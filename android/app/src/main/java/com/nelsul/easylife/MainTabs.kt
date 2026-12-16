package com.nelsul.easylife

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.t
import com.nelsul.easylife.feature.home.HomeView
import com.nelsul.easylife.feature.list.ShoppingListView
import com.nelsul.easylife.feature.recipes.RecipesView
import com.nelsul.easylife.feature.stock.StockView
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.NavigatorState
import com.nelsul.easylife.shared.NoHouse
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.Tab
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.pressable

/** The app's tabs, under a floating bar with the receipt reader in the middle (iOS `MainTabs`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainTabs(navigator: NavigatorState) {
	val model = LocalAppModel.current
	val store = model.store
	// Each tab keeps its scroll and state while another is shown.
	val saved = rememberSaveableStateHolder()
	Box(Modifier.fillMaxSize()) {
		// Edge to edge, the keyboard doesn't resize the window: the tab shrinks above it instead, so
		// the field being typed in scrolls into view (the AI's hint at the bottom of Recipes).
		Box(Modifier.fillMaxSize().imePadding()) {
			saved.SaveableStateProvider(navigator.tab.name) {
				when (navigator.tab) {
					Tab.Home -> HomeView()
					Tab.List -> if (store != null) ShoppingListView(store) else NoHouse()
					Tab.Stock -> if (store != null) StockView(store) else NoHouse()
					Tab.Recipes -> RecipesView(store)
				}
			}
		}
		// While typing, the bar steps aside instead of riding the keyboard over the field.
		if (!WindowInsets.isImeVisible) {
			TabBar(
				tab = navigator.tab,
				select = navigator::select,
				scan = { if (store != null) navigator.open(Route.ReceiptScanner) else navigator.present { SheetScaffold("") { NoHouse() } } },
				modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 8.dp),
			)
		}
	}
	// Android's back on another tab returns to Home first (the start of the app), then leaves it.
	BackHandler(enabled = navigator.tab != Tab.Home && !navigator.presenting) { navigator.select(Tab.Home) }
	// A link (or a push) asks for a tab.
	LaunchedEffect(model.tabRequest) {
		model.tabRequest?.let {
			navigator.select(it)
			model.tabRequest = null
		}
	}
}

@Composable
private fun TabBar(tab: Tab, select: (Tab) -> Unit, scan: () -> Unit, modifier: Modifier = Modifier) {
	Row(
		modifier
			.fillMaxWidth()
			.height(68.dp)
			.shadow(14.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.10f))
			.background(Theme.card, CircleShape)
			.padding(horizontal = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		TabItem(Tab.Home, tab, AppIcons.house, t("Home"), select)
		Spacer(Modifier.weight(1f))
		TabItem(Tab.List, tab, AppIcons.checklist, t("Shopping list"), select)
		Spacer(Modifier.weight(1f))
		val label = t("Read a receipt")
		Box(
			Modifier
				.size(56.dp)
				.clip(CircleShape)
				.background(Theme.accent, CircleShape)
				.pressable(onClick = scan)
				.semantics { contentDescription = label },
			contentAlignment = Alignment.Center,
		) {
			Icon(AppIcons.receiptReader, contentDescription = null, tint = Theme.onAccent, modifier = Modifier.size(28.dp))
		}
		Spacer(Modifier.weight(1f))
		TabItem(Tab.Stock, tab, AppIcons.box, t("Stock"), select)
		Spacer(Modifier.weight(1f))
		TabItem(Tab.Recipes, tab, AppIcons.forkKnife, t("Recipes"), select)
	}
}

@Composable
private fun TabItem(value: Tab, current: Tab, icon: ImageVector, label: String, select: (Tab) -> Unit) {
	val isSelected = value == current
	Box(
		Modifier
			.size(width = 54.dp, height = 50.dp)
			.clip(CircleShape)
			.background(if (isSelected) Theme.mint else Color.Transparent, CircleShape)
			.pressable { select(value) }
			.semantics {
				contentDescription = label
				selected = isSelected
			},
		contentAlignment = Alignment.Center,
	) {
		Icon(icon, contentDescription = null, tint = if (isSelected) Theme.mintInk else Theme.muted, modifier = Modifier.size(24.dp))
	}
}

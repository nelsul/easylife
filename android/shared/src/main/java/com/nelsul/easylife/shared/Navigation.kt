package com.nelsul.easylife.shared

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.nelsul.easylife.core.House
import com.nelsul.easylife.core.ItemCategory
import com.nelsul.easylife.core.ItemIcon
import com.nelsul.easylife.core.ListItem
import com.nelsul.easylife.core.ReceiptDraft
import com.nelsul.easylife.core.StockItem
import java.util.concurrent.atomic.AtomicLong

/** The app's tabs (iOS `Tab`). The receipt reader in the middle of the bar is a button, not a tab. */
enum class Tab { Home, List, Stock, Recipes }

/** How a screen comes in: from the bottom (an iOS sheet) or from the side (an iOS navigation push). */
enum class Presentation { Sheet, Push }

/**
 * The screens one feature opens in another, with what they need. `:app` draws each one (it knows
 * every feature); a feature only names it: `nav.open(Route.Prices)`. A feature's own inner screens
 * don't need a route: it shows them with [AppNavigator.present].
 */
sealed interface Route {
	val presentation: Presentation get() = Presentation.Sheet

	/** The receipt reader: photo or NFC-e QR code (the tab bar's middle button, the list). `:feature:receipts`. */
	data object ReceiptScanner : Route

	/** Reviewing a read receipt before confirming it (home's "Receipt waiting for review"). `:feature:receipts`. */
	data class ReceiptReview(val draft: ReceiptDraft) : Route

	/** Spending, prices by market and each product's history (home's spending tile). `:feature:receipts`. */
	data object Prices : Route

	/** A new item in the stock, or changing one (null: new). `:feature:stock`. */
	data class StockItemEditor(val item: StockItem?) : Route

	/** A new item on the shopping list, or changing one (null: new). `:feature:stock` (the same editor). */
	data class ListItemEditor(val item: ListItem?) : Route

	/**
	 * Choosing an item's picture: a food icon, an emoji or a photo (the item editor, a receipt line's
	 * editor). [onChosen] gets the icon and the category (a food icon sets its category). `:feature:stock`.
	 */
	data class IconPicker(val icon: ItemIcon, val category: ItemCategory, val onChosen: (ItemIcon, ItemCategory) -> Unit) : Route

	/** A recipe, on its own (from a status that links it). `:feature:recipes`. */
	data class RecipeDetail(val recipeId: String) : Route

	/** Creating a house. `:feature:houses`. */
	data object NewHouse : Route

	/** A house's link was opened: its preview and "Ask to join". `:feature:houses`. */
	data class Join(val code: String) : Route

	/** A house's people, invites, link and requests (home's house card, a push about a request). `:feature:houses`. */
	data class People(val house: House) : Route

	/** The profile photo, the language, signing out (home's avatar). `:feature:settings`. */
	data object Settings : Route

	/** A feature's own screen, shown with [AppNavigator.present]. */
	class Custom(override val presentation: Presentation, val content: @Composable () -> Unit) : Route
}

/**
 * Moving around the app, from any screen: `val nav = LocalNavigator.current`.
 *
 * - [select] switches tabs (home's "See stock" → `nav.select(Tab.Stock)`).
 * - [open] shows a [Route] over everything, full screen (iOS `.sheet`): `nav.open(Route.Settings)`.
 * - [present] shows a feature's own screen the same way: `nav.present { PlacesView(store) }`, or
 *   `nav.present(Presentation.Push) { PriceHistoryView(store, product) }` for a pushed one.
 * - [back] closes the top screen (iOS `dismiss()`); the system back gesture does the same.
 */
interface AppNavigator {
	val tab: Tab

	fun select(tab: Tab)

	fun open(route: Route)

	fun present(presentation: Presentation = Presentation.Sheet, content: @Composable () -> Unit) = open(Route.Custom(presentation, content))

	fun back()

	/** Closes every presented screen (back to the tabs). */
	fun closeAll()
}

val LocalNavigator = staticCompositionLocalOf<AppNavigator> { error("No AppNavigator: provide one with LocalNavigator (the app does)") }

/**
 * The app's navigator: the selected tab and a stack of screens over the tabs. Created once by the
 * activity (outside the theme, so it survives a language change) and drawn by [PresentedScreens].
 */
class NavigatorState : AppNavigator {
	/** One screen on the stack, animated in and out. */
	class Entry(val route: Route) {
		val id: Long = ids.incrementAndGet()
		val visible = MutableTransitionState(false).apply { targetState = true }
	}

	override var tab by mutableStateOf(Tab.Home)
		private set

	val stack = mutableStateListOf<Entry>()

	/** Whether a screen is over the tabs (the shell hides the tab bar's actions behind it). */
	val presenting: Boolean get() = stack.any { it.visible.targetState }

	override fun select(tab: Tab) {
		this.tab = tab
	}

	override fun open(route: Route) {
		stack.add(Entry(route))
	}

	override fun back() {
		stack.lastOrNull { it.visible.targetState }?.visible?.targetState = false
	}

	override fun closeAll() {
		stack.forEach { it.visible.targetState = false }
	}

	private companion object {
		val ids = AtomicLong()
	}
}

/**
 * Draws the navigator's stack over the tabs, each screen full size on the app's background, sliding
 * in from the bottom (sheets) or the side (pushes). [screen] draws a route (`:app` maps each [Route]
 * to its feature's screen; [Route.Custom] draws itself).
 */
@Composable
fun PresentedScreens(navigator: NavigatorState, screen: @Composable (Route) -> Unit) {
	BackHandler(enabled = navigator.presenting) { navigator.back() }
	navigator.stack.forEach { entry ->
		key(entry.id) {
			val push = entry.route.presentation == Presentation.Push
			AnimatedVisibility(
				visibleState = entry.visible,
				enter = if (push) slideInHorizontally { it } else slideInVertically { it } + fadeIn(),
				exit = if (push) slideOutHorizontally { it } else slideOutVertically { it } + fadeOut(),
			) {
				Box(
					Modifier
						.fillMaxSize()
						.background(Theme.bg)
						// Touches stop here: nothing under a presented screen reacts.
						.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
				) {
					if (entry.route is Route.Custom) entry.route.content() else screen(entry.route)
				}
			}
			LaunchedEffect(entry.visible.isIdle, entry.visible.currentState) {
				if (entry.visible.isIdle && !entry.visible.currentState) navigator.stack.remove(entry)
			}
		}
	}
}

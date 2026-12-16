package com.nelsul.easylife.shared

import com.nelsul.easylife.core.ListItem

/**
 * The shopping trip shown outside the app while it lasts (iOS `LiveShopping`, a Live Activity there):
 * it starts when the person puts the first item in the cart, follows the list while the app sees it
 * change, and ends when they finish shopping or the list empties. [HouseStore] and [AppModel] report
 * here at the same moments as on iOS; Android's ongoing notification plugs in by setting [hook] (once,
 * in the app). Until then nothing happens.
 */
object LiveShopping {
	/** What shows the trip: an ongoing notification. */
	interface Hook {
		/** After the list changed. [started]: the person just put something in the cart here. */
		fun sync(house: String, list: List<ListItem>, started: Boolean)

		/** After finishing the trip, or signing out. */
		fun end()
	}

	@Volatile
	var hook: Hook? = null

	fun sync(house: String, list: List<ListItem>, started: Boolean) {
		hook?.sync(house, list, started)
	}

	fun end() {
		hook?.end()
	}
}

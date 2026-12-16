package com.nelsul.easylife.notify

import android.content.Context
import androidx.core.app.NotificationCompat
import com.nelsul.easylife.core.ListItem
import com.nelsul.easylife.core.t

/**
 * The shopping trip as an ongoing notification (iOS `LiveShopping`, a Live Activity): it starts when the
 * person puts the first item in the cart, follows the list while the app sees it change, and ends when
 * they finish shopping or the list empties. Like iOS, nothing pushes it: another person's ticks show
 * when this phone's app next sees them.
 */
object LiveShopping {
	/** The house the trip is in (null after the process restarted: then any house's list updates it). */
	private var houseId: String? = null

	/** After the list changed. [started]: the person just put something in the cart here. */
	fun sync(context: Context, houseId: String, houseName: String, list: List<ListItem>, started: Boolean) {
		val toBuy = list.filter { !it.inCart }
		val inCart = list.size - toBuy.size
		if (Notifications.isShowing(context, Notifications.SHOPPING_ID)) {
			if (this.houseId != null && this.houseId != houseId && !started) return
			if (list.isEmpty()) end(context) else show(context, houseId, houseName, toBuy, inCart)
		} else if (started && inCart > 0) {
			show(context, houseId, houseName, toBuy, inCart)
		}
	}

	/** After finishing the trip, or signing out. */
	fun end(context: Context) {
		houseId = null
		Notifications.manager(context).cancel(Notifications.SHOPPING_ID)
	}

	private fun show(context: Context, houseId: String, houseName: String, toBuy: List<ListItem>, inCart: Int) {
		this.houseId = houseId
		val next = toBuy.take(3).joinToString(" · ") { it.fields.name }
		val title = if (toBuy.isEmpty()) t("Everything's in the cart") else t("%lld to buy", toBuy.size)
		val text = listOf(t("%lld in the cart", inCart), next).filter { it.isNotEmpty() }.joinToString(" · ")
		val notification = Notifications.builder(context, Notifications.SHOPPING)
			.setSubText(t("Shopping at %@", houseName))
			.setContentTitle(title)
			.setContentText(text)
			.setContentIntent(Notifications.open(context, "list", Notifications.SHOPPING_ID))
			.setOngoing(true)
			.setOnlyAlertOnce(true)
			.setSilent(true)
			.setShowWhen(false)
			.setPriority(NotificationCompat.PRIORITY_LOW)
			.build()
		Notifications.post(context, Notifications.SHOPPING_ID, notification)
	}
}

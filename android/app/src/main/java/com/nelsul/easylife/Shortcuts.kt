package com.nelsul.easylife

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import com.nelsul.easylife.core.t

/**
 * The launcher's shortcuts (a long press on the icon), the Android side of the Siri phrases in
 * `ios/EasyLife/Intents/EasyLifeIntents.swift`: add to the list, the shopping list and the stock. They
 * open the app's links (`easylife://open/list?add=1`, `easylife://open/list`, `easylife://open/stock`).
 * Their labels come from the String Catalog, so they're published by the app (dynamic shortcuts) and
 * published again when the language changes.
 */
object Shortcuts {
	/** The "Add to the list" shortcut's link: the list, with the new item's editor open. */
	const val ADD_LINK = "easylife://open/list?add=1"

	/** "Add to the list" was opened: the shell shows the new list item's editor once a house is open. */
	var addRequested by mutableStateOf(false)

	/** Whether a link is the "Add to the list" shortcut's. */
	fun isAdd(url: String): Boolean = url.startsWith("easylife://open/list") && url.toUri().getQueryParameter("add") == "1"

	/** A shortcut's intent names it, so the launcher learns which ones are used. */
	private const val EXTRA = "shortcut"

	/** After a shortcut opened the app. */
	fun opened(context: Context, intent: Intent) {
		intent.getStringExtra(EXTRA)?.let { runCatching { ShortcutManagerCompat.reportShortcutUsed(context, it) } }
	}

	fun publish(context: Context) {
		val shortcuts = listOf(
			shortcut(context, "add", t("Add to the list"), t("Add to the shopping list"), R.drawable.shortcut_add, ADD_LINK),
			shortcut(context, "list", t("Shopping list"), t("Shopping list"), R.drawable.shortcut_list, "easylife://open/list"),
			shortcut(context, "stock", t("Stock"), t("Stock"), R.drawable.shortcut_stock, "easylife://open/stock"),
		)
		runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts) }
	}

	private fun shortcut(context: Context, id: String, short: String, long: String, icon: Int, link: String): ShortcutInfoCompat {
		val intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(link.toUri()).putExtra(EXTRA, id)
		return ShortcutInfoCompat.Builder(context, id)
			.setShortLabel(short)
			.setLongLabel(long)
			.setIcon(IconCompat.createWithResource(context, icon))
			.setIntent(intent)
			.build()
	}
}

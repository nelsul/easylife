package com.nelsul.easylife

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.nelsul.easylife.core.AppLanguage
import com.nelsul.easylife.core.TokenStore
import com.nelsul.easylife.notify.ExpiringWorker
import com.nelsul.easylife.notify.LiveShopping
import com.nelsul.easylife.notify.Notifications
import com.nelsul.easylife.shared.AppModel
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.NavigatorState
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.widgets.WidgetSync
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * What the app keeps current outside itself: the widgets' snapshot, the shopping trip's notification,
 * the launcher's shortcuts and the daily expiring notice. iOS does this from `HouseStore` and `AppModel`
 * (`WidgetSync`, `LiveShopping`); here the open house tells it through [HouseStore.onChange].
 */
object SystemSync {
	fun install(app: EasyLifeApp) {
		HouseStore.onChange = { store, change ->
			// Only the open house's (a house left behind may still finish a reload).
			if (app.model.store === store) changed(app, store, change)
		}
		MainScope().launch {
			// The language changed: the widgets, the shortcuts and the trip's notification in the new words.
			AppLanguage.chosen.drop(1).collect {
				Shortcuts.publish(app)
				WidgetSync.refresh(app)
				app.model.store?.let { changed(app, it, HouseStore.Change.ListReloaded) }
			}
		}
	}

	private fun changed(context: Context, store: HouseStore, change: HouseStore.Change) {
		when (change) {
			HouseStore.Change.Reloaded -> WidgetSync.save(context, store)
			HouseStore.Change.ListReloaded -> {
				WidgetSync.save(context, store)
				LiveShopping.sync(context, store.houseId, store.house.name, store.list, started = false)
			}
			HouseStore.Change.PutInCart -> LiveShopping.sync(context, store.houseId, store.house.name, store.list, started = true)
			HouseStore.Change.FinishingShopping -> LiveShopping.end(context)
		}
	}
}

/**
 * The shell's side of [SystemSync]: after sign-in it asks once to post notifications (like iOS asks for
 * push) and schedules the expiring notice; after sign-out it clears the widgets, the trip and the notice;
 * and it opens the new list item's editor for the "Add to the list" shortcut.
 */
@Composable
fun SystemHooks(model: AppModel, navigator: NavigatorState) {
	val context = LocalContext.current
	val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
	LaunchedEffect(model.phase) {
		when (model.phase) {
			AppModel.Phase.SignedIn -> {
				ExpiringWorker.schedule(context)
				val prefs = context.getSharedPreferences("notifications", Context.MODE_PRIVATE)
				if (Build.VERSION.SDK_INT >= 33 && !Notifications.allowed(context) && !prefs.getBoolean("asked", false)) {
					prefs.edit { putBoolean("asked", true) }
					ask.launch(Manifest.permission.POST_NOTIFICATIONS)
				}
			}
			// Signed out for real (not only offline at launch): nothing of the house stays on the phone.
			AppModel.Phase.SignedOut -> if (TokenStore.token == null) {
				WidgetSync.clear(context)
				LiveShopping.end(context)
				ExpiringWorker.cancel(context)
			}
			AppModel.Phase.Loading -> Unit
		}
	}
	LaunchedEffect(model.phase, model.store, Shortcuts.addRequested) {
		if (Shortcuts.addRequested && model.phase == AppModel.Phase.SignedIn && model.store != null) {
			Shortcuts.addRequested = false
			navigator.open(Route.ListItemEditor(null))
		}
	}
}

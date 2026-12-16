package com.nelsul.easylife

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nelsul.easylife.shared.AppModel
import com.nelsul.easylife.shared.EasyLifeTheme
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.NavigatorState
import com.nelsul.easylife.shared.PresentedScreens
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.shared.Theme

/** Sign-in or the app, by the session (iOS `RootView`), with the presented screens over it. */
@Composable
fun EasyLifeRoot(model: AppModel, navigator: NavigatorState) {
	EasyLifeTheme {
		CompositionLocalProvider(LocalAppModel provides model, LocalNavigator provides navigator) {
			Box(Modifier.fillMaxSize().background(Theme.bg)) {
				when (model.phase) {
					AppModel.Phase.Loading -> CircularProgressIndicator(color = Theme.accent, modifier = Modifier.align(Alignment.Center))
					AppModel.Phase.SignedOut -> LoginView()
					AppModel.Phase.SignedIn -> MainTabs(navigator)
				}
				PresentedScreens(navigator) { RouteScreen(it) }
			}
		}
	}
	LaunchedEffect(Unit) { model.load() }
	SystemHooks(model, navigator)
	LaunchedEffect(model.phase) {
		if (model.phase == AppModel.Phase.SignedOut) navigator.closeAll()
	}
	// A link opened while signed out waits for the sign-in.
	LaunchedEffect(model.phase, model.joinCode) {
		val code = model.joinCode
		if (model.phase == AppModel.Phase.SignedIn && code != null) {
			model.joinCode = null
			navigator.open(Route.Join(code))
		}
	}
	// A push about a request to join opens the house's people.
	LaunchedEffect(model.peopleOf) {
		model.peopleOf?.let {
			model.peopleOf = null
			navigator.open(Route.People(it))
		}
	}
}

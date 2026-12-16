package com.nelsul.easylife.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PrimaryButton
import com.nelsul.easylife.shared.SheetScaffold
import kotlinx.coroutines.launch

/**
 * Settings: the profile photo (at the account service), the app's language (`AppLanguage.choose`,
 * applies at once) and signing out (iOS `SettingsView`). Shown as `Route.Settings`.
 *
 * PLACEHOLDER: only signing out, until `:feature:settings` is ported.
 */
@Composable
fun SettingsView() {
	val model = LocalAppModel.current
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	SheetScaffold(t("Settings")) {
		Column(Modifier.padding(20.dp)) {
			PrimaryButton(t("Sign out"), {
				scope.launch {
					nav.closeAll()
					model.signOut()
				}
			})
		}
	}
}

package com.nelsul.easylife.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.t
import com.nelsul.easylife.feature.status.StatusModel
import com.nelsul.easylife.feature.status.StatusStrip
import com.nelsul.easylife.shared.Avatar
import com.nelsul.easylife.shared.Card
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.LogoMark
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.shared.SoftButton
import com.nelsul.easylife.shared.TabBarClearance
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.Wordmark
import com.nelsul.easylife.shared.pressable

/**
 * The home tab (iOS `HomeView`): the app's name, the open house, a greeting, the food status, the
 * house's numbers and its people. It switches tabs with `LocalNavigator.current.select(...)`.
 *
 * PLACEHOLDER: the header, greeting and status strip only, until `:feature:home` is ported.
 */
@Composable
fun HomeView() {
	val model = LocalAppModel.current
	val nav = LocalNavigator.current
	val status = remember { StatusModel() }
	LaunchedEffect(Unit) { status.load() }
	Column(
		Modifier
			.fillMaxSize()
			.statusBarsPadding()
			.verticalScroll(rememberScrollState())
			.padding(horizontal = 20.dp)
			.padding(top = 8.dp),
		verticalArrangement = Arrangement.spacedBy(18.dp),
	) {
		Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
			LogoMark(30.dp)
			Spacer(Modifier.padding(4.dp))
			Wordmark()
			Spacer(Modifier.weight(1f))
			Row(Modifier.pressable { nav.open(Route.Settings) }) {
				Avatar(model.me?.name ?: "?", 44.dp, model.me?.avatarUrl ?: "")
			}
		}
		Text(t("Hi, %@", model.me?.firstName ?: ""), style = Type.display(32), color = Theme.text)
		StatusStrip(status, model.me)
		val house = model.currentHouse
		Card {
			Text(house?.name ?: t("Create your first house"), style = Type.display(22), color = Theme.text)
			Text(t("Coming soon."), style = Type.text(15), color = Theme.muted, modifier = Modifier.padding(top = 6.dp))
			if (house == null) SoftButton(t("Create house"), { nav.open(Route.NewHouse) }, Modifier.padding(top = 14.dp))
		}
		TabBarClearance()
	}
}

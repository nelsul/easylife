package com.nelsul.easylife.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.House
import com.nelsul.easylife.core.HouseInvite
import com.nelsul.easylife.core.Member
import com.nelsul.easylife.core.Role
import com.nelsul.easylife.core.t
import com.nelsul.easylife.feature.status.StatusModel
import com.nelsul.easylife.feature.status.StatusStrip
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.Avatar
import com.nelsul.easylife.shared.Card
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.LogoMark
import com.nelsul.easylife.shared.PersonRow
import com.nelsul.easylife.shared.Pill
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.shared.SoftButton
import com.nelsul.easylife.shared.StockRow
import com.nelsul.easylife.shared.Tab
import com.nelsul.easylife.shared.TabBarClearance
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.Wordmark
import com.nelsul.easylife.shared.lineIcon
import com.nelsul.easylife.shared.pressable
import kotlinx.coroutines.launch
import java.time.LocalDate

// 1:1 with ios/EasyLife/Features/Home/HomeView.swift.

/** doc.text.magnifyingglass: a receipt waiting for review. */
private val docSearch = lineIcon("docSearch", "M12 21H6V3h9l4 4v4", "M9 8h5M9 12h4", "M20 17a3 3 0 1 1-6 0a3 3 0 1 1 6 0", "M19.2 19.2L21.5 21.5")

/**
 * The home tab (iOS `HomeView`): the app's name, the open house, a greeting, the food status, the
 * house's numbers and its people. It switches tabs with `LocalNavigator.current.select(...)`.
 */
@Composable
fun HomeView() {
	val model = LocalAppModel.current
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	val status = remember { StatusModel() }
	var refreshing by remember { mutableStateOf(false) }
	val pull = rememberPullToRefreshState()
	LaunchedEffect(Unit) { status.load() }
	PullToRefreshBox(
		isRefreshing = refreshing,
		onRefresh = {
			scope.launch {
				refreshing = true
				model.load()
				status.load()
				refreshing = false
			}
		},
		modifier = Modifier.fillMaxSize().background(Theme.bg),
		state = pull,
		// The content scrolls under the status bar; the spinner comes in below it.
		indicator = {
			PullToRefreshDefaults.Indicator(pull, refreshing, Modifier.align(Alignment.TopCenter).statusBarsPadding(), color = Theme.accent)
		},
	) {
		Column(
			Modifier
				.fillMaxSize()
				.verticalScroll(rememberScrollState())
				.statusBarsPadding()
				.padding(horizontal = 20.dp)
				.padding(top = 8.dp),
			verticalArrangement = Arrangement.spacedBy(18.dp),
		) {
			Header()
			Text(t("Hi, %@", model.me?.firstName ?: ""), style = Type.display(32), color = Theme.text)
			StatusStrip(status, model.me)
			model.invites.forEach { InviteCard(it) }
			model.store?.let { HomeSummary(it) }
			val house = model.currentHouse
			if (house != null) {
				HouseCard(house, model.members) { nav.open(Route.People(house)) }
			} else {
				FirstHouseCard { nav.open(Route.NewHouse) }
			}
			model.error?.let { Text(it, style = Type.text(14, FontWeight.Medium), color = Theme.warn) }
			TabBarClearance()
		}
	}
}

/** The logo and the name, the house picker and the profile photo that opens Settings. */
@Composable
private fun Header() {
	val model = LocalAppModel.current
	val nav = LocalNavigator.current
	val settings = t("Settings")
	Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
		LogoMark(30.dp)
		Spacer(Modifier.width(8.dp))
		Wordmark(21.sp)
		Spacer(Modifier.width(8.dp))
		Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
			if (model.houses.isNotEmpty()) HousePicker()
		}
		Spacer(Modifier.width(8.dp))
		Box(Modifier.clip(CircleShape).semantics { contentDescription = settings }.pressable { nav.open(Route.Settings) }) {
			Avatar(model.me?.name ?: "?", 44.dp, model.me?.avatarUrl ?: "")
		}
	}
}

/** The open house's name in a capsule; a tap lists the person's houses and "New house" (iOS `Menu`). */
@Composable
private fun HousePicker() {
	val model = LocalAppModel.current
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	var open by remember { mutableStateOf(false) }
	val label = t("Switch house")
	Box {
		Row(
			Modifier
				.heightIn(min = 44.dp)
				.clip(CircleShape)
				.background(Theme.card, CircleShape)
				.semantics { contentDescription = label }
				.pressable { open = true }
				.padding(start = 14.dp, end = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Text(
				model.currentHouse?.name ?: "",
				style = Type.text(14, FontWeight.SemiBold),
				color = Theme.text,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
				modifier = Modifier.weight(1f, fill = false),
			)
			Spacer(Modifier.width(4.dp))
			Icon(AppIcons.chevronDown, null, tint = Theme.muted, modifier = Modifier.size(14.dp))
		}
		DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Theme.card, shape = RoundedCornerShape(14.dp)) {
			model.houses.forEach { house ->
				DropdownMenuItem(
					text = { Text(house.name, style = Type.text(16), color = Theme.text) },
					trailingIcon = if (house.id == model.currentHouse?.id) {
						{ Icon(AppIcons.check, null, tint = Theme.text, modifier = Modifier.size(18.dp)) }
					} else {
						null
					},
					onClick = {
						open = false
						scope.launch { model.open(house) }
					},
				)
			}
			HorizontalDivider(color = Theme.divider)
			DropdownMenuItem(
				text = { Text(t("New house"), style = Type.text(16), color = Theme.text) },
				trailingIcon = { Icon(AppIcons.plus, null, tint = Theme.text, modifier = Modifier.size(18.dp)) },
				onClick = {
					open = false
					nav.open(Route.NewHouse)
				},
			)
		}
	}
}

/** The open house and who is in it. */
@Composable
private fun HouseCard(house: House, members: List<Member>, invite: () -> Unit) {
	Card {
		Row(Modifier.fillMaxWidth()) {
			Text(house.name, style = Type.display(22), color = Theme.text, modifier = Modifier.weight(1f).alignByBaseline())
			Pill(
				t(if (house.role == Role.Owner) "Owner" else "Member"),
				Theme.mintInk,
				Theme.mint,
				Modifier.alignByBaseline(),
			)
		}
		Text(t("%lld people in this house", house.memberCount), style = Type.text(14), color = Theme.muted, modifier = Modifier.padding(top = 4.dp))
		members.forEach { m ->
			PersonRow(m.name, m.handle, m.avatarUrl, Modifier.padding(top = 8.dp))
		}
		if (house.role == Role.Owner) {
			SoftButton(t("Invite people"), invite, Modifier.padding(top = 10.dp), icon = AppIcons.invite)
		}
	}
}

/** A house the person was invited to: accept or decline. */
@Composable
private fun InviteCard(invite: HouseInvite) {
	val model = LocalAppModel.current
	val scope = rememberCoroutineScope()
	var busy by remember { mutableStateOf(false) }
	fun run(work: suspend () -> Unit) {
		busy = true
		scope.launch {
			work()
			busy = false
		}
	}
	Card {
		Text(t("%@ invited you to %@", invite.invitedBy.firstName, invite.house.name), style = Type.display(19), color = Theme.text)
		Text(t("%lld people in this house", invite.house.memberCount), style = Type.text(14), color = Theme.muted, modifier = Modifier.padding(top = 2.dp))
		Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
			Box(
				Modifier
					.weight(1f)
					.heightIn(min = 46.dp)
					.clip(RoundedCornerShape(14.dp))
					.background(Theme.field, RoundedCornerShape(14.dp))
					.pressable(!busy) { run { model.decline(invite) } },
				contentAlignment = Alignment.Center,
			) {
				Text(t("Decline"), style = Type.text(15, FontWeight.SemiBold), color = Theme.muted)
			}
			SoftButton(t("Join"), { run { model.accept(invite) } }, Modifier.weight(1f), enabled = !busy)
		}
	}
}

/** Shown until the person has a house. */
@Composable
private fun FirstHouseCard(create: () -> Unit) {
	Card {
		Text(t("Create your first house"), style = Type.display(22), color = Theme.text)
		Text(
			t("A house keeps its own stock, shopping list and spending. You can be in more than one."),
			style = Type.text(15),
			color = Theme.muted,
			modifier = Modifier.padding(top = 6.dp),
		)
		SoftButton(t("Create house"), create, Modifier.padding(top = 14.dp))
	}
}

/** The open house at a glance: receipts to review, the month's spending, the list, and what's running low or expiring. */
@Composable
private fun HomeSummary(store: HouseStore) {
	val nav = LocalNavigator.current
	Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
		store.drafts.forEach { d ->
			Row(
				Modifier
					.fillMaxWidth()
					.clip(RoundedCornerShape(20.dp))
					.background(Theme.sky, RoundedCornerShape(20.dp))
					.pressable { nav.open(Route.ReceiptReview(d)) }
					.padding(16.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Icon(docSearch, null, tint = Theme.skyInk, modifier = Modifier.size(26.dp))
				Spacer(Modifier.width(12.dp))
				Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
					Text(t("Receipt waiting for review"), style = Type.text(15, FontWeight.SemiBold), color = Theme.text)
					Text("${d.market.name} · ${Formats.money(d.total ?: 0.0)}", style = Type.text(13), color = Theme.muted)
				}
				Icon(AppIcons.chevron, null, tint = Theme.muted, modifier = Modifier.size(18.dp))
			}
		}
		Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
			Tile(
				t("Spent in %@", Formats.monthName(LocalDate.now())),
				Formats.money(store.spending?.total ?: 0.0),
				t("%lld purchases", store.spending?.purchases ?: 0),
				Theme.mint,
				Theme.mintInk,
				Modifier.weight(1f),
			) { nav.open(Route.Prices) }
			Tile(t("Shopping list"), "${store.toBuy.size}", t("to buy"), Theme.sky, Theme.skyInk, Modifier.weight(1f)) { nav.select(Tab.List) }
		}
		if (store.lowOrExpiring.isNotEmpty()) Attention(store)
	}
}

/** A coloured tile with a big number. */
@Composable
private fun Tile(title: String, number: String, caption: String, bg: Color, fg: Color, modifier: Modifier, action: () -> Unit) {
	val size = if (number.length > 7) 26 else 32
	Column(
		modifier
			.heightIn(min = 112.dp)
			.clip(RoundedCornerShape(24.dp))
			.background(bg, RoundedCornerShape(24.dp))
			.pressable(onClick = action)
			.padding(horizontal = 16.dp, vertical = 14.dp),
	) {
		Text(title, style = Type.text(13, FontWeight.SemiBold), color = fg)
		Spacer(Modifier.height(16.dp))
		Spacer(Modifier.weight(1f))
		Text(
			number,
			style = Type.display(size),
			color = Theme.text,
			maxLines = 1,
			autoSize = TextAutoSize.StepBased(minFontSize = (size * 0.7f).sp, maxFontSize = size.sp),
		)
		Spacer(Modifier.height(2.dp))
		Text(caption, style = Type.text(12, FontWeight.Medium), color = fg)
	}
}

/** What's running low or expiring, the first four, and putting the missing ones on the list. */
@Composable
private fun Attention(store: HouseStore) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	val items = store.lowOrExpiring.take(4)
	val missing = store.lowOrExpiring.filter { !store.isOnList(it) }
	Card {
		Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
			Text(t("Running low or expiring"), style = Type.text(15, FontWeight.SemiBold), color = Theme.text, modifier = Modifier.weight(1f))
			Box(Modifier.heightIn(min = 44.dp).pressable(pressedAlpha = 0.6f) { nav.select(Tab.Stock) }, contentAlignment = Alignment.Center) {
				Text(t("See stock"), style = Type.text(13, FontWeight.Medium), color = Theme.accent)
			}
		}
		items.forEach { item ->
			StockRow(item, store.houseId, store.isOnList(item))
		}
		if (missing.isNotEmpty()) {
			SoftButton(t("Put %lld on the list", missing.size), { scope.launch { store.putOnList(missing) } }, Modifier.padding(top = 8.dp))
		}
	}
}

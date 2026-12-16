package com.nelsul.easylife.feature.houses

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.Friend
import com.nelsul.easylife.core.House
import com.nelsul.easylife.core.HouseLink
import com.nelsul.easylife.core.JoinState
import com.nelsul.easylife.core.Waiting
import com.nelsul.easylife.core.WaitingPerson
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.Card
import com.nelsul.easylife.shared.ErrorText
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PersonRow
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.SoftButton
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.lineIcon
import com.nelsul.easylife.shared.pressable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

// 1:1 with ios/EasyLife/Features/Houses/PeopleView.swift.

/** arrow.clockwise: a new link. */
private val refresh = lineIcon("refresh", "M19.5 12a7.5 7.5 0 1 1-2.2-5.3", "M19.5 4v4h-4")

/**
 * The owner bringing people in: the house's link, the requests it brings, and friends to invite
 * (iOS `PeopleView`). Shown as `Route.People`.
 */
@Composable
fun PeopleView(house: House) {
	val model = LocalAppModel.current
	val nav = LocalNavigator.current
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var link by remember { mutableStateOf<HouseLink?>(null) }
	var waiting by remember { mutableStateOf<Waiting?>(null) }
	var friends by remember { mutableStateOf<List<Friend>>(emptyList()) }
	var loaded by remember { mutableStateOf(false) }
	var busy by remember { mutableStateOf<String?>(null) }
	var error by remember { mutableStateOf<String?>(null) }
	var refreshing by remember { mutableStateOf(false) }

	suspend fun load() {
		try {
			coroutineScope {
				val l = async { Api.link(house.id) }
				val w = async { Api.waiting(house.id) }
				val f = async { Api.friends(house.id) }
				link = l.await()
				waiting = w.await()
				friends = f.await()
			}
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
		loaded = true
	}

	// Runs an action for one row (key), then reloads the lists.
	fun act(key: String, work: suspend () -> Unit) {
		busy = key
		error = null
		scope.launch {
			try {
				work()
				load()
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			}
			busy = null
		}
	}

	LaunchedEffect(house.id) { load() }
	// Members change when people are let in: the house card on home reloads once this closes. The
	// screen's own scope ends with it, so this runs in the activity's.
	val lifecycleScope = LocalLifecycleOwner.current.lifecycleScope
	val currentModel by rememberUpdatedState(model)
	DisposableEffect(Unit) {
		onDispose { lifecycleScope.launch { currentModel.refreshHouse() } }
	}

	SheetScaffold(t("Invite people"), leading = null, trailing = BarButton(t("Done"), bold = true) { nav.back() }) {
		PullToRefreshBox(
			isRefreshing = refreshing,
			onRefresh = {
				scope.launch {
					refreshing = true
					load()
					refreshing = false
				}
			},
			modifier = Modifier.fillMaxSize(),
		) {
			Column(
				Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
				verticalArrangement = Arrangement.spacedBy(16.dp),
			) {
				LinkCard(
					link = link,
					loaded = loaded,
					busy = busy != null,
					share = { l ->
						val send = Intent(Intent.ACTION_SEND).apply {
							type = "text/plain"
							putExtra(Intent.EXTRA_TEXT, t("Join %@ on EasyLife", house.name) + "\n" + l.url)
						}
						context.startActivity(Intent.createChooser(send, null))
					},
					newLink = { act("link") { link = Api.newLink(house.id) } },
				)
				val requests = waiting?.requests.orEmpty()
				if (requests.isNotEmpty()) {
					RequestsCard(
						requests,
						busy = busy != null,
						decline = { p -> act(p.id) { Api.declineRequest(p.id, house.id) } },
						approve = { p -> act(p.id) { Api.approve(p.id, house.id) } },
					)
				}
				FriendsCard(friends, loaded, busy = busy != null) { f ->
					when (f.state) {
						JoinState.None, JoinState.Requested -> act(f.id) { Api.invite(f.accountId, house.id) }
						// Cancelling needs the person's EasyLife id, from the waiting list.
						JoinState.Invited -> waiting?.invites?.firstOrNull { it.handle == f.handle }?.let { p ->
							act(f.id) { Api.cancelInvite(p.id, house.id) }
						}
						JoinState.Member -> {}
					}
				}
				error?.let { ErrorText(it) }
			}
		}
	}
}

/** The house's link: whoever opens it asks to join. */
@Composable
private fun LinkCard(link: HouseLink?, loaded: Boolean, busy: Boolean, share: (HouseLink) -> Unit, newLink: () -> Unit) {
	Card {
		Text(t("Link"), style = Type.display(20), color = Theme.text)
		Text(
			t("Whoever opens it asks to join, and you approve. It works for 7 days."),
			style = Type.text(14),
			color = Theme.muted,
			modifier = Modifier.padding(top = 4.dp),
		)
		if (link != null) {
			SelectionContainer(Modifier.padding(top = 12.dp)) {
				Text(link.url, style = Type.text(15, FontWeight.Medium), color = Theme.skyInk, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
			}
			Text(
				t("Works until %@", Formats.abbreviatedDateTime(link.expiresAt)),
				style = Type.text(13),
				color = Theme.muted,
				modifier = Modifier.padding(top = 2.dp),
			)
			Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
				SoftButton(t("Share"), { share(link) }, Modifier.weight(1f), icon = AppIcons.share)
				SoftButton(t("New link"), newLink, Modifier.weight(1f), enabled = !busy, icon = refresh)
			}
		} else if (loaded) {
			SoftButton(t("Create link"), newLink, Modifier.padding(top = 12.dp), enabled = !busy, icon = AppIcons.link)
		}
	}
}

/** People who opened the link and asked to join: decline or approve. */
@Composable
private fun RequestsCard(requests: List<WaitingPerson>, busy: Boolean, decline: (WaitingPerson) -> Unit, approve: (WaitingPerson) -> Unit) {
	Card {
		Text(t("Asking to join"), style = Type.display(20), color = Theme.text)
		requests.forEach { p ->
			PersonRow(p.name, p.handle, p.avatarUrl, Modifier.padding(top = 6.dp)) {
				Spacer(Modifier.width(12.dp))
				val label = t("Decline")
				Box(
					Modifier
						.size(44.dp)
						.semantics { contentDescription = label }
						.pressable(!busy) { decline(p) },
					contentAlignment = Alignment.Center,
				) {
					Icon(AppIcons.close, null, tint = Theme.muted, modifier = Modifier.size(17.dp))
				}
				Spacer(Modifier.width(12.dp))
				Capsule(t("Approve"), filled = true, enabled = !busy) { approve(p) }
			}
		}
	}
}

/** The owner's friends, each with what can be done about them and this house. */
@Composable
private fun FriendsCard(friends: List<Friend>, loaded: Boolean, busy: Boolean, action: (Friend) -> Unit) {
	Card {
		Text(t("Friends"), style = Type.display(20), color = Theme.text)
		if (loaded && friends.isEmpty()) {
			Text(
				t("Your friends on your nelsul.com account show up here."),
				style = Type.text(14),
				color = Theme.muted,
				modifier = Modifier.padding(top = 4.dp),
			)
		}
		friends.forEach { f ->
			PersonRow(f.name, f.handle, f.avatarUrl, Modifier.padding(top = 6.dp)) {
				Spacer(Modifier.width(12.dp))
				when (f.state) {
					JoinState.None -> Capsule(t("Invite"), filled = true, enabled = !busy) { action(f) }
					JoinState.Invited -> Capsule(t("Invited"), filled = false, enabled = !busy, hint = t("Cancels the invite")) { action(f) }
					JoinState.Requested -> Capsule(t("Approve"), filled = true, enabled = !busy) { action(f) }
					JoinState.Member -> Text(t("In the house"), style = Type.text(13, FontWeight.Medium), color = Theme.muted)
				}
			}
		}
	}
}

/** A small capsule button in a row (iOS `pill`), 44 dp tall to touch. [hint] says what a tap does. */
@Composable
private fun Capsule(title: String, filled: Boolean, enabled: Boolean, hint: String? = null, onClick: () -> Unit) {
	val source = remember { MutableInteractionSource() }
	val pressed by source.collectIsPressedAsState()
	Box(
		Modifier
			.heightIn(min = 44.dp)
			.alpha(if (pressed) 0.8f else 1f)
			.clickable(source, indication = null, enabled = enabled, onClickLabel = hint, role = Role.Button, onClick = onClick),
		contentAlignment = Alignment.Center,
	) {
		Box(
			Modifier
				.heightIn(min = 36.dp)
				.clip(CircleShape)
				.background(if (filled) Theme.accent else Theme.mint, CircleShape)
				.padding(horizontal = 14.dp),
			contentAlignment = Alignment.Center,
		) {
			Text(title, style = Type.text(14, FontWeight.SemiBold), color = if (filled) Theme.onAccent else Theme.mintInk)
		}
	}
}

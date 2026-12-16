package com.nelsul.easylife.feature.houses

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.HouseCard
import com.nelsul.easylife.core.JoinPreview
import com.nelsul.easylife.core.JoinState
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppTextField
import com.nelsul.easylife.shared.Avatar
import com.nelsul.easylife.shared.Card
import com.nelsul.easylife.shared.ErrorText
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PrimaryButton
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.SoftButton
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.closeButton
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

// 1:1 with ios/EasyLife/Features/Houses/NewHouseView.swift and JoinView.swift. PeopleView is in People.kt.

/** Naming and creating a house; the person becomes its owner (iOS `NewHouseView`). Shown as `Route.NewHouse`. */
@Composable
fun NewHouseView() {
	val model = LocalAppModel.current
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	var name by remember { mutableStateOf("") }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	val focus = remember { FocusRequester() }
	val cleanName = name.trim()

	fun create() {
		if (busy || cleanName.isEmpty()) return
		busy = true
		error = null
		scope.launch {
			try {
				model.createHouse(cleanName)
				nav.back()
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			}
			busy = false
		}
	}

	SheetScaffold(t("New house"), leading = closeButton(t("Cancel"))) {
		Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
			Text(t("Give it a name your family will recognise, like “Apartment” or “Beach house”."), style = Type.text(15), color = Theme.muted)
			AppTextField(
				name,
				{ name = it },
				t("House name"),
				Modifier.focusRequester(focus),
				keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
				keyboardActions = KeyboardActions(onDone = { create() }),
			)
			error?.let { ErrorText(it) }
			Spacer(Modifier.weight(1f))
			PrimaryButton(t("Create house"), ::create, enabled = !busy && cleanName.isNotEmpty(), busy = busy)
		}
	}
	LaunchedEffect(Unit) { focus.requestFocus() }
}

/** A house's link, opened: the house, and asking to join it (iOS `JoinView`). The owner approves. Shown as `Route.Join`. */
@Composable
fun JoinView(code: String) {
	val model = LocalAppModel.current
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	var preview by remember { mutableStateOf<JoinPreview?>(null) }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }

	suspend fun joinedIfMember() {
		val p = preview
		if (p != null && p.state == JoinState.Member) {
			model.joined(p.house.id)
			nav.back()
		}
	}

	fun run(work: suspend () -> Unit) {
		busy = true
		error = null
		scope.launch {
			try {
				work()
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			}
			busy = false
		}
	}

	LaunchedEffect(code) {
		try {
			preview = Api.previewJoin(code)
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
	}

	SheetScaffold(t("Join a house")) {
		Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
			val p = preview
			if (p != null) {
				HouseCardView(p.house)
				Text(t(explanation(p.state)), style = Type.text(15), color = Theme.muted, modifier = Modifier.fillMaxWidth())
				Spacer(Modifier.weight(1f))
				when (p.state) {
					JoinState.None -> PrimaryButton(t("Ask to join"), { run { preview = Api.requestJoin(code); joinedIfMember() } }, enabled = !busy, busy = busy)
					JoinState.Invited -> PrimaryButton(t("Join"), { run { preview = Api.requestJoin(code); joinedIfMember() } }, enabled = !busy, busy = busy)
					JoinState.Requested -> SoftButton(
						t("Withdraw request"),
						{ run { Api.withdrawRequest(p.house.id); preview = Api.previewJoin(code) } },
						enabled = !busy,
					)
					JoinState.Member -> PrimaryButton(t("Open house"), {
						scope.launch {
							model.joined(p.house.id)
							nav.back()
						}
					})
				}
			} else if (error == null) {
				Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
					CircularProgressIndicator(color = Theme.muted, strokeWidth = 2.dp)
				}
			}
			error?.let {
				Text(it, style = Type.text(15, FontWeight.Medium), color = Theme.warn)
				Spacer(Modifier.weight(1f))
			}
		}
	}
}

private fun explanation(state: JoinState): String = when (state) {
	JoinState.None -> "Ask to join, and the house's owner lets you in."
	JoinState.Requested -> "Request sent. The house's owner needs to approve it."
	JoinState.Invited -> "The owner already invited you: you can come in."
	JoinState.Member -> "You're already in this house."
}

/** A house as someone outside it sees it: its name, owner and how many people it has (iOS `HouseCardView`). */
@Composable
fun HouseCardView(card: HouseCard) {
	Card {
		Text(card.name, style = Type.display(24), color = Theme.text)
		Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
			Avatar(card.owner.name.ifEmpty { card.owner.handle }, 32.dp, card.owner.avatarUrl)
			Spacer(Modifier.width(10.dp))
			Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
				Text(t("Owner: %@", card.owner.firstName), style = Type.text(14, FontWeight.Medium), color = Theme.text)
				Text(t("%lld people in this house", card.memberCount), style = Type.text(13), color = Theme.muted)
			}
		}
	}
}

package com.nelsul.easylife.shared

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.nelsul.easylife.core.Accounts
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.ApiError
import com.nelsul.easylife.core.House
import com.nelsul.easylife.core.HouseInvite
import com.nelsul.easylife.core.Member
import com.nelsul.easylife.core.Person
import com.nelsul.easylife.core.TokenStore
import com.nelsul.easylife.core.joinCode
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.openTarget
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The signed-in person, their houses and which one is open (iOS `AppModel`). One for the whole app,
 * made by the Application and handed to every screen through [LocalAppModel]:
 * `val model = LocalAppModel.current`. Its properties are Compose state: a composable that reads
 * `model.houses` redraws when they change. Its actions are suspend functions; call them from
 * `rememberCoroutineScope().launch { model.accept(invite) }`. Errors land in [error].
 */
class AppModel(private val context: Context, private val scope: CoroutineScope) {
	enum class Phase { Loading, SignedOut, SignedIn }

	private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)

	var phase by mutableStateOf(Phase.Loading)
		private set
	var me by mutableStateOf<Person?>(null)
		private set
	var houses by mutableStateOf<List<House>>(emptyList())
		private set
	var members by mutableStateOf<List<Member>>(emptyList())
		private set

	/** Houses the person was invited to and hasn't answered. */
	var invites by mutableStateOf<List<HouseInvite>>(emptyList())
		private set

	/** A link's code waiting to be shown: opened while signed out, or just now. The shell shows it. */
	var joinCode by mutableStateOf<String?>(null)

	/** The open house's stock and list, kept live. */
	var store by mutableStateOf<HouseStore?>(null)
		private set

	var error by mutableStateOf<String?>(null)

	/** The tab a link (or later a push) asks for; the shell takes it and sets it back to null. */
	var tabRequest by mutableStateOf<Tab?>(null)

	/** The house whose people screen a push asks for; the shell opens it. */
	var peopleOf by mutableStateOf<House?>(null)

	/** A recipe a push asks for; the recipes tab opens it and sets this back to null. */
	var recipeRequest by mutableStateOf<String?>(null)

	/** The open house, kept between launches. */
	var currentHouseId by mutableStateOf(prefs.getString("currentHouseID", null))
		private set

	val currentHouse: House? get() = houses.firstOrNull { it.id == currentHouseId } ?: houses.firstOrNull()

	private fun keepCurrentHouse(id: String?) {
		currentHouseId = id
		prefs.edit().putString("currentHouseID", id).apply()
	}

	/** Shows an error, unless the work was only cancelled (its screen went away): then it rethrows. */
	private fun report(e: Exception) {
		if (e is CancellationException) throw e
		error = e.messageToShow()
	}

	/** On launch and after signing in: who is this, and which houses are theirs. */
	suspend fun load() {
		if (TokenStore.token == null) {
			phase = Phase.SignedOut
			return
		}
		try {
			coroutineScope {
				val person = async { Api.me() }
				val list = async { Api.houses() }
				val waiting = async { Api.myInvites() }
				me = person.await()
				houses = list.await()
				invites = waiting.await()
			}
			phase = Phase.SignedIn
			loadMembers()
		} catch (e: ApiError) {
			if (e.isUnauthorized) {
				TokenStore.clear()
				phase = Phase.SignedOut
			} else {
				error = e.message
				// Keep what's on screen; with nothing yet, show the sign-in so the person isn't stuck.
				if (me == null) phase = Phase.SignedOut
			}
		} catch (e: Exception) {
			report(e)
			if (me == null) phase = Phase.SignedOut
		}
	}

	suspend fun loadMembers() {
		syncStore()
		val house = currentHouse
		if (house == null) {
			members = emptyList()
			return
		}
		try {
			members = Api.members(house.id)
		} catch (e: Exception) {
			report(e)
		}
	}

	suspend fun open(house: House) {
		keepCurrentHouse(house.id)
		loadMembers()
	}

	suspend fun createHouse(name: String) {
		val house = Api.createHouse(name)
		houses = houses + house
		open(house)
	}

	/** Keeps a store for the open house: a new one when the house changes. */
	private fun syncStore() {
		if (store?.house?.id == currentHouse?.id) return
		store?.stopListening()
		val next = currentHouse?.let { HouseStore(it, scope) }
		store = next
		if (next != null) {
			scope.launch {
				next.load()
				if (active) next.listen()
			}
		}
	}

	private var active = true

	/** The app came to the front or went away: live changes only while it's in front. */
	fun setActive(active: Boolean) {
		this.active = active
		if (active) store?.listen() else store?.stopListening()
	}

	/** A link was opened: a house's (`easylife://join/<code>`), or a widget's (`easylife://open/list`). */
	fun open(url: String) {
		val code = joinCode(url)
		if (code != null) {
			joinCode = code
			return
		}
		tabRequest = when (openTarget(url)) {
			null -> return
			"list" -> Tab.List
			"stock" -> Tab.Stock
			else -> Tab.Home
		}
	}

	/** After joining a house (an invite accepted, a link that let the person in): show it. */
	suspend fun joined(houseId: String) {
		invites = invites.filter { it.house.id != houseId }
		try {
			houses = Api.houses()
		} catch (e: Exception) {
			report(e)
		}
		houses.firstOrNull { it.id == houseId }?.let { open(it) }
	}

	suspend fun accept(invite: HouseInvite) {
		try {
			Api.acceptInvite(invite.house.id)
			// The invite's card goes away as soon as the invite does, and with it the caller's scope:
			// finish opening the house anyway (iOS's Task outlives the view).
			withContext(NonCancellable) { joined(invite.house.id) }
		} catch (e: Exception) {
			report(e)
		}
	}

	suspend fun decline(invite: HouseInvite) {
		try {
			Api.declineInvite(invite.house.id)
			invites = invites.filter { it.id != invite.id }
		} catch (e: Exception) {
			report(e)
		}
	}

	/** Members change when the owner lets people in from the people screen. */
	suspend fun refreshHouse() {
		try {
			houses = Api.houses()
		} catch (e: Exception) {
			report(e)
		}
		loadMembers()
	}

	suspend fun signOut() {
		Accounts.logout()
		Photos.clear(context)
		me = null
		houses = emptyList()
		members = emptyList()
		invites = emptyList()
		store?.stopListening()
		store = null
		phase = Phase.SignedOut
	}
}

/** The app's [AppModel], for any screen: `val model = LocalAppModel.current`. */
val LocalAppModel = staticCompositionLocalOf<AppModel> { error("No AppModel: provide one with LocalAppModel (the app does)") }

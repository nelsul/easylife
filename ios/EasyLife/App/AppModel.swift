import EasyLifeKit
import Foundation

/// The signed-in person, their houses and which one is open. One for the whole app.
final class AppModel: ObservableObject {
	enum Phase { case loading, signedOut, signedIn }

	@Published private(set) var phase: Phase = .loading
	@Published private(set) var me: Person?
	@Published private(set) var houses: [House] = []
	@Published private(set) var members: [Member] = []
	/// Houses the person was invited to and hasn't answered.
	@Published private(set) var invites: [HouseInvite] = []
	/// A link's code waiting to be shown: opened while signed out, or just now.
	@Published var joinCode: String?
	/// The open house's stock and list, kept live.
	@Published private(set) var store: HouseStore?
	@Published var error: String?
	/// The tab a tapped push asks for; MainTabs takes it.
	@Published var tabRequest: Tab?
	/// The house whose people screen is open (from the home, or a push about a request to join).
	@Published var peopleOf: House?
	/// A recipe a tapped push asks for; the recipes tab opens it.
	@Published var recipeRequest: String?
	/// The open house, kept between launches.
	@Published var currentHouseID: String? {
		didSet { UserDefaults.standard.set(currentHouseID, forKey: "currentHouseID") }
	}

	var currentHouse: House? { houses.first { $0.id == currentHouseID } ?? houses.first }

	init() {
		currentHouseID = UserDefaults.standard.string(forKey: "currentHouseID")
		#if DEBUG
		// `-devToken tok-ana` signs in as a test person of the local account service (simulator only).
		if let dev = UserDefaults.standard.string(forKey: "devToken"), !dev.isEmpty {
			TokenStore.shared.save(dev)
		}
		#endif
	}

	/// On launch and after signing in: who is this, and which houses are theirs.
	func load() async {
		guard TokenStore.shared.token != nil else {
			phase = .signedOut
			return
		}
		do {
			async let person = API.me()
			async let list = API.houses()
			async let waiting = API.myInvites()
			(me, houses, invites) = try await (person, list, waiting)
			phase = .signedIn
			Push.shared.open = { [weak self] kind, ids in Task { await self?.openPush(kind, ids) } }
			Task { await Push.shared.askOrRegister() }
			await loadMembers()
		} catch let e as APIError where e.isUnauthorized {
			TokenStore.shared.clear()
			phase = .signedOut
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			// Keep what's on screen; with nothing yet, show the sign-in so the person isn't stuck.
			if me == nil { phase = .signedOut }
		}
	}

	func loadMembers() async {
		syncStore()
		guard let house = currentHouse else {
			members = []
			return
		}
		do { members = try await API.members(of: house.id) } catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}

	func open(_ house: House) async {
		currentHouseID = house.id
		await loadMembers()
	}

	func createHouse(named name: String) async throws {
		let house = try await API.createHouse(name: name)
		houses.append(house)
		await open(house)
	}

	/// Keeps a store for the open house: a new one when the house changes.
	private func syncStore() {
		guard store?.house.id != currentHouse?.id else { return }
		store?.stopListening()
		store = currentHouse.map(HouseStore.init)
		if let store {
			Task {
				await store.load()
				store.listen()
			}
		}
	}

	/// The app came to the front or went away: live changes only while it's in front.
	func setActive(_ active: Bool) {
		if active { store?.listen() } else { store?.stopListening() }
	}

	/// A house's link was opened (easylife://join/<code>).
	func open(_ url: URL) {
		if let code = EasyLifeKit.joinCode(from: url) {
			joinCode = code
		} else if url.scheme == "easylife", url.host == "open" {
			// From a widget or the Live Activity: easylife://open/list, /stock or /home.
			switch url.lastPathComponent {
			case "list": tabRequest = .list
			case "stock": tabRequest = .stock
			default: tabRequest = .home
			}
		}
	}

	/// After joining a house (an invite accepted, a link that let the person in): show it.
	func joined(_ houseID: String) async {
		invites.removeAll { $0.house.id == houseID }
		do { houses = try await API.houses() } catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
		if let house = houses.first(where: { $0.id == houseID }) { await open(house) }
	}

	func accept(_ invite: HouseInvite) async {
		do {
			_ = try await API.acceptInvite(to: invite.house.id)
			await joined(invite.house.id)
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}

	func decline(_ invite: HouseInvite) async {
		do {
			try await API.declineInvite(to: invite.house.id)
			invites.removeAll { $0.id == invite.id }
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}

	/// Members change when the owner lets people in from the people screen.
	func refreshHouse() async {
		do { houses = try await API.houses() } catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
		await loadMembers()
	}

	/// A tapped push: the house it's about, on the screen that shows it.
	func openPush(_ kind: String, _ ids: PushIDs) async {
		if let recipe = ids.recipe {
			tabRequest = .recipes
			recipeRequest = recipe
			return
		}
		if ids.post != nil {
			tabRequest = .home
			return
		}
		guard let houseID = ids.house else { return }
		switch kind {
		case "invited":
			await load()
			tabRequest = .home
		case "join_approved":
			await joined(houseID)
			tabRequest = .home
		default:
			if let house = houses.first(where: { $0.id == houseID }) { await open(house) }
			if kind == "expiring" {
				tabRequest = .stock
			} else if kind == "join_request", let house = currentHouse, house.id == houseID {
				tabRequest = .home
				peopleOf = house
			}
		}
	}

	func signOut() async {
		await Push.shared.forget()
		await Accounts.logout()
		PhotoCache.shared.clear()
		WidgetSync.clear()
		LiveShopping.end()
		me = nil
		houses = []
		members = []
		invites = []
		store?.stopListening()
		store = nil
		phase = .signedOut
	}
}

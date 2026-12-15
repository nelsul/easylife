import EasyLifeKit
import Foundation

/// The signed-in person, their houses and which one is open. One for the whole app.
final class AppModel: ObservableObject {
	enum Phase { case loading, signedOut, signedIn }

	@Published private(set) var phase: Phase = .loading
	@Published private(set) var me: Person?
	@Published private(set) var houses: [House] = []
	@Published private(set) var members: [Member] = []
	@Published var error: String?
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
			(me, houses) = try await (person, list)
			phase = .signedIn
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

	func signOut() async {
		await Accounts.logout()
		me = nil
		houses = []
		members = []
		phase = .signedOut
	}
}

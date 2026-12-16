import EasyLifeKit
import Foundation

/// The open house's places, stock and shopping list, kept current: it listens to the house's live
/// changes and reloads the part that changed.
final class HouseStore: ObservableObject {
	let house: House
	@Published private(set) var locations: [Location] = []
	@Published private(set) var stock: [StockItem] = []
	@Published private(set) var list: [ListItem] = []
	@Published private(set) var expiringDays: Int
	@Published private(set) var loaded = false
	/// Receipts read but not yet reviewed, and this month's spending.
	@Published private(set) var drafts: [ReceiptDraft] = []
	@Published private(set) var spending: Spending?
	@Published var error: String?

	private var listening: Task<Void, Never>?

	init(house: House) {
		self.house = house
		expiringDays = house.expiringDays ?? 3
	}

	deinit { listening?.cancel() }

	var houseID: String { house.id }
	var lowOrExpiring: [StockItem] { stock.filter { $0.low || $0.expiring } }
	var toBuy: [ListItem] { list.filter { !$0.inCart } }
	var inCart: [ListItem] { list.filter(\.inCart) }

	func load() async {
		await reload("all")
		loaded = true
	}

	/// Starts following the house's live changes (while the app is in front).
	func listen() {
		guard listening == nil else { return }
		listening = Task { [weak self, houseID] in
			for await topic in houseEvents(houseID) {
				await self?.reload(topic)
			}
		}
	}

	func stopListening() {
		listening?.cancel()
		listening = nil
	}

	private func reload(_ topic: String) async {
		do {
			switch topic {
			case "stock":
				try await loadStock()
			case "list":
				list = try await API.list(of: houseID)
			case "purchases":
				try await loadReceipts()
			default:
				async let l = API.locations(of: houseID)
				async let s = API.stock(of: houseID)
				async let b = API.list(of: houseID)
				let (locs, st, li) = try await (l, s, b)
				(locations, stock, expiringDays, list) = (locs, st.items, st.expiringDays, li)
				try await loadReceipts()
			}
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
		WidgetSync.save(self)
		if topic == "list" || topic == "all" { LiveShopping.sync(house: house.name, list: list, started: false) }
	}

	private func loadReceipts() async throws {
		async let d = API.receiptDrafts(in: houseID)
		async let s = API.spending(of: houseID)
		(drafts, spending) = try await (d, s)
	}

	/// After a receipt is confirmed or discarded: drafts, spending, stock and list all moved.
	func receiptsChanged() async { await reload("all") }

	private func loadStock() async throws {
		async let l = API.locations(of: houseID)
		async let s = API.stock(of: houseID)
		let (locs, st) = try await (l, s)
		(locations, stock, expiringDays) = (locs, st.items, st.expiringDays)
	}

	/// Runs a change and reloads what it touched. The live event would too, a moment later; this
	/// keeps the screen right even without it.
	@discardableResult
	func run(_ topic: String, _ work: () async throws -> Void) async -> Bool {
		error = nil
		do {
			try await work()
			await reload(topic)
			return true
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			return false
		}
	}

	// Stock

	func save(_ item: StockItem) async -> Bool {
		await run("stock") {
			if item.id.isEmpty { _ = try await API.addStock(item, to: houseID) } else { _ = try await API.updateStock(item, in: houseID) }
		}
	}

	func setLow(_ item: StockItem, _ low: Bool) async {
		await run("stock") { _ = try await API.markLow(item.id, low, in: houseID) }
	}

	func delete(_ item: StockItem) async {
		await run("stock") { try await API.deleteStock(item.id, in: houseID) }
	}

	func putOnList(_ item: StockItem) async {
		await run("list") { try await API.stockToList(item.id, in: houseID) }
	}

	func putOnList(_ items: [StockItem]) async {
		await run("list") { for item in items { try await API.stockToList(item.id, in: houseID) } }
	}

	/// Is this stock item already on the list?
	func isOnList(_ item: StockItem) -> Bool { list.contains { $0.stockItemID == item.id } }

	// The shopping list

	func save(_ item: ListItem) async -> Bool {
		await run("list") {
			if item.id.isEmpty { _ = try await API.addToList(item, in: houseID) } else { _ = try await API.updateListItem(item, in: houseID) }
		}
	}

	/// Ticks an item at once on screen, then tells the API.
	func toggleCart(_ item: ListItem) async {
		if let i = list.firstIndex(where: { $0.id == item.id }) { list[i].inCart.toggle() }
		if !item.inCart { LiveShopping.sync(house: house.name, list: list, started: true) }
		await run("list") { try await API.setInCart(item.id, !item.inCart, in: houseID) }
	}

	func delete(_ item: ListItem) async {
		await run("list") { try await API.deleteListItem(item.id, in: houseID) }
	}

	func finishShopping(toStock: Bool) async {
		LiveShopping.end()
		await run(toStock ? "all" : "list") { try await API.finishShopping(in: houseID, toStock: toStock) }
	}

	// Places and settings

	func addLocation(_ name: String) async -> Bool {
		await run("stock") { _ = try await API.addLocation(named: name, to: houseID) }
	}

	func rename(_ location: Location, to name: String) async {
		await run("stock") { try await API.renameLocation(location.id, in: houseID, to: name) }
	}

	func delete(_ location: Location) async {
		await run("stock") { try await API.deleteLocation(location.id, in: houseID) }
	}

	func setExpiringDays(_ days: Int) async {
		await run("stock") { _ = try await API.setExpiringDays(days, for: houseID) }
	}

	func uploadPhoto(_ jpeg: Data) async throws -> ItemIcon {
		try await API.uploadPhoto(jpeg, to: houseID)
	}
}

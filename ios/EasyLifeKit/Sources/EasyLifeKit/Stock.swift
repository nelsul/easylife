import Foundation

/// The aisles items are grouped by (api/API.md, "Stock and the shopping list").
public enum ItemCategory: String, Codable, Sendable, CaseIterable, Identifiable {
	case produce, dairyEggs = "dairy_eggs", meatFish = "meat_fish", pantry, drinks, cleaning, hygiene, other
	public var id: String { rawValue }
}

/// How an item's quantity is counted.
public enum ItemUnit: String, Codable, Sendable, CaseIterable, Identifiable {
	case un, g, kg, ml, l, pack, box, dozen, can, bottle
	public var id: String { rawValue }
}

/// An item's picture: one of the app's food icons, an emoji, or a photo the person took.
public enum ItemIcon: Hashable, Sendable {
	case none
	case symbol(String)
	case emoji(String)
	case photo(String)

	public init(_ raw: String) {
		let parts = raw.split(separator: ":", maxSplits: 1).map(String.init)
		switch (parts.first, parts.count) {
		case ("icon", 2): self = .symbol(parts[1])
		case ("emoji", 2): self = .emoji(parts[1])
		case ("photo", 2): self = .photo(parts[1])
		default: self = .none
		}
	}

	public var raw: String {
		switch self {
		case .none: ""
		case .symbol(let name): "icon:\(name)"
		case .emoji(let e): "emoji:\(e)"
		case .photo(let id): "photo:\(id)"
		}
	}
}

/// Where items are kept. The fridge, freezer and pantry come with every house (named by the app);
/// people add their own places.
public struct Location: Codable, Sendable, Hashable, Identifiable {
	public enum Kind: String, Codable, Sendable { case fridge, freezer, pantry, custom }
	public let id: String
	public let kind: Kind
	public let name: String
}

/// What people type for a stock or list item; every field but the name is optional.
public struct ItemFields: Codable, Sendable, Hashable {
	public var name: String
	public var category: ItemCategory
	public var icon: String
	public var quantity: Double?
	public var unit: ItemUnit?

	public init(name: String = "", category: ItemCategory = .other, icon: ItemIcon = .none, quantity: Double? = nil, unit: ItemUnit? = nil) {
		self.name = name
		self.category = category
		self.icon = icon.raw
		self.quantity = quantity
		self.unit = unit
	}

	enum CodingKeys: String, CodingKey { case name, category, icon, quantity, unit }

	public init(from d: Decoder) throws {
		let c = try d.container(keyedBy: CodingKeys.self)
		name = try c.decode(String.self, forKey: .name)
		category = (try? c.decode(ItemCategory.self, forKey: .category)) ?? .other
		icon = try c.decodeIfPresent(String.self, forKey: .icon) ?? ""
		quantity = try c.decodeIfPresent(Double.self, forKey: .quantity)
		unit = try c.decodeIfPresent(String.self, forKey: .unit).flatMap(ItemUnit.init(rawValue:))
	}

	public func encode(to e: Encoder) throws {
		var c = e.container(keyedBy: CodingKeys.self)
		try c.encode(name, forKey: .name)
		try c.encode(category, forKey: .category)
		try c.encode(icon, forKey: .icon)
		try c.encode(quantity, forKey: .quantity)
		try c.encode(unit?.rawValue ?? "", forKey: .unit)
	}

	public var itemIcon: ItemIcon {
		get { ItemIcon(icon) }
		set { icon = newValue.raw }
	}
}

/// Something the house has.
public struct StockItem: Codable, Sendable, Hashable, Identifiable {
	public let id: String
	public var fields: ItemFields
	public var locationID: String?
	/// The expiry day, as the API writes it: "YYYY-MM-DD".
	public var expiresOn: String?
	public var minQuantity: Double?
	public var markedLow: Bool
	public let low: Bool
	public let expiring: Bool
	public let expired: Bool

	enum CodingKeys: String, CodingKey {
		case id, low, expiring, expired
		case locationID = "location_id", expiresOn = "expires_on", minQuantity = "min_quantity", markedLow = "marked_low"
	}

	public init(from d: Decoder) throws {
		let c = try d.container(keyedBy: CodingKeys.self)
		id = try c.decode(String.self, forKey: .id)
		fields = try ItemFields(from: d)
		locationID = try c.decodeIfPresent(String.self, forKey: .locationID)
		expiresOn = try c.decodeIfPresent(String.self, forKey: .expiresOn)
		minQuantity = try c.decodeIfPresent(Double.self, forKey: .minQuantity)
		markedLow = try c.decodeIfPresent(Bool.self, forKey: .markedLow) ?? false
		low = try c.decodeIfPresent(Bool.self, forKey: .low) ?? false
		expiring = try c.decodeIfPresent(Bool.self, forKey: .expiring) ?? false
		expired = try c.decodeIfPresent(Bool.self, forKey: .expired) ?? false
	}

	public func encode(to e: Encoder) throws {
		try fields.encode(to: e)
		var c = e.container(keyedBy: CodingKeys.self)
		try c.encode(locationID, forKey: .locationID)
		try c.encode(expiresOn, forKey: .expiresOn)
		try c.encode(minQuantity, forKey: .minQuantity)
		try c.encode(markedLow, forKey: .markedLow)
	}

	/// A new item, before it's sent.
	public init(fields: ItemFields, locationID: String? = nil, expiresOn: String? = nil, minQuantity: Double? = nil, markedLow: Bool = false) {
		id = ""
		self.fields = fields
		self.locationID = locationID
		self.expiresOn = expiresOn
		self.minQuantity = minQuantity
		self.markedLow = markedLow
		low = false
		expiring = false
		expired = false
	}

	/// The expiry day as a date (midnight, the device's calendar).
	public var expiryDate: Date? {
		get { expiresOn.flatMap { StockItem.day.date(from: $0) } }
		set { expiresOn = newValue.map { StockItem.day.string(from: $0) } }
	}

	static let day: DateFormatter = {
		let f = DateFormatter()
		f.calendar = Calendar(identifier: .gregorian)
		f.locale = Locale(identifier: "en_US_POSIX")
		f.dateFormat = "yyyy-MM-dd"
		return f
	}()
}

/// Something to buy.
public struct ListItem: Codable, Sendable, Hashable, Identifiable {
	public let id: String
	public var fields: ItemFields
	public var inCart: Bool
	public var stockItemID: String?
	public let addedBy: Person?

	enum CodingKeys: String, CodingKey { case id, inCart = "in_cart", stockItemID = "stock_item_id", addedBy = "added_by" }

	public init(from d: Decoder) throws {
		let c = try d.container(keyedBy: CodingKeys.self)
		id = try c.decode(String.self, forKey: .id)
		fields = try ItemFields(from: d)
		inCart = try c.decodeIfPresent(Bool.self, forKey: .inCart) ?? false
		stockItemID = try c.decodeIfPresent(String.self, forKey: .stockItemID)
		addedBy = try c.decodeIfPresent(Person.self, forKey: .addedBy)
	}

	public func encode(to e: Encoder) throws {
		try fields.encode(to: e)
		var c = e.container(keyedBy: CodingKeys.self)
		try c.encode(stockItemID, forKey: .stockItemID)
	}

	public init(fields: ItemFields, stockItemID: String? = nil) {
		id = ""
		self.fields = fields
		inCart = false
		self.stockItemID = stockItemID
		addedBy = nil
	}
}

/// The house's stock and its warning before expiry.
public struct StockList: Decodable, Sendable {
	public let items: [StockItem]
	public let expiringDays: Int
	enum CodingKeys: String, CodingKey { case items, expiringDays = "expiring_days" }
}

extension API {
	// Places

	public static func locations(of houseID: String) async throws -> [Location] {
		struct Out: Decodable { let locations: [Location] }
		return try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/locations"), as: Out.self).locations
	}

	public static func addLocation(named name: String, to houseID: String) async throws -> Location {
		try await HTTP.json(HTTP.request(base, "POST", "houses/\(houseID)/locations", body: HTTP.body(["name": name])))
	}

	public static func renameLocation(_ id: String, in houseID: String, to name: String) async throws {
		try await HTTP.send(HTTP.request(base, "PATCH", "houses/\(houseID)/locations/\(id)", body: HTTP.body(["name": name])))
	}

	public static func deleteLocation(_ id: String, in houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "houses/\(houseID)/locations/\(id)"))
	}

	// Stock

	public static func stock(of houseID: String) async throws -> StockList {
		try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/stock"))
	}

	public static func addStock(_ item: StockItem, to houseID: String) async throws -> StockItem {
		try await HTTP.json(HTTP.request(base, "POST", "houses/\(houseID)/stock", body: HTTP.body(item)))
	}

	public static func updateStock(_ item: StockItem, in houseID: String) async throws -> StockItem {
		try await HTTP.json(HTTP.request(base, "PUT", "houses/\(houseID)/stock/\(item.id)", body: HTTP.body(item)))
	}

	public static func markLow(_ itemID: String, _ low: Bool, in houseID: String) async throws -> StockItem {
		try await HTTP.json(HTTP.request(base, "POST", "houses/\(houseID)/stock/\(itemID)/low", body: HTTP.body(["low": low])))
	}

	public static func deleteStock(_ itemID: String, in houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "houses/\(houseID)/stock/\(itemID)"))
	}

	@discardableResult
	public static func stockToList(_ itemID: String, in houseID: String) async throws -> ListItem {
		try await HTTP.json(HTTP.request(base, "POST", "houses/\(houseID)/stock/\(itemID)/to-list", body: Data()))
	}

	// The shopping list

	public static func list(of houseID: String) async throws -> [ListItem] {
		struct Out: Decodable { let items: [ListItem] }
		return try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/list"), as: Out.self).items
	}

	public static func addToList(_ item: ListItem, in houseID: String) async throws -> ListItem {
		try await HTTP.json(HTTP.request(base, "POST", "houses/\(houseID)/list", body: HTTP.body(item)))
	}

	public static func updateListItem(_ item: ListItem, in houseID: String) async throws -> ListItem {
		try await HTTP.json(HTTP.request(base, "PUT", "houses/\(houseID)/list/\(item.id)", body: HTTP.body(item)))
	}

	public static func setInCart(_ itemID: String, _ inCart: Bool, in houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "POST", "houses/\(houseID)/list/\(itemID)/cart", body: HTTP.body(["in_cart": inCart])))
	}

	public static func deleteListItem(_ itemID: String, in houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "houses/\(houseID)/list/\(itemID)"))
	}

	/// Takes the cart off the list; with `toStock`, its items also go into the stock.
	@discardableResult
	public static func finishShopping(in houseID: String, toStock: Bool) async throws -> Int {
		struct Out: Decodable { let finished: Int }
		return try await HTTP.json(HTTP.request(base, "POST", "houses/\(houseID)/list/finish", body: HTTP.body(["to_stock": toStock])), as: Out.self).finished
	}

	/// Changes how many days before its expiry an item counts as expiring. Owner only.
	public static func setExpiringDays(_ days: Int, for houseID: String) async throws -> House {
		try await HTTP.json(HTTP.request(base, "PATCH", "houses/\(houseID)", body: HTTP.body(["expiring_days": days])))
	}

	// Photos

	/// Stores a JPEG (at most 1 MB; the app sends 512 px) and answers the icon that shows it.
	public static func uploadPhoto(_ jpeg: Data, to houseID: String) async throws -> ItemIcon {
		struct Out: Decodable { let icon: String }
		var r = HTTP.request(base, "POST", "houses/\(houseID)/photos", body: jpeg)
		r.setValue("image/jpeg", forHTTPHeaderField: "Content-Type")
		return ItemIcon(try await HTTP.json(r, as: Out.self).icon)
	}

	/// A photo's bytes. The API answers with a short-lived link, which URLSession follows.
	public static func photo(_ photoID: String, in houseID: String) async throws -> Data {
		try await HTTP.send(HTTP.request(base, "GET", "houses/\(houseID)/photos/\(photoID)"))
	}
}

/// Live changes to a house (Server-Sent Events, api/API.md "Live changes"): yields "stock",
/// "list" or "house" whenever someone changes that part. Reconnects until the task is cancelled.
public func houseEvents(_ houseID: String) -> AsyncStream<String> {
	AsyncStream { continuation in
		let task = Task {
			var wait: UInt64 = 1
			while !Task.isCancelled {
				do {
					var r = HTTP.request(API.base, "GET", "houses/\(houseID)/events")
					r.timeoutInterval = 90 // the server pings every 25 s
					r.setValue("text/event-stream", forHTTPHeaderField: "Accept")
					let (bytes, response) = try await URLSession.shared.bytes(for: r)
					guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
					wait = 1
					// After a reconnect, changes may have been missed: say so.
					continuation.yield("reconnected")
					for try await line in bytes.lines {
						if line.hasPrefix("event: ") { continuation.yield(String(line.dropFirst(7))) }
					}
				} catch {
					if Task.isCancelled { break }
				}
				try? await Task.sleep(nanoseconds: wait * 1_000_000_000)
				wait = min(wait * 2, 30)
			}
			continuation.finish()
		}
		continuation.onTermination = { _ in task.cancel() }
	}
}

/// An item seen in a photo, ready to add: `inStockID` is the stock item with the same name.
public struct StockSuggestion: Decodable, Sendable, Hashable, Identifiable {
	public var fields: ItemFields
	public var locationID: String?
	public let inStockID: String?
	public var id = UUID()

	enum CodingKeys: String, CodingKey { case locationID = "location_id", inStockID = "in_stock_id" }

	public init(from d: Decoder) throws {
		let c = try d.container(keyedBy: CodingKeys.self)
		fields = try ItemFields(from: d)
		locationID = try c.decodeIfPresent(String.self, forKey: .locationID)
		inStockID = try c.decodeIfPresent(String.self, forKey: .inStockID)
	}
}

extension API {
	/// Finds the items in a photo of the fridge, the pantry or the groceries. Adds nothing.
	public static func suggestStock(photo jpeg: Data, in houseID: String) async throws -> [StockSuggestion] {
		struct Out: Decodable { let items: [StockSuggestion] }
		var r = HTTP.request(base, "POST", "houses/\(houseID)/stock/photo", body: jpeg)
		r.setValue("image/jpeg", forHTTPHeaderField: "Content-Type")
		r.timeoutInterval = 90
		return try await HTTP.json(r, as: Out.self).items
	}

	/// Adds several stock items at once.
	public static func addStock(_ items: [StockItem], to houseID: String) async throws {
		struct In: Encodable { let items: [StockItem] }
		try await HTTP.send(HTTP.request(base, "POST", "houses/\(houseID)/stock/batch", body: HTTP.body(In(items: items))))
	}
}

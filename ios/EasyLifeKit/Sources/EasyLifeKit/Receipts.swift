import Foundation

/// A shop, known by its CNPJ when the receipt has one.
public struct Market: Codable, Sendable, Hashable {
	public let id: String?
	public let cnpj: String
	public let name: String
}

/// One item bought, as read from a receipt; the person reviews it before confirming.
public struct ReceiptLine: Codable, Sendable, Hashable, Identifiable {
	public var rawName: String
	public var fields: ItemFields
	public var unitPrice: Double?
	public var totalPrice: Double
	public var toStock: Bool
	/// Lines have no id of their own; the app keeps one while editing.
	public var id = UUID()

	enum CodingKeys: String, CodingKey { case rawName = "raw_name", unitPrice = "unit_price", totalPrice = "total_price", toStock = "to_stock" }

	public init(from d: Decoder) throws {
		let c = try d.container(keyedBy: CodingKeys.self)
		rawName = try c.decodeIfPresent(String.self, forKey: .rawName) ?? ""
		fields = try ItemFields(from: d)
		unitPrice = try c.decodeIfPresent(Double.self, forKey: .unitPrice)
		totalPrice = try c.decodeIfPresent(Double.self, forKey: .totalPrice) ?? 0
		toStock = try c.decodeIfPresent(Bool.self, forKey: .toStock) ?? true
	}

	public func encode(to e: Encoder) throws {
		try fields.encode(to: e)
		var c = e.container(keyedBy: CodingKeys.self)
		try c.encode(rawName, forKey: .rawName)
		try c.encode(unitPrice, forKey: .unitPrice)
		try c.encode(totalPrice, forKey: .totalPrice)
		try c.encode(toStock, forKey: .toStock)
	}
}

/// A receipt read and waiting for review (api/API.md, "Receipts").
public struct ReceiptDraft: Codable, Sendable, Identifiable {
	public let id: String
	public let source: String
	public let market: Market
	public let purchasedAt: Date?
	public let total: Double?
	public let hasPhoto: Bool
	public var lines: [ReceiptLine]
	public let createdBy: Person
	public let createdAt: Date

	enum CodingKeys: String, CodingKey {
		case id, source, market, total, lines
		case purchasedAt = "purchased_at", hasPhoto = "has_photo", createdBy = "created_by", createdAt = "created_at"
	}
}

/// A confirmed receipt.
public struct Purchase: Codable, Sendable, Hashable, Identifiable {
	public let id: String
	public let source: String
	public let market: Market
	public let purchasedAt: Date
	public let total: Double
	public let itemCount: Int
	public let createdBy: Person

	enum CodingKeys: String, CodingKey {
		case id, source, market, total
		case purchasedAt = "purchased_at", itemCount = "item_count", createdBy = "created_by"
	}
}

/// One line of a purchase.
public struct PurchaseItem: Decodable, Sendable, Hashable, Identifiable {
	public let rawName: String
	public let fields: ItemFields
	public let unitPrice: Double?
	public let totalPrice: Double
	public var id: String { rawName + fields.name + String(totalPrice) }

	enum CodingKeys: String, CodingKey { case rawName = "raw_name", unitPrice = "unit_price", totalPrice = "total_price" }

	public init(from d: Decoder) throws {
		let c = try d.container(keyedBy: CodingKeys.self)
		rawName = try c.decodeIfPresent(String.self, forKey: .rawName) ?? ""
		fields = try ItemFields(from: d)
		unitPrice = try c.decodeIfPresent(Double.self, forKey: .unitPrice)
		totalPrice = try c.decode(Double.self, forKey: .totalPrice)
	}
}

/// What a product cost in one purchase.
public struct PricePoint: Decodable, Sendable, Hashable, Identifiable {
	public let purchaseID: String
	public let market: Market
	public let purchasedAt: Date
	public let quantity: Double?
	public let unit: ItemUnit?
	public let unitPrice: Double?
	public let totalPrice: Double
	public var id: String { purchaseID + (market.id ?? market.name) }

	enum CodingKeys: String, CodingKey {
		case market, quantity, unit
		case purchaseID = "purchase_id", purchasedAt = "purchased_at", unitPrice = "unit_price", totalPrice = "total_price"
	}

	public init(from d: Decoder) throws {
		let c = try d.container(keyedBy: CodingKeys.self)
		purchaseID = try c.decode(String.self, forKey: .purchaseID)
		market = try c.decode(Market.self, forKey: .market)
		purchasedAt = try c.decode(Date.self, forKey: .purchasedAt)
		quantity = try c.decodeIfPresent(Double.self, forKey: .quantity)
		unit = try c.decodeIfPresent(String.self, forKey: .unit).flatMap(ItemUnit.init(rawValue:))
		unitPrice = try c.decodeIfPresent(Double.self, forKey: .unitPrice)
		totalPrice = try c.decode(Double.self, forKey: .totalPrice)
	}
}

/// A product the house bought, with its latest price at each market (cheapest first).
public struct ProductPrices: Decodable, Sendable, Hashable, Identifiable {
	public let name: String
	public let category: ItemCategory
	public let icon: String
	public let markets: [PricePoint]
	public var id: String { name.lowercased() }

	enum CodingKeys: String, CodingKey { case name, category, icon, markets }

	public init(from d: Decoder) throws {
		let c = try d.container(keyedBy: CodingKeys.self)
		name = try c.decode(String.self, forKey: .name)
		category = (try? c.decode(ItemCategory.self, forKey: .category)) ?? .other
		icon = try c.decodeIfPresent(String.self, forKey: .icon) ?? ""
		markets = try c.decodeIfPresent([PricePoint].self, forKey: .markets) ?? []
	}
}

/// What the house spent in a month.
public struct Spending: Decodable, Sendable {
	public let month: String
	public let total: Double
	public let purchases: Int
	public let markets: Int
}

extension API {
	/// Sends a receipt photo (a JPEG of at most 4 MB) to be read. Takes a few seconds.
	public static func readReceipt(photo jpeg: Data, in houseID: String) async throws -> ReceiptDraft {
		var r = HTTP.request(base, "POST", "houses/\(houseID)/receipts/photo", body: jpeg)
		r.setValue("image/jpeg", forHTTPHeaderField: "Content-Type")
		r.timeoutInterval = 90
		return try await HTTP.json(r)
	}

	/// Reads the receipt behind an NFC-e QR code (its link).
	public static func readReceipt(nfce url: String, in houseID: String) async throws -> ReceiptDraft {
		var r = HTTP.request(base, "POST", "houses/\(houseID)/receipts/nfce", body: try HTTP.body(["url": url]))
		r.timeoutInterval = 90
		return try await HTTP.json(r)
	}

	public static func receiptDrafts(in houseID: String) async throws -> [ReceiptDraft] {
		struct Out: Decodable { let drafts: [ReceiptDraft] }
		return try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/receipts"), as: Out.self).drafts
	}

	/// The photo of a draft still waiting for review.
	public static func receiptPhoto(_ draftID: String, in houseID: String) async throws -> Data {
		try await HTTP.send(HTTP.request(base, "GET", "houses/\(houseID)/receipts/\(draftID)/photo"))
	}

	public static func discardReceipt(_ draftID: String, in houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "houses/\(houseID)/receipts/\(draftID)"))
	}

	/// Confirms a reviewed draft: it becomes a purchase, and its lines marked "to stock" go into the
	/// stock and leave the shopping list.
	public static func confirmReceipt(_ draftID: String, in houseID: String, marketName: String, purchasedAt: Date?, lines: [ReceiptLine]) async throws -> Purchase {
		struct In: Encodable {
			let market_name: String
			let purchased_at: String?
			let lines: [ReceiptLine]
		}
		let date = purchasedAt.map { $0.formatted(Date.ISO8601FormatStyle()) }
		return try await HTTP.json(HTTP.request(base, "POST", "houses/\(houseID)/receipts/\(draftID)/confirm",
			body: HTTP.body(In(market_name: marketName, purchased_at: date, lines: lines))))
	}

	public static func purchases(of houseID: String) async throws -> [Purchase] {
		struct Out: Decodable { let purchases: [Purchase] }
		return try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/purchases"), as: Out.self).purchases
	}

	public static func purchase(_ id: String, in houseID: String) async throws -> (Purchase, [PurchaseItem]) {
		struct Out: Decodable { let purchase: Purchase; let items: [PurchaseItem] }
		let out = try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/purchases/\(id)"), as: Out.self)
		return (out.purchase, out.items)
	}

	public static func products(of houseID: String, matching query: String = "") async throws -> [ProductPrices] {
		struct Out: Decodable { let products: [ProductPrices] }
		var r = HTTP.request(base, "GET", "houses/\(houseID)/prices")
		r.url = r.url.map { url in
			var c = URLComponents(url: url, resolvingAgainstBaseURL: false)!
			c.queryItems = [URLQueryItem(name: "q", value: query)]
			return c.url!
		}
		return try await HTTP.json(r, as: Out.self).products
	}

	public static func priceHistory(of name: String, in houseID: String) async throws -> [PricePoint] {
		struct Out: Decodable { let prices: [PricePoint] }
		var r = HTTP.request(base, "GET", "houses/\(houseID)/prices/history")
		r.url = r.url.map { url in
			var c = URLComponents(url: url, resolvingAgainstBaseURL: false)!
			c.queryItems = [URLQueryItem(name: "name", value: name)]
			return c.url!
		}
		return try await HTTP.json(r, as: Out.self).prices
	}

	/// What the house spent in the month of `date` ("YYYY-MM" on the server's calendar).
	public static func spending(of houseID: String, in date: Date = .now) async throws -> Spending {
		let month = date.formatted(.iso8601.year().month())
		var r = HTTP.request(base, "GET", "houses/\(houseID)/spending")
		r.url = r.url.map { url in
			var c = URLComponents(url: url, resolvingAgainstBaseURL: false)!
			c.queryItems = [URLQueryItem(name: "month", value: month)]
			return c.url!
		}
		return try await HTTP.json(r)
	}
}

import Foundation

/// The shopping list priced from the price base (api/API.md, "The price base"): where each item
/// is cheapest, what the list costs at each market, and the estimate.
public struct ListPrices: Decodable, Sendable, Hashable {
	public struct Market: Decodable, Sendable, Hashable {
		public let id: String?
		public let name: String
	}

	public struct Price: Decodable, Sendable, Hashable {
		public let market: Market
		public let price: Double
		public let unit: String
		public let samples: Int
	}

	public struct Item: Decodable, Sendable, Hashable, Identifiable {
		public let itemID: String
		public let product: String
		/// The estimated cost of the amount on the list, at the cheapest market.
		public let cost: Double
		/// Cheapest first.
		public let markets: [Price]
		public var id: String { itemID }

		enum CodingKeys: String, CodingKey { case product, cost, markets, itemID = "item_id" }
	}

	public struct Total: Decodable, Sendable, Hashable {
		public let market: Market
		public let total: Double
		public let covered: Int
	}

	/// The cost buying each item where it's cheapest, for the `covered` items of `of`.
	public let estimate: Double
	public let covered: Int
	public let of: Int
	public let items: [Item]
	/// The best single market first: the most items, then the lowest total.
	public let markets: [Total]

	public func item(_ id: String) -> Item? { items.first { $0.itemID == id } }
}

extension API {
	public static func listPrices(for houseID: String) async throws -> ListPrices {
		try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/list/prices"))
	}
}

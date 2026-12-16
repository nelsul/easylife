import Foundation
#if canImport(ActivityKit)
import ActivityKit
#endif

/// What the widgets show, written by the app into the App Group whenever the open house changes:
/// the widgets never call the API or hold the session.
nonisolated struct WidgetSnapshot: Codable, Sendable {
	struct Item: Codable, Sendable, Hashable {
		var name: String
		/// The item's icon as the API writes it ("icon:milk", "emoji:🍓", "photo:…").
		var icon: String
		/// ItemCategory's raw value.
		var category: String
		/// The expiry date (YYYY-MM-DD), for expiring items.
		var expiresOn: String?
		var expired = false
	}

	var houseName: String
	/// Still to buy, in the list's order (the first few).
	var toBuy: [Item]
	var toBuyCount: Int
	var inCartCount: Int
	/// Expiring or expired, soonest first (the first few).
	var expiring: [Item]
	var expiringCount: Int
	var spendingTotal: Double?
	var purchases: Int
	var updatedAt: Date
}

/// The App Group the app and its widgets share (approved by Nelson).
nonisolated enum SharedStore {
	static let appGroup = "group.com.nelsul.easylife"

	private static var file: URL? {
		FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: appGroup)?.appending(path: "widget-snapshot.json")
	}

	static func load() -> WidgetSnapshot? {
		guard let file, let data = try? Data(contentsOf: file) else { return nil }
		return try? JSONDecoder().decode(WidgetSnapshot.self, from: data)
	}

	static func save(_ snapshot: WidgetSnapshot?) {
		guard let file else { return }
		if let snapshot, let data = try? JSONEncoder().encode(snapshot) {
			try? data.write(to: file, options: .atomic)
		} else {
			try? FileManager.default.removeItem(at: file)
		}
	}
}

#if canImport(ActivityKit)
/// The shopping trip on the lock screen and in the Dynamic Island.
@available(iOS 16.1, *)
nonisolated struct ShoppingActivityAttributes: ActivityAttributes {
	struct ContentState: Codable, Hashable {
		var toBuy: Int
		var inCart: Int
		/// The next few items still to buy.
		var next: [String]
	}

	var houseName: String
}
#endif

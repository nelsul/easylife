import EasyLifeKit
import Foundation
import WidgetKit

/// Keeps the widgets' snapshot of the open house current (Shared/WidgetData.swift).
enum WidgetSync {
	static func save(_ store: HouseStore) {
		let toBuy = store.toBuy
		let expiring = store.stock.filter(\.expiring).sorted { ($0.expiresOn ?? "") < ($1.expiresOn ?? "") }
		let snapshot = WidgetSnapshot(
			houseName: store.house.name,
			toBuy: toBuy.prefix(8).map { WidgetSnapshot.Item(name: $0.fields.name, icon: $0.fields.icon, category: $0.fields.category.rawValue) },
			toBuyCount: toBuy.count,
			inCartCount: store.inCart.count,
			expiring: expiring.prefix(6).map {
				WidgetSnapshot.Item(name: $0.fields.name, icon: $0.fields.icon, category: $0.fields.category.rawValue, expiresOn: $0.expiresOn, expired: $0.expired)
			},
			expiringCount: expiring.count,
			spendingTotal: store.spending?.total,
			purchases: store.spending?.purchases ?? 0,
			updatedAt: Date())
		SharedStore.save(snapshot)
		WidgetCenter.shared.reloadAllTimelines()
	}

	/// On sign-out the widgets show nothing of the house.
	static func clear() {
		SharedStore.save(nil)
		WidgetCenter.shared.reloadAllTimelines()
	}
}

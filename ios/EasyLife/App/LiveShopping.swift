import ActivityKit
import EasyLifeKit
import Foundation

/// The shopping trip as a Live Activity: it starts when the person puts the first item in the
/// cart, follows the list while the app sees it change, and ends when they finish shopping or
/// the list empties.
enum LiveShopping {
	/// After the list changed. `started`: the person just put something in the cart here.
	static func sync(house: String, list: [ListItem], started: Bool) {
		guard #available(iOS 16.2, *) else { return }
		let toBuy = list.filter { !$0.inCart }
		let inCart = list.count - toBuy.count
		let state = ShoppingActivityAttributes.ContentState(toBuy: toBuy.count, inCart: inCart, next: toBuy.prefix(3).map(\.fields.name))
		let content = ActivityContent(state: state, staleDate: nil)
		if !Activity<ShoppingActivityAttributes>.activities.isEmpty {
			let ending = list.isEmpty || (toBuy.isEmpty && inCart == 0)
			// Looked up again off the main actor: an Activity isn't Sendable.
			Task.detached {
				for activity in Activity<ShoppingActivityAttributes>.activities {
					if ending { await activity.end(content, dismissalPolicy: .immediate) } else { await activity.update(content) }
				}
			}
		} else if started, inCart > 0, ActivityAuthorizationInfo().areActivitiesEnabled {
			_ = try? Activity.request(attributes: ShoppingActivityAttributes(houseName: house), content: content)
		}
	}

	/// After finishing the trip.
	static func end() {
		guard #available(iOS 16.2, *) else { return }
		Task.detached {
			for activity in Activity<ShoppingActivityAttributes>.activities {
				await activity.end(nil, dismissalPolicy: .immediate)
			}
		}
	}
}

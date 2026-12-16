import AppIntents
import EasyLifeKit
import Foundation

/// The house Siri and Shortcuts act on: the one open in the app (or the first).
enum IntentHouse {
	struct NotSignedIn: Error, CustomLocalizedStringResourceConvertible {
		var localizedStringResource: LocalizedStringResource { "Open EasyLife and sign in first." }
	}

	struct NoHouse: Error, CustomLocalizedStringResourceConvertible {
		var localizedStringResource: LocalizedStringResource { "Create or join a house in EasyLife first." }
	}

	static func current() async throws -> House {
		guard TokenStore.shared.token != nil else { throw NotSignedIn() }
		let houses = try await API.houses()
		let id = UserDefaults.standard.string(forKey: "currentHouseID")
		guard let house = houses.first(where: { $0.id == id }) ?? houses.first else { throw NoHouse() }
		return house
	}
}

/// "Add to the list": Siri asks what, and it goes on the open house's shopping list.
struct AddToListIntent: AppIntent {
	static let title: LocalizedStringResource = "Add to the shopping list"
	static let description = IntentDescription("Adds an item to the shopping list of the house open in EasyLife.")

	@Parameter(title: "Item", requestValueDialog: "What should I add?")
	var item: String

	static var parameterSummary: some ParameterSummary {
		Summary("Add \(\.$item) to the shopping list")
	}

	func perform() async throws -> some IntentResult & ProvidesDialog {
		let house = try await IntentHouse.current()
		let words = item.split(whereSeparator: \.isWhitespace).joined(separator: " ")
		let name = words.prefix(1).uppercased() + words.dropFirst()
		let fields = await MainActor.run {
			let icon = FoodIcon.suggestion(for: name)
			return ItemFields(name: name, category: icon?.category ?? .other, icon: icon.map { ItemIcon("icon:\($0.name)") } ?? .none)
		}
		_ = try await API.addToList(ListItem(fields: fields), in: house.id)
		return .result(dialog: "\(name) is on the \(house.name) list.")
	}
}

/// A built-in place of the house.
enum StockPlace: String, AppEnum {
	case fridge, freezer, pantry

	static let typeDisplayRepresentation: TypeDisplayRepresentation = "Place"
	// In Portuguese these carry their article ("na geladeira", "no freezer"), so the Siri phrase
	// "O que tem ${place}" reads right for each.
	static let caseDisplayRepresentations: [StockPlace: DisplayRepresentation] = [
		.fridge: "the fridge", .freezer: "the freezer", .pantry: "the pantry",
	]

	var kind: Location.Kind {
		switch self {
		case .fridge: .fridge
		case .freezer: .freezer
		case .pantry: .pantry
		}
	}
}

/// "What's in the fridge?": the stock in one place, read out.
struct WhatsInStockIntent: AppIntent {
	static let title: LocalizedStringResource = "What's at home"
	static let description = IntentDescription("Says what the house has in the fridge, the freezer or the pantry.")

	@Parameter(title: "Place", default: .fridge)
	var place: StockPlace

	static var parameterSummary: some ParameterSummary {
		Summary("What's in \(\.$place)")
	}

	func perform() async throws -> some IntentResult & ProvidesDialog {
		let house = try await IntentHouse.current()
		async let places = API.locations(of: house.id)
		async let stock = API.stock(of: house.id)
		let (locs, list) = try await (places, stock)
		let ids = Set(locs.filter { $0.kind == place.kind }.map(\.id))
		let names = list.items.filter { $0.locationID.map(ids.contains) ?? false }.map(\.fields.name)
		let all = ListFormatter.localizedString(byJoining: names)
		// Whole sentences per place: Portuguese says "na geladeira" but "no freezer".
		switch (place, names.isEmpty) {
		case (.fridge, true): return .result(dialog: "There's nothing in the fridge, as far as EasyLife knows.")
		case (.freezer, true): return .result(dialog: "There's nothing in the freezer, as far as EasyLife knows.")
		case (.pantry, true): return .result(dialog: "There's nothing in the pantry, as far as EasyLife knows.")
		case (.fridge, false): return .result(dialog: "In the fridge: \(all).")
		case (.freezer, false): return .result(dialog: "In the freezer: \(all).")
		case (.pantry, false): return .result(dialog: "In the pantry: \(all).")
		}
	}
}

/// "What do I need to buy?": the shopping list, read out.
struct ShoppingListIntent: AppIntent {
	static let title: LocalizedStringResource = "What's on the shopping list"
	static let description = IntentDescription("Says what's still to buy on the house's shopping list.")

	func perform() async throws -> some IntentResult & ProvidesDialog {
		let house = try await IntentHouse.current()
		let names = try await API.list(of: house.id).filter { !$0.inCart }.map(\.fields.name)
		if names.isEmpty {
			return .result(dialog: "The \(house.name) list is empty.")
		}
		return .result(dialog: "To buy: \(ListFormatter.localizedString(byJoining: names)).")
	}
}

/// The phrases Siri knows without setup (in English and Portuguese: AppShortcuts.xcstrings).
struct EasyLifeShortcuts: AppShortcutsProvider {
	static var appShortcuts: [AppShortcut] {
		AppShortcut(intent: AddToListIntent(), phrases: [
			"Add to the list in \(.applicationName)",
			"Add to my \(.applicationName) shopping list",
		])
		AppShortcut(intent: WhatsInStockIntent(), phrases: [
			"What's in \(\.$place) in \(.applicationName)",
			"What do I have in \(\.$place) in \(.applicationName)",
		])
		AppShortcut(intent: ShoppingListIntent(), phrases: [
			"What's on my \(.applicationName) list",
			"What do I need to buy in \(.applicationName)",
		])
	}
}

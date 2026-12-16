import EasyLifeKit
import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif

/// Suggests an item's icon and category with the on-device model (iOS 26+, Apple Intelligence
/// on): nothing leaves the phone. Used when the name matches no icon by its words.
enum OnDeviceSuggest {
	struct Guess {
		let category: ItemCategory
		let icon: FoodIcon?
	}

	static var isAvailable: Bool {
		#if canImport(FoundationModels)
		if #available(iOS 26, *) { return SystemLanguageModel.default.availability == .available }
		#endif
		return false
	}

	static func guess(_ name: String) async -> Guess? {
		#if canImport(FoundationModels)
		if #available(iOS 26, *) { return await Model.guess(name) }
		#endif
		return nil
	}
}

#if canImport(FoundationModels)
@available(iOS 26, *)
private enum Model {
	@Generable
	enum Category: String {
		case produce, dairyEggs, meatFish, pantry, drinks, cleaning, hygiene, other
	}

	@Generable
	struct Answer {
		// Generated first: saying what the item is before sorting it makes the small model sort
		// better ("Amaciante" is fabric softener, so cleaning).
		@Guide(description: "What the item is, in plain English, in a few words (e.g. Amaciante: fabric softener; Guaraná: a Brazilian soda)")
		var what: String
		@Guide(description: "The grocery category the item belongs to")
		var category: Category
		@Guide(description: "The name of the icon that fits the item best, from the list given, or an empty string when none fits")
		var icon: String
	}

	static func guess(_ name: String) async -> OnDeviceSuggest.Guess? {
		let icons = FoodIcon.all.map(\.name).joined(separator: ", ")
		let session = LanguageModelSession(instructions: """
			You sort grocery and household items for a shopping app in Brazil. Item names are often in \
			Brazilian Portuguese. Categories: produce (fruit, vegetables, herbs), dairyEggs (milk, cheese, \
			yogurt, butter, eggs), meatFish (beef cuts like picanha and alcatra, chicken, pork, fish, \
			sausages), pantry (rice, beans, pasta, flour, oil, sauces, snacks, coffee, spices), drinks \
			(water, juice, soda, beer, wine), cleaning (detergent, bleach, fabric softener or amaciante, \
			sponges, trash bags), hygiene (soap, shampoo, toothpaste, deodorant, diapers), other. \
			For the icon, answer one name from this list, exactly as written, or an empty string: \(icons).
			""")
		guard let answer = try? await session.respond(to: "Item: \(name)", generating: Answer.self).content else { return nil }
		let raw = answer.category.rawValue
		let category = ItemCategory(rawValue: raw == "dairyEggs" ? "dairy_eggs" : raw == "meatFish" ? "meat_fish" : raw) ?? .other
		// The model sometimes adds words around the name ("beef (Beef)"): keep the first word.
		let iconName = answer.icon.lowercased().split(whereSeparator: { !$0.isLetter && $0 != "_" }).first.map(String.init) ?? ""
		// An icon counts only when the model's own description names it ("beef cut" → beef):
		// otherwise the category alone is safer than a wrong picture.
		let what = answer.what.lowercased()
		let icon = FoodIcon.all.first { $0.name == iconName && (what.contains($0.en.lowercased()) || what.contains($0.name.replacingOccurrences(of: "_", with: " "))) }
		return OnDeviceSuggest.Guess(category: category, icon: icon)
	}
}
#endif

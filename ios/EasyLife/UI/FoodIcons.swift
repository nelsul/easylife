import EasyLifeKit
import SwiftUI
import UIKit

/// One of the app's food icons (design/icons, copied into the asset catalog by
/// scripts/sync-icons.sh as "icon-<name>"), with its category and its names for search.
struct FoodIcon: Identifiable, Hashable {
	let name: String
	let category: ItemCategory
	let pt: String
	let en: String
	var id: String { name }

	/// The name in the app's language.
	var title: String { Lang.portuguese ? pt : en }

	/// Does this icon match a search, in either language, ignoring accents and case?
	func matches(_ query: String) -> Bool {
		let q = query.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil)
		return [pt, en, name].contains { $0.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil).contains(q) }
	}

	static let all: [FoodIcon] = [
		.init(name: "tomato", category: .produce, pt: "Tomate", en: "Tomato"),
		.init(name: "banana", category: .produce, pt: "Banana", en: "Banana"),
		.init(name: "apple", category: .produce, pt: "Maçã", en: "Apple"),
		.init(name: "orange", category: .produce, pt: "Laranja", en: "Orange"),
		.init(name: "lime", category: .produce, pt: "Limão", en: "Lime"),
		.init(name: "carrot", category: .produce, pt: "Cenoura", en: "Carrot"),
		.init(name: "lettuce", category: .produce, pt: "Alface", en: "Lettuce"),
		.init(name: "onion", category: .produce, pt: "Cebola", en: "Onion"),
		.init(name: "garlic", category: .produce, pt: "Alho", en: "Garlic"),
		.init(name: "potato", category: .produce, pt: "Batata", en: "Potato"),
		.init(name: "avocado", category: .produce, pt: "Abacate", en: "Avocado"),
		.init(name: "strawberry", category: .produce, pt: "Morango", en: "Strawberry"),
		.init(name: "milk", category: .dairyEggs, pt: "Leite", en: "Milk"),
		.init(name: "eggs", category: .dairyEggs, pt: "Ovos", en: "Eggs"),
		.init(name: "cheese", category: .dairyEggs, pt: "Queijo", en: "Cheese"),
		.init(name: "yogurt", category: .dairyEggs, pt: "Iogurte", en: "Yogurt"),
		.init(name: "butter", category: .dairyEggs, pt: "Manteiga", en: "Butter"),
		.init(name: "chicken", category: .meatFish, pt: "Frango", en: "Chicken"),
		.init(name: "beef", category: .meatFish, pt: "Carne", en: "Beef"),
		.init(name: "fish", category: .meatFish, pt: "Peixe", en: "Fish"),
		.init(name: "rice", category: .pantry, pt: "Arroz", en: "Rice"),
		.init(name: "beans", category: .pantry, pt: "Feijão", en: "Beans"),
		.init(name: "pasta", category: .pantry, pt: "Macarrão", en: "Pasta"),
		.init(name: "bread", category: .pantry, pt: "Pão", en: "Bread"),
		.init(name: "coffee", category: .pantry, pt: "Café", en: "Coffee"),
		.init(name: "sugar", category: .pantry, pt: "Açúcar", en: "Sugar"),
		.init(name: "oil", category: .pantry, pt: "Óleo", en: "Oil"),
		.init(name: "flour", category: .pantry, pt: "Farinha", en: "Flour"),
		.init(name: "water", category: .drinks, pt: "Água", en: "Water"),
		.init(name: "juice", category: .drinks, pt: "Suco", en: "Juice"),
		.init(name: "detergent", category: .cleaning, pt: "Detergente", en: "Detergent"),
		.init(name: "sponge", category: .cleaning, pt: "Esponja", en: "Sponge"),
		.init(name: "toilet_paper", category: .hygiene, pt: "Papel higiênico", en: "Toilet paper"),
		.init(name: "soap", category: .hygiene, pt: "Sabonete", en: "Soap"),
		.init(name: "toothpaste", category: .hygiene, pt: "Pasta de dente", en: "Toothpaste"),
		.init(name: "box", category: .other, pt: "Outros", en: "Other"),
	]

	static func named(_ name: String) -> FoodIcon? { all.first { $0.name == name } }

	/// The icon whose name best fits what the person typed, to fill in a new item.
	static func suggestion(for itemName: String) -> FoodIcon? {
		let words = itemName.split(separator: " ").map(String.init)
		guard let first = words.first, first.count >= 3 else { return nil }
		return all.first { $0.matches(first) } ?? words.dropFirst().lazy.compactMap { w in w.count >= 3 ? all.first { $0.matches(w) } : nil }.first
	}
}

/// Whether the app is showing itself in Portuguese.
enum Lang {
	static var portuguese: Bool { Bundle.main.preferredLocalizations.first?.hasPrefix("pt") == true }
}

extension ItemCategory {
	var title: LocalizedStringKey {
		switch self {
		case .produce: "Produce"
		case .dairyEggs: "Dairy and eggs"
		case .meatFish: "Meat and fish"
		case .pantry: "Pantry"
		case .drinks: "Drinks"
		case .cleaning: "Cleaning"
		case .hygiene: "Hygiene"
		case .other: "Other"
		}
	}

	/// The tile behind the category's icons.
	var tint: Color {
		switch self {
		case .produce: Color(light: 0xDDF2E6, dark: 0x1E3A2D)
		case .dairyEggs, .drinks: Color(light: 0xDCEBF8, dark: 0x1C2D3C)
		case .meatFish: Color(light: 0xFBE5DA, dark: 0x3A2620)
		case .pantry: Color(light: 0xF4ECDC, dark: 0x332D20)
		case .cleaning, .hygiene: Color(light: 0xE6EEF0, dark: 0x22302F)
		case .other: Color(light: 0xEEF0EC, dark: 0x262B28)
		}
	}
}

extension ItemUnit {
	var title: LocalizedStringKey {
		switch self {
		case .un: "units"
		case .g: "g"
		case .kg: "kg"
		case .ml: "ml"
		case .l: "L"
		case .pack: "packs"
		case .box: "boxes"
		case .dozen: "dozen"
		case .can: "cans"
		case .bottle: "bottles"
		}
	}
}

extension Location {
	var title: LocalizedStringKey {
		switch kind {
		case .fridge: "Fridge"
		case .freezer: "Freezer"
		case .pantry: "Pantry"
		case .custom: LocalizedStringKey(stringLiteral: name)
		}
	}
}

/// "2 L", "500 g", "3": an item's amount, or nothing.
func amount(_ quantity: Double?, _ unit: ItemUnit?) -> String? {
	guard let quantity else { return nil }
	let number = quantity.formatted(.number.precision(.fractionLength(0...2)))
	guard let unit else { return number }
	let short: [ItemUnit: String] = [.g: "g", .kg: "kg", .ml: "ml", .l: "L", .un: Lang.portuguese ? "un" : "pcs",
		.pack: Lang.portuguese ? "pct" : "pk", .box: Lang.portuguese ? "cx" : "box", .dozen: Lang.portuguese ? "dz" : "doz",
		.can: Lang.portuguese ? "lata" : "can", .bottle: Lang.portuguese ? "gf" : "btl"]
	return "\(number) \(short[unit] ?? unit.rawValue)"
}

/// An item's picture on its category's tile: a food icon, an emoji or the person's photo.
struct ItemIconView: View {
	let icon: ItemIcon
	let category: ItemCategory
	let houseID: String
	var size: CGFloat = 40

	var body: some View {
		ZStack {
			RoundedRectangle(cornerRadius: size * 0.3, style: .continuous).fill(category.tint)
			switch icon {
			case .symbol(let name) where UIImage(named: "icon-\(name)") != nil:
				Image("icon-\(name)").resizable().scaledToFit().frame(width: size * 0.72, height: size * 0.72)
			case .emoji(let e):
				Text(verbatim: e).font(.system(size: size * 0.55))
			case .photo(let id):
				HousePhoto(houseID: houseID, photoID: id)
					.frame(width: size, height: size)
					.clipShape(RoundedRectangle(cornerRadius: size * 0.3, style: .continuous))
			default:
				let fallback = FoodIcon.all.first { $0.category == category && category == .other } ?? FoodIcon.named("box")!
				Image("icon-\(fallback.name)").resizable().scaledToFit().frame(width: size * 0.6, height: size * 0.6).opacity(0.6)
			}
		}
		.frame(width: size, height: size)
		.accessibilityHidden(true)
	}
}

/// A photo of the house's, loaded with the session and kept in memory.
struct HousePhoto: View {
	let houseID: String
	let photoID: String
	@State private var image: UIImage?

	var body: some View {
		ZStack {
			if let image {
				Image(uiImage: image).resizable().scaledToFill()
			} else {
				Color.clear
			}
		}
		.task(id: photoID) { image = await PhotoCache.shared.image(photoID, in: houseID) }
	}
}

/// Photos already loaded, by id. They never change: a new picture gets a new id.
@MainActor
final class PhotoCache {
	static let shared = PhotoCache()
	private var images: [String: UIImage] = [:]

	func image(_ id: String, in houseID: String) async -> UIImage? {
		if let hit = images[id] { return hit }
		guard let data = try? await API.photo(id, in: houseID), let image = UIImage(data: data) else { return nil }
		images[id] = image
		return image
	}

	func put(_ image: UIImage, for id: String) { images[id] = image }

	func statusImage(_ id: String) async -> UIImage? {
		if let hit = images[id] { return hit }
		guard let data = try? await API.statusPhoto(id), let image = UIImage(data: data) else { return nil }
		images[id] = image
		return image
	}

	func recipeImage(_ id: String, of recipeID: String) async -> UIImage? {
		if let hit = images[id] { return hit }
		guard let data = try? await API.recipePhoto(id, of: recipeID), let image = UIImage(data: data) else { return nil }
		images[id] = image
		return image
	}
}

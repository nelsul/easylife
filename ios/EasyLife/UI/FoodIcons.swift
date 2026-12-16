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
		.init(name: "grape", category: .produce, pt: "Uva", en: "Grape"),
		.init(name: "pineapple", category: .produce, pt: "Abacaxi", en: "Pineapple"),
		.init(name: "watermelon", category: .produce, pt: "Melancia", en: "Watermelon"),
		.init(name: "mango", category: .produce, pt: "Manga", en: "Mango"),
		.init(name: "papaya", category: .produce, pt: "Mamão", en: "Papaya"),
		.init(name: "bell_pepper", category: .produce, pt: "Pimentão", en: "Bell pepper"),
		.init(name: "cucumber", category: .produce, pt: "Pepino", en: "Cucumber"),
		.init(name: "corn", category: .produce, pt: "Milho", en: "Corn"),
		.init(name: "broccoli", category: .produce, pt: "Brócolis", en: "Broccoli"),
		.init(name: "pumpkin", category: .produce, pt: "Abóbora", en: "Pumpkin"),
		.init(name: "cassava", category: .produce, pt: "Mandioca", en: "Cassava"),
		.init(name: "cream", category: .dairyEggs, pt: "Creme de leite", en: "Cream"),
		.init(name: "condensed_milk", category: .dairyEggs, pt: "Leite condensado", en: "Condensed milk"),
		.init(name: "pork", category: .meatFish, pt: "Carne de porco", en: "Pork"),
		.init(name: "sausage", category: .meatFish, pt: "Linguiça", en: "Sausage"),
		.init(name: "ham", category: .meatFish, pt: "Presunto", en: "Ham"),
		.init(name: "shrimp", category: .meatFish, pt: "Camarão", en: "Shrimp"),
		.init(name: "cookies", category: .pantry, pt: "Biscoito", en: "Cookies"),
		.init(name: "chocolate", category: .pantry, pt: "Chocolate", en: "Chocolate"),
		.init(name: "tomato_sauce", category: .pantry, pt: "Molho de tomate", en: "Tomato sauce"),
		.init(name: "salt", category: .pantry, pt: "Sal", en: "Salt"),
		.init(name: "tea", category: .pantry, pt: "Chá", en: "Tea"),
		.init(name: "honey", category: .pantry, pt: "Mel", en: "Honey"),
		.init(name: "cereal", category: .pantry, pt: "Cereal", en: "Cereal"),
		.init(name: "soda", category: .drinks, pt: "Refrigerante", en: "Soda"),
		.init(name: "beer", category: .drinks, pt: "Cerveja", en: "Beer"),
		.init(name: "wine", category: .drinks, pt: "Vinho", en: "Wine"),
		.init(name: "bleach", category: .cleaning, pt: "Água sanitária", en: "Bleach"),
		.init(name: "laundry", category: .cleaning, pt: "Sabão em pó", en: "Laundry detergent"),
		.init(name: "trash_bags", category: .cleaning, pt: "Saco de lixo", en: "Trash bags"),
		.init(name: "shampoo", category: .hygiene, pt: "Xampu", en: "Shampoo"),
		.init(name: "toothbrush", category: .hygiene, pt: "Escova de dente", en: "Toothbrush"),
		.init(name: "diapers", category: .hygiene, pt: "Fralda", en: "Diapers"),
		.init(name: "box", category: .other, pt: "Outros", en: "Other"),
	]

	static func named(_ name: String) -> FoodIcon? { all.first { $0.name == name } }

	/// The icon whose name best fits what the person typed, to fill in a new item.
	static func suggestion(for itemName: String) -> FoodIcon? {
		// The longest icon name the item's name holds as whole words: "Leite condensado" is
		// condensed milk before milk.
		let fold = { (t: String) in " " + t.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil) + " " }
		let item = fold(itemName)
		if let whole = all.filter({ item.contains(fold($0.pt)) || item.contains(fold($0.en)) })
			.max(by: { max($0.pt.count, $0.en.count) < max($1.pt.count, $1.en.count) }) {
			return whole
		}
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
	let short: [ItemUnit: String] = [.g: "g", .kg: "kg", .ml: "ml", .l: "L", .un: Lang.portuguese ? "un" : (quantity == 1 ? "pc" : "pcs"),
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


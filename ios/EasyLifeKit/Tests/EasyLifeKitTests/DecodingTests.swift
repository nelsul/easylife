import Foundation
import Testing
@testable import EasyLifeKit

@Test func decodesHousesAsTheAPIWritesThem() throws {
	// Go writes fractional seconds only when they aren't zero, and a local offset.
	let json = Data("""
	{"houses": [
	  {"id": "h1", "name": "Apartment", "role": "owner", "member_count": 2, "created_at": "2026-12-15T16:59:25.2106-04:00"},
	  {"id": "h2", "name": "Beach house", "role": "member", "member_count": 1, "created_at": "2026-12-15T20:00:00Z"}
	]}
	""".utf8)
	struct Out: Decodable { let houses: [House] }
	let houses = try HTTP.decode(Out.self, from: json).houses
	#expect(houses.map(\.name) == ["Apartment", "Beach house"])
	#expect(houses[0].role == .owner && houses[0].memberCount == 2)
	#expect(houses[1].createdAt == Date(timeIntervalSince1970: 1_797_364_800))
}

@Test func decodesMembers() throws {
	let json = Data("""
	{"members": [{"id": "u1", "name": "Ana Souza", "handle": "ana", "avatar_url": "", "role": "owner", "joined_at": "2026-12-15T20:00:00Z"}]}
	""".utf8)
	struct Out: Decodable { let members: [Member] }
	let m = try HTTP.decode(Out.self, from: json).members
	#expect(m.first?.role == .owner && m.first?.handle == "ana")
}

@Test func firstNameForGreetings() {
	#expect(Person(id: "1", name: "Ana Souza", handle: "ana", avatarURL: "").firstName == "Ana")
	#expect(Person(id: "1", name: "", handle: "ana", avatarURL: "").firstName == "ana")
}

@Test func unexpectedAnswersBecomeAPIErrors() {
	#expect(throws: APIError.self) { try HTTP.decode(House.self, from: Data("{}".utf8)) }
}

@Test func readsTheCodeOfAHouseLink() {
	#expect(joinCode(from: URL(string: "easylife://join/abcdefgh23")!) == "abcdefgh23")
	#expect(joinCode(from: URL(string: "https://easylife.nelsul.com/join/abcdefgh23")!) == "abcdefgh23")
	#expect(joinCode(from: URL(string: "easylife://join/")!) == nil)
	#expect(joinCode(from: URL(string: "easylife://house/abcdefgh23")!) == nil)
	#expect(joinCode(from: URL(string: "easylife://join/ab%20cd")!) == nil)
}

@Test func decodesJoinShapes() throws {
	let preview = try HTTP.decode(JoinPreview.self, from: Data("""
	{"house": {"id": "h1", "name": "Apartment", "owner": {"id": "u1", "name": "Ana", "handle": "ana", "avatar_url": ""}, "member_count": 2}, "state": "requested"}
	""".utf8))
	#expect(preview.state == .requested && preview.house.owner.handle == "ana" && preview.house.memberCount == 2)

	struct Out: Decodable { let link: HouseLink? }
	let link = try HTTP.decode(Out.self, from: Data("""
	{"link": {"code": "abcdefgh23", "url": "https://easylife.nelsul.com/join/abcdefgh23", "expires_at": "2026-12-22T20:00:00Z"}}
	""".utf8)).link
	#expect(link?.url.absoluteString == "https://easylife.nelsul.com/join/abcdefgh23")
	#expect(try HTTP.decode(Out.self, from: Data(#"{"link": null}"#.utf8)).link == nil)
}

@Test func decodesStockAndList() throws {
	let stock = try HTTP.decode(StockList.self, from: Data("""
	{"items": [{"id": "s1", "name": "Milk", "category": "dairy_eggs", "icon": "icon:milk", "quantity": 1, "unit": "l",
	  "location_id": "loc1", "expires_on": "2026-12-17", "min_quantity": 2, "marked_low": false, "low": true,
	  "expiring": true, "expired": false, "updated_at": "2026-12-15T20:00:00Z"},
	 {"id": "s2", "name": "Bolo", "category": "toys", "icon": "", "quantity": null, "unit": "", "location_id": null,
	  "expires_on": null, "min_quantity": null, "marked_low": true, "low": true, "expiring": false, "expired": false,
	  "updated_at": "2026-12-15T20:00:00Z"}], "expiring_days": 3}
	""".utf8))
	#expect(stock.expiringDays == 3)
	let milk = stock.items[0]
	#expect(milk.fields.category == .dairyEggs && milk.fields.unit == .l && milk.fields.itemIcon == .symbol("milk"))
	#expect(milk.low && milk.expiring && milk.locationID == "loc1")
	#expect(milk.expiryDate.map { Calendar(identifier: .gregorian).component(.day, from: $0) } == 17)
	// A category or unit from a newer API falls back instead of failing the whole list.
	#expect(stock.items[1].fields.category == .other && stock.items[1].fields.unit == nil)

	struct Out: Decodable { let items: [ListItem] }
	let list = try HTTP.decode(Out.self, from: Data("""
	{"items": [{"id": "l1", "name": "Café", "category": "pantry", "icon": "emoji:☕️", "quantity": null, "unit": "",
	  "in_cart": true, "stock_item_id": null, "added_by": {"id": "u1", "name": "Ana", "handle": "ana", "avatar_url": ""},
	  "created_at": "2026-12-15T20:00:00Z"}]}
	""".utf8)).items
	#expect(list[0].inCart && list[0].fields.itemIcon == .emoji("☕️") && list[0].addedBy?.handle == "ana")
}

@Test func encodesItemsAsTheAPIReadsThem() throws {
	var item = StockItem(fields: ItemFields(name: "Rice", category: .pantry, icon: .symbol("rice"), quantity: 1, unit: .kg), minQuantity: 0.5)
	item.expiryDate = StockItem.day.date(from: "2027-01-02")
	let json = try JSONSerialization.jsonObject(with: HTTP.body(item)) as! [String: Any]
	#expect(json["name"] as? String == "Rice" && json["category"] as? String == "pantry" && json["unit"] as? String == "kg")
	#expect(json["icon"] as? String == "icon:rice" && json["expires_on"] as? String == "2027-01-02" && json["min_quantity"] as? Double == 0.5)
	#expect(ItemIcon("photo:abc") == .photo("abc") && ItemIcon("weird") == .none && ItemIcon.emoji("🍎").raw == "emoji:🍎")
}

@Test func decodesReceiptsAndPrices() throws {
	let draft = try HTTP.decode(ReceiptDraft.self, from: Data("""
	{"id": "d1", "source": "photo", "market": {"cnpj": "12345678000190", "name": "Mercado Exemplo"},
	 "purchased_at": "2026-12-12T18:40:12-04:00", "total": 70.85, "has_access_key": true, "has_photo": true,
	 "lines": [{"raw_name": "TOMATE KG", "name": "Tomate", "category": "produce", "icon": "icon:tomato", "quantity": 0.734,
	   "unit": "kg", "unit_price": 8.99, "total_price": 6.6, "to_stock": true}],
	 "created_by": {"id": "u1", "name": "Ana", "handle": "ana", "avatar_url": ""}, "created_at": "2026-12-15T18:47:15.656633-04:00"}
	""".utf8))
	#expect(draft.market.name == "Mercado Exemplo" && draft.hasPhoto && draft.lines[0].fields.unit == .kg && draft.lines[0].toStock)

	let json = try JSONSerialization.jsonObject(with: HTTP.body(draft.lines[0])) as! [String: Any]
	#expect(json["raw_name"] as? String == "TOMATE KG" && json["total_price"] as? Double == 6.6 && json["to_stock"] as? Bool == true && json["id"] == nil)

	struct Out: Decodable { let products: [ProductPrices] }
	let products = try HTTP.decode(Out.self, from: Data("""
	{"products": [{"name": "Leite integral", "category": "dairy_eggs", "icon": "", "markets": [
	  {"purchase_id": "p2", "market": {"id": "m2", "cnpj": "", "name": "Atacado Norte"}, "purchased_at": "2026-12-14T18:40:00-04:00",
	   "quantity": 4, "unit": "l", "unit_price": 4.29, "total_price": 17.16}]}]}
	""".utf8)).products
	#expect(products[0].markets[0].unitPrice == 4.29 && products[0].markets[0].unit == .l)
}

@Test func decodesRecipeSuggestions() throws {
	let json = Data("""
	{"suggestions": [{"recipe": {"id": "r1", "title": "Bolo", "summary": "", "servings": null, "minutes": 40,
	  "ingredients": [{"name": "Ovos", "amount": "3", "optional": false}, {"name": "Canela", "amount": "a gosto", "optional": true}],
	  "steps": ["Bata.", "Asse."], "photos": [], "author": {"id": "u1", "name": "Ana", "handle": "ana", "avatar_url": ""},
	  "status": "pending", "by_ai": true, "decline_note": "", "mine": true,
	  "created_at": "2026-12-15T20:00:00Z", "updated_at": "2026-12-15T20:00:00Z"},
	  "have": ["Ovos"], "missing": ["Farinha"]}]}
	""".utf8)
	struct Out: Decodable { let suggestions: [RecipeSuggestion] }
	let s = try HTTP.decode(Out.self, from: json).suggestions[0]
	#expect(s.recipe.fields.title == "Bolo" && s.recipe.fields.servings == nil && s.recipe.fields.minutes == 40)
	#expect(s.recipe.fields.ingredients[1].optional && s.recipe.byAI && s.recipe.mine && s.recipe.status == .pending)
	#expect(s.missing == ["Farinha"])
}

@Test func encodesRecipeFieldsAsTheAPIReadsThem() throws {
	var f = RecipeFields()
	f.title = "Omelete"
	f.ingredients = [Ingredient(name: "Ovos", amount: "3")]
	f.steps = ["Bata."]
	let obj = try JSONSerialization.jsonObject(with: HTTP.body(f)) as! [String: Any]
	#expect(obj["title"] as? String == "Omelete" && (obj["ingredients"] as? [[String: Any]])?.first?["name"] as? String == "Ovos")
}

@Test func decodesTheStatusFeed() throws {
	let json = Data("""
	{"mine": [{"id": "p1", "author": {"id": "u1", "name": "Ana", "handle": "ana", "avatar_url": ""}, "caption": "Bolo",
	  "recipe": {"id": "r1", "title": "Bolo de cenoura"}, "created_at": "2026-12-15T20:00:00Z", "expires_at": "2026-12-16T20:00:00Z",
	  "seen": false, "reaction": "", "view_count": 2}],
	 "friends": [{"person": {"id": "u2", "name": "Bruno", "handle": "bruno", "avatar_url": ""}, "unseen": 1, "latest": "2026-12-15T21:00:00Z",
	  "posts": [{"id": "p2", "author": {"id": "u2", "name": "Bruno", "handle": "bruno", "avatar_url": ""}, "caption": "", "recipe": null,
	  "created_at": "2026-12-15T21:00:00Z", "expires_at": "2026-12-16T21:00:00Z", "seen": false, "reaction": ""}]}]}
	""".utf8)
	let feed = try HTTP.decode(StatusFeed.self, from: json)
	#expect(feed.mine.first?.viewCount == 2 && feed.mine.first?.recipe?.title == "Bolo de cenoura")
	#expect(feed.friends.first?.unseen == 1 && feed.friends.first?.posts.first?.viewCount == nil)
}

@Test func decodesListPrices() throws {
	let json = Data("""
	{"estimate": 34.5, "covered": 2, "of": 3,
	 "items": [{"item_id": "i1", "product": "Leite integral 1 L", "cost": 8.5,
	   "markets": [{"market": {"id": "m1", "cnpj": "22222222000122", "name": "Bairro"}, "price": 4.25, "unit": "un", "samples": 2}]}],
	 "markets": [{"market": {"id": "m1", "cnpj": "22222222000122", "name": "Bairro"}, "total": 34.5, "covered": 2}]}
	""".utf8)
	let p = try HTTP.decode(ListPrices.self, from: json)
	#expect(p.item("i1")?.markets.first?.market.name == "Bairro" && p.markets.first?.covered == 2 && p.estimate == 34.5)
}

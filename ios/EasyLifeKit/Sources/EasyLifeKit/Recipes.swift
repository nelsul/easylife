import Foundation

/// Where a recipe stands with the admins (api/API.md, "Recipes").
public enum RecipeStatus: String, Codable, Sendable {
	case pending, approved, declined
}

/// One line of a recipe: `amount` of `name`.
public struct Ingredient: Codable, Sendable, Hashable {
	public var name: String
	public var amount: String
	public var optional: Bool

	public init(name: String = "", amount: String = "", optional: Bool = false) {
		self.name = name
		self.amount = amount
		self.optional = optional
	}

	enum CodingKeys: String, CodingKey { case name, amount, optional }

	public init(from d: Decoder) throws {
		let c = try d.container(keyedBy: CodingKeys.self)
		name = try c.decode(String.self, forKey: .name)
		amount = try c.decodeIfPresent(String.self, forKey: .amount) ?? ""
		optional = try c.decodeIfPresent(Bool.self, forKey: .optional) ?? false
	}
}

/// What the author writes.
public struct RecipeFields: Codable, Sendable, Hashable {
	public var title = ""
	public var summary = ""
	public var servings: Int?
	public var minutes: Int?
	public var ingredients: [Ingredient] = []
	public var steps: [String] = []

	public init() {}
}

/// A recipe from the base, with its author and where it stands.
public struct Recipe: Decodable, Sendable, Hashable, Identifiable {
	public let id: String
	public var fields: RecipeFields
	public let photos: [String]
	public let author: Person
	public let status: RecipeStatus
	public let byAI: Bool
	public let declineNote: String
	/// The person asking wrote it (or asked the AI for it).
	public let mine: Bool

	enum CodingKeys: String, CodingKey {
		case id, photos, author, status, mine, byAI = "by_ai", declineNote = "decline_note"
	}

	public init(from d: Decoder) throws {
		let c = try d.container(keyedBy: CodingKeys.self)
		id = try c.decode(String.self, forKey: .id)
		fields = try RecipeFields(from: d)
		photos = try c.decodeIfPresent([String].self, forKey: .photos) ?? []
		author = try c.decode(Person.self, forKey: .author)
		status = try c.decode(RecipeStatus.self, forKey: .status)
		byAI = try c.decodeIfPresent(Bool.self, forKey: .byAI) ?? false
		declineNote = try c.decodeIfPresent(String.self, forKey: .declineNote) ?? ""
		mine = try c.decodeIfPresent(Bool.self, forKey: .mine) ?? false
	}
}

/// A recipe and how it fits the house's stock.
public struct RecipeSuggestion: Decodable, Sendable, Hashable, Identifiable {
	public let recipe: Recipe
	public let have: [String]
	public let missing: [String]
	public var id: String { recipe.id }
}

/// A recipe admin. Configured ones come from the server's settings and can't be removed.
public struct RecipeAdmin: Decodable, Sendable, Hashable, Identifiable {
	public let person: Person
	public let configured: Bool
	public var id: String { person.id }
}

extension API {
	public static func recipes(matching query: String = "") async throws -> [Recipe] {
		struct Out: Decodable { let recipes: [Recipe] }
		var r = HTTP.request(base, "GET", "recipes")
		if !query.isEmpty, var parts = URLComponents(url: r.url!, resolvingAgainstBaseURL: false) {
			parts.queryItems = [URLQueryItem(name: "q", value: query)]
			r.url = parts.url
		}
		return try await HTTP.json(r, as: Out.self).recipes
	}

	public static func recipe(_ id: String) async throws -> Recipe {
		try await HTTP.json(HTTP.request(base, "GET", "recipes/\(id)"))
	}

	/// A new recipe, waiting for the admins' approval.
	public static func createRecipe(_ fields: RecipeFields) async throws -> Recipe {
		try await HTTP.json(HTTP.request(base, "POST", "recipes", body: HTTP.body(fields)))
	}

	/// Changes a recipe of the person's; it goes back to approval.
	public static func updateRecipe(_ id: String, _ fields: RecipeFields) async throws -> Recipe {
		try await HTTP.json(HTTP.request(base, "PUT", "recipes/\(id)", body: HTTP.body(fields)))
	}

	public static func deleteRecipe(_ id: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "recipes/\(id)"))
	}

	public static func addRecipePhoto(_ jpeg: Data, to id: String) async throws -> Recipe {
		var r = HTTP.request(base, "POST", "recipes/\(id)/photos", body: jpeg)
		r.setValue("image/jpeg", forHTTPHeaderField: "Content-Type")
		r.timeoutInterval = 60
		return try await HTTP.json(r)
	}

	public static func deleteRecipePhoto(_ photoID: String, of id: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "recipes/\(id)/photos/\(photoID)"))
	}

	/// A recipe photo's bytes (the API answers with a short-lived link, which URLSession follows).
	/// A recipe photo (WebP): the full picture, or the 400 px thumbnail for lists.
	public static func recipePhoto(_ photoID: String, of id: String, thumb: Bool = false) async throws -> Data {
		try await HTTP.send(HTTP.request(base, "GET", "recipes/\(id)/photos/\(photoID)").sized(thumb))
	}

	/// The recipes that fit the house's stock best first, each with what's in hand and missing.
	public static func recipeSuggestions(for houseID: String) async throws -> [RecipeSuggestion] {
		struct Out: Decodable { let suggestions: [RecipeSuggestion] }
		return try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/recipes/suggestions"), as: Out.self).suggestions
	}

	/// Asks the AI for a recipe with what the house has. It is the person's, waiting for approval.
	public static func generateRecipe(for houseID: String, hint: String) async throws -> Recipe {
		struct In: Encodable { let hint: String }
		var r = HTTP.request(base, "POST", "houses/\(houseID)/recipes/generate", body: try HTTP.body(In(hint: hint)))
		r.timeoutInterval = 90
		return try await HTTP.json(r)
	}

	/// Whether the person reviews recipes.
	public static func isRecipeAdmin() async throws -> Bool {
		struct Out: Decodable {
			let recipeAdmin: Bool?
			enum CodingKeys: String, CodingKey { case recipeAdmin = "recipe_admin" }
		}
		return try await HTTP.json(HTTP.request(base, "GET", "me"), as: Out.self).recipeAdmin ?? false
	}

	/// The admins' queue: recipes waiting for approval, oldest first.
	public static func recipeQueue() async throws -> [Recipe] {
		struct Out: Decodable { let recipes: [Recipe] }
		return try await HTTP.json(HTTP.request(base, "GET", "recipes/review"), as: Out.self).recipes
	}

	public static func approveRecipe(_ id: String) async throws -> Recipe {
		try await HTTP.json(HTTP.request(base, "POST", "recipes/\(id)/approve", body: Data("{}".utf8)))
	}

	public static func declineRecipe(_ id: String, note: String) async throws -> Recipe {
		struct In: Encodable { let note: String }
		return try await HTTP.json(HTTP.request(base, "POST", "recipes/\(id)/decline", body: try HTTP.body(In(note: note))))
	}

	public static func recipeAdmins() async throws -> [RecipeAdmin] {
		struct Out: Decodable { let admins: [RecipeAdmin] }
		return try await HTTP.json(HTTP.request(base, "GET", "recipes/admins"), as: Out.self).admins
	}

	public static func addRecipeAdmin(handle: String) async throws -> Person {
		struct In: Encodable { let handle: String }
		return try await HTTP.json(HTTP.request(base, "POST", "recipes/admins", body: try HTTP.body(In(handle: handle))))
	}

	public static func removeRecipeAdmin(_ userID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "recipes/admins/\(userID)"))
	}
}

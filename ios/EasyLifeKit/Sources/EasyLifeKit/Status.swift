import Foundation

/// A food status: a photo friends see for 24 hours (api/API.md, "Food status").
public struct StatusPost: Decodable, Sendable, Hashable, Identifiable {
	public struct RecipeLink: Decodable, Sendable, Hashable {
		public let id: String
		public let title: String
	}

	public let id: String
	public let author: Person
	public let caption: String
	public let recipe: RecipeLink?
	public let createdAt: Date
	public let expiresAt: Date
	public var seen: Bool
	public var reaction: String
	/// How many friends viewed it; only on the person's own posts.
	public let viewCount: Int?

	enum CodingKeys: String, CodingKey {
		case id, author, caption, recipe, seen, reaction
		case createdAt = "created_at", expiresAt = "expires_at", viewCount = "view_count"
	}
}

/// A friend's live posts, oldest first.
public struct FriendStatus: Decodable, Sendable, Hashable, Identifiable {
	public let person: Person
	public var posts: [StatusPost]
	public var unseen: Int
	public var id: String { person.id }
}

public struct StatusFeed: Decodable, Sendable {
	public var mine: [StatusPost]
	public var friends: [FriendStatus]
}

/// Who sees a person's posts: all friends, all but `people`, or only `people` (account ids).
public struct StatusAudience: Codable, Sendable, Hashable {
	public enum Mode: String, Codable, Sendable { case all, except, only }
	public var mode: Mode
	public var people: [String]

	public init(mode: Mode = .all, people: [String] = []) {
		self.mode = mode
		self.people = people
	}
}

/// A friend from the account service, as the audience lists them.
public struct StatusFriend: Decodable, Sendable, Hashable, Identifiable {
	public let accountID: String
	public let name: String
	public let handle: String
	public var id: String { accountID }

	enum CodingKeys: String, CodingKey { case name, handle, accountID = "account_id" }
}

/// Who viewed the author's post (with reactions) and the replies.
public struct StatusActivity: Decodable, Sendable {
	public struct View: Decodable, Sendable, Hashable {
		public let person: Person
		public let at: Date
		public let reaction: String
	}

	public struct Reply: Decodable, Sendable, Hashable, Identifiable {
		public let id: String
		public let person: Person
		public let text: String
		public let at: Date
	}

	public let views: [View]
	public let replies: [Reply]
}

extension API {
	/// The emoji a friend can react with (the API refuses others).
	public static let statusReactions = ["😋", "❤️", "🔥", "👏", "😂", "😮"]

	public static func statusFeed() async throws -> StatusFeed {
		try await HTTP.json(HTTP.request(base, "GET", "status"))
	}

	/// Shares a photo for 24 hours. `audience` is for this post only; nil uses the saved one.
	public static func postStatus(photo jpeg: Data, caption: String, recipeID: String?, audience: StatusAudience?) async throws -> StatusPost {
		let boundary = "easylife-\(UUID().uuidString)"
		var body = Data()
		func field(_ name: String, _ value: String) {
			body.append(Data("--\(boundary)\r\nContent-Disposition: form-data; name=\"\(name)\"\r\n\r\n\(value)\r\n".utf8))
		}
		body.append(Data("--\(boundary)\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"photo.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".utf8))
		body.append(jpeg)
		body.append(Data("\r\n".utf8))
		if !caption.isEmpty { field("caption", caption) }
		if let recipeID { field("recipe_id", recipeID) }
		if let audience, let json = try? HTTP.body(audience) { field("audience", String(decoding: json, as: UTF8.self)) }
		body.append(Data("--\(boundary)--\r\n".utf8))
		var r = HTTP.request(base, "POST", "status", body: body)
		r.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
		r.timeoutInterval = 60
		return try await HTTP.json(r)
	}

	/// The saved audience and the person's friends.
	public static func statusAudience() async throws -> (StatusAudience, [StatusFriend]) {
		struct Out: Decodable {
			let mode: StatusAudience.Mode
			let people: [String]
			let friends: [StatusFriend]
		}
		let out = try await HTTP.json(HTTP.request(base, "GET", "status/audience"), as: Out.self)
		return (StatusAudience(mode: out.mode, people: out.people), out.friends)
	}

	public static func setStatusAudience(_ audience: StatusAudience) async throws {
		try await HTTP.send(HTTP.request(base, "PUT", "status/audience", body: HTTP.body(audience)))
	}

	/// A status photo (WebP): the full picture, or the 400 px thumbnail for circles.
	public static func statusPhoto(_ id: String, thumb: Bool = false) async throws -> Data {
		try await HTTP.send(HTTP.request(base, "GET", "status/\(id)/photo").sized(thumb))
	}

	public static func markStatusSeen(_ id: String) async throws {
		try await HTTP.send(HTTP.request(base, "POST", "status/\(id)/seen", body: Data("{}".utf8)))
	}

	/// Reacts to a friend's post; "" takes the reaction back.
	public static func reactToStatus(_ id: String, emoji: String) async throws {
		struct In: Encodable { let emoji: String }
		try await HTTP.send(HTTP.request(base, "PUT", "status/\(id)/reaction", body: HTTP.body(In(emoji: emoji))))
	}

	public static func replyToStatus(_ id: String, text: String) async throws {
		struct In: Encodable { let text: String }
		try await HTTP.send(HTTP.request(base, "POST", "status/\(id)/replies", body: HTTP.body(In(text: text))))
	}

	public static func statusActivity(_ id: String) async throws -> StatusActivity {
		try await HTTP.json(HTTP.request(base, "GET", "status/\(id)/activity"))
	}

	public static func deleteStatus(_ id: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "status/\(id)"))
	}
}

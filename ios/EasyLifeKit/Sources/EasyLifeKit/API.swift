import Foundation

/// A person, as the EasyLife API shows them (api/API.md, "Person").
public struct Person: Codable, Sendable, Hashable, Identifiable {
	public let id: String
	public let name: String
	public let handle: String
	public let avatarURL: String

	enum CodingKeys: String, CodingKey { case id, name, handle, avatarURL = "avatar_url" }

	public init(id: String, name: String, handle: String, avatarURL: String) {
		self.id = id
		self.name = name
		self.handle = handle
		self.avatarURL = avatarURL
	}

	/// The first name, for greetings.
	public var firstName: String { name.split(separator: " ").first.map(String.init) ?? handle }
}

public enum Role: String, Codable, Sendable { case owner, member }

/// A house the caller is in (api/API.md, "House").
public struct House: Codable, Sendable, Hashable, Identifiable {
	public let id: String
	public let name: String
	public let role: Role
	public let memberCount: Int
	public let createdAt: Date
	/// How many days before its expiry date an item counts as expiring (missing from older APIs).
	public let expiringDays: Int?

	enum CodingKeys: String, CodingKey { case id, name, role, memberCount = "member_count", createdAt = "created_at", expiringDays = "expiring_days" }
}

/// Someone in a house (api/API.md, "Member").
public struct Member: Codable, Sendable, Hashable, Identifiable {
	public let id: String
	public let name: String
	public let handle: String
	public let avatarURL: String
	public let role: Role
	public let joinedAt: Date

	enum CodingKeys: String, CodingKey { case id, name, handle, role, avatarURL = "avatar_url", joinedAt = "joined_at" }
}

/// The EasyLife API (api/API.md).
public enum API {
	static var base: URL { Endpoints.api.appending(path: "api") }

	public static func me() async throws -> Person { try await HTTP.json(HTTP.request(base, "GET", "me")) }

	public static func houses() async throws -> [House] {
		struct Out: Decodable { let houses: [House] }
		return try await HTTP.json(HTTP.request(base, "GET", "houses"), as: Out.self).houses
	}

	public static func createHouse(name: String) async throws -> House {
		try await HTTP.json(HTTP.request(base, "POST", "houses", body: HTTP.body(["name": name])))
	}

	public static func renameHouse(_ id: String, name: String) async throws -> House {
		try await HTTP.json(HTTP.request(base, "PATCH", "houses/\(id)", body: HTTP.body(["name": name])))
	}

	public static func deleteHouse(_ id: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "houses/\(id)"))
	}

	public static func members(of houseID: String) async throws -> [Member] {
		struct Out: Decodable { let members: [Member] }
		return try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/members"), as: Out.self).members
	}

	/// Leaves a house (with your own id) or, for the owner, removes someone.
	public static func removeMember(_ userID: String, from houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "houses/\(houseID)/members/\(userID)"))
	}

	/// Tells the API to stop trusting the session at once, on logout.
	public static func forgetSession() async {
		_ = try? await HTTP.send(HTTP.request(base, "POST", "session/forget", body: Data()))
	}
}

/// Login at the account service (github.com/nelsul/accounts): an email code, then a session token.
public enum Accounts {
	static var base: URL { Endpoints.accounts.appending(path: "api") }

	public static func requestCode(_ email: String) async throws {
		struct In: Encodable { let email: String; let app = "easylife" }
		try await HTTP.send(HTTP.request(base, "POST", "auth/request-code", body: HTTP.body(In(email: email.trimmingCharacters(in: .whitespaces)))))
	}

	/// Checks the code and keeps the session.
	public static func verify(_ email: String, _ code: String) async throws {
		struct In: Encodable { let email: String; let code: String }
		struct Out: Decodable { let session_token: String? }
		let input = In(email: email.trimmingCharacters(in: .whitespaces), code: code.trimmingCharacters(in: .whitespaces))
		let out = try await HTTP.json(HTTP.request(base, "POST", "auth/verify", body: HTTP.body(input)), as: Out.self)
		guard let token = out.session_token, !token.isEmpty else {
			throw APIError(status: 0, message: String(localized: "The sign-in didn't return a session. Update the app.", bundle: .module))
		}
		TokenStore.shared.save(token)
	}

	/// Ends the session at the account service and here.
	public static func logout() async {
		await API.forgetSession()
		_ = try? await HTTP.send(HTTP.request(base, "POST", "auth/logout", body: Data()))
		TokenStore.shared.clear()
	}
}

extension API {
	/// This phone gets the person's push notifications. `sandbox`: a development build.
	public static func addDevice(token: String, sandbox: Bool) async throws {
		struct In: Encodable { let token: String; let sandbox: Bool }
		try await HTTP.send(HTTP.request(base, "POST", "me/devices", body: HTTP.body(In(token: token, sandbox: sandbox))))
	}

	/// On sign-out, this phone stops getting the person's pushes.
	public static func removeDevice(token: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "me/devices/\(token)"))
	}
}

extension Accounts {
	/// A new profile photo (a JPEG) at the account service, the same in every nelsul.com app. The
	/// service resizes it.
	public static func setAvatar(jpeg: Data) async throws {
		let boundary = "easylife-\(UUID().uuidString)"
		var body = Data("--\(boundary)\r\nContent-Disposition: form-data; name=\"file\"; filename=\"avatar.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".utf8)
		body.append(jpeg)
		body.append(Data("\r\n--\(boundary)--\r\n".utf8))
		var r = HTTP.request(base, "POST", "me/avatar", body: body)
		r.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
		r.timeoutInterval = 60
		try await HTTP.send(r)
		await API.forgetSession() // so EasyLife's copy of the profile picks the new photo up
	}

	/// Back to the initial on a coloured circle.
	public static func removeAvatar() async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "me/avatar"))
		await API.forgetSession()
	}
}

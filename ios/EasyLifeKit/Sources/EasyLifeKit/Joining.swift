import Foundation

/// Where someone stands with a house (api/API.md, "Joining").
public enum JoinState: String, Codable, Sendable {
	case none, invited, requested, member
}

/// What someone outside a house may see of it: on an invite, or behind a link.
public struct HouseCard: Codable, Sendable, Hashable, Identifiable {
	public let id: String
	public let name: String
	public let owner: Person
	public let memberCount: Int

	enum CodingKeys: String, CodingKey { case id, name, owner, memberCount = "member_count" }
}

/// One of the owner's friends, with where they stand with the house.
public struct Friend: Codable, Sendable, Hashable, Identifiable {
	public let accountID: String
	public let name: String
	public let handle: String
	public let avatarURL: String
	public let state: JoinState
	public var id: String { accountID }

	enum CodingKeys: String, CodingKey { case name, handle, state, accountID = "account_id", avatarURL = "avatar_url" }
}

/// Someone invited to a house, or asking to join it.
public struct WaitingPerson: Codable, Sendable, Hashable, Identifiable {
	public let id: String
	public let name: String
	public let handle: String
	public let avatarURL: String
	public let createdAt: Date

	enum CodingKeys: String, CodingKey { case id, name, handle, avatarURL = "avatar_url", createdAt = "created_at" }
}

public struct Waiting: Codable, Sendable {
	public let invites: [WaitingPerson]
	public let requests: [WaitingPerson]
}

/// A house the person was invited to.
public struct HouseInvite: Codable, Sendable, Hashable, Identifiable {
	public let house: HouseCard
	public let invitedBy: Person
	public let createdAt: Date
	public var id: String { house.id }

	enum CodingKeys: String, CodingKey { case house, invitedBy = "invited_by", createdAt = "created_at" }
}

/// A house's join link. It works for 7 days, or until the owner makes a new one.
public struct HouseLink: Codable, Sendable, Hashable {
	public let code: String
	public let url: URL
	public let expiresAt: Date

	enum CodingKeys: String, CodingKey { case code, url, expiresAt = "expires_at" }
}

/// A link's house, and where the person stands with it.
public struct JoinPreview: Codable, Sendable {
	public let house: HouseCard
	public let state: JoinState
}

/// The code in a house's link: `easylife://join/<code>` (what the link's page opens) or
/// `https://easylife.nelsul.com/join/<code>` (the link itself).
public func joinCode(from url: URL) -> String? {
	let parts: [String]
	if url.scheme == "easylife" {
		parts = ([url.host].compactMap { $0 } + url.pathComponents).filter { $0 != "/" }
	} else {
		parts = url.pathComponents.filter { $0 != "/" }
	}
	guard parts.count == 2, parts[0] == "join" else { return nil }
	let code = parts[1].lowercased()
	guard (6...32).contains(code.count), code.allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber) }) else { return nil }
	return code
}

extension API {
	// The owner's side: invites to friends, the link and the requests it brings.

	public static func friends(of houseID: String) async throws -> [Friend] {
		struct Out: Decodable { let friends: [Friend] }
		return try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/friends"), as: Out.self).friends
	}

	@discardableResult
	public static func invite(accountID: String, to houseID: String) async throws -> JoinState {
		struct Out: Decodable { let state: JoinState }
		return try await HTTP.json(HTTP.request(base, "POST", "houses/\(houseID)/invites", body: HTTP.body(["account_id": accountID])), as: Out.self).state
	}

	public static func cancelInvite(_ userID: String, in houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "houses/\(houseID)/invites/\(userID)"))
	}

	public static func waiting(in houseID: String) async throws -> Waiting {
		try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/waiting"))
	}

	public static func approve(_ userID: String, in houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "POST", "houses/\(houseID)/requests/\(userID)/approve", body: Data()))
	}

	public static func declineRequest(_ userID: String, in houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "houses/\(houseID)/requests/\(userID)"))
	}

	/// The house's link, or nil when it has none (or it expired).
	public static func link(of houseID: String) async throws -> HouseLink? {
		struct Out: Decodable { let link: HouseLink? }
		return try await HTTP.json(HTTP.request(base, "GET", "houses/\(houseID)/link"), as: Out.self).link
	}

	/// A new link; the old one stops working.
	public static func newLink(for houseID: String) async throws -> HouseLink {
		try await HTTP.json(HTTP.request(base, "POST", "houses/\(houseID)/link", body: Data()))
	}

	public static func deleteLink(of houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "houses/\(houseID)/link"))
	}

	// The other side: answering invites and asking through a link.

	public static func myInvites() async throws -> [HouseInvite] {
		struct Out: Decodable { let invites: [HouseInvite] }
		return try await HTTP.json(HTTP.request(base, "GET", "invites"), as: Out.self).invites
	}

	public static func acceptInvite(to houseID: String) async throws -> House {
		try await HTTP.json(HTTP.request(base, "POST", "invites/\(houseID)/accept", body: Data()))
	}

	public static func declineInvite(to houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "invites/\(houseID)"))
	}

	public static func previewJoin(_ code: String) async throws -> JoinPreview {
		try await HTTP.json(HTTP.request(base, "GET", "join/\(code)"))
	}

	/// Asks to join the house of a link (or joins at once, when already invited).
	public static func requestJoin(_ code: String) async throws -> JoinPreview {
		try await HTTP.json(HTTP.request(base, "POST", "join/\(code)", body: Data()))
	}

	public static func withdrawRequest(to houseID: String) async throws {
		try await HTTP.send(HTTP.request(base, "DELETE", "requests/\(houseID)"))
	}
}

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

import Foundation

/// An error from either service, with a message ready to show. The EasyLife API also sends a stable
/// `code` (api/API.md, "Errors").
public struct APIError: Error, Sendable, LocalizedError {
	public let status: Int
	public let code: String?
	public let message: String
	public var isUnauthorized: Bool { status == 401 }
	public var errorDescription: String? { message }

	public init(status: Int, code: String? = nil, message: String) {
		self.status = status
		self.code = code
		self.message = message
	}
}

/// Where the two services are. Read from the app's Info.plist (`EasyLifeAPIBaseURL`, `AccountsBaseURL`),
/// set per build: the local stack on the simulator, production on a phone.
public enum Endpoints {
	public static let api = url("EasyLifeAPIBaseURL", default: "https://easylife.nelsul.com")
	public static let accounts = url("AccountsBaseURL", default: "https://accounts.nelsul.com")

	static func url(_ key: String, default value: String) -> URL {
		let s = (Bundle.main.object(forInfoDictionaryKey: key) as? String).flatMap { $0.isEmpty ? nil : $0 } ?? value
		return URL(string: s)!
	}
}

/// HTTP for both services. The session goes as a bearer token; the app sends no cookie and no Origin,
/// which the account service treats as a native app.
public enum HTTP {
	static let session: URLSession = {
		let c = URLSessionConfiguration.default
		c.timeoutIntervalForRequest = 30
		c.httpCookieAcceptPolicy = .never
		c.httpShouldSetCookies = false
		return URLSession(configuration: c)
	}()

	static let decoder: JSONDecoder = {
		let d = JSONDecoder()
		d.dateDecodingStrategy = .custom { decoder in
			let s = try decoder.singleValueContainer().decode(String.self)
			if let date = parseDate(s) { return date }
			throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "Not an RFC 3339 date: \(s)"))
		}
		return d
	}()

	static let encoder = JSONEncoder()

	/// RFC 3339, with or without fractional seconds (Go writes them only when they aren't zero).
	static func parseDate(_ s: String) -> Date? {
		let withFraction = Date.ISO8601FormatStyle(includingFractionalSeconds: true)
		return (try? withFraction.parse(s)) ?? (try? Date.ISO8601FormatStyle().parse(s))
	}

	/// The language the API should answer in: English or Portuguese, as the app shows itself.
	public static var acceptLanguage: String {
		Bundle.main.preferredLocalizations.first?.hasPrefix("pt") == true ? "pt-BR" : "en"
	}

	public static func request(_ base: URL, _ method: String, _ path: String, body: Data? = nil) -> URLRequest {
		var r = URLRequest(url: base.appending(path: path))
		r.httpMethod = method
		r.setValue("application/json", forHTTPHeaderField: "Accept")
		r.setValue(acceptLanguage, forHTTPHeaderField: "Accept-Language")
		if let body {
			r.httpBody = body
			r.setValue("application/json", forHTTPHeaderField: "Content-Type")
		}
		if let token = TokenStore.shared.token { r.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
		return r
	}

	public static func body<T: Encodable>(_ value: T) throws -> Data { try encoder.encode(value) }

	/// Runs a request and answers its body, or throws an `APIError` with the server's message.
	@discardableResult
	public static func send(_ r: URLRequest) async throws -> Data {
		let data: Data, response: URLResponse
		do {
			(data, response) = try await session.data(for: r)
		} catch {
			if cancelled(error) || Task.isCancelled { throw CancellationError() }
			throw APIError(status: 0, message: String(localized: "No connection. Try again in a moment.", bundle: .module))
		}
		let status = (response as? HTTPURLResponse)?.statusCode ?? 0
		guard (200..<300).contains(status) else {
			let body = try? decoder.decode([String: String].self, from: data)
			let fallback = String(localized: "Something went wrong (\(status)).", bundle: .module)
			throw APIError(status: status, code: body?["code"], message: body?["error"] ?? fallback)
		}
		return data
	}

	public static func json<T: Decodable>(_ r: URLRequest, as type: T.Type = T.self) async throws -> T {
		try decode(T.self, from: try await send(r))
	}

	static func decode<T: Decodable>(_ type: T.Type, from data: Data) throws -> T {
		do { return try decoder.decode(T.self, from: data) } catch {
			throw APIError(status: 0, message: String(localized: "Unexpected answer from the server. Update the app.", bundle: .module))
		}
	}

	/// Did the work stop because its screen went away (nothing to show), rather than fail?
	public static func cancelled(_ error: Error) -> Bool {
		error is CancellationError || (error as? URLError)?.code == .cancelled
	}
}

extension URLRequest {
	/// Asks for a photo's thumbnail (`?size=thumb`) when `thumb` is set.
	func sized(_ thumb: Bool) -> URLRequest {
		guard thumb, let url, var parts = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return self }
		parts.queryItems = [URLQueryItem(name: "size", value: "thumb")]
		var r = self
		r.url = parts.url
		return r
	}
}

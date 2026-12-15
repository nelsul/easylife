// swift-tools-version: 6.0
// EasyLifeKit is everything in the iOS app that isn't UI: the shapes of api/API.md, the HTTP clients
// for the EasyLife API and the account service, and the session in the Keychain. It builds and tests
// with `swift test`, no simulator needed.
import PackageDescription

let package = Package(
	name: "EasyLifeKit",
	defaultLocalization: "en",
	platforms: [.iOS(.v16), .macOS(.v13)],
	products: [.library(name: "EasyLifeKit", targets: ["EasyLifeKit"])],
	targets: [
		.target(name: "EasyLifeKit"),
		.testTarget(name: "EasyLifeKitTests", dependencies: ["EasyLifeKit"]),
	],
	swiftLanguageModes: [.v6]
)

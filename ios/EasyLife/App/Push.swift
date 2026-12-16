import EasyLifeKit
import Foundation
import UIKit
import UserNotifications

/// Gets the phone's push token to the app.
final class AppDelegate: NSObject, UIApplicationDelegate {
	nonisolated(unsafe) static var onDeviceToken: ((Data) -> Void)?

	func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
		Push.shared.start()
		return true
	}

	func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
		AppDelegate.onDeviceToken?(deviceToken)
	}

	func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {}
}

/// Push notifications: invites, requests to join, approvals and items about to expire. Asks once
/// after sign-in, sends the phone's token to the API, shows pushes while the app is open, and opens
/// what a tapped push is about.
///
/// The words are in the String Catalog (the `push.*` keys): the server sends a key and its
/// arguments, and iOS shows them in the phone's language.
final class Push: NSObject, UNUserNotificationCenterDelegate {
	static let shared = Push()
	/// Where a tapped push leads: what it's about, and the house, recipe or status it names.
	var open: ((_ kind: String, _ ids: PushIDs) -> Void)?
	private(set) var token: String?

	func start() {
		UNUserNotificationCenter.current().delegate = self
		AppDelegate.onDeviceToken = { data in
			let hex = data.map { String(format: "%02x", $0) }.joined()
			Task { @MainActor in await Push.shared.send(hex) }
		}
	}

	/// After sign-in: asks the first time (iOS shows its question only once), and registers when
	/// the person said yes, on every launch (the token can change).
	func askOrRegister() async {
		let center = UNUserNotificationCenter.current()
		switch await center.notificationSettings().authorizationStatus {
		case .notDetermined:
			if (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) == true {
				UIApplication.shared.registerForRemoteNotifications()
			}
		case .authorized, .provisional, .ephemeral:
			UIApplication.shared.registerForRemoteNotifications()
		default:
			break
		}
	}

	private func send(_ hex: String) async {
		token = hex
		try? await API.addDevice(token: hex, sandbox: Push.sandbox)
	}

	/// Whether this build's tokens belong to APNs's sandbox. It follows the signing: anything
	/// installed from Xcode is signed for development and gets sandbox tokens; TestFlight and the
	/// App Store get production ones.
	static let sandbox: Bool = {
		#if targetEnvironment(simulator)
		return true
		#else
		let url = Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision")
		return isSandbox(provision: url.flatMap { try? Data(contentsOf: $0) })
		#endif
	}()

	/// Only development and ad-hoc builds carry `embedded.mobileprovision`: a signed envelope
	/// around a plist whose entitlements name the `aps-environment`.
	nonisolated static func isSandbox(provision: Data?) -> Bool {
		guard let provision, let start = provision.range(of: Data("<?xml".utf8)),
			let end = provision.range(of: Data("</plist>".utf8), in: start.lowerBound..<provision.endIndex),
			let plist = try? PropertyListSerialization.propertyList(from: provision[start.lowerBound..<end.upperBound], format: nil) as? [String: Any],
			let entitlements = plist["Entitlements"] as? [String: Any]
		else { return false }
		return entitlements["aps-environment"] as? String == "development"
	}

	/// On sign-out (before the session ends), the phone stops getting this person's pushes.
	func forget() async {
		if let token { try? await API.removeDevice(token: token) }
		token = nil
	}

	nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
		[.banner, .list, .sound]
	}

	nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
		let info = response.notification.request.content.userInfo
		let kind = info["kind"] as? String ?? ""
		let ids = PushIDs(house: info["house_id"] as? String, recipe: info["recipe_id"] as? String, post: info["post_id"] as? String)
		await MainActor.run { Push.shared.open?(kind, ids) }
	}
}

/// The ids a push carries, to open what it's about.
struct PushIDs: Sendable {
	var house: String?
	var recipe: String?
	var post: String?
}

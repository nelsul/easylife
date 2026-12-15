import SwiftUI

@main
struct EasyLifeApp: App {
	@StateObject private var model = AppModel()

	var body: some Scene {
		WindowGroup {
			RootView()
				.environmentObject(model)
				.tint(Theme.accent)
		}
	}
}

/// A link's code, as an identifiable sheet item.
struct JoinCode: Identifiable {
	let code: String
	var id: String { code }
}

/// Sign-in or the app, by the session.
struct RootView: View {
	@EnvironmentObject private var model: AppModel

	var body: some View {
		ZStack {
			Theme.bg.ignoresSafeArea()
			switch model.phase {
			case .loading:
				ProgressView()
			case .signedOut:
				LoginView()
			case .signedIn:
				MainTabs()
			}
		}
		.task { await model.load() }
		.onOpenURL { model.open($0) }
		// A link opened while signed out waits for the sign-in.
		.sheet(item: Binding(
			get: { model.phase == .signedIn ? model.joinCode.map(JoinCode.init) : nil },
			set: { model.joinCode = $0?.code }
		)) { JoinView(code: $0.code) }
	}
}

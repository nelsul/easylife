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
	}
}

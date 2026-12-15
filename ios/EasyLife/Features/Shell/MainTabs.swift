import SwiftUI
import UIKit

enum Tab: Hashable { case home, list, stock, recipes }

/// The app's tabs, under a floating bar with the receipt reader in the middle.
struct MainTabs: View {
	@EnvironmentObject private var model: AppModel
	@State private var tab: Tab = .home
	@State private var scanning = false
	@State private var typing = false

	var body: some View {
		ZStack(alignment: .bottom) {
			Group {
				switch tab {
				case .home: HomeView(tab: $tab)
				case .list:
					if let store = model.store { ShoppingListView(store: store) } else { NoHouse() }
				case .stock:
					if let store = model.store { StockView(store: store) } else { NoHouse() }
				case .recipes: RecipesView(store: model.store)
				}
			}
			.frame(maxWidth: .infinity, maxHeight: .infinity)

			// While typing, the bar steps aside instead of riding the keyboard over the field.
			if !typing {
				TabBar(tab: $tab, scan: { scanning = true })
					.padding(.horizontal, 20)
					.padding(.bottom, 8)
			}
		}
		.onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillShowNotification)) { _ in typing = true }
		.onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillHideNotification)) { _ in typing = false }
		.onChange(of: model.tabRequest) { request in
			if let request {
				tab = request
				model.tabRequest = nil
			}
		}
		.sheet(isPresented: $scanning) {
			if let store = model.store { ReceiptScanner(store: store) } else { NoHouse() }
		}
	}
}

private struct TabBar: View {
	@Binding var tab: Tab
	let scan: () -> Void

	var body: some View {
		HStack {
			item(.home, "house", "Home")
			Spacer()
			item(.list, "checklist", "Shopping list")
			Spacer()
			Button(action: scan) {
				Image(systemName: "doc.text.viewfinder")
					.font(.system(size: 24, weight: .semibold))
					.foregroundColor(Theme.onAccent)
					.frame(width: 56, height: 56)
					.background(Theme.accent, in: Circle())
			}
			.accessibilityLabel(Text("Read a receipt"))
			Spacer()
			item(.stock, "shippingbox", "Stock")
			Spacer()
			item(.recipes, "fork.knife", "Recipes")
		}
		.padding(.horizontal, 8)
		.frame(height: 68)
		.modifier(BarBackground())
	}

	private func item(_ value: Tab, _ icon: String, _ label: LocalizedStringKey) -> some View {
		let selected = tab == value
		return Button { tab = value } label: {
			Image(systemName: icon)
				.font(.system(size: 21, weight: .semibold))
				.foregroundColor(selected ? Theme.mintInk : Theme.muted)
				.frame(width: 54, height: 50)
				.background(selected ? Theme.mint : .clear, in: Capsule())
		}
		.accessibilityLabel(Text(label))
		.accessibilityAddTraits(selected ? .isSelected : [])
	}
}

extension View {
	/// Room under a scrolling screen for the floating tab bar, so its last row scrolls clear of it.
	/// Each screen adds it to its own scroll view: an inset outside a NavigationStack doesn't reach it.
	func tabBarClearance() -> some View {
		safeAreaInset(edge: .bottom) { Color.clear.frame(height: 84) }
	}
}

/// Liquid Glass on iOS 26 and later; a white capsule with a soft shadow before.
private struct BarBackground: ViewModifier {
	func body(content: Content) -> some View {
		if #available(iOS 26, *) {
			content.glassEffect(.regular, in: Capsule())
		} else {
			content
				.background(Theme.card, in: Capsule())
				.shadow(color: .black.opacity(0.10), radius: 14, y: 8)
		}
	}
}

/// The stock and the list need a house first.
struct NoHouse: View {
	var body: some View {
		VStack(spacing: 10) {
			Text("Create a house first")
				.font(Type.display(24))
				.foregroundColor(Theme.text)
			Text("The stock and the list belong to a house.")
				.font(Type.text(16))
				.foregroundColor(Theme.muted)
		}
		.padding(24)
		.frame(maxWidth: .infinity, maxHeight: .infinity)
		.background(Theme.bg.ignoresSafeArea())
	}
}

/// A tab that isn't built yet.
struct ComingSoon: View {
	let title: LocalizedStringKey

	var body: some View {
		VStack(spacing: 10) {
			Text(title)
				.font(Type.display(28))
				.foregroundColor(Theme.text)
			Text("Coming soon.")
				.font(Type.text(16))
				.foregroundColor(Theme.muted)
		}
		.frame(maxWidth: .infinity, maxHeight: .infinity)
		.background(Theme.bg.ignoresSafeArea())
	}
}

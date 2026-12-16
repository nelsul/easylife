import ActivityKit
import SwiftUI
import WidgetKit

@main
struct EasyLifeWidgets: WidgetBundle {
	var body: some Widget {
		ShoppingListWidget()
		ExpiringWidget()
		SpendingWidget()
		ShoppingLiveActivity()
	}
}

// MARK: - Timeline

struct SnapshotEntry: TimelineEntry {
	let date: Date
	let snapshot: WidgetSnapshot?
}

/// The widgets read what the app last wrote; the app reloads them when the house changes.
struct SnapshotProvider: TimelineProvider {
	func placeholder(in context: Context) -> SnapshotEntry { SnapshotEntry(date: Date(), snapshot: .sample) }

	func getSnapshot(in context: Context, completion: @escaping (SnapshotEntry) -> Void) {
		completion(SnapshotEntry(date: Date(), snapshot: context.isPreview ? (SharedStore.load() ?? .sample) : SharedStore.load()))
	}

	func getTimeline(in context: Context, completion: @escaping (Timeline<SnapshotEntry>) -> Void) {
		// Expiry depends on the day: look again after midnight even if the app doesn't write.
		let tomorrow = Calendar.current.startOfDay(for: Date().addingTimeInterval(86_400))
		completion(Timeline(entries: [SnapshotEntry(date: Date(), snapshot: SharedStore.load())], policy: .after(tomorrow)))
	}
}

extension WidgetSnapshot {
	static let sample = WidgetSnapshot(
		houseName: "Casa",
		toBuy: [.init(name: "Leite integral", icon: "icon:milk", category: "dairy_eggs"), .init(name: "Pão", icon: "icon:bread", category: "pantry"),
			.init(name: "Tomate", icon: "icon:tomato", category: "produce"), .init(name: "Café", icon: "icon:coffee", category: "pantry")],
		toBuyCount: 4, inCartCount: 0,
		expiring: [.init(name: "Iogurte", icon: "icon:yogurt", category: "dairy_eggs", expiresOn: "2026-12-17")],
		expiringCount: 1, spendingTotal: 412.9, purchases: 5, updatedAt: Date())
}

// MARK: - Pieces

/// The house's food icon on its category's colour (emoji and photos as a plain tile).
struct WidgetIcon: View {
	let item: WidgetSnapshot.Item
	var size: CGFloat = 26

	var body: some View {
		ZStack {
			RoundedRectangle(cornerRadius: size * 0.3, style: .continuous).fill(tint)
			if item.icon.hasPrefix("icon:") {
				Image("icon-" + item.icon.dropFirst(5)).resizable().scaledToFit().padding(size * 0.14)
			} else if item.icon.hasPrefix("emoji:") {
				Text(item.icon.dropFirst(6)).font(.system(size: size * 0.6))
			} else {
				Text(item.name.prefix(1)).font(Type.display(size * 0.5)).foregroundColor(Theme.muted)
			}
		}
		.frame(width: size, height: size)
	}

	private var tint: Color {
		switch item.category {
		case "produce": Color(light: 0xDDF2E6, dark: 0x1E3A2D)
		case "dairy_eggs", "drinks": Color(light: 0xDCEBF8, dark: 0x1C2D3C)
		case "meat_fish": Color(light: 0xFBE5DA, dark: 0x3A2620)
		case "pantry": Color(light: 0xF4ECDC, dark: 0x332D20)
		case "cleaning", "hygiene": Color(light: 0xE6EEF0, dark: 0x22302F)
		default: Color(light: 0xEEF0EC, dark: 0x262B28)
		}
	}
}

/// Shown before the app has written anything (or after sign-out).
struct OpenTheApp: View {
	var body: some View {
		VStack(spacing: 6) {
			Image(systemName: "basket").font(.system(size: 22, weight: .semibold)).foregroundColor(Theme.accent)
			Text("Open EasyLife to see your house here.").font(Type.text(12)).foregroundColor(Theme.muted).multilineTextAlignment(.center)
		}
	}
}

extension View {
	/// The widget's background: the container background on iOS 17, a plain one before.
	@ViewBuilder func widgetBackground(_ color: Color) -> some View {
		if #available(iOS 17, *) {
			containerBackground(color, for: .widget)
		} else {
			padding().background(color)
		}
	}
}

func money(_ value: Double) -> String {
	let pt = Bundle.main.preferredLocalizations.first?.hasPrefix("pt") == true
	return value.formatted(.currency(code: "BRL").locale(Locale(identifier: pt ? "pt_BR" : "en_US")))
}

// MARK: - Shopping list

struct ShoppingListWidget: Widget {
	var body: some WidgetConfiguration {
		StaticConfiguration(kind: "ShoppingList", provider: SnapshotProvider()) { entry in
			ShoppingListView(snapshot: entry.snapshot)
				.widgetURL(URL(string: "easylife://open/list"))
				.widgetBackground(Theme.card)
		}
		.configurationDisplayName("Shopping list")
		.description("What's still to buy.")
		.supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
	}
}

struct ShoppingListView: View {
	let snapshot: WidgetSnapshot?
	@Environment(\.widgetFamily) private var family

	var body: some View {
		if let s = snapshot {
			VStack(alignment: .leading, spacing: 6) {
				HStack(alignment: .firstTextBaseline) {
					Text("Shopping list").font(Type.text(12, .semibold)).foregroundColor(Theme.skyInk)
					Spacer()
					Text(s.houseName).font(Type.text(11)).foregroundColor(Theme.muted).lineLimit(1)
				}
				if s.toBuyCount == 0 {
					Spacer()
					Text("Nothing to buy").font(Type.display(18)).foregroundColor(Theme.text)
					Spacer()
				} else {
					Text("\(s.toBuyCount) to buy").font(Type.display(family == .systemSmall ? 26 : 22)).foregroundColor(Theme.text)
					ForEach(s.toBuy.prefix(rows), id: \.self) { item in
						HStack(spacing: 8) {
							WidgetIcon(item: item, size: 22)
							Text(item.name).font(Type.text(13, .medium)).foregroundColor(Theme.text).lineLimit(1)
						}
					}
					Spacer(minLength: 0)
				}
			}
			.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
		} else {
			OpenTheApp()
		}
	}

	private var rows: Int {
		switch family {
		case .systemSmall: 2
		case .systemMedium: 3
		default: 8
		}
	}
}

// MARK: - Expiring

struct ExpiringWidget: Widget {
	var body: some WidgetConfiguration {
		StaticConfiguration(kind: "Expiring", provider: SnapshotProvider()) { entry in
			ExpiringView(snapshot: entry.snapshot)
				.widgetURL(URL(string: "easylife://open/stock"))
				.widgetBackground(Theme.card)
		}
		.configurationDisplayName("Expiring soon")
		.description("What to use before it goes off.")
		.supportedFamilies([.systemSmall, .systemMedium])
	}
}

struct ExpiringView: View {
	let snapshot: WidgetSnapshot?
	@Environment(\.widgetFamily) private var family

	var body: some View {
		if let s = snapshot {
			VStack(alignment: .leading, spacing: 6) {
				Text("Expiring soon").font(Type.text(12, .semibold)).foregroundColor(Theme.warn)
				if s.expiringCount == 0 {
					Spacer()
					Text("Nothing expiring").font(Type.display(18)).foregroundColor(Theme.text)
					Spacer()
				} else {
					ForEach(s.expiring.prefix(family == .systemSmall ? 3 : 4), id: \.self) { item in
						HStack(spacing: 8) {
							WidgetIcon(item: item, size: 22)
							VStack(alignment: .leading, spacing: 0) {
								Text(item.name).font(Type.text(13, .medium)).foregroundColor(Theme.text).lineLimit(1)
								Text(when(item)).font(Type.text(11)).foregroundColor(item.expired ? Theme.warn : Theme.muted).lineLimit(1)
							}
						}
					}
					Spacer(minLength: 0)
				}
			}
			.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
		} else {
			OpenTheApp()
		}
	}

	private func when(_ item: WidgetSnapshot.Item) -> String {
		if item.expired { return String(localized: "Expired") }
		let f = DateFormatter()
		f.calendar = Calendar(identifier: .gregorian)
		f.dateFormat = "yyyy-MM-dd"
		guard let s = item.expiresOn, let date = f.date(from: s) else { return "" }
		let days = Calendar.current.dateComponents([.day], from: Calendar.current.startOfDay(for: Date()), to: date).day ?? 0
		switch days {
		case ..<1: return String(localized: "Today")
		case 1: return String(localized: "Tomorrow")
		default: return String(localized: "In \(days) days")
		}
	}
}

// MARK: - Spending

struct SpendingWidget: Widget {
	var body: some WidgetConfiguration {
		StaticConfiguration(kind: "Spending", provider: SnapshotProvider()) { entry in
			SpendingView(snapshot: entry.snapshot)
				.widgetURL(URL(string: "easylife://open/home"))
				.widgetBackground(Theme.mint)
		}
		.configurationDisplayName("This month's spending")
		.description("What the house spent at the market this month.")
		.supportedFamilies([.systemSmall])
	}
}

struct SpendingView: View {
	let snapshot: WidgetSnapshot?

	var body: some View {
		if let s = snapshot {
			VStack(alignment: .leading, spacing: 4) {
				Text("Spent this month").font(Type.text(12, .semibold)).foregroundColor(Theme.mintInk)
				Spacer()
				Text(money(s.spendingTotal ?? 0)).font(Type.display(24)).foregroundColor(Theme.text).minimumScaleFactor(0.6).lineLimit(1)
				Text("\(s.purchases) purchases").font(Type.text(12)).foregroundColor(Theme.mintInk)
			}
			.frame(maxWidth: .infinity, alignment: .leading)
		} else {
			OpenTheApp()
		}
	}
}

// MARK: - Live Activity

struct ShoppingLiveActivity: Widget {
	var body: some WidgetConfiguration {
		ActivityConfiguration(for: ShoppingActivityAttributes.self) { context in
			LockScreenView(context: context)
				.padding(16)
				.activityBackgroundTint(Theme.card)
				.widgetURL(URL(string: "easylife://open/list"))
		} dynamicIsland: { context in
			DynamicIsland {
				DynamicIslandExpandedRegion(.leading) {
					Label("\(context.state.inCart)", systemImage: "cart.fill").font(Type.text(15, .semibold)).foregroundColor(Theme.accent)
				}
				DynamicIslandExpandedRegion(.trailing) {
					Text("\(context.state.toBuy) to buy").font(Type.text(15, .semibold))
				}
				DynamicIslandExpandedRegion(.bottom) {
					Text(context.state.next.joined(separator: " · ")).font(Type.text(14)).lineLimit(1).foregroundColor(.secondary)
				}
			} compactLeading: {
				Image(systemName: "cart.fill").foregroundColor(Theme.accent)
			} compactTrailing: {
				Text("\(context.state.toBuy)").font(Type.text(14, .semibold))
			} minimal: {
				Text("\(context.state.toBuy)").font(Type.text(14, .semibold))
			}
			.widgetURL(URL(string: "easylife://open/list"))
		}
	}
}

struct LockScreenView: View {
	let context: ActivityViewContext<ShoppingActivityAttributes>

	var body: some View {
		VStack(alignment: .leading, spacing: 8) {
			HStack {
				Label("Shopping at \(context.attributes.houseName)", systemImage: "cart.fill").font(Type.text(13, .semibold)).foregroundColor(Theme.accent)
				Spacer()
				Text("\(context.state.inCart) in the cart").font(Type.text(13)).foregroundColor(Theme.muted)
			}
			if context.state.toBuy == 0 {
				Text("Everything's in the cart").font(Type.display(20)).foregroundColor(Theme.text)
			} else {
				Text("\(context.state.toBuy) to buy").font(Type.display(22)).foregroundColor(Theme.text)
				Text(context.state.next.joined(separator: " · ")).font(Type.text(14)).foregroundColor(Theme.muted).lineLimit(1)
			}
		}
	}
}

import EasyLifeKit
import SwiftUI

/// The house's stock, by place: what's running low or expiring stands out.
struct StockView: View {
	@ObservedObject var store: HouseStore
	@State private var editing: StockItem?
	@State private var adding = false
	@State private var managingPlaces = false
	@State private var addingFromPhoto = false
	@State private var query = ""

	private var items: [StockItem] {
		query.isEmpty ? store.stock : store.stock.filter { $0.fields.name.localizedCaseInsensitiveContains(query) }
	}

	/// The places that have items, in the house's order, then the items in no place.
	private var sections: [(id: String, title: LocalizedStringKey, items: [StockItem])] {
		var out: [(String, LocalizedStringKey, [StockItem])] = store.locations.compactMap { loc in
			let here = items.filter { $0.locationID == loc.id }
			return here.isEmpty ? nil : (loc.id, loc.title, here)
		}
		let known = Set(store.locations.map(\.id))
		let elsewhere = items.filter { $0.locationID.map { !known.contains($0) } ?? true }
		if !elsewhere.isEmpty { out.append(("none", "Other items", elsewhere)) }
		return out
	}

	var body: some View {
		NavigationStack {
			List {
				if store.loaded && store.stock.isEmpty {
					EmptyState(title: "Nothing in stock yet", text: "Add what you have in the fridge and the pantry. Quantity and expiry are optional.") { adding = true }
						.listRowBackground(Color.clear)
						.listRowInsets(EdgeInsets())
				}
				ForEach(sections, id: \.id) { section in
					Section {
						ForEach(section.items) { item in
							Button { editing = item } label: { StockRow(item: item, houseID: store.houseID, onList: store.isOnList(item)) }
								.buttonStyle(.plain)
								.swipeActions(edge: .trailing) {
									Button(role: .destructive) { Task { await store.delete(item) } } label: { Label("Delete", systemImage: "trash") }
								}
								.swipeActions(edge: .leading) {
									if !store.isOnList(item) {
										Button { Task { await store.putOnList(item) } } label: { Label("To the list", systemImage: "cart.badge.plus") }
											.tint(Theme.accent)
									}
									Button { Task { await store.setLow(item, !item.markedLow) } } label: {
										Label(item.markedLow ? "Not low" : "Running low", systemImage: "exclamationmark.circle")
									}
									.tint(.orange)
								}
								.listRowBackground(Theme.card)
						}
					} header: {
						Text(section.title)
							.font(Type.text(12, .semibold))
							.foregroundColor(Theme.muted)
					}
				}
				if let error = store.error {
					Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn).listRowBackground(Color.clear)
				}
			}
			.scrollContentBackground(.hidden)
			.tabBarClearance()
			.background(Theme.bg.ignoresSafeArea())
			.searchable(text: $query, placement: .navigationBarDrawer(displayMode: .automatic), prompt: Text("Search the stock"))
			.refreshable { await store.load() }
			.navigationTitle(Text("Stock"))
			.toolbar {
				ToolbarItem(placement: .primaryAction) {
					Menu {
						Button { adding = true } label: { Label("Add item", systemImage: "square.and.pencil") }
						Button { addingFromPhoto = true } label: { Label("Add from a photo", systemImage: "camera.viewfinder") }
					} label: { Image(systemName: "plus") }
						.accessibilityLabel(Text("Add item"))
				}
				ToolbarItem(placement: .secondaryAction) {
					Button { managingPlaces = true } label: { Label("Places and warnings", systemImage: "slider.horizontal.3") }
				}
			}
			.sheet(isPresented: $adding) { ItemEditor(store: store, stock: nil) }
			.sheet(item: $editing) { ItemEditor(store: store, stock: $0) }
			.sheet(isPresented: $managingPlaces) { PlacesView(store: store) }
			.sheet(isPresented: $addingFromPhoto) { StockPhotoView(store: store) }
		}
	}
}

/// One stock item: its icon, name, amount, and why it stands out.
struct StockRow: View {
	let item: StockItem
	let houseID: String
	var onList = false

	var body: some View {
		HStack(spacing: 12) {
			ItemIconView(icon: item.fields.itemIcon, category: item.fields.category, houseID: houseID, size: 40)
			VStack(alignment: .leading, spacing: 2) {
				Text(item.fields.name)
					.font(Type.text(16, .medium))
					.foregroundColor(Theme.text)
				if let detail {
					Text(detail)
						.font(Type.text(13))
						.foregroundColor(Theme.muted)
				}
			}
			Spacer(minLength: 8)
			if let badge {
				Text(badge.0)
					.font(Type.text(12, .semibold))
					.foregroundColor(badge.1)
					.padding(.horizontal, 10)
					.padding(.vertical, 4)
					.background(badge.2, in: Capsule())
			}
		}
		.frame(minHeight: 52)
		.contentShape(Rectangle())
	}

	private var detail: String? {
		var parts: [String] = []
		if let a = amount(item.fields.quantity, item.fields.unit) { parts.append(a) }
		if let d = item.expiryDate { parts.append(String(localized: "until \(d.formatted(.dateTime.day().month(.abbreviated)))")) }
		if onList { parts.append(String(localized: "on the list")) }
		return parts.isEmpty ? nil : parts.joined(separator: " · ")
	}

	private var badge: (LocalizedStringKey, Color, Color)? {
		if item.expired { return ("Expired", Theme.warn, Color(light: 0xFBE7D6, dark: 0x3B2A1C)) }
		if item.expiring { return ("Expiring", Theme.warn, Color(light: 0xFBE7D6, dark: 0x3B2A1C)) }
		if item.low { return ("Running low", Theme.mintInk, Theme.mint) }
		return nil
	}
}

/// A card for an empty screen, with the action that fills it.
struct EmptyState: View {
	let title: LocalizedStringKey
	let text: LocalizedStringKey
	let action: () -> Void

	var body: some View {
		Card {
			Text(title)
				.font(Type.display(22))
				.foregroundColor(Theme.text)
			Text(text)
				.font(Type.text(15))
				.foregroundColor(Theme.muted)
				.padding(.top, 6)
			Button("Add item", action: action)
				.buttonStyle(SoftButtonStyle())
				.padding(.top, 14)
		}
	}
}

/// The house's places (the built-in ones and those people made) and its warning before expiry.
struct PlacesView: View {
	@ObservedObject var store: HouseStore
	@Environment(\.dismiss) private var dismiss
	@State private var newName = ""
	@State private var renaming: Location?
	@State private var renameText = ""
	@State private var days: Int

	init(store: HouseStore) {
		self.store = store
		_days = State(initialValue: store.expiringDays)
	}

	var body: some View {
		NavigationStack {
			Form {
				Section {
					ForEach(store.locations) { loc in
						HStack {
							Text(loc.title)
							Spacer()
							if loc.kind == .custom {
								Button { renaming = loc; renameText = loc.name } label: { Image(systemName: "pencil") }
									.buttonStyle(.borderless)
									.accessibilityLabel(Text("Rename"))
							}
						}
						.deleteDisabled(loc.kind != .custom)
					}
					.onDelete { offsets in
						let gone = offsets.map { store.locations[$0] }
						Task { for loc in gone where loc.kind == .custom { await store.delete(loc) } }
					}
					HStack {
						TextField("New place, like “Laundry shelf”", text: $newName)
						Button("Add") {
							let name = newName.trimmingCharacters(in: .whitespaces)
							Task { if await store.addLocation(name) { newName = "" } }
						}
						.disabled(newName.trimmingCharacters(in: .whitespaces).isEmpty)
					}
				} header: {
					Text("Places")
				} footer: {
					Text("Deleting a place keeps its items, in no place.")
				}
				if store.house.role == .owner {
					Section {
						Stepper(value: $days, in: 0...30) {
							Text("\(days) days before")
						}
						.onChange(of: days) { d in Task { await store.setExpiringDays(d) } }
					} header: {
						Text("Expiry warning")
					} footer: {
						Text("Items show as expiring this many days before their date.")
					}
				}
				if let error = store.error {
					Section { Text(error).foregroundColor(Theme.warn) }
				}
			}
			.scrollContentBackground(.hidden)
			.background(Theme.bg.ignoresSafeArea())
			.navigationTitle(Text("Places and warnings"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
			.alert("Rename place", isPresented: Binding(get: { renaming != nil }, set: { if !$0 { renaming = nil } })) {
				TextField("Name", text: $renameText)
				Button("Save") { if let loc = renaming { Task { await store.rename(loc, to: renameText) } } }
				Button("Cancel", role: .cancel) {}
			}
		}
	}
}

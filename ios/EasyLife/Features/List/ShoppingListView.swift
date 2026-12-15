import EasyLifeKit
import SwiftUI

/// The house's shopping list, by aisle, shared live: what one person ticks, the others see.
struct ShoppingListView: View {
	@ObservedObject var store: HouseStore
	@State private var editing: ListItem?
	@State private var adding = false
	@State private var finishing = false
	@State private var receipt = false

	/// The items still to buy, grouped by category in the order of the aisles.
	private var groups: [(ItemCategory, [ListItem])] {
		ItemCategory.allCases.compactMap { c in
			let here = store.toBuy.filter { $0.fields.category == c }
			return here.isEmpty ? nil : (c, here)
		}
	}

	var body: some View {
		NavigationStack {
			List {
				Section {
					HStack(spacing: 12) {
						receiptButton("Receipt photo", "camera", Theme.mint, Theme.mintInk)
						receiptButton("NFC-e QR code", "qrcode", Theme.sky, Theme.skyInk)
					}
					.listRowBackground(Color.clear)
					.listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))
				}
				if store.loaded && store.list.isEmpty {
					EmptyState(title: "The list is empty", text: "Add what you need, or send items running low from the stock.") { adding = true }
						.listRowBackground(Color.clear)
						.listRowInsets(EdgeInsets())
				}
				ForEach(groups, id: \.0) { category, items in
					Section {
						ForEach(items) { row($0) }
					} header: {
						sectionTitle(category.title)
					}
				}
				if !store.inCart.isEmpty {
					Section {
						ForEach(store.inCart) { row($0) }
						Button { finishing = true } label: { Text("Finish shopping") }
							.buttonStyle(PrimaryButtonStyle())
							// Anchored to the button, so on iPad and iOS 26 the question points at it.
							.confirmationDialog("Put the \(store.inCart.count) items in the stock?", isPresented: $finishing, titleVisibility: .visible) {
								Button("Yes, put them in the stock") { Task { await store.finishShopping(toStock: true) } }
								Button("No, just take them off the list") { Task { await store.finishShopping(toStock: false) } }
								Button("Cancel", role: .cancel) {}
							}
							.listRowBackground(Color.clear)
							.listRowInsets(EdgeInsets(top: 8, leading: 0, bottom: 8, trailing: 0))
					} header: {
						sectionTitle("In the cart")
					}
				}
				if let error = store.error {
					Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn).listRowBackground(Color.clear)
				}
			}
			.scrollContentBackground(.hidden)
			.tabBarClearance()
			.background(Theme.bg.ignoresSafeArea())
			.refreshable { await store.load() }
			.navigationTitle(Text("Shopping list"))
			.toolbar {
				ToolbarItem(placement: .primaryAction) {
					Button { adding = true } label: { Image(systemName: "plus") }
						.accessibilityLabel(Text("Add item"))
				}
			}
			.sheet(isPresented: $adding) { ItemEditor(store: store, list: nil) }
			.sheet(item: $editing) { ItemEditor(store: store, list: $0) }
			.sheet(isPresented: $receipt) {
				ComingSoon(title: "Read a receipt").presentationDetents([.medium])
			}
		}
	}

	private func sectionTitle(_ title: LocalizedStringKey) -> some View {
		Text(title).font(Type.text(12, .semibold)).foregroundColor(Theme.muted)
	}

	private func receiptButton(_ title: LocalizedStringKey, _ icon: String, _ bg: Color, _ fg: Color) -> some View {
		Button { receipt = true } label: {
			VStack(alignment: .leading, spacing: 0) {
				Image(systemName: icon).font(.system(size: 22, weight: .semibold))
				Spacer(minLength: 8)
				Text(title).font(Type.display(16))
			}
			.foregroundColor(fg)
			.padding(14)
			.frame(maxWidth: .infinity, minHeight: 84, alignment: .leading)
			.background(bg, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
		}
		.buttonStyle(.plain)
	}

	private func row(_ item: ListItem) -> some View {
		HStack(spacing: 10) {
			Button { Task { await store.toggleCart(item) } } label: {
				Image(systemName: item.inCart ? "checkmark.circle.fill" : "circle")
					.font(.system(size: 24))
					.foregroundColor(item.inCart ? Theme.accent : Theme.muted.opacity(0.6))
					.frame(width: 44, height: 44)
			}
			.buttonStyle(.plain)
			.accessibilityLabel(Text(item.inCart ? "Take out of the cart" : "Put in the cart"))
			Button { editing = item } label: {
				HStack(spacing: 12) {
					ItemIconView(icon: item.fields.itemIcon, category: item.fields.category, houseID: store.houseID, size: 40)
					VStack(alignment: .leading, spacing: 2) {
						Text(item.fields.name)
							.font(Type.text(16, .medium))
							.foregroundColor(item.inCart ? Theme.muted : Theme.text)
							.strikethrough(item.inCart)
						if let by = item.addedBy {
							Text("Added by \(by.firstName)")
								.font(Type.text(12))
								.foregroundColor(Theme.muted)
						}
					}
					Spacer(minLength: 8)
					if let a = amount(item.fields.quantity, item.fields.unit) {
						Text(a).font(Type.text(14)).foregroundColor(Theme.muted)
					}
				}
				.contentShape(Rectangle())
			}
			.buttonStyle(.plain)
		}
		.frame(minHeight: 52)
		.listRowInsets(EdgeInsets(top: 0, leading: 6, bottom: 0, trailing: 16))
		.listRowBackground(Theme.card)
		.swipeActions(edge: .trailing) {
			Button(role: .destructive) { Task { await store.delete(item) } } label: { Label("Delete", systemImage: "trash") }
		}
	}
}

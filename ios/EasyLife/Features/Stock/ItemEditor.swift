import EasyLifeKit
import PhotosUI
import SwiftUI
import UIKit

/// Adding or editing a stock item or a list item: the same fields, plus place, expiry and minimum
/// for the stock.
struct ItemEditor: View {
	enum Kind { case stock, list }

	@ObservedObject var store: HouseStore
	let kind: Kind
	@Environment(\.dismiss) private var dismiss

	@State private var fields: ItemFields
	@State private var stockItem: StockItem?
	@State private var listItem: ListItem?
	@State private var hasExpiry: Bool
	@State private var expiry: Date
	@State private var quantityText: String
	@State private var minText: String
	@State private var pickingIcon = false
	@State private var iconChosenByHand: Bool
	@State private var guessing: Task<Void, Never>?
	@State private var busy = false
	@FocusState private var nameFocused: Bool

	init(store: HouseStore, stock item: StockItem?) {
		self.store = store
		kind = .stock
		let it = item ?? StockItem(fields: ItemFields(), locationID: store.locations.first?.id)
		_stockItem = State(initialValue: it)
		_fields = State(initialValue: it.fields)
		_hasExpiry = State(initialValue: it.expiryDate != nil)
		_expiry = State(initialValue: it.expiryDate ?? Calendar.current.date(byAdding: .day, value: 7, to: .now)!)
		_quantityText = State(initialValue: it.fields.quantity.map(Self.format) ?? "")
		_minText = State(initialValue: it.minQuantity.map(Self.format) ?? "")
		_iconChosenByHand = State(initialValue: item != nil)
	}

	init(store: HouseStore, list item: ListItem?) {
		self.store = store
		kind = .list
		let it = item ?? ListItem(fields: ItemFields())
		_listItem = State(initialValue: it)
		_fields = State(initialValue: it.fields)
		_hasExpiry = State(initialValue: false)
		_expiry = State(initialValue: .now)
		_quantityText = State(initialValue: it.fields.quantity.map(Self.format) ?? "")
		_minText = State(initialValue: "")
		_iconChosenByHand = State(initialValue: item != nil)
	}

	private var isNew: Bool { (stockItem?.id ?? listItem?.id ?? "").isEmpty }
	private var cleanName: String { fields.name.trimmingCharacters(in: .whitespacesAndNewlines) }

	var body: some View {
		NavigationStack {
			Form {
				Section {
					HStack(spacing: 14) {
						Button { pickingIcon = true } label: {
							ItemIconView(icon: fields.itemIcon, category: fields.category, houseID: store.houseID, size: 56)
						}
						.buttonStyle(.plain)
						.accessibilityLabel(Text("Choose icon"))
						TextField("Name", text: $fields.name)
							.font(Type.text(18, .medium))
							.focused($nameFocused)
							.onChange(of: fields.name) { suggestIcon($0) }
					}
					.padding(.vertical, 4)
					Picker("Category", selection: $fields.category) {
						ForEach(ItemCategory.allCases) { Text($0.title).tag($0) }
					}
				}
				Section {
					HStack {
						TextField("Quantity", text: $quantityText)
							.keyboardType(.decimalPad)
						Picker("Unit", selection: $fields.unit) {
							Text("No unit").tag(ItemUnit?.none)
							ForEach(ItemUnit.allCases) { Text($0.title).tag(ItemUnit?.some($0)) }
						}
						.labelsHidden()
					}
				} header: {
					Text("Amount")
				} footer: {
					Text("Optional.")
				}
				if kind == .stock, stockItem != nil {
					stockSections
				}
				if let error = store.error {
					Section { Text(error).foregroundColor(Theme.warn) }
				}
			}
			.scrollContentBackground(.hidden)
			.background(Theme.bg.ignoresSafeArea())
			.font(Type.text(16))
			.navigationTitle(Text(title))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar {
				ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
				ToolbarItem(placement: .confirmationAction) {
					Button(isNew ? "Add" : "Save") { save() }
						.disabled(busy || cleanName.isEmpty)
				}
			}
			.sheet(isPresented: $pickingIcon) {
				IconPicker(store: store, icon: $fields.itemIcon, category: $fields.category) { iconChosenByHand = true }
			}
		}
		.task {
			// The sheet is still sliding in on appear, when focus doesn't take.
			guard isNew else { return }
			try? await Task.sleep(nanoseconds: 450_000_000)
			nameFocused = true
		}
	}

	private var title: LocalizedStringKey {
		switch (kind, isNew) {
		case (.stock, true): "New item"
		case (.list, true): "Add to the list"
		default: "Edit item"
		}
	}

	@ViewBuilder private var stockSections: some View {
		Section("Place") {
			Picker("Place", selection: Binding(get: { stockItem?.locationID }, set: { stockItem?.locationID = $0 })) {
				Text("Nowhere in particular").tag(String?.none)
				ForEach(store.locations) { Text($0.title).tag(String?.some($0.id)) }
			}
			.pickerStyle(.menu)
		}
		Section {
			Toggle("Expiry date", isOn: $hasExpiry.animation())
			if hasExpiry {
				DatePicker("Expires on", selection: $expiry, displayedComponents: .date)
			}
		}
		Section {
			TextField("Minimum quantity", text: $minText)
				.keyboardType(.decimalPad)
			Toggle("Running low", isOn: Binding(get: { stockItem?.markedLow ?? false }, set: { stockItem?.markedLow = $0 }))
		} footer: {
			Text("Below the minimum, or marked by hand, the item shows as running low.")
		}
	}

	/// Fills in the icon and category from the name, until the person picks an icon themself.
	/// When no icon's name is in it, the on-device model guesses (iOS 26+), after a pause in typing.
	private func suggestIcon(_ name: String) {
		guard !iconChosenByHand else { return }
		if let icon = FoodIcon.suggestion(for: name) {
			fields.itemIcon = .symbol(icon.name)
			fields.category = icon.category
			return
		}
		guard OnDeviceSuggest.isAvailable, name.trimmingCharacters(in: .whitespaces).count >= 3 else { return }
		guessing?.cancel()
		guessing = Task {
			try? await Task.sleep(nanoseconds: 700_000_000)
			guard !Task.isCancelled, let guess = await OnDeviceSuggest.guess(name), !Task.isCancelled, !iconChosenByHand else { return }
			if let icon = guess.icon { fields.itemIcon = .symbol(icon.name) }
			fields.category = guess.category
		}
	}

	private func save() {
		var f = fields
		f.name = cleanName
		f.quantity = Self.number(quantityText)
		busy = true
		Task {
			let ok: Bool
			if var item = stockItem {
				item.fields = f
				item.expiryDate = hasExpiry ? expiry : nil
				item.minQuantity = Self.number(minText)
				ok = await store.save(item)
			} else if var item = listItem {
				item.fields = f
				ok = await store.save(item)
			} else {
				ok = false
			}
			busy = false
			if ok { dismiss() }
		}
	}

	static func format(_ n: Double) -> String { n.formatted(.number.precision(.fractionLength(0...2)).grouping(.never)) }

	/// A number typed with either decimal separator, or nil for an empty field.
	static func number(_ text: String) -> Double? {
		let t = text.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: ".")
		return t.isEmpty ? nil : Double(t)
	}
}

/// Choosing an item's picture: one of the app's icons, an emoji, or a photo.
struct IconPicker: View {
	@ObservedObject var store: HouseStore
	@Binding var icon: ItemIcon
	@Binding var category: ItemCategory
	let chosen: () -> Void
	@Environment(\.dismiss) private var dismiss
	@State private var query = ""
	@State private var filter: ItemCategory?
	@State private var emoji = ""
	@State private var askingEmoji = false
	@State private var photoItem: PhotosPickerItem?
	@State private var pickingPhoto = false
	@State private var uploading = false
	@State private var error: String?

	private var icons: [FoodIcon] {
		FoodIcon.all.filter { (filter == nil || $0.category == filter) && (query.isEmpty || $0.matches(query)) }
	}

	var body: some View {
		NavigationStack {
			ScrollView {
				VStack(alignment: .leading, spacing: 14) {
					ScrollView(.horizontal, showsIndicators: false) {
						HStack(spacing: 8) {
							chip(nil, "All")
							ForEach(ItemCategory.allCases) { chip($0, $0.title) }
						}
					}
					LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 5), spacing: 12) {
						ForEach(icons) { i in
							Button { pick(.symbol(i.name), i.category) } label: {
								VStack(spacing: 6) {
									ItemIconView(icon: .symbol(i.name), category: i.category, houseID: store.houseID, size: 56)
										.overlay(RoundedRectangle(cornerRadius: 17, style: .continuous)
											.stroke(Theme.accent, lineWidth: icon == .symbol(i.name) ? 3 : 0).padding(-3))
									Text(i.title)
										.font(Type.text(11, .medium))
										.foregroundColor(Theme.muted)
										.lineLimit(1)
								}
							}
							.buttonStyle(.plain)
						}
					}
					Card {
						Text("Didn't find it? Use an emoji or a photo of your own.")
							.font(Type.text(14))
							.foregroundColor(Theme.muted)
						HStack(spacing: 10) {
							Button { askingEmoji = true } label: { Label("Emoji", systemImage: "face.smiling") }
								.buttonStyle(SoftButtonStyle())
							Button { pickingPhoto = true } label: {
								ZStack {
									Label("Photo", systemImage: "camera").opacity(uploading ? 0 : 1)
									if uploading { ProgressView() }
								}
								.font(Type.text(15, .semibold))
								.foregroundColor(Theme.skyInk)
								.frame(maxWidth: .infinity, minHeight: 46)
								.background(Theme.sky, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
							}
							.disabled(uploading)
						}
						.padding(.top, 10)
						if let error {
							Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn).padding(.top, 6)
						}
					}
				}
				.padding(20)
			}
			.background(Theme.bg.ignoresSafeArea())
			.searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("Search: milk, rice, bread…"))
			.navigationTitle(Text("Item icon"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
			.alert("Emoji", isPresented: $askingEmoji) {
				TextField("🍎", text: $emoji)
				Button("Use") {
					if let e = emoji.trimmingCharacters(in: .whitespaces).first.map(String.init) { pick(.emoji(e), category) }
				}
				Button("Cancel", role: .cancel) {}
			} message: {
				Text("Type one emoji.")
			}
			.photosPicker(isPresented: $pickingPhoto, selection: $photoItem, matching: .images)
			.onChange(of: photoItem) { item in
				guard let item else { return }
				Task { await upload(item) }
			}
		}
	}

	private func chip(_ value: ItemCategory?, _ title: LocalizedStringKey) -> some View {
		let selected = filter == value
		return Button { filter = value } label: {
			Text(title)
				.font(Type.text(14, selected ? .semibold : .medium))
				.foregroundColor(selected ? Theme.onAccent : Theme.text)
				.padding(.horizontal, 14)
				.frame(minHeight: 40)
				.background(selected ? Theme.text : Theme.card, in: Capsule())
		}
		.buttonStyle(.plain)
	}

	private func pick(_ newIcon: ItemIcon, _ newCategory: ItemCategory) {
		icon = newIcon
		category = newCategory
		chosen()
		dismiss()
	}

	/// Shrinks the photo to 512 px, sends it, and uses it.
	private func upload(_ item: PhotosPickerItem) async {
		uploading = true
		error = nil
		defer { uploading = false }
		do {
			guard let data = try await item.loadTransferable(type: Data.self), let image = UIImage(data: data),
				let jpeg = image.squareThumbnail(512).jpegData(compressionQuality: 0.8) else {
				error = String(localized: "Couldn't read that photo.")
				return
			}
			let newIcon = try await store.uploadPhoto(jpeg)
			if case .photo(let id) = newIcon, let thumb = UIImage(data: jpeg) { PhotoCache.shared.put(thumb, for: id) }
			pick(newIcon, category)
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}
}

extension UIImage {
	/// The middle square of the image, at most `side` pixels wide.
	func squareThumbnail(_ side: CGFloat) -> UIImage {
		let edge = min(size.width, size.height)
		let target = min(side, edge)
		let format = UIGraphicsImageRendererFormat.default()
		format.scale = 1
		return UIGraphicsImageRenderer(size: CGSize(width: target, height: target), format: format).image { _ in
			let scale = target / edge
			let w = size.width * scale, h = size.height * scale
			draw(in: CGRect(x: (target - w) / 2, y: (target - h) / 2, width: w, height: h))
		}
	}
}

import EasyLifeKit
import PhotosUI
import SwiftUI
import UIKit

/// Adding to the stock from a photo of the fridge, the pantry or the shopping: the AI lists what it
/// sees, and the person picks what to add (items the house already has start unticked).
struct StockPhotoView: View {
	@ObservedObject var store: HouseStore
	@Environment(\.dismiss) private var dismiss
	@State private var takingPhoto = false
	@State private var pickingPhoto = false
	@State private var photoItem: PhotosPickerItem?
	@State private var reading = false
	@State private var suggestions: [StockSuggestion] = []
	@State private var picked: Set<UUID> = []
	@State private var busy = false
	@State private var error: String?
	/// The suggestion whose exact amount is being typed.
	@State private var editingAmount: UUID?

	private var hasCamera: Bool { UIImagePickerController.isSourceTypeAvailable(.camera) }

	var body: some View {
		NavigationStack {
			List {
				if reading {
					VStack(spacing: 14) {
						ProgressView().controlSize(.large)
						Text("Looking at the photo…").font(Type.display(20)).foregroundColor(Theme.text)
					}
					.frame(maxWidth: .infinity, minHeight: 240)
					.listRowBackground(Color.clear)
				} else if suggestions.isEmpty {
					Section {
						VStack(alignment: .leading, spacing: 10) {
							Text("Take a photo of the fridge, a shelf of the pantry or the shopping on the table, and pick what to add.")
								.font(Type.text(15)).foregroundColor(Theme.muted)
							Button { if hasCamera { takingPhoto = true } else { pickingPhoto = true } } label: {
								Label("Take a photo", systemImage: "camera")
							}
							.buttonStyle(PrimaryButtonStyle())
							if hasCamera {
								Button("Choose from the library") { pickingPhoto = true }
									.font(Type.text(15, .semibold)).foregroundColor(Theme.accent)
									.frame(maxWidth: .infinity, minHeight: 44)
							}
						}
						.padding(.vertical, 6)
						.listRowBackground(Color.clear)
					}
				} else {
					Section {
						ForEach($suggestions) { $s in
							HStack(spacing: 10) {
								Button { toggle(s.id) } label: {
									Image(systemName: picked.contains(s.id) ? "checkmark.circle.fill" : "circle")
										.font(.system(size: 22))
										.foregroundColor(picked.contains(s.id) ? Theme.accent : Theme.muted.opacity(0.6))
										.frame(width: 44, height: 44)
								}
								.buttonStyle(.plain)
								ItemIconView(icon: s.fields.itemIcon, category: s.fields.category, houseID: store.houseID, size: 40)
								VStack(alignment: .leading, spacing: 2) {
									Text(s.fields.name).font(Type.text(16, .medium)).foregroundColor(Theme.text)
									if !detail(s).isEmpty {
										Text(detail(s)).font(Type.text(12)).foregroundColor(Theme.muted)
									}
									QuantityStepper(quantity: $s.fields.quantity, unit: s.fields.unit) { editingAmount = s.id }
								}
								Spacer(minLength: 4)
								Menu {
									Picker("Place", selection: $s.locationID) {
										Text("Nowhere in particular").tag(String?.none)
										ForEach(store.locations) { Text($0.title).tag(String?.some($0.id)) }
									}
								} label: {
									Image(systemName: "mappin.and.ellipse").frame(width: 44, height: 44)
								}
								.accessibilityLabel(Text("Place"))
							}
							.padding(.vertical, 6)
							.listRowInsets(EdgeInsets(top: 0, leading: 6, bottom: 0, trailing: 10))
						}
					} footer: {
						Text("Items the house already has start unticked. Adjust the amounts here; expiry dates go in the stock afterwards.")
					}
					Section {
						Button { add() } label: {
							ZStack {
								Text("Add \(picked.count) items").opacity(busy ? 0 : 1)
								if busy { ProgressView().tint(Theme.onAccent) }
							}
						}
						.buttonStyle(PrimaryButtonStyle())
						.disabled(busy || picked.isEmpty)
						.listRowBackground(Color.clear)
						.listRowInsets(EdgeInsets())
					}
				}
				if let error {
					Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn).listRowBackground(Color.clear)
				}
			}
			.scrollContentBackground(.hidden)
			.background(Theme.bg.ignoresSafeArea())
			.navigationTitle(Text("Add from a photo"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
			.photosPicker(isPresented: $pickingPhoto, selection: $photoItem, matching: .images)
			.onChange(of: photoItem) { item in
				guard let item else { return }
				Task {
					if let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) { read(image) }
					photoItem = nil
				}
			}
			.sheet(item: Binding(get: { editingAmount.map(AmountID.init) }, set: { editingAmount = $0?.id })) { e in
				if let i = suggestions.firstIndex(where: { $0.id == e.id }) {
					AmountEditor(name: suggestions[i].fields.name, quantity: $suggestions[i].fields.quantity, unit: $suggestions[i].fields.unit)
				}
			}
			.fullScreenCover(isPresented: $takingPhoto) {
				CameraPicker { image in
					takingPhoto = false
					if let image { read(image) }
				}
				.ignoresSafeArea()
			}
		}
	}

	private func detail(_ s: StockSuggestion) -> String {
		var parts: [String] = []
		if let loc = store.locations.first(where: { $0.id == s.locationID }) {
			parts.append(loc.kind == .custom ? loc.name : String(localized: loc.kind == .fridge ? "Fridge" : loc.kind == .freezer ? "Freezer" : "Pantry"))
		}
		if s.inStockID != nil { parts.append(String(localized: "already in stock")) }
		return parts.joined(separator: " · ")
	}


	private func toggle(_ id: UUID) {
		if picked.contains(id) { picked.remove(id) } else { picked.insert(id) }
	}

	private func read(_ image: UIImage) {
		guard let jpeg = image.receiptJPEG() else { return }
		reading = true
		error = nil
		Task {
			do {
				suggestions = try await API.suggestStock(photo: jpeg, in: store.houseID)
				picked = Set(suggestions.filter { $0.inStockID == nil }.map(\.id))
			} catch {
				if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			}
			reading = false
		}
	}

	private func add() {
		let items = suggestions.filter { picked.contains($0.id) }.map { StockItem(fields: $0.fields, locationID: $0.locationID) }
		busy = true
		Task {
			if await store.run("stock", { try await API.addStock(items, to: store.houseID) }) { dismiss() }
			busy = false
		}
	}
}

private struct AmountID: Identifiable {
	let id: UUID
}

/// "– 2 un +": the amount of a suggestion, a step at a time; the number opens the exact amount.
struct QuantityStepper: View {
	@Binding var quantity: Double?
	let unit: ItemUnit?
	let edit: () -> Void

	/// A sensible step for the unit: whole units, half a kilo or litre, 100 g or ml.
	private var step: Double {
		switch unit {
		case .kg, .l: 0.5
		case .g, .ml: 100
		default: 1
		}
	}

	var body: some View {
		HStack(spacing: 0) {
			Button { change(-step) } label: { Image(systemName: "minus").frame(width: 36, height: 32) }
				.disabled(quantity == nil)
				.accessibilityLabel(Text("Less"))
			Button(action: edit) {
				Text(amount(quantity, unit) ?? String(localized: "Amount"))
					.font(Type.text(13, .semibold))
					.foregroundColor(quantity == nil ? Theme.muted : Theme.text)
					.lineLimit(1)
					.frame(minWidth: 44, minHeight: 32)
			}
			Button { change(step) } label: { Image(systemName: "plus").frame(width: 36, height: 32) }
				.accessibilityLabel(Text("More"))
		}
		.buttonStyle(.plain)
		.font(.system(size: 13, weight: .bold))
		.foregroundColor(Theme.accent)
		.background(Theme.field, in: Capsule())
		.padding(.top, 4)
	}

	/// Below one step the amount goes back to unknown.
	private func change(_ by: Double) {
		let next = (quantity ?? 0) + by
		quantity = next < step / 2 ? nil : (next * 100).rounded() / 100
	}
}

/// The exact amount and unit of a suggestion.
struct AmountEditor: View {
	let name: String
	@Binding var quantity: Double?
	@Binding var unit: ItemUnit?
	@Environment(\.dismiss) private var dismiss
	@State private var text = ""
	@FocusState private var focused: Bool

	var body: some View {
		NavigationStack {
			Form {
				Section {
					TextField("Amount", text: $text)
						.keyboardType(.decimalPad)
						.focused($focused)
					Picker("Unit", selection: $unit) {
						Text("—").tag(ItemUnit?.none)
						ForEach(ItemUnit.allCases) { Text($0.title).tag(ItemUnit?.some($0)) }
					}
				} footer: {
					Text("Leave it empty when you don't want to count it.")
				}
			}
			.navigationTitle(Text(verbatim: name))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar {
				ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
				ToolbarItem(placement: .confirmationAction) {
					Button("Done") {
						let cleaned = text.replacingOccurrences(of: ",", with: ".").trimmingCharacters(in: .whitespaces)
						quantity = Double(cleaned).flatMap { $0 > 0 ? $0 : nil }
						dismiss()
					}
				}
			}
			.onAppear {
				text = quantity.map { $0.formatted(.number.precision(.fractionLength(0...2)).grouping(.never)) } ?? ""
				focused = true
			}
		}
		.presentationDetents([.medium])
	}
}

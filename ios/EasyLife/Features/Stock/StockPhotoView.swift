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
									Text(detail(s)).font(Type.text(12)).foregroundColor(Theme.muted)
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
						Text("Items the house already has start unticked. You can fix amounts and expiry in the stock afterwards.")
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
		if let a = amount(s.fields.quantity, s.fields.unit) { parts.append(a) }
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

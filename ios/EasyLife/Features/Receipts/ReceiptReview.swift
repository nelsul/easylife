import EasyLifeKit
import SwiftUI
import UIKit

/// Reviewing a receipt before it counts: the market, the date and every line (name, amount, price,
/// and whether it goes into the stock). Confirming stores the purchase; the photo is then deleted.
struct ReceiptReview: View {
	@ObservedObject var store: HouseStore
	let done: () -> Void
	@State private var draft: ReceiptDraft
	@State private var marketName: String
	@State private var date: Date
	@State private var editing: ReceiptLine?
	@State private var showingPhoto = false
	@State private var busy = false
	@State private var error: String?
	@State private var discarding = false

	init(store: HouseStore, draft: ReceiptDraft, done: @escaping () -> Void) {
		self.store = store
		self.done = done
		_draft = State(initialValue: draft)
		_marketName = State(initialValue: draft.market.name)
		_date = State(initialValue: draft.purchasedAt ?? .now)
	}

	private var total: Double { draft.lines.reduce(0) { $0 + $1.totalPrice } }

	var body: some View {
		List {
			Section {
				TextField("Market", text: $marketName).font(Type.text(17, .semibold))
				DatePicker("Date", selection: $date, displayedComponents: [.date, .hourAndMinute])
				HStack {
					Text("Total")
					Spacer()
					Text(money(draft.total ?? total)).font(Type.text(17, .semibold))
				}
				if draft.hasPhoto {
					Button { showingPhoto = true } label: { Label("See the photo", systemImage: "doc.text.image") }
				}
			} footer: {
				Text(draft.source == "nfce" ? "Read from SEFAZ." : "Read from the photo. Check the names, amounts and prices.")
			}
			Section {
				ForEach($draft.lines) { $line in
					HStack(spacing: 10) {
						Button { line.toStock.toggle() } label: {
							Image(systemName: line.toStock ? "checkmark.circle.fill" : "circle")
								.font(.system(size: 22))
								.foregroundColor(line.toStock ? Theme.accent : Theme.muted.opacity(0.6))
								.frame(width: 44, height: 44)
						}
						.buttonStyle(.plain)
						.accessibilityLabel(Text(line.toStock ? "Goes into the stock" : "Stays out of the stock"))
						Button { editing = line } label: { LineRow(line: line, houseID: store.houseID) }
							.buttonStyle(.plain)
					}
					.listRowInsets(EdgeInsets(top: 0, leading: 6, bottom: 0, trailing: 16))
				}
				.onDelete { draft.lines.remove(atOffsets: $0) }
			} header: {
				Text("\(draft.lines.count) items")
			} footer: {
				Text("Ticked items go into the stock and leave the shopping list. All of them count for prices.")
			}
			if let error {
				Section { Text(error).foregroundColor(Theme.warn) }
			}
			Section {
				Button { confirm() } label: {
					ZStack {
						Text("Confirm").opacity(busy ? 0 : 1)
						if busy { ProgressView().tint(Theme.onAccent) }
					}
				}
				.buttonStyle(PrimaryButtonStyle())
				.disabled(busy || draft.lines.isEmpty)
				.listRowBackground(Color.clear)
				.listRowInsets(EdgeInsets())
				Button("Discard receipt", role: .destructive) { discarding = true }
					.frame(maxWidth: .infinity, minHeight: 44)
					.listRowBackground(Color.clear)
			}
		}
		.scrollContentBackground(.hidden)
		.background(Theme.bg.ignoresSafeArea())
		.navigationTitle(Text("Review the receipt"))
		.navigationBarTitleDisplayMode(.inline)
		.sheet(item: $editing) { line in
			ReceiptLineEditor(store: store, line: line) { edited in
				if let i = draft.lines.firstIndex(where: { $0.id == edited.id }) { draft.lines[i] = edited }
			}
		}
		.sheet(isPresented: $showingPhoto) { DraftPhoto(store: store, draftID: draft.id) }
		.confirmationDialog("Discard this receipt? Nothing from it is kept.", isPresented: $discarding, titleVisibility: .visible) {
			Button("Discard", role: .destructive) { discard() }
		}
	}

	private func confirm() {
		busy = true
		error = nil
		Task {
			do {
				_ = try await API.confirmReceipt(draft.id, in: store.houseID, marketName: marketName, purchasedAt: date, lines: draft.lines)
				await store.receiptsChanged()
				done()
			} catch {
				if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			}
			busy = false
		}
	}

	private func discard() {
		Task {
			try? await API.discardReceipt(draft.id, in: store.houseID)
			await store.receiptsChanged()
			done()
		}
	}
}

/// One receipt line: icon, name (and how it was printed), amount and price.
private struct LineRow: View {
	let line: ReceiptLine
	let houseID: String

	var body: some View {
		HStack(spacing: 12) {
			ItemIconView(icon: line.fields.itemIcon, category: line.fields.category, houseID: houseID, size: 40)
			VStack(alignment: .leading, spacing: 2) {
				Text(line.fields.name).font(Type.text(16, .medium)).foregroundColor(Theme.text)
				Text(verbatim: [line.rawName, amount(line.fields.quantity, line.fields.unit)].compactMap { $0?.isEmpty == false ? $0 : nil }.joined(separator: " · "))
					.font(Type.text(12))
					.foregroundColor(Theme.muted)
					.lineLimit(1)
			}
			Spacer(minLength: 8)
			Text(money(line.totalPrice)).font(Type.text(15, .medium)).foregroundColor(Theme.text)
		}
		.frame(minHeight: 56)
		.contentShape(Rectangle())
	}
}

/// Fixing one line read from a receipt.
private struct ReceiptLineEditor: View {
	@ObservedObject var store: HouseStore
	@State var line: ReceiptLine
	let save: (ReceiptLine) -> Void
	@Environment(\.dismiss) private var dismiss
	@State private var quantity = ""
	@State private var unitPrice = ""
	@State private var totalPrice = ""
	@State private var pickingIcon = false

	var body: some View {
		NavigationStack {
			Form {
				Section {
					HStack(spacing: 14) {
						Button { pickingIcon = true } label: {
							ItemIconView(icon: line.fields.itemIcon, category: line.fields.category, houseID: store.houseID, size: 52)
						}
						.buttonStyle(.plain)
						TextField("Name", text: $line.fields.name).font(Type.text(17, .medium))
					}
					Picker("Category", selection: $line.fields.category) {
						ForEach(ItemCategory.allCases) { Text($0.title).tag($0) }
					}
				} footer: {
					if !line.rawName.isEmpty { Text("On the receipt: \(line.rawName)") }
				}
				Section("Amount") {
					HStack {
						TextField("Quantity", text: $quantity).keyboardType(.decimalPad)
						Picker("Unit", selection: $line.fields.unit) {
							Text("No unit").tag(ItemUnit?.none)
							ForEach(ItemUnit.allCases) { Text($0.title).tag(ItemUnit?.some($0)) }
						}
						.labelsHidden()
					}
				}
				Section("Price") {
					LabeledContent("Unit price") { TextField("0,00", text: $unitPrice).keyboardType(.decimalPad).multilineTextAlignment(.trailing) }
					LabeledContent("Total") { TextField("0,00", text: $totalPrice).keyboardType(.decimalPad).multilineTextAlignment(.trailing) }
				}
				Section { Toggle("Goes into the stock", isOn: $line.toStock) }
			}
			.scrollContentBackground(.hidden)
			.background(Theme.bg.ignoresSafeArea())
			.navigationTitle(Text("Edit item"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar {
				ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
				ToolbarItem(placement: .confirmationAction) {
					Button("Save") {
						line.fields.quantity = ItemEditor.number(quantity)
						line.unitPrice = ItemEditor.number(unitPrice)
						line.totalPrice = ItemEditor.number(totalPrice) ?? 0
						save(line)
						dismiss()
					}
					.disabled(line.fields.name.trimmingCharacters(in: .whitespaces).isEmpty)
				}
			}
			.sheet(isPresented: $pickingIcon) {
				IconPicker(store: store, icon: $line.fields.itemIcon, category: $line.fields.category) {}
			}
		}
		.onAppear {
			quantity = line.fields.quantity.map(ItemEditor.format) ?? ""
			unitPrice = line.unitPrice.map(ItemEditor.format) ?? ""
			totalPrice = ItemEditor.format(line.totalPrice)
		}
	}
}

/// A draft's photo, while it waits for review.
private struct DraftPhoto: View {
	@ObservedObject var store: HouseStore
	let draftID: String
	@Environment(\.dismiss) private var dismiss
	@State private var image: UIImage?

	var body: some View {
		NavigationStack {
			ScrollView {
				if let image {
					Image(uiImage: image).resizable().scaledToFit().padding()
				} else {
					ProgressView().frame(maxWidth: .infinity, minHeight: 300)
				}
			}
			.background(Theme.bg.ignoresSafeArea())
			.toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
		}
		.task {
			if let data = try? await API.receiptPhoto(draftID, in: store.houseID) { image = UIImage(data: data) }
		}
	}
}

/// Reais, as people read them: "R$ 12,90".
func money(_ value: Double) -> String {
	value.formatted(.currency(code: "BRL").locale(Locale(identifier: Lang.portuguese ? "pt_BR" : "en_US")))
}

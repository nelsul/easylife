import Charts
import EasyLifeKit
import SwiftUI

/// What the house spent and what things cost: the month's total, the purchases, and each product's
/// latest price at every market, with its history.
struct PricesView: View {
	@ObservedObject var store: HouseStore
	@State private var tab = 0
	@State private var purchases: [Purchase] = []
	@State private var products: [ProductPrices] = []
	@State private var query = ""
	@State private var error: String?

	var body: some View {
		List {
			Section {
				VStack(alignment: .leading, spacing: 4) {
					Text(monthTitle).font(Type.text(14, .semibold)).foregroundColor(Theme.mintInk)
					Text(money(store.spending?.total ?? 0)).font(Type.display(34)).foregroundColor(Theme.text)
					if let s = store.spending {
						Text("\(s.purchases) purchases at \(s.markets) markets").font(Type.text(13)).foregroundColor(Theme.mintInk)
					}
				}
				.padding(.vertical, 6)
				.listRowBackground(Theme.mint)
			}
			Picker("", selection: $tab) {
				Text("Prices").tag(0)
				Text("Purchases").tag(1)
			}
			.pickerStyle(.segmented)
			.listRowBackground(Color.clear)
			.listRowInsets(EdgeInsets())
			if tab == 0 {
				if products.isEmpty {
					Text("Prices show up here once you add receipts.").font(Type.text(15)).foregroundColor(Theme.muted).listRowBackground(Color.clear)
				}
				ForEach(products) { p in
					NavigationLink { PriceHistoryView(store: store, product: p) } label: { ProductRow(product: p, houseID: store.houseID) }
						.listRowBackground(Theme.card)
				}
			} else {
				ForEach(purchases) { p in
					NavigationLink { PurchaseDetail(store: store, purchase: p) } label: { PurchaseRow(purchase: p) }
						.listRowBackground(Theme.card)
				}
			}
			if let error {
				Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn).listRowBackground(Color.clear)
			}
		}
		.scrollContentBackground(.hidden)
		.background(Theme.bg.ignoresSafeArea())
		.searchable(text: $query, placement: .navigationBarDrawer(displayMode: .automatic), prompt: Text("Search a product"))
		.navigationTitle(Text("Prices and spending"))
		.task(id: query) { await loadProducts() }
		.task { await loadPurchases() }
		.refreshable {
			await loadPurchases()
			await loadProducts()
			await store.receiptsChanged()
		}
	}

	private var monthTitle: String {
		String(localized: "Spent in \(Date.now.formatted(.dateTime.month(.wide)))")
	}

	private func loadProducts() async {
		do { products = try await API.products(of: store.houseID, matching: query) } catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}

	private func loadPurchases() async {
		do { purchases = try await API.purchases(of: store.houseID) } catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}
}

/// A product, with where it was cheapest last time.
private struct ProductRow: View {
	let product: ProductPrices
	let houseID: String

	var body: some View {
		HStack(spacing: 12) {
			ItemIconView(icon: ItemIcon(product.icon), category: product.category, houseID: houseID, size: 40)
			VStack(alignment: .leading, spacing: 2) {
				Text(product.name).font(Type.text(16, .medium)).foregroundColor(Theme.text)
				if let best = product.markets.first {
					Text(verbatim: "\(unitPrice(best)) · \(best.market.name)").font(Type.text(13)).foregroundColor(Theme.muted)
				}
			}
			Spacer()
			if product.markets.count > 1 {
				Text("\(product.markets.count) markets").font(Type.text(12, .semibold)).foregroundColor(Theme.skyInk)
					.padding(.horizontal, 8).padding(.vertical, 3).background(Theme.sky, in: Capsule())
			}
		}
		.frame(minHeight: 52)
	}
}

/// "R$ 4,29/L", or the line's total when the unit price is unknown.
func unitPrice(_ p: PricePoint) -> String {
	guard let up = p.unitPrice else { return money(p.totalPrice) }
	guard let unit = p.unit, unit != .un else { return money(up) }
	return "\(money(up))/\(unit == .l ? "L" : unit.rawValue)"
}

/// What a product cost over time, at each market.
struct PriceHistoryView: View {
	@ObservedObject var store: HouseStore
	let product: ProductPrices
	@State private var points: [PricePoint] = []

	var body: some View {
		List {
			Section {
				if points.count > 1 {
					Chart(points.filter { $0.unitPrice != nil }) { p in
						LineMark(x: .value("Date", p.purchasedAt), y: .value("Price", p.unitPrice ?? 0))
							.foregroundStyle(by: .value("Market", p.market.name))
						PointMark(x: .value("Date", p.purchasedAt), y: .value("Price", p.unitPrice ?? 0))
							.foregroundStyle(by: .value("Market", p.market.name))
					}
					.frame(height: 200)
					.padding(.vertical, 8)
				}
			}
			Section("Latest at each market") {
				ForEach(product.markets) { p in
					HStack {
						VStack(alignment: .leading, spacing: 2) {
							Text(p.market.name).font(Type.text(15, .medium))
							Text(p.purchasedAt.formatted(date: .abbreviated, time: .omitted)).font(Type.text(12)).foregroundColor(Theme.muted)
						}
						Spacer()
						Text(unitPrice(p)).font(Type.text(15, .semibold))
					}
				}
			}
			Section("Every purchase") {
				ForEach(points) { p in
					HStack {
						VStack(alignment: .leading, spacing: 2) {
							Text(p.market.name).font(Type.text(15))
							Text(p.purchasedAt.formatted(date: .abbreviated, time: .omitted)).font(Type.text(12)).foregroundColor(Theme.muted)
						}
						Spacer()
						VStack(alignment: .trailing, spacing: 2) {
							Text(unitPrice(p)).font(Type.text(15, .medium))
							if let a = amount(p.quantity, p.unit) { Text(a).font(Type.text(12)).foregroundColor(Theme.muted) }
						}
					}
				}
			}
		}
		.scrollContentBackground(.hidden)
		.background(Theme.bg.ignoresSafeArea())
		.navigationTitle(Text(product.name))
		.task { points = (try? await API.priceHistory(of: product.name, in: store.houseID)) ?? [] }
	}
}

private struct PurchaseRow: View {
	let purchase: Purchase

	var body: some View {
		HStack {
			VStack(alignment: .leading, spacing: 2) {
				Text(purchase.market.name).font(Type.text(16, .medium)).foregroundColor(Theme.text)
				Text("\(purchase.purchasedAt.formatted(date: .abbreviated, time: .shortened)) · \(purchase.itemCount) items")
					.font(Type.text(13)).foregroundColor(Theme.muted)
			}
			Spacer()
			Text(money(purchase.total)).font(Type.text(16, .semibold)).foregroundColor(Theme.text)
		}
		.frame(minHeight: 52)
	}
}

/// One purchase, line by line.
struct PurchaseDetail: View {
	@ObservedObject var store: HouseStore
	let purchase: Purchase
	@State private var items: [PurchaseItem] = []

	var body: some View {
		List {
			Section {
				LabeledContent("Date", value: purchase.purchasedAt.formatted(date: .long, time: .shortened))
				LabeledContent("Total", value: money(purchase.total))
				LabeledContent("Added by", value: purchase.createdBy.name)
			}
			Section {
				ForEach(items) { it in
					HStack(spacing: 12) {
						ItemIconView(icon: it.fields.itemIcon, category: it.fields.category, houseID: store.houseID, size: 36)
						VStack(alignment: .leading, spacing: 2) {
							Text(it.fields.name).font(Type.text(15, .medium))
							Text(verbatim: [it.rawName, amount(it.fields.quantity, it.fields.unit)].compactMap { $0?.isEmpty == false ? $0 : nil }.joined(separator: " · "))
								.font(Type.text(12)).foregroundColor(Theme.muted).lineLimit(1)
						}
						Spacer()
						Text(money(it.totalPrice)).font(Type.text(15))
					}
				}
			}
		}
		.scrollContentBackground(.hidden)
		.background(Theme.bg.ignoresSafeArea())
		.navigationTitle(Text(purchase.market.name))
		.task { items = (try? await API.purchase(purchase.id, in: store.houseID).1) ?? [] }
	}
}

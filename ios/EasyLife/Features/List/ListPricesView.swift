import EasyLifeKit
import SwiftUI

/// The list's estimate and the best single market, on top of the shopping list.
struct ListPricesCard: View {
	let prices: ListPrices
	let open: () -> Void

	var body: some View {
		Button(action: open) {
			VStack(alignment: .leading, spacing: 10) {
				HStack(alignment: .firstTextBaseline) {
					VStack(alignment: .leading, spacing: 2) {
						Text("Estimated").font(Type.text(13, .semibold)).foregroundColor(Theme.skyInk)
						Text(money(prices.estimate)).font(Type.display(28)).foregroundColor(Theme.text)
					}
					Spacer()
					Text("\(prices.covered) of \(prices.of) items").font(Type.text(13)).foregroundColor(Theme.skyInk)
				}
				if let best = prices.markets.first {
					HStack(spacing: 8) {
						Image(systemName: "cart").foregroundColor(Theme.skyInk)
						Text("All at \(best.market.name): \(money(best.total))")
							.font(Type.text(14, .medium)).foregroundColor(Theme.text)
						Spacer(minLength: 4)
						Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundColor(Theme.muted)
					}
				}
			}
			.padding(16)
			.frame(maxWidth: .infinity, alignment: .leading)
			.background(Theme.sky, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
		}
		.buttonStyle(.plain)
	}
}

/// Where to buy: each market's total for the list, and each item's prices by market.
struct ListPricesView: View {
	let prices: ListPrices
	let names: [String: String]
	@Environment(\.dismiss) private var dismiss

	var body: some View {
		NavigationStack {
			List {
				Section {
					ForEach(Array(prices.markets.enumerated()), id: \.offset) { i, m in
						HStack {
							VStack(alignment: .leading, spacing: 2) {
								Text(m.market.name).font(Type.text(16, .semibold)).foregroundColor(Theme.text)
								Text("\(m.covered) of \(prices.of) items").font(Type.text(13)).foregroundColor(Theme.muted)
							}
							Spacer()
							Text(money(m.total)).font(Type.display(18)).foregroundColor(i == 0 ? Theme.accent : Theme.text)
						}
					}
				} header: {
					Text("Everything at one market")
				} footer: {
					Text("Buying each item where it's cheapest: \(money(prices.estimate)).")
				}
				Section {
					ForEach(prices.items) { item in
						VStack(alignment: .leading, spacing: 6) {
							Text(names[item.itemID] ?? item.product).font(Type.text(16, .semibold)).foregroundColor(Theme.text)
							if let name = names[item.itemID], name != item.product {
								Text(item.product).font(Type.text(12)).foregroundColor(Theme.muted)
							}
							ForEach(Array(item.markets.enumerated()), id: \.offset) { i, p in
								HStack {
									Text(p.market.name).font(Type.text(14)).foregroundColor(i == 0 ? Theme.accent : Theme.text)
									Spacer()
									Text(price(p)).font(Type.text(14, i == 0 ? .semibold : .regular)).foregroundColor(i == 0 ? Theme.accent : Theme.text)
								}
							}
						}
						.padding(.vertical, 4)
					}
				} header: {
					Text("By item")
				} footer: {
					Text("Averages of the last 90 days, from EasyLife receipts. Other houses' prices count only when at least two of them bought it there.")
				}
			}
			.navigationTitle(Text("Where to buy"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
		}
	}

	private func price(_ p: ListPrices.Price) -> String {
		switch p.unit {
		case "kg": String(localized: "\(money(p.price)) / kg")
		case "l": String(localized: "\(money(p.price)) / l")
		default: money(p.price)
		}
	}
}

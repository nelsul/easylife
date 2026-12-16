import EasyLifeKit
import SwiftUI

/// The home tab: the app's name, the open house, a greeting and the house's people.
struct HomeView: View {
	@Binding var tab: Tab
	@EnvironmentObject private var model: AppModel
	@State private var creating = false
	@StateObject private var status = StatusModel()

	var body: some View {
		ScrollView {
			VStack(alignment: .leading, spacing: 18) {
				header
				Text("Hi, \(model.me?.firstName ?? "")")
					.font(Type.display(32))
					.foregroundColor(Theme.text)
				StatusStrip(status: status, me: model.me)
				ForEach(model.invites) { invite in
					InviteCard(invite: invite)
				}
				if let store = model.store {
					HomeSummary(store: store, tab: $tab)
				}
				if let house = model.currentHouse {
					HouseCard(house: house, members: model.members) { model.peopleOf = house }
				} else {
					FirstHouseCard { creating = true }
				}
				if let error = model.error {
					Text(error)
						.font(Type.text(14, .medium))
						.foregroundColor(Theme.warn)
				}
			}
			.padding(.horizontal, 20)
			.padding(.top, 8)
		}
		.tabBarClearance()
		.background(Theme.bg.ignoresSafeArea())
		.refreshable {
			await model.load()
			await status.load()
		}
		.task { await status.load() }
		.sheet(isPresented: $creating) { NewHouseView() }
		.sheet(item: $model.peopleOf) { PeopleView(house: $0) }
	}

	private var header: some View {
		HStack(spacing: 8) {
			HStack(spacing: 8) {
				LogoMark(size: 30)
				Wordmark(size: 21)
			}
			Spacer(minLength: 8)
			if !model.houses.isEmpty { housePicker }
			Menu {
				if let me = model.me { Text(verbatim: "\(me.name) · @\(me.handle)") }
				Button(role: .destructive) { Task { await model.signOut() } } label: {
					Label("Sign out", systemImage: "rectangle.portrait.and.arrow.right")
				}
			} label: {
				Avatar(name: model.me?.name ?? "?", size: 44)
			}
			.accessibilityLabel(Text("Profile"))
		}
		.frame(minHeight: 44)
	}

	private var housePicker: some View {
		Menu {
			ForEach(model.houses) { house in
				Button { Task { await model.open(house) } } label: {
					if house.id == model.currentHouse?.id {
						Label(house.name, systemImage: "checkmark")
					} else {
						Text(house.name)
					}
				}
			}
			Divider()
			Button { creating = true } label: { Label("New house", systemImage: "plus") }
		} label: {
			HStack(spacing: 4) {
				Text(model.currentHouse?.name ?? "")
					.font(Type.text(14, .semibold))
					.lineLimit(1)
				Image(systemName: "chevron.down")
					.font(.system(size: 12, weight: .bold))
					.foregroundColor(Theme.muted)
			}
			.foregroundColor(Theme.text)
			.padding(.leading, 14)
			.padding(.trailing, 10)
			.frame(minHeight: 44)
			.background(Theme.card, in: Capsule())
		}
		.accessibilityLabel(Text("Switch house"))
	}
}

/// The open house and who is in it.
private struct HouseCard: View {
	let house: House
	let members: [Member]
	let invite: () -> Void

	var body: some View {
		Card {
			HStack(alignment: .firstTextBaseline) {
				Text(house.name)
					.font(Type.display(22))
					.foregroundColor(Theme.text)
				Spacer()
				Text(house.role == .owner ? LocalizedStringKey("Owner") : LocalizedStringKey("Member"))
					.font(Type.text(12, .semibold))
					.foregroundColor(Theme.mintInk)
					.padding(.horizontal, 10)
					.padding(.vertical, 4)
					.background(Theme.mint, in: Capsule())
			}
			Text("\(house.memberCount) people in this house")
				.font(Type.text(14))
				.foregroundColor(Theme.muted)
				.padding(.top, 4)
			ForEach(members) { m in
				PersonRow(name: m.name, handle: m.handle)
			}
			.padding(.top, 8)
			if house.role == .owner {
				Button(action: invite) { Label("Invite people", systemImage: "person.badge.plus") }
					.buttonStyle(SoftButtonStyle())
					.padding(.top, 10)
			}
		}
	}
}

/// A house the person was invited to: accept or decline.
private struct InviteCard: View {
	let invite: HouseInvite
	@EnvironmentObject private var model: AppModel
	@State private var busy = false

	var body: some View {
		Card {
			Text("\(invite.invitedBy.firstName) invited you to \(invite.house.name)")
				.font(Type.display(19))
				.foregroundColor(Theme.text)
			Text("\(invite.house.memberCount) people in this house")
				.font(Type.text(14))
				.foregroundColor(Theme.muted)
				.padding(.top, 2)
			HStack(spacing: 10) {
				Button("Decline") { run { await model.decline(invite) } }
					.font(Type.text(15, .semibold))
					.foregroundColor(Theme.muted)
					.frame(maxWidth: .infinity, minHeight: 46)
					.background(Theme.field, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
				Button("Join") { run { await model.accept(invite) } }
					.buttonStyle(SoftButtonStyle())
			}
			.disabled(busy)
			.padding(.top, 12)
		}
	}

	private func run(_ work: @escaping () async -> Void) {
		busy = true
		Task {
			await work()
			busy = false
		}
	}
}

/// Shown until the person has a house.
private struct FirstHouseCard: View {
	let create: () -> Void

	var body: some View {
		Card {
			Text("Create your first house")
				.font(Type.display(22))
				.foregroundColor(Theme.text)
			Text("A house keeps its own stock, shopping list and spending. You can be in more than one.")
				.font(Type.text(15))
				.foregroundColor(Theme.muted)
				.padding(.top, 6)
			Button("Create house", action: create)
				.buttonStyle(SoftButtonStyle())
				.padding(.top, 14)
		}
	}
}

/// The open house at a glance: the list's size, what's in stock, and what's running low or expiring.
private struct HomeSummary: View {
	@ObservedObject var store: HouseStore
	@Binding var tab: Tab
	@State private var showingPrices = false
	@State private var reviewing: ReceiptDraft?

	var body: some View {
		VStack(spacing: 16) {
			ForEach(store.drafts) { d in
				Button { reviewing = d } label: {
					HStack(spacing: 12) {
						Image(systemName: "doc.text.magnifyingglass").font(.system(size: 22, weight: .semibold)).foregroundColor(Theme.skyInk)
						VStack(alignment: .leading, spacing: 2) {
							Text("Receipt waiting for review").font(Type.text(15, .semibold)).foregroundColor(Theme.text)
							Text(verbatim: "\(d.market.name) · \(money(d.total ?? 0))").font(Type.text(13)).foregroundColor(Theme.muted)
						}
						Spacer()
						Image(systemName: "chevron.right").foregroundColor(Theme.muted)
					}
					.padding(16)
					.background(Theme.sky, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
				}
				.buttonStyle(.plain)
			}
			HStack(spacing: 12) {
				tile("Spent in \(Date.now.formatted(.dateTime.month(.wide)))", money(store.spending?.total ?? 0),
					"\(store.spending?.purchases ?? 0) purchases", Theme.mint, Theme.mintInk) { showingPrices = true }
				tile("Shopping list", "\(store.toBuy.count)", "to buy", Theme.sky, Theme.skyInk) { tab = .list }
			}
			if !store.lowOrExpiring.isEmpty { attention }
		}
		.sheet(isPresented: $showingPrices) {
			NavigationStack {
				PricesView(store: store)
					.toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { showingPrices = false } } }
			}
		}
		.sheet(item: $reviewing) { d in
			NavigationStack {
				ReceiptReview(store: store, draft: d) { reviewing = nil }
					.toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { reviewing = nil } } }
			}
		}
	}

	private func tile(_ title: LocalizedStringKey, _ number: String, _ caption: LocalizedStringKey, _ bg: Color, _ fg: Color, action: @escaping () -> Void) -> some View {
		Button(action: action) {
			VStack(alignment: .leading, spacing: 2) {
				Text(title).font(Type.text(13, .semibold)).foregroundColor(fg)
				Spacer(minLength: 12)
				Text(verbatim: number).font(Type.display(number.count > 7 ? 26 : 32)).foregroundColor(Theme.text)
					.lineLimit(1).minimumScaleFactor(0.7)
				Text(caption).font(Type.text(12, .medium)).foregroundColor(fg)
			}
			.padding(.horizontal, 16)
			.padding(.vertical, 14)
			.frame(maxWidth: .infinity, minHeight: 112, alignment: .leading)
			.background(bg, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
		}
		.buttonStyle(.plain)
	}

	private var attention: some View {
		let items = Array(store.lowOrExpiring.prefix(4))
		let missing = store.lowOrExpiring.filter { !store.isOnList($0) }
		return Card {
			HStack {
				Text("Running low or expiring")
					.font(Type.text(15, .semibold))
					.foregroundColor(Theme.text)
				Spacer()
				Button("See stock") { tab = .stock }
					.font(Type.text(13, .medium))
					.foregroundColor(Theme.accent)
					.frame(minHeight: 44)
			}
			ForEach(items) { item in
				StockRow(item: item, houseID: store.houseID, onList: store.isOnList(item))
			}
			if !missing.isEmpty {
				Button("Put \(missing.count) on the list") { Task { await store.putOnList(missing) } }
					.buttonStyle(SoftButtonStyle())
					.padding(.top, 8)
			}
		}
	}
}

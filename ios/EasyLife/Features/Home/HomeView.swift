import EasyLifeKit
import SwiftUI

/// The home tab: the app's name, the open house, a greeting and the house's people.
struct HomeView: View {
	@EnvironmentObject private var model: AppModel
	@State private var creating = false

	var body: some View {
		ScrollView {
			VStack(alignment: .leading, spacing: 18) {
				header
				Text("Hi, \(model.me?.firstName ?? "")")
					.font(Type.display(32))
					.foregroundColor(Theme.text)
				if let house = model.currentHouse {
					HouseCard(house: house, members: model.members)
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
		.background(Theme.bg.ignoresSafeArea())
		.refreshable { await model.load() }
		.sheet(isPresented: $creating) { NewHouseView() }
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
				HStack(spacing: 12) {
					Avatar(name: m.name.isEmpty ? m.handle : m.name, size: 36)
					VStack(alignment: .leading, spacing: 2) {
						Text(m.name.isEmpty ? m.handle : m.name)
							.font(Type.text(15, .medium))
							.foregroundColor(Theme.text)
						Text(verbatim: "@\(m.handle)")
							.font(Type.text(13))
							.foregroundColor(Theme.muted)
					}
				}
				.frame(minHeight: 52)
			}
			.padding(.top, 8)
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

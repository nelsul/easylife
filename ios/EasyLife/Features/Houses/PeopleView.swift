import EasyLifeKit
import SwiftUI

/// The owner bringing people in: the house's link, the requests it brings, and friends to invite.
struct PeopleView: View {
	let house: House
	@EnvironmentObject private var model: AppModel
	@Environment(\.dismiss) private var dismiss
	@State private var link: HouseLink?
	@State private var waiting: Waiting?
	@State private var friends: [Friend] = []
	@State private var loaded = false
	@State private var busy: String?
	@State private var error: String?

	var body: some View {
		NavigationStack {
			ScrollView {
				VStack(alignment: .leading, spacing: 16) {
					linkCard
					if let requests = waiting?.requests, !requests.isEmpty { requestsCard(requests) }
					friendsCard
					if let error {
						Text(error)
							.font(Type.text(14, .medium))
							.foregroundColor(Theme.warn)
					}
				}
				.padding(20)
			}
			.background(Theme.bg.ignoresSafeArea())
			.navigationTitle(Text("Invite people"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar {
				ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
			}
			.refreshable { await load() }
		}
		.task { await load() }
		.onDisappear { Task { await model.refreshHouse() } }
	}

	// MARK: The link

	private var linkCard: some View {
		Card {
			Text("Link")
				.font(Type.display(20))
				.foregroundColor(Theme.text)
			Text("Whoever opens it asks to join, and you approve. It works for 7 days.")
				.font(Type.text(14))
				.foregroundColor(Theme.muted)
				.padding(.top, 4)
			if let link {
				Text(link.url.absoluteString)
					.font(Type.text(15, .medium))
					.foregroundColor(Theme.skyInk)
					.lineLimit(1)
					.truncationMode(.middle)
					.textSelection(.enabled)
					.padding(.top, 12)
				Text("Works until \(link.expiresAt.formatted(date: .abbreviated, time: .shortened))")
					.font(Type.text(13))
					.foregroundColor(Theme.muted)
					.padding(.top, 2)
				HStack(spacing: 10) {
					ShareLink(item: link.url, message: Text("Join \(house.name) on EasyLife")) {
						Label("Share", systemImage: "square.and.arrow.up")
					}
					.buttonStyle(SoftButtonStyle())
					Button { act("link") { self.link = try await API.newLink(for: house.id) } } label: {
						Label("New link", systemImage: "arrow.clockwise")
					}
					.buttonStyle(SoftButtonStyle())
					.disabled(busy != nil)
				}
				.padding(.top, 12)
			} else if loaded {
				Button { act("link") { self.link = try await API.newLink(for: house.id) } } label: {
					Label("Create link", systemImage: "link")
				}
				.buttonStyle(SoftButtonStyle())
				.disabled(busy != nil)
				.padding(.top, 12)
			}
		}
	}

	// MARK: Requests through the link

	private func requestsCard(_ requests: [WaitingPerson]) -> some View {
		Card {
			Text("Asking to join")
				.font(Type.display(20))
				.foregroundColor(Theme.text)
			ForEach(requests) { p in
				HStack(spacing: 12) {
					PersonRow(name: p.name, handle: p.handle, avatarURL: p.avatarURL)
					Button { act(p.id) { try await API.declineRequest(p.id, in: house.id) } } label: {
						Image(systemName: "xmark").font(.system(size: 15, weight: .bold))
					}
					.foregroundColor(Theme.muted)
					.frame(width: 44, height: 44)
					.accessibilityLabel(Text("Decline"))
					Button("Approve") { act(p.id) { try await API.approve(p.id, in: house.id) } }
						.font(Type.text(14, .semibold))
						.foregroundColor(Theme.onAccent)
						.padding(.horizontal, 14)
						.frame(minHeight: 36)
						.background(Theme.accent, in: Capsule())
						.frame(minHeight: 44)
				}
				.disabled(busy != nil)
			}
			.padding(.top, 6)
		}
	}

	// MARK: Friends

	private var friendsCard: some View {
		Card {
			Text("Friends")
				.font(Type.display(20))
				.foregroundColor(Theme.text)
			if loaded && friends.isEmpty {
				Text("Your friends on your nelsul.com account show up here.")
					.font(Type.text(14))
					.foregroundColor(Theme.muted)
					.padding(.top, 4)
			}
			ForEach(friends) { f in
				HStack(spacing: 12) {
					PersonRow(name: f.name, handle: f.handle, avatarURL: f.avatarURL)
					friendAction(f)
				}
				.disabled(busy != nil)
			}
			.padding(.top, 6)
		}
	}

	@ViewBuilder private func friendAction(_ f: Friend) -> some View {
		switch f.state {
		case .none:
			pill("Invite", filled: true) { act(f.id) { try await API.invite(accountID: f.accountID, to: house.id) } }
		case .invited:
			pill("Invited", filled: false) {
				// Cancelling needs the person's EasyLife id, from the waiting list.
				if let p = waiting?.invites.first(where: { $0.handle == f.handle }) {
					act(f.id) { try await API.cancelInvite(p.id, in: house.id) }
				}
			}
			.accessibilityHint(Text("Cancels the invite"))
		case .requested:
			pill("Approve", filled: true) { act(f.id) { try await API.invite(accountID: f.accountID, to: house.id) } }
		case .member:
			Text("In the house")
				.font(Type.text(13, .medium))
				.foregroundColor(Theme.muted)
		}
	}

	private func pill(_ title: LocalizedStringKey, filled: Bool, action: @escaping () -> Void) -> some View {
		Button(action: action) {
			Text(title)
				.font(Type.text(14, .semibold))
				.foregroundColor(filled ? Theme.onAccent : Theme.mintInk)
				.padding(.horizontal, 14)
				.frame(minHeight: 36)
				.background(filled ? Theme.accent : Theme.mint, in: Capsule())
				.frame(minHeight: 44)
		}
	}

	// MARK: Loading

	private func load() async {
		do {
			async let l = API.link(of: house.id)
			async let w = API.waiting(in: house.id)
			async let f = API.friends(of: house.id)
			(link, waiting, friends) = try await (l, w, f)
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
		loaded = true
	}

	/// Runs an action for one row (key), then reloads the lists.
	private func act(_ key: String, _ work: @escaping () async throws -> Void) {
		busy = key
		error = nil
		Task {
			do {
				try await work()
				await load()
			} catch {
				if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			}
			busy = nil
		}
	}
}

/// A person's initial, name and @.
struct PersonRow: View {
	let name: String
	let handle: String
	var avatarURL = ""

	var body: some View {
		HStack(spacing: 12) {
			Avatar(name: name.isEmpty ? handle : name, size: 36, url: avatarURL)
			VStack(alignment: .leading, spacing: 2) {
				Text(name.isEmpty ? handle : name)
					.font(Type.text(15, .medium))
					.foregroundColor(Theme.text)
				Text(verbatim: "@\(handle)")
					.font(Type.text(13))
					.foregroundColor(Theme.muted)
			}
			Spacer(minLength: 0)
		}
		.frame(minHeight: 52)
	}
}

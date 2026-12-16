import EasyLifeKit
import SwiftUI

/// A house's link, opened: the house, and asking to join it. The owner approves.
struct JoinView: View {
	let code: String
	@EnvironmentObject private var model: AppModel
	@Environment(\.dismiss) private var dismiss
	@State private var preview: JoinPreview?
	@State private var busy = false
	@State private var error: String?

	var body: some View {
		NavigationStack {
			VStack(alignment: .leading, spacing: 16) {
				if let preview {
					HouseCardView(card: preview.house)
					Text(explanation(preview.state))
						.font(Type.text(15))
						.foregroundColor(Theme.muted)
						.frame(maxWidth: .infinity, alignment: .leading)
					Spacer()
					actions(preview)
				} else if error == nil {
					ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
				}
				if let error {
					Text(error)
						.font(Type.text(15, .medium))
						.foregroundColor(Theme.warn)
					Spacer()
				}
			}
			.padding(20)
			.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
			.background(Theme.bg.ignoresSafeArea())
			.navigationTitle(Text("Join a house"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar {
				ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
			}
		}
		.presentationDetents([.medium, .large])
		.task { await load() }
	}

	private func explanation(_ state: JoinState) -> LocalizedStringKey {
		switch state {
		case .none: "Ask to join, and the house's owner lets you in."
		case .requested: "Request sent. The house's owner needs to approve it."
		case .invited: "The owner already invited you: you can come in."
		case .member: "You're already in this house."
		}
	}

	@ViewBuilder private func actions(_ p: JoinPreview) -> some View {
		switch p.state {
		case .none:
			Button { run { preview = try await API.requestJoin(code); await joinedIfMember() } } label: { busyLabel("Ask to join") }
				.buttonStyle(PrimaryButtonStyle())
				.disabled(busy)
		case .invited:
			Button { run { preview = try await API.requestJoin(code); await joinedIfMember() } } label: { busyLabel("Join") }
				.buttonStyle(PrimaryButtonStyle())
				.disabled(busy)
		case .requested:
			Button("Withdraw request") { run { try await API.withdrawRequest(to: p.house.id); preview = try await API.previewJoin(code) } }
				.buttonStyle(SoftButtonStyle())
				.disabled(busy)
		case .member:
			Button("Open house") { Task { await model.joined(p.house.id); dismiss() } }
				.buttonStyle(PrimaryButtonStyle())
		}
	}

	private func busyLabel(_ title: LocalizedStringKey) -> some View {
		ZStack {
			Text(title).opacity(busy ? 0 : 1)
			if busy { ProgressView().tint(Theme.onAccent) }
		}
	}

	private func load() async {
		do { preview = try await API.previewJoin(code) } catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}

	private func joinedIfMember() async {
		if let p = preview, p.state == .member {
			await model.joined(p.house.id)
			dismiss()
		}
	}

	private func run(_ work: @escaping () async throws -> Void) {
		busy = true
		error = nil
		Task {
			do { try await work() } catch {
				if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			}
			busy = false
		}
	}
}

/// A house as someone outside it sees it: its name, owner and how many people it has.
struct HouseCardView: View {
	let card: HouseCard

	var body: some View {
		Card {
			Text(card.name)
				.font(Type.display(24))
				.foregroundColor(Theme.text)
			HStack(spacing: 10) {
				Avatar(name: card.owner.name.isEmpty ? card.owner.handle : card.owner.name, size: 32, url: card.owner.avatarURL)
				VStack(alignment: .leading, spacing: 2) {
					Text("Owner: \(card.owner.firstName)")
						.font(Type.text(14, .medium))
						.foregroundColor(Theme.text)
					Text("\(card.memberCount) people in this house")
						.font(Type.text(13))
						.foregroundColor(Theme.muted)
				}
			}
			.padding(.top, 8)
		}
	}
}

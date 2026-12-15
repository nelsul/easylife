import EasyLifeKit
import SwiftUI

/// Naming and creating a house; the person becomes its owner.
struct NewHouseView: View {
	@EnvironmentObject private var model: AppModel
	@Environment(\.dismiss) private var dismiss
	@State private var name = ""
	@State private var busy = false
	@State private var error: String?
	@FocusState private var focused: Bool

	private var cleanName: String { name.trimmingCharacters(in: .whitespacesAndNewlines) }

	var body: some View {
		NavigationStack {
			VStack(alignment: .leading, spacing: 12) {
				Text("Give it a name your family will recognise, like “Apartment” or “Beach house”.")
					.font(Type.text(15))
					.foregroundColor(Theme.muted)
				TextField("House name", text: $name)
					.focused($focused)
					.submitLabel(.done)
					.onSubmit(create)
					.fieldStyle()
				if let error {
					Text(error)
						.font(Type.text(14, .medium))
						.foregroundColor(Theme.warn)
				}
				Spacer()
				Button(action: create) {
					ZStack {
						Text("Create house").opacity(busy ? 0 : 1)
						if busy { ProgressView().tint(Theme.onAccent) }
					}
				}
				.buttonStyle(PrimaryButtonStyle())
				.disabled(busy || cleanName.isEmpty)
			}
			.padding(20)
			.background(Theme.bg.ignoresSafeArea())
			.navigationTitle(Text("New house"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar {
				ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
			}
		}
		.presentationDetents([.medium])
		.onAppear { focused = true }
	}

	private func create() {
		guard !busy, !cleanName.isEmpty else { return }
		busy = true
		error = nil
		Task {
			do {
				try await model.createHouse(named: cleanName)
				dismiss()
			} catch {
				if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			}
			busy = false
		}
	}
}

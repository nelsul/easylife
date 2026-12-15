import EasyLifeKit
import SwiftUI

/// Sign-in at the account service: an email, then the code it sends.
struct LoginView: View {
	@EnvironmentObject private var model: AppModel
	@State private var email = ""
	@State private var code = ""
	@State private var codeSent = false
	@State private var busy = false
	@State private var error: String?
	@FocusState private var focused: Bool

	var body: some View {
		ScrollView {
			VStack(alignment: .leading, spacing: 28) {
				VStack(alignment: .leading, spacing: 14) {
					LogoMark(size: 72)
					Wordmark(size: 40)
					Text("Groceries at home, made easy.")
						.font(Type.text(17))
						.foregroundColor(Theme.muted)
				}
				.padding(.top, 48)

				VStack(alignment: .leading, spacing: 12) {
					if codeSent {
						Text("We sent a code to \(email). Type it here.")
							.font(Type.text(15))
							.foregroundColor(Theme.muted)
						TextField("6-digit code", text: $code)
							.keyboardType(.numberPad)
							.textContentType(.oneTimeCode)
							.focused($focused)
							.fieldStyle()
						Button(action: verify) { label("Sign in") }
							.buttonStyle(PrimaryButtonStyle())
							.disabled(busy || code.count < 6)
						Button("Use another email") {
							codeSent = false
							code = ""
							error = nil
						}
						.font(Type.text(15, .semibold))
						.foregroundColor(Theme.accent)
						.frame(maxWidth: .infinity, minHeight: 44)
					} else {
						TextField("Your email", text: $email)
							.keyboardType(.emailAddress)
							.textContentType(.emailAddress)
							.textInputAutocapitalization(.never)
							.autocorrectionDisabled()
							.focused($focused)
							.submitLabel(.send)
							.onSubmit(requestCode)
							.fieldStyle()
						Button(action: requestCode) { label("Send code") }
							.buttonStyle(PrimaryButtonStyle())
							.disabled(busy || !email.contains("@"))
					}
					if let error {
						Text(error)
							.font(Type.text(14, .medium))
							.foregroundColor(Theme.warn)
					}
				}
			}
			.padding(.horizontal, 24)
			.padding(.bottom, 32)
		}
		.scrollDismissesKeyboard(.interactively)
	}

	private func label(_ title: LocalizedStringKey) -> some View {
		ZStack {
			Text(title).opacity(busy ? 0 : 1)
			if busy { ProgressView().tint(Theme.onAccent) }
		}
	}

	private func requestCode() {
		guard !busy, email.contains("@") else { return }
		run {
			try await Accounts.requestCode(email)
			codeSent = true
			focused = true
		}
	}

	private func verify() {
		run {
			try await Accounts.verify(email, code)
			await model.load()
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

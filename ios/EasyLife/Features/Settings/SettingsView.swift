import EasyLifeKit
import PhotosUI
import SwiftUI
import UIKit

/// The app's language: the iPhone's, or one chosen here.
enum AppLanguage: String, CaseIterable, Identifiable {
	case system, portuguese = "pt-BR", english = "en"

	var id: String { rawValue }

	private static let key = "appLanguage"

	/// What the person chose (system until they choose).
	static var chosen: AppLanguage {
		get { UserDefaults.standard.string(forKey: key).flatMap(AppLanguage.init) ?? .system }
		set {
			UserDefaults.standard.set(newValue.rawValue, forKey: key)
			// iOS reads AppleLanguages when the app starts: the strings, the formats and the API's
			// language follow it from the next launch.
			if newValue == .system {
				UserDefaults.standard.removeObject(forKey: "AppleLanguages")
			} else {
				UserDefaults.standard.set([newValue.rawValue], forKey: "AppleLanguages")
			}
		}
	}

	/// The language the app is showing now.
	static var inUse: AppLanguage { Lang.portuguese ? .portuguese : .english }

	var title: LocalizedStringKey {
		switch self {
		case .system: "Same as the iPhone"
		case .portuguese: "Português (Brasil)"
		case .english: "English"
		}
	}
}

/// Settings: the person's profile photo (at the account service, the same in every nelsul.com
/// app), the app's language, and signing out.
struct SettingsView: View {
	@EnvironmentObject private var model: AppModel
	@Environment(\.dismiss) private var dismiss
	@State private var language = AppLanguage.chosen
	@State private var pickingPhoto = false
	@State private var takingPhoto = false
	@State private var photoItem: PhotosPickerItem?
	@State private var busy = false
	@State private var error: String?
	@State private var signingOut = false

	private var hasCamera: Bool { UIImagePickerController.isSourceTypeAvailable(.camera) }

	/// The language chosen differs from the one on screen: it takes effect on the next launch.
	private var waitsForRestart: Bool {
		let wanted: AppLanguage = language == .system
			? ((Locale.preferredLanguages.first ?? "").hasPrefix("pt") ? .portuguese : .english)
			: language
		return wanted != AppLanguage.inUse
	}

	var body: some View {
		NavigationStack {
			List {
				Section {
					VStack(spacing: 10) {
						ZStack {
							Avatar(name: model.me?.name ?? "?", size: 96, url: model.me?.avatarURL ?? "")
							if busy { ProgressView().frame(width: 96, height: 96).background(.black.opacity(0.25), in: Circle()) }
						}
						if let me = model.me {
							Text(me.name).font(Type.display(22)).foregroundColor(Theme.text)
							Text(verbatim: "@\(me.handle)").font(Type.text(14)).foregroundColor(Theme.muted)
						}
					}
					.frame(maxWidth: .infinity)
					.padding(.vertical, 8)
					.listRowBackground(Color.clear)
					.listRowSeparator(.hidden)
				}

				Section {
					Menu {
						if hasCamera {
							Button { takingPhoto = true } label: { Label("Take a photo", systemImage: "camera") }
						}
						Button { pickingPhoto = true } label: { Label("Choose from the library", systemImage: "photo") }
						if !(model.me?.avatarURL ?? "").isEmpty {
							Button(role: .destructive) { removePhoto() } label: { Label("Remove photo", systemImage: "trash") }
						}
					} label: {
						Label("Change profile photo", systemImage: "person.crop.circle")
					}
					.disabled(busy)
				} footer: {
					Text("Your photo is the same in every nelsul.com app.")
				}

				Section {
					Picker("Language", selection: $language) {
						ForEach(AppLanguage.allCases) { Text($0.title).tag($0) }
					}
					.pickerStyle(.inline)
					.labelsHidden()
					.onChange(of: language) { AppLanguage.chosen = $0 }
				} header: {
					Text("Language")
				} footer: {
					if waitsForRestart {
						Text("Close EasyLife and open it again to see it in the new language.")
							.foregroundColor(Theme.warn)
					} else {
						Text("Notifications follow the iPhone's language.")
					}
				}

				Section {
					Button(role: .destructive) { signingOut = true } label: {
						Label("Sign out", systemImage: "rectangle.portrait.and.arrow.right")
					}
				} footer: {
					Text(verbatim: "EasyLife \(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "") (\(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? ""))")
				}

				if let error {
					Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn).listRowBackground(Color.clear)
				}
			}
			.navigationTitle(Text("Settings"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
			.photosPicker(isPresented: $pickingPhoto, selection: $photoItem, matching: .images)
			.onChange(of: photoItem) { item in
				guard let item else { return }
				Task {
					if let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) { upload(image) }
					photoItem = nil
				}
			}
			.fullScreenCover(isPresented: $takingPhoto) {
				CameraPicker { image in
					takingPhoto = false
					if let image { upload(image) }
				}
				.ignoresSafeArea()
			}
			.confirmationDialog("Sign out of EasyLife?", isPresented: $signingOut, titleVisibility: .visible) {
				Button("Sign out", role: .destructive) {
					Task {
						dismiss()
						await model.signOut()
					}
				}
			}
		}
	}

	/// The middle square of the photo at 512 px: the account service shows it in a circle.
	private func upload(_ image: UIImage) {
		guard let jpeg = image.squareThumbnail(512).jpegData(compressionQuality: 0.85) else { return }
		run { try await Accounts.setAvatar(jpeg: jpeg) }
	}

	private func removePhoto() {
		run { try await Accounts.removeAvatar() }
	}

	private func run(_ work: @escaping () async throws -> Void) {
		busy = true
		error = nil
		Task {
			do {
				try await work()
				await model.load()
			} catch {
				if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			}
			busy = false
		}
	}
}

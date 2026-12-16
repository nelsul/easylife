import EasyLifeKit
import PhotosUI
import SwiftUI
import UIKit

/// Posting a food status: the photo, a caption, a recipe it's from, and who sees it.
struct StatusComposer: View {
	let posted: () -> Void

	@Environment(\.dismiss) private var dismiss
	@State private var image: UIImage?
	@State private var caption = ""
	@State private var recipeID: String?
	@State private var recipes: [Recipe] = []
	@State private var saved = StatusAudience()
	@State private var audience = StatusAudience()
	@State private var friends: [StatusFriend] = []
	@State private var keepForNext = false
	@State private var takingPhoto = false
	@State private var pickingPhoto = false
	@State private var photoItem: PhotosPickerItem?
	@State private var busy = false
	@State private var loaded = false
	@State private var error: String?

	private var hasCamera: Bool { UIImagePickerController.isSourceTypeAvailable(.camera) }

	var body: some View {
		NavigationStack {
			Form {
				Section {
					if let image {
						Image(uiImage: image).resizable().scaledToFill()
							.frame(maxWidth: .infinity).frame(height: 260).clipped()
							.listRowInsets(EdgeInsets())
							.overlay(alignment: .bottomTrailing) {
								Button("Change") { pickingPhoto = true }
									.font(Type.text(14, .semibold)).foregroundColor(.white)
									.padding(.horizontal, 12).padding(.vertical, 8)
									.background(.black.opacity(0.5), in: Capsule()).padding(10)
							}
					} else {
						Button { if hasCamera { takingPhoto = true } else { pickingPhoto = true } } label: {
							Label("Take a photo", systemImage: "camera")
						}
						if hasCamera {
							Button { pickingPhoto = true } label: { Label("Choose from the library", systemImage: "photo") }
						}
					}
				}
				Section {
					TextField("Caption (optional)", text: $caption, axis: .vertical).lineLimit(1...4)
				} footer: {
					if caption.count > 120 { Text("\(150 - caption.count) characters left") }
				}
				Section {
					Picker("Recipe", selection: $recipeID) {
						Text("None").tag(String?.none)
						ForEach(recipes) { Text($0.fields.title).tag(String?.some($0.id)) }
					}
				} footer: {
					Text("Made it from a recipe in the app? Friends can open it.")
				}
				Section {
					NavigationLink {
						AudienceEditor(audience: $audience, friends: friends, keepForNext: $keepForNext)
					} label: {
						HStack {
							Text("Who sees it")
							Spacer()
							Text(summary(audience)).foregroundColor(Theme.muted)
						}
					}
				} footer: {
					Text("For 24 hours, then it's deleted.")
				}
				if let error {
					Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn)
				}
			}
			.scrollDismissesKeyboard(.interactively)
			.navigationTitle(Text("New status"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar {
				ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
				ToolbarItem(placement: .confirmationAction) {
					if busy { ProgressView() } else {
						Button("Post") { share() }.disabled(image == nil || caption.count > 150)
					}
				}
			}
			.photosPicker(isPresented: $pickingPhoto, selection: $photoItem, matching: .images)
			.onChange(of: photoItem) { item in
				guard let item else { return }
				Task {
					if let data = try? await item.loadTransferable(type: Data.self) { image = UIImage(data: data) }
					photoItem = nil
				}
			}
			.fullScreenCover(isPresented: $takingPhoto) {
				CameraPicker { picked in
					takingPhoto = false
					if let picked { image = picked }
				}
				.ignoresSafeArea()
			}
			.task { await load() }
			.interactiveDismissDisabled(busy)
		}
	}

	private func summary(_ a: StatusAudience) -> String {
		switch a.mode {
		case .all: String(localized: "All friends")
		case .except: String(localized: "All except \(a.people.count)")
		case .only: String(localized: "Only \(a.people.count)")
		}
	}

	/// Once: the screen reappears after choosing who sees it, and that choice must stay.
	private func load() async {
		guard !loaded else { return }
		loaded = true
		do {
			(saved, friends) = try await API.statusAudience()
			audience = saved
			recipes = try await API.recipes()
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}

	private func share() {
		guard let jpeg = image?.receiptJPEG() else { return }
		busy = true
		error = nil
		Task {
			do {
				var own: StatusAudience? = audience == saved ? nil : audience
				if keepForNext, audience != saved {
					try await API.setStatusAudience(audience)
					own = nil
				}
				_ = try await API.postStatus(photo: jpeg, caption: caption.trimmingCharacters(in: .whitespacesAndNewlines), recipeID: recipeID, audience: own)
				posted()
				dismiss()
			} catch {
				if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			}
			busy = false
		}
	}
}

/// Who sees a status: all friends, all but some, or only some.
struct AudienceEditor: View {
	@Binding var audience: StatusAudience
	let friends: [StatusFriend]
	@Binding var keepForNext: Bool

	var body: some View {
		List {
			Section {
				choice(.all, "All my friends")
				choice(.except, "All my friends except…")
				choice(.only, "Only…")
			}
			if audience.mode != .all {
				Section {
					if friends.isEmpty {
						Text("No friends yet. Add them in your account.").foregroundColor(Theme.muted)
					}
					ForEach(friends) { f in
						Button { toggle(f.accountID) } label: {
							HStack(spacing: 12) {
								Avatar(name: f.name, size: 36)
								VStack(alignment: .leading, spacing: 2) {
									Text(f.name).font(Type.text(16)).foregroundColor(Theme.text)
									Text("@\(f.handle)").font(Type.text(13)).foregroundColor(Theme.muted)
								}
								Spacer()
								if audience.people.contains(f.accountID) {
									Image(systemName: audience.mode == .except ? "minus.circle.fill" : "checkmark.circle.fill")
										.foregroundColor(audience.mode == .except ? Theme.warn : Theme.accent)
								}
							}
						}
					}
				} header: {
					Text(audience.mode == .except ? "Hide from" : "Show to")
				}
			}
			Section {
				Toggle("Use for my next posts too", isOn: $keepForNext)
			}
		}
		.navigationTitle(Text("Who sees it"))
		.navigationBarTitleDisplayMode(.inline)
	}

	private func choice(_ mode: StatusAudience.Mode, _ title: LocalizedStringKey) -> some View {
		Button {
			if audience.mode != mode { audience = StatusAudience(mode: mode, people: []) }
		} label: {
			HStack {
				Text(title).foregroundColor(Theme.text)
				Spacer()
				if audience.mode == mode { Image(systemName: "checkmark").foregroundColor(Theme.accent) }
			}
		}
	}

	private func toggle(_ id: String) {
		if let i = audience.people.firstIndex(of: id) { audience.people.remove(at: i) } else { audience.people.append(id) }
	}
}

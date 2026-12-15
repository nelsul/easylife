import EasyLifeKit
import PhotosUI
import SwiftUI
import UIKit

/// One recipe: photos, ingredients (what the house lacks, when known), steps; the author edits it
/// and adds photos, admins review or delete it.
struct RecipeDetailView: View {
	let recipeID: String
	let missing: [String]?
	let store: HouseStore?
	let isAdmin: Bool
	/// The recipe changed or went: the lists reload.
	let changed: () -> Void

	@Environment(\.dismiss) private var dismiss
	@State private var recipe: Recipe?
	@State private var editing = false
	@State private var declining = false
	@State private var note = ""
	@State private var deleting = false
	@State private var pickingPhoto = false
	@State private var photoItem: PhotosPickerItem?
	@State private var busy = false
	@State private var onList = false
	@State private var error: String?

	var body: some View {
		ScrollView {
			if let recipe {
				content(recipe)
			} else if error == nil {
				ProgressView().padding(.top, 80)
			}
			if let error {
				Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn).padding()
			}
		}
		.background(Theme.bg.ignoresSafeArea())
		.navigationBarTitleDisplayMode(.inline)
		.toolbar {
			if let recipe, recipe.mine || isAdmin {
				ToolbarItem(placement: .primaryAction) {
					Menu {
						if recipe.mine {
							Button { editing = true } label: { Label("Edit", systemImage: "pencil") }
							if recipe.photos.count < 10 {
								Button { pickingPhoto = true } label: { Label("Add a photo", systemImage: "photo.badge.plus") }
							}
						}
						Button(role: .destructive) { deleting = true } label: { Label("Delete recipe", systemImage: "trash") }
					} label: { Image(systemName: "ellipsis.circle") }
						.accessibilityLabel(Text("More"))
				}
			}
		}
		.task { await load() }
		.sheet(isPresented: $editing) {
			if let recipe {
				RecipeEditor(recipe: recipe) { saved in
					self.recipe = saved
					changed()
				}
			}
		}
		.photosPicker(isPresented: $pickingPhoto, selection: $photoItem, matching: .images)
		.onChange(of: photoItem) { item in
			guard let item else { return }
			Task {
				if let data = try? await item.loadTransferable(type: Data.self), let jpeg = UIImage(data: data)?.receiptJPEG() {
					await act { recipe = try await API.addRecipePhoto(jpeg, to: recipeID) }
				}
				photoItem = nil
			}
		}
		.confirmationDialog("Delete this recipe?", isPresented: $deleting, titleVisibility: .visible) {
			Button("Delete", role: .destructive) {
				Task {
					if await act({ try await API.deleteRecipe(recipeID) }) {
						changed()
						dismiss()
					}
				}
			}
		} message: {
			Text("Its photos go too. This can't be undone.")
		}
		.alert("Decline the recipe", isPresented: $declining) {
			TextField("What to fix (the author sees it)", text: $note)
			Button("Decline", role: .destructive) { review(approve: false) }
			Button("Cancel", role: .cancel) {}
		}
	}

	@ViewBuilder private func content(_ r: Recipe) -> some View {
		VStack(alignment: .leading, spacing: 16) {
			if !r.photos.isEmpty {
				TabView {
					ForEach(r.photos, id: \.self) { p in
						RecipePhoto(recipeID: r.id, photoID: p)
							.contextMenu {
								if r.mine {
									Button(role: .destructive) {
										Task { await act { try await API.deleteRecipePhoto(p, of: r.id); recipe = try await API.recipe(r.id) } }
									} label: { Label("Remove photo", systemImage: "trash") }
								}
							}
					}
				}
				.tabViewStyle(.page)
				.frame(height: 240)
				.clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
			}
			VStack(alignment: .leading, spacing: 6) {
				Text(r.fields.title).font(Type.display(28)).foregroundColor(Theme.text)
				Text(r.mine ? String(localized: "by you") : String(localized: "by \(r.author.name)"))
					.font(Type.text(14)).foregroundColor(Theme.muted)
				RecipeBadges(recipe: r)
			}
			if r.status == .declined, !r.declineNote.isEmpty {
				Text("Declined: \(r.declineNote)").font(Type.text(14)).foregroundColor(Theme.warn)
			} else if r.status == .pending, r.mine {
				Text("Your house already sees it. Everyone else will once an admin approves it.")
					.font(Type.text(14)).foregroundColor(Theme.muted)
			}
			if !r.fields.summary.isEmpty {
				Text(r.fields.summary).font(Type.text(16)).foregroundColor(Theme.text)
			}
			if r.fields.servings != nil || r.fields.minutes != nil {
				HStack(spacing: 8) {
					if let s = r.fields.servings { pill("Serves \(s)", "person.2") }
					if let m = r.fields.minutes { pill("\(m) min", "clock") }
				}
			}
			if isAdmin && r.status == .pending {
				Card {
					VStack(alignment: .leading, spacing: 10) {
						Text("Waiting for your review").font(Type.display(18)).foregroundColor(Theme.text)
						Text("Approving makes the whole recipe, text and photos, public.").font(Type.text(14)).foregroundColor(Theme.muted)
						HStack(spacing: 10) {
							Button("Decline") { note = ""; declining = true }.buttonStyle(SoftButtonStyle())
							Button("Approve") { review(approve: true) }.buttonStyle(PrimaryButtonStyle())
						}
						.disabled(busy)
					}
				}
			}
			ingredients(r)
			Card {
				VStack(alignment: .leading, spacing: 14) {
					Text("Steps").font(Type.display(20)).foregroundColor(Theme.text)
					ForEach(Array(r.fields.steps.enumerated()), id: \.offset) { i, step in
						HStack(alignment: .top, spacing: 12) {
							Text("\(i + 1)").font(Type.display(15)).foregroundColor(Theme.mintInk)
								.frame(width: 28, height: 28).background(Theme.mint, in: Circle())
							Text(step).font(Type.text(16)).foregroundColor(Theme.text).fixedSize(horizontal: false, vertical: true)
						}
					}
				}
			}
		}
		.padding(.horizontal, 20)
		.padding(.vertical, 12)
		.tabBarClearance()
	}

	@ViewBuilder private func ingredients(_ r: Recipe) -> some View {
		let lacking = Set(missing ?? [])
		Card {
			VStack(alignment: .leading, spacing: 12) {
				Text("Ingredients").font(Type.display(20)).foregroundColor(Theme.text)
				ForEach(Array(r.fields.ingredients.enumerated()), id: \.offset) { _, i in
					HStack(alignment: .firstTextBaseline, spacing: 10) {
						if missing != nil {
							Image(systemName: lacking.contains(i.name) ? "circle" : "checkmark.circle.fill")
								.foregroundColor(lacking.contains(i.name) ? Theme.warn : Theme.accent)
								.accessibilityLabel(Text(lacking.contains(i.name) ? "Missing" : "At home"))
						}
						Text(i.amount).font(Type.text(15, .semibold)).foregroundColor(Theme.text)
						Text(i.name).font(Type.text(15)).foregroundColor(Theme.text)
						if i.optional { Text("(optional)").font(Type.text(13)).foregroundColor(Theme.muted) }
					}
				}
				if let store, let missing, !missing.isEmpty {
					Button { putOnList(missing, store) } label: {
						Label(onList ? String(localized: "On the shopping list") : String(localized: "Put \(missing.count) missing on the list"),
							systemImage: onList ? "checkmark" : "cart.badge.plus")
					}
					.buttonStyle(SoftButtonStyle())
					.disabled(onList || busy)
					.padding(.top, 4)
				}
			}
		}
	}

	private func pill(_ text: LocalizedStringKey, _ symbol: String) -> some View {
		Label(text, systemImage: symbol).font(Type.text(13, .semibold)).foregroundColor(Theme.skyInk)
			.padding(.horizontal, 10).padding(.vertical, 6)
			.background(Theme.sky, in: Capsule())
	}

	private func load() async {
		do { recipe = try await API.recipe(recipeID) } catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}

	/// Runs a change, showing its error.
	@discardableResult
	private func act(_ work: () async throws -> Void) async -> Bool {
		busy = true
		error = nil
		defer { busy = false }
		do {
			try await work()
			return true
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			return false
		}
	}

	private func review(approve: Bool) {
		Task {
			if await act({ recipe = approve ? try await API.approveRecipe(recipeID) : try await API.declineRecipe(recipeID, note: note) }) {
				changed()
			}
		}
	}

	/// The missing ingredients go on the shopping list, skipping what's already there.
	private func putOnList(_ names: [String], _ store: HouseStore) {
		let listed = Set(store.list.map { $0.fields.name.lowercased() })
		let new = names.filter { !listed.contains($0.lowercased()) }
		Task {
			busy = true
			let ok = await store.run("list") {
				for name in new {
					let icon = FoodIcon.suggestion(for: name)
					let fields = ItemFields(name: name, category: icon?.category ?? .other, icon: icon.map { ItemIcon("icon:\($0.name)") } ?? .none)
					_ = try await API.addToList(ListItem(fields: fields), in: store.houseID)
				}
			}
			onList = ok
			busy = false
		}
	}
}

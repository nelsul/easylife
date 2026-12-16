import EasyLifeKit
import SwiftUI

/// The admins' queue: recipes waiting for approval, oldest first.
struct RecipeQueueView: View {
	@State private var recipes: [Recipe] = []
	@State private var loaded = false
	@State private var error: String?

	var body: some View {
		List {
			if loaded && recipes.isEmpty {
				Text("Nothing waiting for review.").font(Type.text(15)).foregroundColor(Theme.muted).listRowBackground(Color.clear)
			}
			ForEach(recipes) { r in
				NavigationLink(value: RecipeRoute.recipe(r.id, missing: nil)) {
					RecipeRow(recipe: r, detail: String(localized: "by \(r.author.name)"))
				}
			}
			if let error {
				Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn).listRowBackground(Color.clear)
			}
		}
		.scrollContentBackground(.hidden)
		.background(Theme.bg.ignoresSafeArea())
		.navigationTitle(Text("To review"))
		.toolbar {
			ToolbarItem(placement: .primaryAction) {
				NavigationLink(value: RecipeRoute.admins) { Label("Admins", systemImage: "person.2.badge.gearshape") }
			}
		}
		.onAppear { Task { await load() } }
		.refreshable { await load() }
		.tabBarClearance()
	}

	private func load() async {
		do { recipes = try await API.recipeQueue() } catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
		loaded = true
	}
}

/// The recipe admins: the configured ones stay; others are named by @handle and removed here.
struct RecipeAdminsView: View {
	@State private var admins: [RecipeAdmin] = []
	@State private var handle = ""
	@State private var busy = false
	@State private var error: String?

	var body: some View {
		List {
			Section {
				ForEach(admins) { a in
					HStack(spacing: 12) {
						Avatar(name: a.person.name, size: 40, url: a.person.avatarURL)
						VStack(alignment: .leading, spacing: 2) {
							Text(a.person.name).font(Type.text(16, .medium)).foregroundColor(Theme.text)
							Text("@\(a.person.handle)").font(Type.text(13)).foregroundColor(Theme.muted)
						}
						Spacer()
						if a.configured {
							Text("Set on the server").font(Type.text(12)).foregroundColor(Theme.muted)
						}
					}
					.deleteDisabled(a.configured)
				}
				.onDelete { offsets in
					let gone = offsets.map { admins[$0] }
					Task {
						for a in gone { await act { try await API.removeRecipeAdmin(a.person.id) } }
						await load()
					}
				}
			}
			Section {
				HStack {
					TextField("@handle", text: $handle)
						.textInputAutocapitalization(.never)
						.autocorrectionDisabled()
					Button("Add") {
						Task {
							if await act({ _ = try await API.addRecipeAdmin(handle: handle) }) { handle = "" }
							await load()
						}
					}
					.disabled(busy || handle.trimmingCharacters(in: .whitespaces).isEmpty)
				}
			} header: {
				Text("Name an admin")
			} footer: {
				Text("Admins approve, decline and delete recipes, and name other admins. The person needs to have opened EasyLife once.")
			}
			if let error {
				Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn).listRowBackground(Color.clear)
			}
		}
		.scrollContentBackground(.hidden)
		.background(Theme.bg.ignoresSafeArea())
		.navigationTitle(Text("Recipe admins"))
		.task { await load() }
		.tabBarClearance()
	}

	private func load() async {
		do { admins = try await API.recipeAdmins() } catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}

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
}

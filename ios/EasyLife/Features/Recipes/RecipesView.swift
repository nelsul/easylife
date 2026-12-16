import EasyLifeKit
import SwiftUI

/// Screens a recipe list leads to.
enum RecipeRoute: Hashable {
	/// A recipe; `missing` is what the house lacks, when it came from the suggestions.
	case recipe(String, missing: [String]?)
	case queue
	case admins
}

/// The recipes tab's data: the house's suggestions, every recipe the person may see, and whether
/// they review recipes.
final class RecipesModel: ObservableObject {
	@Published private(set) var suggestions: [RecipeSuggestion] = []
	@Published private(set) var all: [Recipe] = []
	@Published private(set) var isAdmin = false
	@Published private(set) var waiting = 0
	@Published private(set) var loaded = false
	@Published var error: String?

	func load(houseID: String?) async {
		error = nil
		do {
			async let list = API.recipes()
			async let admin = API.isRecipeAdmin()
			if let houseID { suggestions = try await API.recipeSuggestions(for: houseID) } else { suggestions = [] }
			(all, isAdmin) = try await (list, admin)
			waiting = isAdmin ? (try await API.recipeQueue()).count : 0
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
		loaded = true
	}

	func search(_ query: String) async {
		do { all = try await API.recipes(matching: query) } catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}
}

/// The recipes tab: what fits the house's stock (and the AI when nothing does), and every recipe
/// the person may see.
struct RecipesView: View {
	let store: HouseStore?
	@EnvironmentObject private var app: AppModel
	@StateObject private var model = RecipesModel()
	@State private var path: [RecipeRoute] = []
	@State private var showingAll = false
	@State private var query = ""
	@State private var writing = false

	var body: some View {
		NavigationStack(path: $path) {
			List {
				Picker("Show", selection: $showingAll) {
					Text("With what you have").tag(false)
					Text("All").tag(true)
				}
				.pickerStyle(.segmented)
				.listRowBackground(Color.clear)
				.listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))

				if showingAll || !query.isEmpty {
					allRecipes
				} else {
					suggestions
					if let store {
						Section { AIRecipeCard(houseID: store.houseID) { path.append(.recipe($0.id, missing: nil)) } }
							.listRowBackground(Color.clear)
							.listRowInsets(EdgeInsets())
					}
				}
				if let error = model.error {
					Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn).listRowBackground(Color.clear)
				}
			}
			.scrollContentBackground(.hidden)
			.background(Theme.bg.ignoresSafeArea())
			.searchable(text: $query, placement: .navigationBarDrawer(displayMode: .automatic), prompt: Text("Search recipes"))
			.navigationTitle(Text("Recipes"))
			.toolbar {
				if model.isAdmin {
					ToolbarItem(placement: .navigationBarLeading) {
						NavigationLink(value: RecipeRoute.queue) {
							Label(model.waiting > 0 ? "To review (\(model.waiting))" : "To review", systemImage: "checkmark.seal")
								.labelStyle(.titleAndIcon)
						}
					}
				}
				ToolbarItem(placement: .primaryAction) {
					Button { writing = true } label: { Image(systemName: "plus") }
						.accessibilityLabel(Text("Write a recipe"))
				}
			}
			.navigationDestination(for: RecipeRoute.self) { route in
				switch route {
				case let .recipe(id, missing):
					RecipeDetailView(recipeID: id, missing: missing, store: store, isAdmin: model.isAdmin) { reload() }
				case .queue: RecipeQueueView()
				case .admins: RecipeAdminsView()
				}
			}
			.sheet(isPresented: $writing) {
				RecipeEditor(recipe: nil) { saved in
					reload()
					path.append(.recipe(saved.id, missing: nil))
				}
			}
			.task(id: store?.houseID) { await model.load(houseID: store?.houseID) }
			.task(id: query) {
				guard !query.isEmpty else { return }
				try? await Task.sleep(nanoseconds: 300_000_000)
				await model.search(query)
			}
			.onAppear {
				if model.loaded { reload() }
				openRequested()
			}
			.onChange(of: app.recipeRequest) { _ in openRequested() }
			.refreshable { await model.load(houseID: store?.houseID) }
			.tabBarClearance()
		}
	}

	/// A recipe a push asked for.
	private func openRequested() {
		guard let id = app.recipeRequest else { return }
		app.recipeRequest = nil
		path = [.recipe(id, missing: nil)]
	}

	private func reload() {
		Task { await model.load(houseID: store?.houseID) }
	}

	@ViewBuilder private var suggestions: some View {
		if store == nil {
			Text("Open a house to see what you can cook with its stock.")
				.font(Type.text(15)).foregroundColor(Theme.muted).listRowBackground(Color.clear)
		} else if model.loaded && model.suggestions.isEmpty {
			Text("No recipe fits the stock yet. Write one, or ask the AI below.")
				.font(Type.text(15)).foregroundColor(Theme.muted).listRowBackground(Color.clear)
		} else {
			Section {
				ForEach(model.suggestions) { s in
					NavigationLink(value: RecipeRoute.recipe(s.recipe.id, missing: s.missing)) {
						RecipeRow(recipe: s.recipe, detail: s.missing.isEmpty
							? String(localized: "You have everything")
							: String(localized: "Missing: \(s.missing.joined(separator: ", "))"))
					}
				}
			} header: {
				Text("Best fits first")
			}
		}
	}

	@ViewBuilder private var allRecipes: some View {
		let list = model.all
		if model.loaded && list.isEmpty {
			Text(query.isEmpty ? "No recipes yet. Write the first one." : "No recipe with that name.")
				.font(Type.text(15)).foregroundColor(Theme.muted).listRowBackground(Color.clear)
		}
		ForEach(list) { r in
			NavigationLink(value: RecipeRoute.recipe(r.id, missing: nil)) {
				RecipeRow(recipe: r, detail: String(localized: "by \(r.author.name)"))
			}
		}
	}
}

/// A recipe in a list: its first photo, title, one line about it, and its badges.
struct RecipeRow: View {
	let recipe: Recipe
	let detail: String

	var body: some View {
		HStack(spacing: 12) {
			RecipeThumb(recipe: recipe, size: 56)
			VStack(alignment: .leading, spacing: 4) {
				Text(recipe.fields.title).font(Type.text(16, .semibold)).foregroundColor(Theme.text).lineLimit(2)
				Text(detail).font(Type.text(13)).foregroundColor(Theme.muted).lineLimit(2)
				RecipeBadges(recipe: recipe)
			}
		}
		.padding(.vertical, 4)
	}
}

/// "Waiting for approval", "Declined" and "AI", when they apply.
struct RecipeBadges: View {
	let recipe: Recipe

	var body: some View {
		let status: LocalizedStringKey? = switch recipe.status {
		case .pending: "Waiting for approval"
		case .declined: "Declined"
		case .approved: nil
		}
		if status != nil || recipe.byAI {
			HStack(spacing: 6) {
				if let status {
					Text(status).font(Type.text(11, .semibold)).foregroundColor(Theme.warn)
						.padding(.horizontal, 8).padding(.vertical, 3)
						.background(Theme.warn.opacity(0.12), in: Capsule())
				}
				if recipe.byAI {
					Label("AI", systemImage: "sparkles").font(Type.text(11, .semibold)).foregroundColor(Theme.skyInk)
						.padding(.horizontal, 8).padding(.vertical, 3)
						.background(Theme.sky, in: Capsule())
				}
			}
		}
	}
}

/// A recipe's first photo, or a plate on mint.
struct RecipeThumb: View {
	let recipe: Recipe
	let size: CGFloat

	var body: some View {
		Group {
			if let first = recipe.photos.first {
				RecipePhoto(recipeID: recipe.id, photoID: first, thumb: true)
			} else {
				Image(systemName: "fork.knife").font(.system(size: size * 0.38, weight: .semibold))
					.foregroundColor(Theme.mintInk)
					.frame(maxWidth: .infinity, maxHeight: .infinity)
					.background(Theme.mint)
			}
		}
		.frame(width: size, height: size)
		.clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
	}
}

/// A recipe photo, filling its frame.
struct RecipePhoto: View {
	let recipeID: String
	let photoID: String
	/// The 400 px thumbnail, for lists.
	var thumb = false
	@State private var image: UIImage?
	@State private var failed = false

	var body: some View {
		ZStack {
			Theme.field
			if let image {
				Image(uiImage: image).resizable().scaledToFill()
			} else if failed {
				Image(systemName: "photo").foregroundColor(Theme.muted)
			} else {
				ProgressView()
			}
		}
		.clipped()
		.task(id: photoID) {
			image = await PhotoCache.shared.recipeImage(photoID, of: recipeID, thumb: thumb)
			failed = image == nil
		}
	}
}

/// Asks the AI for a recipe with what the house has.
struct AIRecipeCard: View {
	let houseID: String
	let made: (Recipe) -> Void
	@State private var hint = ""
	@FocusState private var typing: Bool
	@State private var busy = false
	@State private var error: String?

	var body: some View {
		Card {
			VStack(alignment: .leading, spacing: 10) {
				Label("Nothing fits? Ask the AI", systemImage: "sparkles")
					.font(Type.display(18)).foregroundColor(Theme.text)
				Text("It writes a recipe with what's at home, starting with what's about to expire. It's yours, and goes to the admins for approval.")
					.font(Type.text(14)).foregroundColor(Theme.muted)
				TextField("Anything in mind? (light dinner, no meat…)", text: $hint)
					.fieldStyle()
					.focused($typing)
					.submitLabel(.go)
					.onSubmit { if !busy { make() } }
				Button { make() } label: {
					ZStack {
						Text("Make a recipe").opacity(busy ? 0 : 1)
						if busy { ProgressView().tint(Theme.onAccent) }
					}
				}
				.buttonStyle(PrimaryButtonStyle())
				.disabled(busy)
				if let error {
					Text(error).font(Type.text(13, .medium)).foregroundColor(Theme.warn)
				}
			}
		}
	}

	private func make() {
		typing = false
		busy = true
		error = nil
		Task {
			do {
				let recipe = try await API.generateRecipe(for: houseID, hint: hint)
				hint = ""
				made(recipe)
			} catch {
				if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			}
			busy = false
		}
	}
}

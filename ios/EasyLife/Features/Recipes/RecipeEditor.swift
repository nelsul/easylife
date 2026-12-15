import EasyLifeKit
import SwiftUI

/// Writing or changing a recipe. Saving sends it to the admins for approval; the author's house
/// sees it at once.
struct RecipeEditor: View {
	let recipe: Recipe?
	let saved: (Recipe) -> Void

	private struct Line: Identifiable {
		let id = UUID()
		var ingredient: Ingredient
	}

	private struct Step: Identifiable {
		let id = UUID()
		var text: String
	}

	@Environment(\.dismiss) private var dismiss
	@State private var title = ""
	@State private var summary = ""
	@State private var servings = ""
	@State private var minutes = ""
	@State private var lines: [Line] = [Line(ingredient: Ingredient())]
	@State private var steps: [Step] = [Step(text: "")]
	@State private var busy = false
	@State private var error: String?

	init(recipe: Recipe?, saved: @escaping (Recipe) -> Void) {
		self.recipe = recipe
		self.saved = saved
		if let f = recipe?.fields {
			_title = State(initialValue: f.title)
			_summary = State(initialValue: f.summary)
			_servings = State(initialValue: f.servings.map(String.init) ?? "")
			_minutes = State(initialValue: f.minutes.map(String.init) ?? "")
			_lines = State(initialValue: f.ingredients.map { Line(ingredient: $0) })
			_steps = State(initialValue: f.steps.map { Step(text: $0) })
		}
	}

	var body: some View {
		NavigationStack {
			Form {
				Section {
					TextField("Title", text: $title)
					TextField("A line about it (optional)", text: $summary, axis: .vertical)
						.lineLimit(1...4)
				}
				Section {
					HStack {
						Text("Serves")
						TextField("—", text: $servings).keyboardType(.numberPad).multilineTextAlignment(.trailing)
					}
					HStack {
						Text("Minutes")
						TextField("—", text: $minutes).keyboardType(.numberPad).multilineTextAlignment(.trailing)
					}
				}
				Section {
					ForEach($lines) { $line in
						HStack(spacing: 10) {
							TextField("Amount", text: $line.ingredient.amount).frame(maxWidth: 110)
							Divider()
							TextField("Ingredient", text: $line.ingredient.name)
						}
					}
					.onDelete { lines.remove(atOffsets: $0) }
					Button { lines.append(Line(ingredient: Ingredient())) } label: { Label("Add ingredient", systemImage: "plus") }
				} header: {
					Text("Ingredients")
				} footer: {
					Text("Name them as you'd call them at home, so the app can tell what's in your stock.")
				}
				Section {
					ForEach($steps) { $step in
						HStack(alignment: .top, spacing: 10) {
							Text("\((steps.firstIndex { $0.id == step.id } ?? 0) + 1).")
								.font(Type.text(15, .semibold)).foregroundColor(Theme.mintInk)
							TextField("What to do", text: $step.text, axis: .vertical).lineLimit(1...8)
						}
					}
					.onDelete { steps.remove(atOffsets: $0) }
					Button { steps.append(Step(text: "")) } label: { Label("Add step", systemImage: "plus") }
				} header: {
					Text("Steps")
				} footer: {
					Text("Saving sends the recipe to the admins: your house sees it now, everyone else once it's approved. Add photos from the recipe's page.")
				}
				if let error {
					Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn)
				}
			}
			.navigationTitle(recipe == nil ? Text("New recipe") : Text("Edit recipe"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar {
				ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
				ToolbarItem(placement: .confirmationAction) {
					if busy { ProgressView() } else {
						Button("Save") { save() }
							.disabled(title.trimmingCharacters(in: .whitespaces).isEmpty)
					}
				}
			}
			.interactiveDismissDisabled(busy)
		}
	}

	private func save() {
		var f = RecipeFields()
		f.title = title
		f.summary = summary
		f.servings = Int(servings.trimmingCharacters(in: .whitespaces))
		f.minutes = Int(minutes.trimmingCharacters(in: .whitespaces))
		f.ingredients = lines.map(\.ingredient).filter { !$0.name.trimmingCharacters(in: .whitespaces).isEmpty }
		f.steps = steps.map(\.text).filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
		busy = true
		error = nil
		Task {
			do {
				let r: Recipe
				if let recipe { r = try await API.updateRecipe(recipe.id, f) } else { r = try await API.createRecipe(f) }
				saved(r)
				dismiss()
			} catch {
				if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			}
			busy = false
		}
	}
}

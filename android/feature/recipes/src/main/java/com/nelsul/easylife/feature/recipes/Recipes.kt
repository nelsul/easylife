package com.nelsul.easylife.feature.recipes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.Recipe
import com.nelsul.easylife.core.RecipeSuggestion
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.AppTextField
import com.nelsul.easylife.shared.Card
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.LargeTitle
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.Presentation
import com.nelsul.easylife.shared.PrimaryButton
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import com.nelsul.easylife.shared.tabBarClearance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// 1:1 with ios/EasyLife/Features/Recipes/RecipesView.swift.

/**
 * The recipes tab's data: the house's suggestions, every recipe the person may see, and whether
 * they review recipes.
 */
internal class RecipesModel {
	var suggestions by mutableStateOf<List<RecipeSuggestion>>(emptyList())
		private set
	var all by mutableStateOf<List<Recipe>>(emptyList())
		private set
	var isAdmin by mutableStateOf(false)
		private set
	var waiting by mutableIntStateOf(0)
		private set
	var loaded by mutableStateOf(false)
		private set
	var error by mutableStateOf<String?>(null)

	/** Whether [all] holds a search's answer rather than every recipe. */
	private var filtered = false

	suspend fun load(houseId: String?) {
		error = null
		try {
			coroutineScope {
				val list = async { Api.recipes() }
				val admin = async { Api.isRecipeAdmin() }
				suggestions = if (houseId != null) Api.recipeSuggestions(houseId) else emptyList()
				all = list.await()
				filtered = false
				isAdmin = admin.await()
				waiting = if (isAdmin) Api.recipeQueue().size else 0
			}
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
		loaded = true
	}

	suspend fun search(query: String) {
		try {
			all = Api.recipes(query)
			filtered = query.isNotEmpty()
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
	}

	/** After a search is cleared: every recipe again. */
	suspend fun clearSearch() {
		if (filtered) search("")
	}
}

/**
 * The recipes tab: what fits the house's stock (and the AI when nothing does), and every recipe the
 * person may see. [store] is null when the person has no house yet. Opens
 * `LocalAppModel.current.recipeRequest` when set.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipesView(store: HouseStore?) {
	val app = LocalAppModel.current
	val nav = LocalNavigator.current
	val model = remember { RecipesModel() }
	val scope = rememberCoroutineScope()
	var showingAll by rememberSaveable { mutableStateOf(false) }
	var query by rememberSaveable { mutableStateOf("") }
	var refreshing by remember { mutableStateOf(false) }
	val houseId = store?.houseId
	val back = t("Recipes")

	fun reload() {
		scope.launch { model.load(houseId) }
	}

	fun open(id: String, missing: List<String>?) {
		val isAdmin = model.isAdmin
		nav.present(Presentation.Push) {
			ReloadOnClose(::reload)
			RecipeScreen(id, missing, store, isAdmin, back) { reload() }
		}
	}

	LaunchedEffect(houseId) { model.load(houseId) }
	LaunchedEffect(query) {
		if (query.isEmpty()) {
			model.clearSearch()
			return@LaunchedEffect
		}
		delay(300)
		model.search(query)
	}
	// A recipe a push asked for.
	LaunchedEffect(app.recipeRequest) {
		val id = app.recipeRequest ?: return@LaunchedEffect
		app.recipeRequest = null
		open(id, null)
	}

	Column(Modifier.fillMaxSize().background(Theme.bg).statusBarsPadding()) {
		Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
			if (model.isAdmin) {
				Row(
					Modifier
						.heightIn(min = 44.dp)
						.pressable {
							nav.present(Presentation.Push) {
								ReloadOnClose(::reload)
								RecipeQueueView(store) { reload() }
							}
						}
						.padding(horizontal = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Icon(RecipeIcons.seal, contentDescription = null, tint = Theme.accent, modifier = Modifier.size(22.dp))
					Spacer(Modifier.width(6.dp))
					Text(
						if (model.waiting > 0) t("To review (%lld)", model.waiting) else t("To review"),
						style = Type.text(17),
						color = Theme.accent,
					)
				}
			}
			Spacer(Modifier.weight(1f))
			IconAction(AppIcons.plus, t("Write a recipe")) {
				nav.present {
					RecipeEditor(null) { saved ->
						reload()
						open(saved.id, null)
					}
				}
			}
		}
		PullToRefreshBox(
			isRefreshing = refreshing,
			onRefresh = {
				scope.launch {
					refreshing = true
					model.load(houseId)
					refreshing = false
				}
			},
			modifier = Modifier.fillMaxSize(),
		) {
			LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = tabBarClearance())) {
				item { LargeTitle(t("Recipes"), Modifier.padding(horizontal = 16.dp)) }
				item {
					SearchField(query, { query = it }, t("Search recipes"), Modifier.padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 10.dp))
				}
				item {
					Segmented(
						listOf(t("With what you have"), t("All")),
						if (showingAll) 1 else 0,
						{ showingAll = it == 1 },
						Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
					)
				}
				if (showingAll || query.isNotEmpty()) {
					val list = model.all
					if (model.loaded && list.isEmpty()) {
						item { ListNote(if (query.isEmpty()) t("No recipes yet. Write the first one.") else t("No recipe with that name.")) }
					}
					if (list.isNotEmpty()) item { Spacer(Modifier.height(14.dp)) }
					itemsIndexed(list, key = { _, r -> "all-" + r.id }) { i, r ->
						GroupRow(first = i == 0, last = i == list.lastIndex, dividerStart = 84.dp, onClick = { open(r.id, null) }) {
							RecipeRow(r, t("by %@", r.author.name), Modifier.weight(1f))
							Chevron()
						}
					}
				} else {
					when {
						store == null -> item { ListNote(t("Open a house to see what you can cook with its stock.")) }
						model.loaded && model.suggestions.isEmpty() ->
							item { ListNote(t("No recipe fits the stock yet. Write one, or ask the AI below.")) }
						else -> {
							val list = model.suggestions
							if (list.isNotEmpty()) item { SectionHeader(t("Best fits first")) }
							itemsIndexed(list, key = { _, s -> "fit-" + s.id }) { i, s ->
								val detail = if (s.missing.isEmpty()) t("You have everything") else t("Missing: %@", s.missing.joinToString(", "))
								GroupRow(first = i == 0, last = i == list.lastIndex, dividerStart = 84.dp, onClick = { open(s.recipe.id, s.missing) }) {
									RecipeRow(s.recipe, detail, Modifier.weight(1f))
									Chevron()
								}
							}
						}
					}
					if (store != null) {
						item(key = "ai") {
							AIRecipeCard(store.houseId, Modifier.padding(horizontal = 16.dp).padding(top = 24.dp)) { open(it.id, null) }
						}
					}
				}
				model.error?.let { error ->
					item { ListNote(error, Theme.warn, FontWeight.Medium, 14) }
				}
			}
		}
	}
}

/** Calls [reload] when the screen it's in goes away (iOS reloads the list when it appears again). */
@Composable
private fun ReloadOnClose(reload: () -> Unit) {
	val latest by rememberUpdatedState(reload)
	DisposableEffect(Unit) { onDispose { latest() } }
}

/** Asks the AI for a recipe with what the house has. */
@Composable
internal fun AIRecipeCard(houseId: String, modifier: Modifier = Modifier, made: (Recipe) -> Unit) {
	var hint by rememberSaveable { mutableStateOf("") }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	val focus = LocalFocusManager.current
	val scope = rememberCoroutineScope()

	fun make() {
		focus.clearFocus()
		busy = true
		error = null
		scope.launch {
			try {
				val recipe = Api.generateRecipe(houseId, hint)
				hint = ""
				made(recipe)
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			} finally {
				busy = false
			}
		}
	}

	Card(modifier) {
		Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
			Row(verticalAlignment = Alignment.CenterVertically) {
				Icon(AppIcons.sparkles, contentDescription = null, tint = Theme.text, modifier = Modifier.size(20.dp))
				Spacer(Modifier.width(8.dp))
				Text(t("Nothing fits? Ask the AI"), style = Type.display(18), color = Theme.text)
			}
			Text(
				t("It writes a recipe with what's at home, starting with what's about to expire. It's yours, and goes to the admins for approval."),
				style = Type.text(14),
				color = Theme.muted,
			)
			AppTextField(
				hint,
				{ hint = it },
				t("Anything in mind? (light dinner, no meat…)"),
				keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
				keyboardActions = KeyboardActions(onGo = { if (!busy) make() }),
			)
			PrimaryButton(t("Make a recipe"), { make() }, enabled = !busy, busy = busy)
			error?.let { Text(it, style = Type.text(13, FontWeight.Medium), color = Theme.warn) }
		}
	}
}

/**
 * One recipe (iOS `RecipeDetailView`): [missing] what the house lacks (from a suggestion), [store] to
 * put it on the list (null from a status), [isAdmin] to approve or decline, [changed] when it changed
 * or went. `Route.RecipeDetail(id)` shows it with no store, not as admin, as a sheet with "Close".
 */
@Composable
fun RecipeDetailView(recipeId: String, missing: List<String>?, store: HouseStore?, isAdmin: Boolean, changed: () -> Unit) {
	RecipeScreen(recipeId, missing, store, isAdmin, back = null, changed = changed)
}

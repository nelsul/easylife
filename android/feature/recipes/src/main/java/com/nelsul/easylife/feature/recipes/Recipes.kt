package com.nelsul.easylife.feature.recipes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.ComingSoon
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.SheetScaffold

// PLACEHOLDERS with their final signatures, until `:feature:recipes` is ported from ios/EasyLife/Features/Recipes.

/**
 * The recipes tab: suggestions from the stock, the base, the admins' queue (iOS `RecipesView`).
 * [store] is null when the person has no house yet. Opens `LocalAppModel.current.recipeRequest` when set.
 */
@Composable
fun RecipesView(store: HouseStore?) {
	Box(Modifier.fillMaxSize()) { ComingSoon(t("Recipes")) }
}

/**
 * One recipe (iOS `RecipeDetailView`): [missing] what the house lacks (from a suggestion), [store] to
 * put it on the list (null from a status), [isAdmin] to approve or decline, [changed] when it changed
 * or went. `Route.RecipeDetail(id)` shows it with no store, not as admin.
 */
@Composable
fun RecipeDetailView(recipeId: String, missing: List<String>?, store: HouseStore?, isAdmin: Boolean, changed: () -> Unit) {
	SheetScaffold(t("Recipe")) { ComingSoon(t("Recipe")) }
}

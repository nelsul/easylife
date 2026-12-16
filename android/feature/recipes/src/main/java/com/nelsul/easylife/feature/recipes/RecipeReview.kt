package com.nelsul.easylife.feature.recipes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.Recipe
import com.nelsul.easylife.core.RecipeAdmin
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.Avatar
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.LargeTitle
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.Presentation
import com.nelsul.easylife.shared.TextAction
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// 1:1 with ios/EasyLife/Features/Recipes/RecipeReview.swift.

/**
 * The admins' queue: recipes waiting for approval, oldest first. [changed] when one of them was
 * reviewed, changed or deleted (the recipes tab reloads).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecipeQueueView(store: HouseStore?, changed: () -> Unit) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	var recipes by remember { mutableStateOf<List<Recipe>>(emptyList()) }
	var loaded by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	var refreshing by remember { mutableStateOf(false) }
	var version by remember { mutableIntStateOf(0) }
	val title = t("To review")

	suspend fun load() {
		try {
			recipes = Api.recipeQueue()
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
		loaded = true
	}

	LaunchedEffect(version) { load() }

	Column(Modifier.fillMaxSize().background(Theme.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
		RecipeBar(
			leading = { BackButton(t("Recipes")) { nav.back() } },
			trailing = {
				IconAction(RecipeIcons.admins, t("Admins")) { nav.present(Presentation.Push) { RecipeAdminsView(title) } }
			},
		)
		PullToRefreshBox(
			isRefreshing = refreshing,
			onRefresh = {
				scope.launch {
					refreshing = true
					load()
					refreshing = false
				}
			},
			modifier = Modifier.fillMaxSize(),
		) {
			LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
				item { LargeTitle(title, Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp)) }
				if (loaded && recipes.isEmpty()) {
					item { ListNote(t("Nothing waiting for review.")) }
				}
				itemsIndexed(recipes, key = { _, r -> r.id }) { i, r ->
					GroupRow(
						first = i == 0,
						last = i == recipes.lastIndex,
						dividerStart = 84.dp,
						onClick = {
							nav.present(Presentation.Push) {
								RecipeScreen(r.id, null, store, isAdmin = true, back = title) {
									version++
									changed()
								}
							}
						},
					) {
						RecipeRow(r, t("by %@", r.author.name), Modifier.weight(1f))
						Chevron()
					}
				}
				error?.let { item { ListNote(it, Theme.warn, FontWeight.Medium, 14) } }
			}
		}
	}
}

/** The recipe admins: the configured ones stay; others are named by @handle and removed here. */
@Composable
internal fun RecipeAdminsView(back: String) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	var admins by remember { mutableStateOf<List<RecipeAdmin>>(emptyList()) }
	var handle by remember { mutableStateOf("") }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }

	suspend fun load() {
		try {
			admins = Api.recipeAdmins()
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
	}

	suspend fun act(work: suspend () -> Unit): Boolean {
		busy = true
		error = null
		return try {
			work()
			true
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
			false
		} finally {
			busy = false
		}
	}

	fun remove(a: RecipeAdmin) {
		admins = admins - a
		scope.launch {
			act { Api.removeRecipeAdmin(a.person.id) }
			load()
		}
	}

	fun add() {
		scope.launch {
			if (act { Api.addRecipeAdmin(handle) }) handle = ""
			load()
		}
	}

	LaunchedEffect(Unit) { load() }

	Column(Modifier.fillMaxSize().background(Theme.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
		RecipeBar(leading = { BackButton(back) { nav.back() } })
		Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
			LargeTitle(t("Recipe admins"), Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp))
			if (admins.isNotEmpty()) {
				FormGroup {
					admins.forEachIndexed { i, a ->
						key(a.id) {
							SwipeToDelete({ remove(a) }, enabled = !a.configured) {
								Row(
									Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 8.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									Avatar(a.person.name, 40.dp, a.person.avatarUrl)
									Spacer(Modifier.width(12.dp))
									Column(Modifier.weight(1f)) {
										Text(a.person.name, style = Type.text(16, FontWeight.Medium), color = Theme.text)
										Text(t("@%@", a.person.handle), style = Type.text(13), color = Theme.muted)
									}
									if (a.configured) {
										Spacer(Modifier.width(8.dp))
										Text(t("Set on the server"), style = Type.text(12), color = Theme.muted)
									}
								}
							}
							if (i < admins.lastIndex) RowDivider(68.dp)
						}
					}
				}
			}
			SectionHeader(t("Name an admin"), large = true)
			FormGroup {
				Row(
					Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 16.dp, end = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					FormField(
						handle,
						{ handle = it },
						t("@handle"),
						Modifier.weight(1f),
						keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
					)
					TextAction(t("Add"), { add() }, enabled = !busy && handle.isNotBlank())
				}
			}
			SectionFooter(t("Admins approve, decline and delete recipes, and name other admins. The person needs to have opened EasyLife once."))
			error?.let {
				Spacer(Modifier.height(12.dp))
				ListNote(it, Theme.warn, FontWeight.Medium, 14)
			}
		}
	}
}

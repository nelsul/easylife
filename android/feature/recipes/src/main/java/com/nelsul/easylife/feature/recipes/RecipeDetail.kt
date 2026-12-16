package com.nelsul.easylife.feature.recipes

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.ItemCategory
import com.nelsul.easylife.core.ItemFields
import com.nelsul.easylife.core.ItemIcon
import com.nelsul.easylife.core.ListItem
import com.nelsul.easylife.core.Recipe
import com.nelsul.easylife.core.RecipeStatus
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.AppTextField
import com.nelsul.easylife.shared.Card
import com.nelsul.easylife.shared.ConfirmDialog
import com.nelsul.easylife.shared.ErrorText
import com.nelsul.easylife.shared.FoodIcon
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PhotoJpeg
import com.nelsul.easylife.shared.PrimaryButton
import com.nelsul.easylife.shared.SoftButton
import com.nelsul.easylife.shared.TextAction
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.rememberPhotoPicker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// 1:1 with ios/EasyLife/Features/Recipes/RecipeDetailView.swift.

/**
 * One recipe: photos, ingredients (what the house lacks, when known), steps; the author edits it
 * and adds photos, admins review or delete it. [back] is the previous screen's title when it was
 * pushed from a list (a back chevron), null when presented on its own (a "Close" button).
 */
@Composable
internal fun RecipeScreen(
	recipeId: String,
	missing: List<String>?,
	store: HouseStore?,
	isAdmin: Boolean,
	back: String?,
	changed: () -> Unit,
) {
	val nav = LocalNavigator.current
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var recipe by remember { mutableStateOf<Recipe?>(null) }
	var menu by remember { mutableStateOf(false) }
	var declining by remember { mutableStateOf(false) }
	var note by remember { mutableStateOf("") }
	var deleting by remember { mutableStateOf(false) }
	var busy by remember { mutableStateOf(false) }
	var onList by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }

	/** Runs a change, showing its error. */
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

	fun review(approve: Boolean) {
		scope.launch {
			if (act { recipe = if (approve) Api.approveRecipe(recipeId) else Api.declineRecipe(recipeId, note) }) changed()
		}
	}

	/** The missing ingredients go on the shopping list, skipping what's already there. */
	fun putOnList(names: List<String>, store: HouseStore) {
		val listed = store.list.map { it.fields.name.lowercase() }.toSet()
		val new = names.filter { it.lowercase() !in listed }
		scope.launch {
			busy = true
			val ok = store.run("list") {
				for (name in new) {
					val icon = FoodIcon.suggestion(name)
					val fields = ItemFields(name, icon?.category ?: ItemCategory.Other, icon?.let { ItemIcon.Symbol(it.name) } ?: ItemIcon.None)
					Api.addToList(ListItem(fields = fields), store.houseId)
				}
			}
			onList = ok
			busy = false
		}
	}

	val pick = rememberPhotoPicker { uri ->
		if (uri != null) {
			scope.launch {
				val jpeg = PhotoJpeg.receipt(context, uri)
				if (jpeg != null) act { recipe = Api.addRecipePhoto(jpeg, recipeId) }
			}
		}
	}

	LaunchedEffect(recipeId) {
		try {
			recipe = Api.recipe(recipeId)
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
	}

	Column(Modifier.fillMaxSize().background(Theme.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
		RecipeBar(
			leading = {
				if (back != null) BackButton(back) { nav.back() } else TextAction(t("Close"), { nav.back() })
			},
			trailing = {
				val r = recipe
				if (r != null && (r.mine || isAdmin)) {
					Box {
						IconAction(RecipeIcons.more, t("More")) { menu = true }
						DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Theme.card, shape = RoundedCornerShape(14.dp)) {
							if (r.mine) {
								MenuItem(t("Edit"), AppIcons.edit) {
									menu = false
									nav.present {
										RecipeEditor(r) { saved ->
											recipe = saved
											changed()
										}
									}
								}
								if (r.photos.size < 10) {
									MenuItem(t("Add a photo"), AppIcons.photo) {
										menu = false
										pick()
									}
								}
							}
							MenuItem(t("Delete recipe"), AppIcons.trash, destructive = true) {
								menu = false
								deleting = true
							}
						}
					}
				}
			},
		)
		Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
			val r = recipe
			if (r != null) {
				RecipeContent(
					r = r,
					missing = missing,
					store = store,
					isAdmin = isAdmin,
					busy = busy,
					onList = onList,
					removePhoto = { p -> scope.launch { act { Api.deleteRecipePhoto(p, r.id); recipe = Api.recipe(r.id) } } },
					decline = {
						note = ""
						declining = true
					},
					approve = { review(true) },
					putOnList = { names, s -> putOnList(names, s) },
				)
			} else if (error == null) {
				Box(Modifier.fillMaxWidth().padding(top = 80.dp), contentAlignment = Alignment.Center) {
					CircularProgressIndicator(color = Theme.muted, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
				}
			}
			error?.let { ErrorText(it, Modifier.padding(16.dp)) }
		}
	}

	if (deleting) {
		ConfirmDialog(
			title = t("Delete this recipe?"),
			confirm = t("Delete"),
			onConfirm = {
				scope.launch {
					if (act { Api.deleteRecipe(recipeId) }) {
						changed()
						nav.back()
					}
				}
			},
			onDismiss = { deleting = false },
			message = t("Its photos go too. This can't be undone."),
		)
	}
	if (declining) {
		AlertDialog(
			onDismissRequest = { declining = false },
			containerColor = Theme.card,
			title = { Text(t("Decline the recipe"), style = Type.display(19), color = Theme.text) },
			text = { AppTextField(note, { note = it }, t("What to fix (the author sees it)"), singleLine = false, autofocus = true) },
			confirmButton = {
				TextButton(onClick = {
					declining = false
					review(false)
				}) {
					Text(t("Decline"), style = Type.text(16, FontWeight.SemiBold), color = Theme.destructive)
				}
			},
			dismissButton = {
				TextButton(onClick = { declining = false }) {
					Text(t("Cancel"), style = Type.text(16, FontWeight.Medium), color = Theme.accent)
				}
			},
		)
	}
}

@Composable
private fun RecipeContent(
	r: Recipe,
	missing: List<String>?,
	store: HouseStore?,
	isAdmin: Boolean,
	busy: Boolean,
	onList: Boolean,
	removePhoto: (String) -> Unit,
	decline: () -> Unit,
	approve: () -> Unit,
	putOnList: (List<String>, HouseStore) -> Unit,
) {
	Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
		if (r.photos.isNotEmpty()) Gallery(r, removePhoto)
		Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
			Text(r.fields.title, style = Type.display(28), color = Theme.text)
			Text(if (r.mine) t("by you") else t("by %@", r.author.name), style = Type.text(14), color = Theme.muted)
			RecipeBadges(r)
		}
		if (r.status == RecipeStatus.Declined && r.declineNote.isNotEmpty()) {
			Text(t("Declined: %@", r.declineNote), style = Type.text(14), color = Theme.warn)
		} else if (r.status == RecipeStatus.Pending && r.mine) {
			Text(t("Your house already sees it. Everyone else will once an admin approves it."), style = Type.text(14), color = Theme.muted)
		}
		if (r.fields.summary.isNotEmpty()) {
			Text(r.fields.summary, style = Type.text(16), color = Theme.text)
		}
		val servings = r.fields.servings
		val minutes = r.fields.minutes
		if (servings != null || minutes != null) {
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				if (servings != null) InfoPill(t("Serves %lld", servings), AppIcons.people)
				if (minutes != null) InfoPill(t("%lld min", minutes), RecipeIcons.clock)
			}
		}
		if (isAdmin && r.status == RecipeStatus.Pending) {
			Card {
				Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
					Text(t("Waiting for your review"), style = Type.display(18), color = Theme.text)
					Text(t("Approving makes the whole recipe, text and photos, public."), style = Type.text(14), color = Theme.muted)
					Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
						SoftButton(t("Decline"), decline, Modifier.weight(1f), enabled = !busy)
						PrimaryButton(t("Approve"), approve, Modifier.weight(1f), enabled = !busy)
					}
				}
			}
		}
		Ingredients(r, missing, store, busy, onList, putOnList)
		Card {
			Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
				Text(t("Steps"), style = Type.display(20), color = Theme.text)
				r.fields.steps.forEachIndexed { i, step ->
					Row(verticalAlignment = Alignment.Top) {
						Box(Modifier.size(28.dp).background(Theme.mint, CircleShape), contentAlignment = Alignment.Center) {
							Text("${i + 1}", style = Type.display(15), color = Theme.mintInk)
						}
						Spacer(Modifier.width(12.dp))
						Text(step, style = Type.text(16), color = Theme.text, modifier = Modifier.weight(1f).padding(top = 3.dp))
					}
				}
			}
		}
	}
}

/** The recipe's photos, side by side (iOS's page-style `TabView`); the author long-presses one to remove it. */
@Composable
private fun Gallery(r: Recipe, removePhoto: (String) -> Unit) {
	val pager = rememberPagerState { r.photos.size }
	Box(Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(24.dp))) {
		HorizontalPager(pager, Modifier.fillMaxSize(), key = { r.photos[it] }) { page ->
			val photo = r.photos[page]
			var menu by remember { mutableStateOf(false) }
			Box(
				Modifier
					.fillMaxSize()
					.pointerInput(r.mine) { if (r.mine) detectTapGestures(onLongPress = { menu = true }) },
			) {
				RecipePhoto(r.id, photo, Modifier.fillMaxSize())
				DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Theme.card, shape = RoundedCornerShape(14.dp)) {
					MenuItem(t("Remove photo"), AppIcons.trash, destructive = true) {
						menu = false
						removePhoto(photo)
					}
				}
			}
		}
		if (r.photos.size > 1) {
			Row(
				Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				repeat(r.photos.size) { i ->
					Box(Modifier.size(7.dp).background(Color.White.copy(alpha = if (i == pager.currentPage) 1f else 0.4f), CircleShape))
				}
			}
		}
	}
}

@Composable
private fun Ingredients(
	r: Recipe,
	missing: List<String>?,
	store: HouseStore?,
	busy: Boolean,
	onList: Boolean,
	putOnList: (List<String>, HouseStore) -> Unit,
) {
	val lacking = missing?.toSet() ?: emptySet()
	Card {
		Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
			Text(t("Ingredients"), style = Type.display(20), color = Theme.text)
			r.fields.ingredients.forEach { i ->
				Row(verticalAlignment = Alignment.CenterVertically) {
					if (missing != null) {
						HaveMark(i.name in lacking)
						Spacer(Modifier.width(10.dp))
					}
					Text(i.amount, style = Type.text(15, FontWeight.SemiBold), color = Theme.text)
					if (i.amount.isNotEmpty()) Spacer(Modifier.width(10.dp))
					Text(i.name, style = Type.text(15), color = Theme.text, modifier = Modifier.weight(1f, fill = false))
					if (i.optional) {
						Spacer(Modifier.width(10.dp))
						Text(t("(optional)"), style = Type.text(13), color = Theme.muted)
					}
				}
			}
			if (store != null && !missing.isNullOrEmpty()) {
				SoftButton(
					if (onList) t("On the shopping list") else t("Put %lld missing on the list", missing.size),
					{ putOnList(missing, store) },
					Modifier.padding(top = 4.dp),
					enabled = !(onList || busy),
					icon = if (onList) AppIcons.check else AppIcons.cart,
				)
			}
		}
	}
}

/** An ingredient the house has (a filled check) or lacks (an empty circle). */
@Composable
private fun HaveMark(missing: Boolean) {
	if (missing) {
		val label = t("Missing")
		Icon(RecipeIcons.circle, contentDescription = label, tint = Theme.warn, modifier = Modifier.size(20.dp))
	} else {
		val label = t("At home")
		Box(
			Modifier.size(20.dp).background(Theme.accent, CircleShape).semantics { contentDescription = label },
			contentAlignment = Alignment.Center,
		) {
			Icon(AppIcons.check, contentDescription = null, tint = Theme.card, modifier = Modifier.size(13.dp))
		}
	}
}

/** "Serves 4", "30 min": a small capsule on sky blue. */
@Composable
private fun InfoPill(text: String, icon: ImageVector) {
	Row(
		Modifier.background(Theme.sky, CircleShape).padding(horizontal = 10.dp, vertical = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(icon, contentDescription = null, tint = Theme.skyInk, modifier = Modifier.size(15.dp))
		Spacer(Modifier.width(5.dp))
		Text(text, style = Type.text(13, FontWeight.SemiBold), color = Theme.skyInk)
	}
}

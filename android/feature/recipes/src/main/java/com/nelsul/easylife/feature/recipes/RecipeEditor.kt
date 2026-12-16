package com.nelsul.easylife.feature.recipes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.Ingredient
import com.nelsul.easylife.core.Recipe
import com.nelsul.easylife.core.RecipeFields
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.TextAction
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

// 1:1 with ios/EasyLife/Features/Recipes/RecipeEditor.swift.

private val ids = AtomicLong()

/** One ingredient being written; [optional] is kept as it was. */
private class Line(amount: String = "", name: String = "", val optional: Boolean = false) {
	val id = ids.incrementAndGet()
	var amount by mutableStateOf(amount)
	var name by mutableStateOf(name)
}

private class Step(text: String = "") {
	val id = ids.incrementAndGet()
	var text by mutableStateOf(text)
}

/**
 * Writing or changing a recipe. Saving sends it to the admins for approval; the author's house sees
 * it at once. [saved] gets the saved recipe after the editor closes.
 */
@Composable
internal fun RecipeEditor(recipe: Recipe?, saved: (Recipe) -> Unit) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	val f = recipe?.fields
	var title by remember { mutableStateOf(f?.title ?: "") }
	var summary by remember { mutableStateOf(f?.summary ?: "") }
	var servings by remember { mutableStateOf(f?.servings?.toString() ?: "") }
	var minutes by remember { mutableStateOf(f?.minutes?.toString() ?: "") }
	val lines = remember {
		mutableStateListOf<Line>().apply {
			if (f != null) addAll(f.ingredients.map { Line(it.amount, it.name, it.optional) }) else add(Line())
		}
	}
	val steps = remember {
		mutableStateListOf<Step>().apply {
			if (f != null) addAll(f.steps.map { Step(it) }) else add(Step())
		}
	}
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }

	fun save() {
		val fields = RecipeFields(
			title = title,
			summary = summary,
			servings = servings.trim().toIntOrNull(),
			minutes = minutes.trim().toIntOrNull(),
			ingredients = lines.map { Ingredient(it.name, it.amount, it.optional) }.filter { it.name.isNotBlank() },
			steps = steps.map { it.text }.filter { it.isNotBlank() },
		)
		busy = true
		error = null
		scope.launch {
			try {
				val r = if (recipe != null) Api.updateRecipe(recipe.id, fields) else Api.createRecipe(fields)
				nav.back()
				saved(r)
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			} finally {
				busy = false
			}
		}
	}

	// While saving, the editor stays (iOS `interactiveDismissDisabled`).
	BackHandler(enabled = busy) {}

	Column(Modifier.fillMaxSize().background(Theme.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
		RecipeBar(
			title = if (recipe == null) t("New recipe") else t("Edit recipe"),
			leading = { TextAction(t("Cancel"), { nav.back() }, enabled = !busy) },
			trailing = {
				if (busy) BarSpinner() else TextAction(t("Save"), { save() }, enabled = title.isNotBlank(), bold = true)
			},
		)
		Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 24.dp)) {
			FormGroup {
				FormRow { FormField(title, { title = it }, t("Title"), Modifier.fillMaxWidth(), keyboardOptions = sentences) }
				RowDivider()
				FormRow {
					FormField(summary, { summary = it }, t("A line about it (optional)"), Modifier.fillMaxWidth(), singleLine = false, maxLines = 4, keyboardOptions = sentences)
				}
			}
			Spacer(Modifier.height(28.dp))
			FormGroup {
				NumberRow(t("Serves"), servings) { servings = it }
				RowDivider()
				NumberRow(t("Minutes"), minutes) { minutes = it }
			}

			SectionHeader(t("Ingredients"), large = true)
			FormGroup {
				lines.forEach { line ->
					key(line.id) {
						SwipeToDelete({ lines.remove(line) }) {
							FormRow {
								FormField(line.amount, { line.amount = it }, t("Amount"), Modifier.width(110.dp))
								Box(Modifier.padding(horizontal = 10.dp).width(0.5.dp).height(28.dp).background(Theme.divider))
								FormField(line.name, { line.name = it }, t("Ingredient"), Modifier.weight(1f), keyboardOptions = sentences)
							}
						}
						RowDivider()
					}
				}
				AddRow(t("Add ingredient")) { lines.add(Line()) }
			}
			SectionFooter(t("Name them as you'd call them at home, so the app can tell what's in your stock."))

			SectionHeader(t("Steps"), large = true)
			FormGroup {
				steps.forEachIndexed { i, step ->
					key(step.id) {
						SwipeToDelete({ steps.remove(step) }) {
							FormRow(Alignment.Top) {
								Text(t("%lld.", i + 1), style = Type.text(15, FontWeight.SemiBold), color = Theme.mintInk, modifier = Modifier.padding(top = 4.dp))
								Spacer(Modifier.width(10.dp))
								FormField(step.text, { step.text = it }, t("What to do"), Modifier.weight(1f), singleLine = false, maxLines = 8, keyboardOptions = sentences)
							}
						}
						RowDivider()
					}
				}
				AddRow(t("Add step")) { steps.add(Step()) }
			}
			SectionFooter(t("Saving sends the recipe to the admins: your house sees it now, everyone else once it's approved. Add photos from the recipe's page."))

			error?.let {
				Spacer(Modifier.height(12.dp))
				ListNote(it, Theme.warn, FontWeight.Medium, 14)
			}
		}
	}
}

private val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

/** A form row's frame: at least 44 dp tall, the row's insets. */
@Composable
private fun FormRow(alignment: Alignment.Vertical = Alignment.CenterVertically, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
	Row(
		Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 8.dp),
		verticalAlignment = alignment,
		content = content,
	)
}

/** "Serves" or "Minutes", and its number at the end. */
@Composable
private fun NumberRow(label: String, value: String, onValueChange: (String) -> Unit) {
	FormRow {
		Text(label, style = Type.text(17), color = Theme.text)
		Spacer(Modifier.width(12.dp))
		FormField(
			value,
			{ new -> onValueChange(new.filter(Char::isDigit)) },
			t("—"),
			Modifier.weight(1f),
			keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
			textAlign = TextAlign.End,
		)
	}
}

/** "Add ingredient", "Add step": a plus and the label in the accent colour. */
@Composable
private fun AddRow(label: String, onClick: () -> Unit) {
	Row(
		Modifier.fillMaxWidth().heightIn(min = 44.dp).pressable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(AppIcons.plus, contentDescription = null, tint = Theme.accent, modifier = Modifier.size(20.dp))
		Spacer(Modifier.width(10.dp))
		Text(label, style = Type.text(17), color = Theme.accent)
	}
}

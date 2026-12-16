package com.nelsul.easylife.feature.recipes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.nelsul.easylife.core.Recipe
import com.nelsul.easylife.core.RecipeStatus
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.Dyn
import com.nelsul.easylife.shared.Photos
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.lineIcon
import com.nelsul.easylife.shared.pressable
import com.nelsul.easylife.shared.rememberFieldValue
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The pieces the recipe screens share (iOS RecipeRow, RecipeBadges, RecipeThumb, RecipePhoto), and
// the iOS list and navigation bar pieces these screens draw.

/** The icons only the recipe screens use, named after their SF Symbols. */
internal object RecipeIcons {
	private const val RING = "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0"

	/** checkmark.seal: the admins' queue. */
	val seal: ImageVector = lineIcon("seal", sealPath(), "M8.5 12.2l2.4 2.4 4.6-4.8")
	/** ellipsis.circle: a recipe's menu. */
	val more: ImageVector = lineIcon("more", RING, "M8 12h.01M12 12h.01M16 12h.01")
	/** clock */
	val clock: ImageVector = lineIcon("clock", RING, "M12 7v5l3 2")
	/** circle: an ingredient the house lacks. */
	val circle: ImageVector = lineIcon("circle", RING, stroke = 1.6f)
	/** person.2.badge.gearshape: the recipe admins. */
	val admins: ImageVector = lineIcon(
		"admins",
		"M11 8a3.5 3.5 0 1 1-7 0a3.5 3.5 0 1 1 7 0",
		"M1.5 20c0-3.3 2.7-6 6-6c1.6 0 3 .6 4.1 1.6",
		"M14.5 4.6a3.5 3.5 0 0 1 0 6.8",
		"M20 17.5a2 2 0 1 1-4 0a2 2 0 1 1 4 0M18 13.5v1M18 20.5v1M14 17.5h1M21 17.5h1",
	)

	/** A seal's scalloped edge, as an SVG path. */
	private fun sealPath(): String {
		val n = 24
		val points = (0 until n).map { i ->
			val r = if (i % 2 == 0) 9.5 else 8.2
			val a = 2 * PI * i / n - PI / 2
			"%.2f %.2f".format(java.util.Locale.ROOT, 12 + r * cos(a), 12 + r * sin(a))
		}
		return "M" + points.joinToString("L") + "Z"
	}
}

/** iOS's destructive red (`.destructive` buttons, swipe to delete). */
internal val DestructiveRed = Dyn(0xFF3B30, 0xFF453A)

/**
 * A navigation bar (iOS's inline one): an optional title in the middle, [leading] and [trailing]
 * on the sides.
 */
@Composable
internal fun RecipeBar(title: String = "", leading: @Composable () -> Unit = {}, trailing: @Composable () -> Unit = {}) {
	Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
		Text(title, style = Type.display(17, FontWeight.Bold), color = Theme.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 88.dp))
		Box(Modifier.align(Alignment.CenterStart)) { leading() }
		Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
	}
}

/** iOS's back button: a chevron and the previous screen's title. */
@Composable
internal fun BackButton(label: String, onClick: () -> Unit) {
	Row(
		Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp).pressable(onClick = onClick).padding(end = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(AppIcons.back, contentDescription = null, tint = Theme.accent, modifier = Modifier.size(26.dp))
		Text(label, style = Type.text(17), color = Theme.accent, maxLines = 1)
	}
}

/** A toolbar button with only an icon (its label is for screen readers). */
@Composable
internal fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit) {
	Box(
		Modifier.size(44.dp).pressable(onClick = onClick).semantics { contentDescription = label },
		contentAlignment = Alignment.Center,
	) {
		// iOS 26's toolbar button: the icon on a round glass button.
		Box(Modifier.size(36.dp).background(Theme.card, CircleShape), contentAlignment = Alignment.Center) {
			Icon(icon, contentDescription = null, tint = Theme.accent, modifier = Modifier.size(20.dp))
		}
	}
}

/** A spinner the size of a toolbar button (iOS `ProgressView()` in a toolbar). */
@Composable
internal fun BarSpinner() {
	Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
		CircularProgressIndicator(color = Theme.muted, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
	}
}

/** An item of a menu (iOS `Menu` buttons); [destructive] ones are red. */
@Composable
internal fun MenuItem(text: String, icon: ImageVector, destructive: Boolean = false, onClick: () -> Unit) {
	val color = if (destructive) DestructiveRed.current() else Theme.text
	DropdownMenuItem(
		text = { Text(text, style = Type.text(16), color = color) },
		trailingIcon = { Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp)) },
		onClick = onClick,
	)
}

/**
 * A grouped section's header: small and muted in a `Form`, [large] and semibold in a `List` (how
 * iOS 26 draws a plain `Text` header in each).
 */
@Composable
internal fun SectionHeader(text: String, large: Boolean = false) {
	Text(
		text,
		style = if (large) Type.text(17, FontWeight.SemiBold) else Type.text(13),
		color = Theme.muted,
		modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 18.dp, bottom = if (large) 8.dp else 7.dp),
	)
}

/** A grouped list's section footer. */
@Composable
internal fun SectionFooter(text: String) {
	Text(text, style = Type.text(13), color = Theme.muted, modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 7.dp))
}

/** A line of text in a list without a row behind it (iOS `.listRowBackground(Color.clear)`). */
@Composable
internal fun ListNote(text: String, color: Color = Theme.muted, weight: FontWeight = FontWeight.Normal, size: Int = 15) {
	Text(text, style = Type.text(size, weight), color = color, modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 11.dp))
}

/**
 * One row of a grouped list (iOS insetGrouped): the card's rounded top on the [first], its rounded
 * bottom on the [last], a divider under the others from [dividerStart]. [onClick] makes it tappable.
 */
@Composable
internal fun GroupRow(
	first: Boolean,
	last: Boolean,
	dividerStart: Dp = 16.dp,
	onClick: (() -> Unit)? = null,
	content: @Composable RowScope.() -> Unit,
) {
	val top = if (first) 12.dp else 0.dp
	val bottom = if (last) 12.dp else 0.dp
	val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
	Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape).background(Theme.card)) {
		Row(
			Modifier
				.fillMaxWidth()
				.heightIn(min = 44.dp)
				.then(if (onClick != null) Modifier.pressable(onClick = onClick) else Modifier)
				.padding(horizontal = 16.dp, vertical = 8.dp),
			verticalAlignment = Alignment.CenterVertically,
			content = content,
		)
		if (!last) RowDivider(dividerStart)
	}
}

/** A grouped section (iOS `Form`'s `Section`): its rows on one rounded card. */
@Composable
internal fun FormGroup(content: @Composable ColumnScope.() -> Unit) {
	Column(
		Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp)).background(Theme.card),
		content = content,
	)
}

/** The hairline between two rows of a group. */
@Composable
internal fun RowDivider(start: Dp = 16.dp) {
	Box(Modifier.fillMaxWidth().padding(start = start).height(0.5.dp).background(Theme.divider))
}

/** A row's disclosure chevron (iOS `NavigationLink`). */
@Composable
internal fun Chevron() {
	Spacer(Modifier.width(8.dp))
	Icon(AppIcons.chevron, contentDescription = null, tint = Theme.muted.copy(alpha = 0.55f), modifier = Modifier.size(16.dp))
}

/** A row that swipes left to delete (iOS `.onDelete`), unless not [enabled]. */
@Composable
internal fun SwipeToDelete(onDelete: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
	val state = rememberSwipeToDismissBoxState()
	val red = DestructiveRed.current()
	SwipeToDismissBox(
		state = state,
		backgroundContent = {
			Box(Modifier.fillMaxSize().background(red).padding(end = 20.dp), contentAlignment = Alignment.CenterEnd) {
				Text(t("Delete"), style = Type.text(16, FontWeight.SemiBold), color = Color.White)
			}
		},
		enableDismissFromStartToEnd = false,
		gesturesEnabled = enabled,
		onDismiss = { onDelete() },
	) {
		Box(Modifier.fillMaxWidth().background(Theme.card)) { content() }
	}
}

/** iOS's segmented picker. */
@Composable
internal fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
	Row(
		modifier.fillMaxWidth().height(40.dp).background(Theme.field, RoundedCornerShape(10.dp)).padding(3.dp),
		horizontalArrangement = Arrangement.spacedBy(2.dp),
	) {
		options.forEachIndexed { i, label ->
			val on = i == selected
			val shape = RoundedCornerShape(8.dp)
			Box(
				Modifier
					.weight(1f)
					.fillMaxHeight()
					.then(if (on) Modifier.shadow(1.dp, shape).background(Theme.card, shape) else Modifier)
					.pressable { onSelect(i) }
					.semantics { this.selected = on },
				contentAlignment = Alignment.Center,
			) {
				Text(label, style = Type.text(13, if (on) FontWeight.SemiBold else FontWeight.Medium), color = Theme.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
			}
		}
	}
}

/** iOS's search field: a magnifying glass, the text, and a button that clears it. */
@Composable
internal fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
	val focus = LocalFocusManager.current
	val muted = Theme.muted
	BasicTextField(
		value = value,
		onValueChange = onValueChange,
		modifier = modifier.fillMaxWidth(),
		singleLine = true,
		textStyle = Type.text(17).copy(color = Theme.text),
		cursorBrush = SolidColor(Theme.accent),
		keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
		keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
		decorationBox = { inner ->
			Row(
				Modifier.fillMaxWidth().heightIn(min = 44.dp).background(Theme.field, RoundedCornerShape(10.dp)).padding(start = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Icon(AppIcons.search, contentDescription = null, tint = muted, modifier = Modifier.size(18.dp))
				Spacer(Modifier.width(8.dp))
				Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
					if (value.isEmpty()) Text(placeholder, style = Type.text(17), color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
					inner()
				}
				if (value.isNotEmpty()) {
					Box(Modifier.size(44.dp).pressable { onValueChange("") }, contentAlignment = Alignment.Center) {
						Box(Modifier.size(18.dp).background(muted.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
							Icon(AppIcons.close, contentDescription = null, tint = Theme.field, modifier = Modifier.size(11.dp))
						}
					}
				} else {
					Spacer(Modifier.width(10.dp))
				}
			}
		},
	)
}

/** A text field without a fill, for a form's row (iOS `Form`'s `TextField`). */
@Composable
internal fun FormField(
	value: String,
	onValueChange: (String) -> Unit,
	placeholder: String,
	modifier: Modifier = Modifier,
	singleLine: Boolean = true,
	maxLines: Int = 1,
	keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
	textAlign: TextAlign = TextAlign.Start,
) {
	val muted = Theme.muted
	var field by rememberFieldValue(value)
	BasicTextField(
		value = field,
		onValueChange = {
			field = it
			if (it.text != value) onValueChange(it.text)
		},
		modifier = modifier,
		singleLine = singleLine,
		maxLines = if (singleLine) 1 else maxLines,
		textStyle = Type.text(17).copy(color = Theme.text, textAlign = textAlign),
		cursorBrush = SolidColor(Theme.accent),
		keyboardOptions = keyboardOptions,
		decorationBox = { inner ->
			Box(Modifier.heightIn(min = 28.dp), contentAlignment = if (textAlign == TextAlign.End) Alignment.CenterEnd else Alignment.CenterStart) {
				if (value.isEmpty()) Text(placeholder, style = Type.text(17).copy(textAlign = textAlign), color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
				inner()
			}
		},
	)
}

/** A recipe in a list: its first photo, title, one line about it, and its badges. */
@Composable
internal fun RecipeRow(recipe: Recipe, detail: String, modifier: Modifier = Modifier) {
	Row(modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
		RecipeThumb(recipe, 56.dp)
		Spacer(Modifier.width(12.dp))
		Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
			Text(recipe.fields.title, style = Type.text(16, FontWeight.SemiBold), color = Theme.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
			Text(detail, style = Type.text(13), color = Theme.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
			RecipeBadges(recipe)
		}
	}
}

/** "Waiting for approval", "Declined" and "AI", when they apply. */
@Composable
internal fun RecipeBadges(recipe: Recipe) {
	val status = when (recipe.status) {
		RecipeStatus.Pending -> t("Waiting for approval")
		RecipeStatus.Declined -> t("Declined")
		RecipeStatus.Approved -> null
	}
	if (status == null && !recipe.byAI) return
	Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
		if (status != null) {
			Text(
				status,
				style = Type.text(11, FontWeight.SemiBold),
				color = Theme.warn,
				modifier = Modifier.background(Theme.warn.copy(alpha = 0.12f), CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
			)
		}
		if (recipe.byAI) {
			Row(
				Modifier.background(Theme.sky, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Icon(AppIcons.sparkles, contentDescription = null, tint = Theme.skyInk, modifier = Modifier.size(12.dp))
				Spacer(Modifier.width(4.dp))
				Text(t("AI"), style = Type.text(11, FontWeight.SemiBold), color = Theme.skyInk)
			}
		}
	}
}

/** A recipe's first photo, or a plate on mint. */
@Composable
internal fun RecipeThumb(recipe: Recipe, size: Dp) {
	val shape = RoundedCornerShape(14.dp)
	val first = recipe.photos.firstOrNull()
	if (first != null) {
		RecipePhoto(recipe.id, first, thumb = true, modifier = Modifier.size(size).clip(shape))
	} else {
		Box(Modifier.size(size).clip(shape).background(Theme.mint), contentAlignment = Alignment.Center) {
			Icon(AppIcons.forkKnife, contentDescription = null, tint = Theme.mintInk, modifier = Modifier.size(size * 0.42f))
		}
	}
}

/** A recipe photo, filling its frame: a spinner while it loads, a picture icon if it can't. */
@Composable
internal fun RecipePhoto(recipeId: String, photoId: String, modifier: Modifier = Modifier, thumb: Boolean = false) {
	val context = LocalContext.current
	// 0: loading, 1: shown, 2: failed.
	var state by remember(photoId) { mutableIntStateOf(0) }
	Box(modifier.background(Theme.field).clipToBounds(), contentAlignment = Alignment.Center) {
		when (state) {
			0 -> CircularProgressIndicator(color = Theme.muted, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
			2 -> Icon(AppIcons.photo, contentDescription = null, tint = Theme.muted, modifier = Modifier.size(22.dp))
		}
		AsyncImage(
			model = Photos.request(context, Photos.recipeUrl(photoId, recipeId, thumb)),
			contentDescription = null,
			contentScale = ContentScale.Crop,
			modifier = Modifier.matchParentSize(),
			onState = { s ->
				state = when (s) {
					is AsyncImagePainter.State.Success -> 1
					is AsyncImagePainter.State.Error -> 2
					else -> 0
				}
			},
		)
	}
}

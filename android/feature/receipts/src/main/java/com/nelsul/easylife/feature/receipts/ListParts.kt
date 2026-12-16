package com.nelsul.easylife.feature.receipts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.TopBar
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import com.nelsul.easylife.shared.rememberFieldValue

// The pieces of an iOS inset grouped List and Form these screens are made of.

private val groupRadius = 20.dp

/** The shape of one row in a group: the first rounds its top, the last its bottom (or both). */
internal fun rowShape(first: Boolean, last: Boolean) = RoundedCornerShape(
	topStart = if (first) groupRadius else 0.dp,
	topEnd = if (first) groupRadius else 0.dp,
	bottomStart = if (last) groupRadius else 0.dp,
	bottomEnd = if (last) groupRadius else 0.dp,
)

/**
 * A section's header above its rows (iOS `Section("…")`): small in a `Form`, [large] and semibold in a
 * `List` (how iOS 26 draws a plain `Text` header there).
 */
@Composable
internal fun SectionHeader(text: String, large: Boolean = false) {
	Text(
		text,
		style = if (large) Type.text(17, FontWeight.SemiBold) else Type.text(13, FontWeight.SemiBold),
		color = Theme.muted,
		modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = if (large) 8.dp else 6.dp),
	)
}

/** A section's footer under its rows. */
@Composable
internal fun SectionFooter(text: String) {
	Text(text, style = Type.text(13), color = Theme.muted, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
}

/** A whole section: header, its rows on one card, footer. Rows are separated with [RowDivider]. */
@Composable
internal fun ListSection(header: String? = null, footer: String? = null, background: Color = Theme.card, largeHeader: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
	Column(Modifier.fillMaxWidth()) {
		if (header != null) SectionHeader(header, largeHeader)
		Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(groupRadius)).background(background), content = content)
		if (footer != null) SectionFooter(footer)
	}
}

/** One row of a section drawn item by item (long lists): its part of the card, and the line under it. */
@Composable
internal fun GroupRow(first: Boolean, last: Boolean, modifier: Modifier = Modifier, divider: Dp = 16.dp, content: @Composable () -> Unit) {
	Column(modifier.fillMaxWidth().clip(rowShape(first, last)).background(Theme.card)) {
		content()
		if (!last) RowDivider(divider)
	}
}

/** The thin line between rows, inset from the left like iOS. */
@Composable
internal fun RowDivider(start: Dp = 16.dp) {
	Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(Theme.divider))
}

/** A row's frame: 16 dp in from the card's sides, at least 44 dp tall. */
@Composable
internal fun FormRow(modifier: Modifier = Modifier, minHeight: Dp = 48.dp, content: @Composable RowScope.() -> Unit) {
	Row(
		modifier.fillMaxWidth().heightIn(min = minHeight).padding(horizontal = 16.dp, vertical = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
		content = content,
	)
}

/** A label and its value on the right (iOS `LabeledContent("Total", value: …)`). */
@Composable
internal fun LabeledRow(label: String, value: String) {
	FormRow {
		Text(label, style = Type.text(17), color = Theme.text)
		Spacer(Modifier.width(12.dp))
		Text(value, style = Type.text(17), color = Theme.muted, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
	}
}

/** A text field with no box of its own, for a row of a form (iOS `TextField` in a `Form`). */
@Composable
internal fun PlainField(
	value: String,
	onValueChange: (String) -> Unit,
	placeholder: String,
	modifier: Modifier = Modifier,
	style: TextStyle = Type.text(17),
	keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
	textAlign: TextAlign = TextAlign.Start,
) {
	val color = Theme.text
	val muted = Theme.muted
	var field by rememberFieldValue(value)
	BasicTextField(
		value = field,
		onValueChange = {
			field = it
			if (it.text != value) onValueChange(it.text)
		},
		modifier = modifier.heightIn(min = 44.dp),
		singleLine = true,
		textStyle = style.copy(color = color, textAlign = textAlign),
		cursorBrush = SolidColor(Theme.accent),
		keyboardOptions = keyboardOptions,
		decorationBox = { inner ->
			Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = if (textAlign == TextAlign.End) Alignment.CenterEnd else Alignment.CenterStart) {
				if (value.isEmpty()) Text(placeholder, style = style, color = muted, maxLines = 1, textAlign = textAlign)
				inner()
			}
		},
	)
}

/** A menu picker (iOS `Picker` in a `Form`): the chosen value in the accent colour, a menu on tap. */
@Composable
internal fun <T> MenuPicker(
	label: String?,
	selected: T,
	options: List<T>,
	title: (T) -> String,
	onSelect: (T) -> Unit,
	modifier: Modifier = Modifier,
) {
	var open by remember { mutableStateOf(false) }
	Row(modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
		if (label != null) Text(label, style = Type.text(17), color = Theme.text)
		// The value at the trailing end, in the accent colour (iOS's tint), with or without a label.
		Spacer(Modifier.weight(1f))
		Box {
			Row(
				Modifier.heightIn(min = 44.dp).pressable { open = true }.padding(horizontal = 16.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(title(selected), style = Type.text(17), color = Theme.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
				Spacer(Modifier.width(6.dp))
				Icon(chevronUpDown, null, tint = Theme.accent, modifier = Modifier.size(14.dp))
			}
			DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Theme.card, shape = RoundedCornerShape(14.dp)) {
				options.forEach { option ->
					DropdownMenuItem(
						text = { Text(title(option), style = Type.text(16), color = Theme.text) },
						trailingIcon = if (option == selected) ({ Icon(AppIcons.check, null, tint = Theme.accent, modifier = Modifier.size(18.dp)) }) else null,
						onClick = {
							open = false
							onSelect(option)
						},
					)
				}
			}
		}
	}
}

/**
 * A screen pushed from another (iOS `NavigationLink`): a back chevron on the left, and the title in
 * the bar once [showTitle] (iOS shows a large title first, then the inline one as the list scrolls).
 */
@Composable
internal fun PushScaffold(title: String, showTitle: Boolean = true, trailing: BarButton? = null, content: @Composable ColumnScope.() -> Unit) {
	val nav = LocalNavigator.current
	val back = t("Back")
	Column(Modifier.fillMaxSize().background(Theme.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
		Box(Modifier.fillMaxWidth()) {
			TopBar(if (showTitle) title else "", trailing = trailing)
			Box(
				Modifier
					.align(Alignment.CenterStart)
					.padding(start = 8.dp)
					.size(44.dp)
					.clip(CircleShape)
					.pressable(pressedAlpha = 0.6f) { nav.back() }
					.semantics { contentDescription = back },
				contentAlignment = Alignment.Center,
			) {
				Icon(AppIcons.back, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
			}
		}
		Column(Modifier.fillMaxSize(), content = content)
	}
}

/** Two choices side by side (iOS `Picker` with `.segmented`). */
@Composable
internal fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
	Row(
		modifier.fillMaxWidth().heightIn(min = 40.dp).background(Theme.field, RoundedCornerShape(20.dp)).padding(3.dp),
		horizontalArrangement = Arrangement.spacedBy(3.dp),
	) {
		options.forEachIndexed { i, option ->
			val on = i == selected
			Box(
				Modifier
					.weight(1f)
					.heightIn(min = 34.dp)
					.clip(RoundedCornerShape(17.dp))
					.background(if (on) Theme.card else Color.Transparent)
					.pressable(pressedAlpha = 0.7f) { onSelect(i) },
				contentAlignment = Alignment.Center,
			) {
				Text(option, style = Type.text(14, if (on) FontWeight.SemiBold else FontWeight.Medium), color = Theme.text)
			}
		}
	}
}

/** A number typed with either decimal separator, or null for an empty field (iOS `ItemEditor.number`). */
internal fun parseNumber(text: String): Double? {
	val t = text.trim().replace(',', '.')
	return if (t.isEmpty()) null else t.toDoubleOrNull()
}

/** "1,5", without grouping, for an editor's field (iOS `ItemEditor.format`). */
internal fun formatNumber(n: Double): String = com.nelsul.easylife.core.Formats.number(n, grouping = false)

// Icons only these screens use.

/** chevron.up.chevron.down: a menu picker's value. */
internal val chevronUpDown = com.nelsul.easylife.shared.lineIcon("chevronUpDown", "M8 9l4-4 4 4M8 15l4 4 4-4")

/** doc.text.image: a receipt's photo. */
internal val receiptPhoto = com.nelsul.easylife.shared.lineIcon("receiptPhoto", "M6 3h9l4 4v14H6z", "M9 9h3M9 12h6", "M9 18l2.5-2.5L13 17l2-2 1 1v2H9z")

package com.nelsul.easylife.feature.stock

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.lineIcon
import com.nelsul.easylife.shared.pressable
import com.nelsul.easylife.shared.rememberFieldValue
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

// The pieces of iOS's grouped lists and forms (List, Form, Section, Picker, Toggle, swipe actions)
// that the stock screens share.

/** The SF Symbols these screens use that `AppIcons` doesn't have. */
internal object StockIcons {
	/** ellipsis.circle: the "…" menu */
	val more = lineIcon("more", "M6 12h.01M12 12h.01M18 12h.01", stroke = 3.4f)
	/** square.and.pencil */
	val compose = lineIcon("compose", "M11 4H5.5A1.5 1.5 0 0 0 4 5.5v13A1.5 1.5 0 0 0 5.5 20h13a1.5 1.5 0 0 0 1.5-1.5V13", "M18 3l3 3-8.5 8.5L9 15.5l1-3.5z")
	/** camera.viewfinder */
	val viewfinder = lineIcon("viewfinder", "M3 8V5a2 2 0 0 1 2-2h3M16 3h3a2 2 0 0 1 2 2v3M21 16v3a2 2 0 0 1-2 2h-3M8 21H5a2 2 0 0 1-2-2v-3", "M7.5 9.5h2l1-1.5h3l1 1.5h2V16h-9z", "M13.6 12.6a1.6 1.6 0 1 1-3.2 0a1.6 1.6 0 1 1 3.2 0")
	/** slider.horizontal.3 */
	val sliders = lineIcon("sliders", "M4 6h9M17 6h3M4 12h3M11 12h9M4 18h11M19 18h1", "M15 4v4M9 10v4M17 16v4")
	/** cart.badge.plus */
	val cartPlus = lineIcon("cartPlus", "M3 4h2.5l2.2 11h10.6L20 9", "M10 19.5a1 1 0 1 1-2 0a1 1 0 1 1 2 0M18 19.5a1 1 0 1 1-2 0a1 1 0 1 1 2 0", "M14 3v6M11 6h6")
	/** exclamationmark.circle */
	val exclamation = lineIcon("exclamation", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0", "M12 7.5v5.5M12 16.5v.01")
	/** face.smiling */
	val smile = lineIcon("smile", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0", "M8.5 14.5c.9 1.2 2.1 1.8 3.5 1.8s2.6-.6 3.5-1.8", "M9 9.5v.5M15 9.5v.5")
	/** mappin.and.ellipse */
	val pin = lineIcon("pin", "M17 8.5c0 4-5 9-5 9s-5-5-5-9a5 5 0 0 1 10 0z", "M13.6 8.5a1.6 1.6 0 1 1-3.2 0a1.6 1.6 0 1 1 3.2 0", "M8 17.5c-2.4.4-4 1.2-4 2s3.6 2 8 2 8-.9 8-2-1.6-1.6-4-2")
	val minus = lineIcon("minus", "M5 12h14", stroke = 2.6f)
	val plusBold = lineIcon("plusBold", "M12 5v14M5 12h14", stroke = 2.6f)
	/** chevron.up.chevron.down: a menu picker's value */
	val upDown = lineIcon("upDown", "M8 9.5l4-4 4 4M8 14.5l4 4 4-4")
}

/** A number for an editor's field: up to two decimals, no grouping ("1,5" in Portuguese). */
internal fun formatNumber(n: Double): String = Formats.number(n, grouping = false)

/** A number typed with either decimal separator, or null for an empty (or unreadable) field. */
internal fun parseNumber(text: String): Double? {
	val t = text.trim().replace(",", ".")
	return if (t.isEmpty()) null else t.toDoubleOrNull()
}

/** The corners of a row in a grouped section: round at the top of the first and the bottom of the last. */
internal fun groupShape(index: Int, count: Int, radius: Dp = 16.dp): RoundedCornerShape {
	val top = if (index == 0) radius else 0.dp
	val bottom = if (index == count - 1) radius else 0.dp
	return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** A section's title above its rows (iOS `Section { } header:`). */
@Composable
internal fun SectionHeader(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.text(13)) {
	Text(text, style = style, color = Theme.muted, modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp))
}

/** A section's note under its rows (iOS `Section { } footer:`). */
@Composable
internal fun SectionFooter(text: String, modifier: Modifier = Modifier) {
	Text(text, style = Type.text(13), color = Theme.muted, modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
}

/** A grouped section of a form: its title, its rows on a card, and its note. */
@Composable
internal fun FormSection(header: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
	Column(Modifier.fillMaxWidth()) {
		if (header != null) SectionHeader(header)
		Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Theme.card), content = content)
		if (footer != null) SectionFooter(footer)
	}
}

/** The thin line between two rows of a section, from [start]. */
@Composable
internal fun FormDivider(start: Dp = 16.dp) {
	Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(Theme.divider))
}

/** One row of a form: at least 48 dp tall, its content in a line. */
@Composable
internal fun FormRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
	Row(
		modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 4.dp),
		verticalAlignment = Alignment.CenterVertically,
		content = content,
	)
}

/** A form's plain text field (iOS `TextField` in a `Form`): no box, a muted placeholder. */
@Composable
internal fun FormField(
	value: String,
	onValueChange: (String) -> Unit,
	placeholder: String,
	modifier: Modifier = Modifier,
	style: TextStyle = Type.text(16),
	keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
	keyboardActions: KeyboardActions = KeyboardActions.Default,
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
		modifier = modifier.heightIn(min = 40.dp),
		singleLine = true,
		textStyle = style.copy(color = color),
		cursorBrush = SolidColor(Theme.accent),
		keyboardOptions = keyboardOptions,
		keyboardActions = keyboardActions,
		decorationBox = { inner ->
			Box(Modifier.fillMaxWidth().heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
				if (value.isEmpty()) Text(placeholder, style = style, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
				inner()
			}
		},
	)
}

/** The search bar under a large title (iOS `.searchable`). */
@Composable
internal fun SearchField(query: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
	val focus = LocalFocusManager.current
	val muted = Theme.muted
	BasicTextField(
		value = query,
		onValueChange = onChange,
		modifier = modifier.fillMaxWidth(),
		singleLine = true,
		textStyle = Type.text(16).copy(color = Theme.text),
		cursorBrush = SolidColor(Theme.accent),
		keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
		keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
		decorationBox = { inner ->
			Row(
				Modifier.fillMaxWidth().heightIn(min = 44.dp).background(Theme.field, RoundedCornerShape(12.dp)).padding(start = 10.dp, end = 4.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Icon(AppIcons.search, null, tint = muted, modifier = Modifier.size(18.dp))
				Spacer(Modifier.width(8.dp))
				Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
					if (query.isEmpty()) Text(placeholder, style = Type.text(16), color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
					inner()
				}
				if (query.isNotEmpty()) {
					Box(Modifier.size(36.dp).pressable { onChange("") }, contentAlignment = Alignment.Center) {
						Box(Modifier.size(18.dp).background(muted.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
							Icon(AppIcons.close, null, tint = Theme.card, modifier = Modifier.size(12.dp))
						}
					}
				}
			}
		},
	)
}

/** A switch row (iOS `Toggle` in a `Form`): the whole row toggles. */
@Composable
internal fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
	FormRow(
		Modifier
			.clickable(interactionSource = null, indication = null, role = Role.Switch) { onChange(!checked) }
			.semantics { toggleableState = ToggleableState(checked) },
	) {
		Text(label, style = Type.text(16), color = Theme.text, modifier = Modifier.weight(1f))
		Switch(
			checked = checked,
			onCheckedChange = null,
			colors = SwitchDefaults.colors(
				checkedThumbColor = Color.White,
				checkedTrackColor = Theme.accent,
				checkedBorderColor = Color.Transparent,
				uncheckedThumbColor = Color.White,
				uncheckedTrackColor = Theme.muted.copy(alpha = 0.3f),
				uncheckedBorderColor = Color.Transparent,
			),
		)
	}
}

/** The menu of a picker (iOS `Picker` in `.menu` style): the options, a check by the chosen one. */
@Composable
internal fun <T> PickerMenu(expanded: Boolean, onDismiss: () -> Unit, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
	DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, containerColor = Theme.card, shape = RoundedCornerShape(14.dp)) {
		options.forEach { (value, title) ->
			DropdownMenuItem(
				text = { Text(title, style = Type.text(16), color = Theme.text) },
				onClick = {
					onDismiss()
					onSelect(value)
				},
				leadingIcon = {
					if (value == selected) Icon(AppIcons.check, null, tint = Theme.text, modifier = Modifier.size(18.dp)) else Spacer(Modifier.size(18.dp))
				},
			)
		}
	}
}

/** A form row that picks one of [options] from a menu: the label, then the chosen value in the accent colour (iOS's tint). */
@Composable
internal fun <T> PickerRow(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
	var open by remember { mutableStateOf(false) }
	FormRow(Modifier.pressable(pressedAlpha = 0.6f) { open = true }) {
		Text(label, style = Type.text(16), color = Theme.text, modifier = Modifier.weight(1f))
		Box {
			Row(verticalAlignment = Alignment.CenterVertically) {
				Text(options.firstOrNull { it.first == selected }?.second ?: "", style = Type.text(16), color = Theme.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
				Spacer(Modifier.width(4.dp))
				Icon(StockIcons.upDown, null, tint = Theme.accent, modifier = Modifier.size(14.dp))
			}
			PickerMenu(open, { open = false }, options, selected, onSelect)
		}
	}
}

/** A picker without a label (iOS `.labelsHidden()`): the chosen value in the accent colour, opening the menu. */
@Composable
internal fun <T> PickerButton(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
	var open by remember { mutableStateOf(false) }
	Box(modifier) {
		Row(
			Modifier.heightIn(min = 44.dp).pressable(pressedAlpha = 0.6f) { open = true }.padding(start = 8.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Text(options.firstOrNull { it.first == selected }?.second ?: "", style = Type.text(16), color = Theme.accent, maxLines = 1)
			Spacer(Modifier.width(4.dp))
			Icon(StockIcons.upDown, null, tint = Theme.accent, modifier = Modifier.size(14.dp))
		}
		PickerMenu(open, { open = false }, options, selected, onSelect)
	}
}

/** An item of a toolbar menu (iOS `Menu { Button { } label: { Label(...) } }`): the icon after the text. */
@Composable
internal fun MenuItem(text: String, icon: ImageVector, onClick: () -> Unit) {
	DropdownMenuItem(
		text = { Text(text, style = Type.text(16), color = Theme.text) },
		onClick = onClick,
		trailingIcon = { Icon(icon, null, tint = Theme.text, modifier = Modifier.size(20.dp)) },
	)
}

/** A round toolbar button with an icon (the stock's "+" and "…"). */
@Composable
internal fun ToolbarIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
	Box(
		Modifier
			.size(44.dp)
			.semantics { contentDescription = description }
			.pressable(pressedAlpha = 0.5f, onClick = onClick),
		contentAlignment = Alignment.Center,
	) {
		Box(Modifier.size(36.dp).background(Theme.card, CircleShape), contentAlignment = Alignment.Center) {
			Icon(icon, null, tint = Theme.accent, modifier = Modifier.size(20.dp))
		}
	}
}

/** A button revealed by swiping a row (iOS `.swipeActions`). */
internal class SwipeAction(val label: String, val icon: ImageVector, val color: Color, val onClick: () -> Unit)

/**
 * A row that slides aside to show [leading] (swipe right) and [trailing] (swipe left) actions, like
 * iOS's swipe actions: let go past half the buttons and they stay open; swipe far and the first one
 * runs. [open] holds the row that's open, so opening one closes the others. TalkBack offers the
 * actions as custom actions.
 */
@Composable
internal fun SwipeRow(
	id: Any,
	open: MutableState<Any?>,
	leading: List<SwipeAction> = emptyList(),
	trailing: List<SwipeAction> = emptyList(),
	background: Color = Theme.card,
	content: @Composable () -> Unit,
) {
	val density = LocalDensity.current
	val buttonPx = with(density) { 76.dp.toPx() }
	val scope = rememberCoroutineScope()
	val offset = remember { Animatable(0f) }
	var width by remember { mutableIntStateOf(0) }
	val leadOpen = leading.size * buttonPx
	val trailOpen = trailing.size * buttonPx
	val minX = if (trailing.isEmpty()) 0f else -width.toFloat()
	val maxX = if (leading.isEmpty()) 0f else width.toFloat()

	LaunchedEffect(open.value) { if (open.value != id && offset.value != 0f) offset.animateTo(0f) }

	fun close() {
		if (open.value == id) open.value = null
		scope.launch { offset.animateTo(0f) }
	}

	fun run(action: SwipeAction) {
		close()
		action.onClick()
	}

	val drag = rememberDraggableState { delta -> scope.launch { offset.snapTo((offset.value + delta).coerceIn(minX, maxX)) } }
	val x = offset.value
	Box(
		Modifier
			.fillMaxWidth()
			.onSizeChanged { width = it.width }
			.clipToBounds()
			.semantics { customActions = (leading + trailing).map { a -> CustomAccessibilityAction(a.label) { a.onClick(); true } } },
	) {
		if (x > 0f) {
			Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.Start) {
				Row(Modifier.fillMaxHeight().width(with(density) { x.toDp() })) {
					leading.forEach { SwipeButton(it, Modifier.weight(1f)) { run(it) } }
				}
			}
		}
		if (x < 0f) {
			Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.End) {
				Row(Modifier.fillMaxHeight().width(with(density) { (-x).toDp() })) {
					trailing.reversed().forEach { SwipeButton(it, Modifier.weight(1f)) { run(it) } }
				}
			}
		}
		Box(
			Modifier
				.offset { IntOffset(offset.value.roundToInt(), 0) }
				.background(background)
				.draggable(
					state = drag,
					orientation = Orientation.Horizontal,
					onDragStopped = { velocity ->
						val now = offset.value
						val full = width * 0.6f
						when {
							now > 0f && now >= max(full, leadOpen + buttonPx) -> run(leading.first())
							now < 0f && -now >= max(full, trailOpen + buttonPx) -> run(trailing.first())
							now > 0f && (now > leadOpen / 2 || velocity > 1200f) -> {
								open.value = id
								offset.animateTo(leadOpen)
							}
							now < 0f && (-now > trailOpen / 2 || velocity < -1200f) -> {
								open.value = id
								offset.animateTo(-trailOpen)
							}
							else -> close()
						}
					},
				),
		) {
			content()
			// While open, a tap anywhere on the row closes it.
			if (x != 0f) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { close() } })
		}
	}
}

@Composable
private fun SwipeButton(action: SwipeAction, modifier: Modifier, onClick: () -> Unit) {
	Box(
		modifier.fillMaxHeight().background(action.color).clickable(onClick = onClick).clipToBounds(),
		contentAlignment = Alignment.Center,
	) {
		Column(horizontalAlignment = Alignment.CenterHorizontally) {
			Icon(action.icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
			Text(action.label, style = Type.text(12, FontWeight.SemiBold), color = Color.White, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
		}
	}
}

/** A check circle (iOS `checkmark.circle.fill` / `circle`). */
@Composable
internal fun CheckCircle(checked: Boolean) {
	if (checked) {
		Box(Modifier.size(22.dp).background(Theme.accent, CircleShape), contentAlignment = Alignment.Center) {
			Icon(AppIcons.check, null, tint = Theme.onAccent, modifier = Modifier.size(15.dp))
		}
	} else {
		Box(Modifier.size(22.dp).border(1.5.dp, Theme.muted.copy(alpha = 0.6f), CircleShape))
	}
}

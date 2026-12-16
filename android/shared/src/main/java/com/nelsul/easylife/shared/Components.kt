package com.nelsul.easylife.shared

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.StockItem
import com.nelsul.easylife.core.t

// 1:1 with ios/EasyLife/UI/Components.swift, plus the small pieces several features share.

/** The app icon, as the logo inside the app. */
@Composable
fun LogoMark(size: Dp = 30.dp) {
	Image(
		painter = painterResource(R.drawable.logo),
		contentDescription = null,
		modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.225f)),
	)
}

/** "EasyLife", with "Life" in the accent colour. */
@Composable
fun Wordmark(size: TextUnit = 21.sp) {
	val text = Theme.text
	val accent = Theme.accent
	Text(
		buildAnnotatedString {
			withStyle(SpanStyle(color = text)) { append("Easy") }
			withStyle(SpanStyle(color = accent)) { append("Life") }
		},
		style = Type.display(size),
		modifier = Modifier.semantics { contentDescription = "EasyLife" },
	)
}

/** A white (dark: deep green) rounded card. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
	Column(
		modifier
			.fillMaxWidth()
			.background(Theme.card, RoundedCornerShape(24.dp))
			.padding(16.dp),
		content = content,
	)
}

/** A tappable area that dims while pressed (iOS buttons), at least 44 dp tall. No ripple. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, pressedAlpha: Float = 0.8f, onClick: () -> Unit): Modifier {
	val source = remember { MutableInteractionSource() }
	val pressed by source.collectIsPressedAsState()
	return this
		.alpha(if (pressed) pressedAlpha else 1f)
		.clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}

/** The main button: a full-width pill in the accent colour. [busy] shows a spinner in place of the label. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) {
	Box(
		modifier
			.fillMaxWidth()
			.heightIn(min = 50.dp)
			.background(Theme.accent.copy(alpha = if (enabled) 1f else 0.45f), RoundedCornerShape(16.dp))
			.clip(RoundedCornerShape(16.dp))
			.pressable(enabled && !busy, 0.85f, onClick),
		contentAlignment = Alignment.Center,
	) {
		Text(text, style = Type.text(16, FontWeight.SemiBold), color = Theme.onAccent, modifier = Modifier.alpha(if (busy) 0f else 1f))
		if (busy) CircularProgressIndicator(color = Theme.onAccent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
	}
}

/** A soft button on the mint tint, with an optional icon before its label. */
@Composable
fun SoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
	Row(
		modifier
			.fillMaxWidth()
			.heightIn(min = 46.dp)
			.background(Theme.mint, RoundedCornerShape(14.dp))
			.clip(RoundedCornerShape(14.dp))
			.alpha(if (enabled) 1f else 0.5f)
			.pressable(enabled, 0.8f, onClick)
			.padding(horizontal = 12.dp),
		horizontalArrangement = Arrangement.Center,
		verticalAlignment = Alignment.CenterVertically,
	) {
		if (icon != null) {
			Icon(icon, contentDescription = null, tint = Theme.mintInk, modifier = Modifier.size(20.dp))
			Spacer(Modifier.width(8.dp))
		}
		Text(text, style = Type.text(15, FontWeight.SemiBold), color = Theme.mintInk)
	}
}

/** A plain text button (iOS toolbar and inline buttons): accent text, at least 44 dp tall. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Theme.accent, bold: Boolean = false) {
	Box(
		modifier
			.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
			.alpha(if (enabled) 1f else 0.4f)
			.pressable(enabled, 0.6f, onClick)
			.padding(horizontal = 8.dp),
		contentAlignment = Alignment.Center,
	) {
		Text(text, style = Type.text(16, if (bold) FontWeight.SemiBold else FontWeight.Medium), color = color)
	}
}

/** A person's profile photo in a circle, or their initial while there's none (or it loads). */
@Composable
fun Avatar(name: String, size: Dp = 44.dp, url: String = "") {
	Box(Modifier.size(size).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
		Box(Modifier.size(size).background(Theme.sky, CircleShape), contentAlignment = Alignment.Center) {
			Text(name.take(1).uppercase(), style = Type.display((size.value * 0.4f).sp), color = Theme.skyInk)
		}
		if (url.isNotEmpty()) {
			AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape))
		}
	}
}

/**
 * The state of a text field bound to [value] whose cursor starts at the end of the text, as on iOS
 * when a field gets focus (a plain String field puts it at the start, so typing into a filled field
 * that opens focused, like an amount, would go before the old text). A change of [value] from outside
 * moves it to the end again.
 */
@Composable
fun rememberFieldValue(value: String): MutableState<TextFieldValue> {
	val state = remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
	if (state.value.text != value) state.value = TextFieldValue(value, TextRange(value.length))
	return state
}

/** A text field on the soft grey fill (iOS `fieldStyle()`), with a muted placeholder. */
@Composable
fun AppTextField(
	value: String,
	onValueChange: (String) -> Unit,
	placeholder: String,
	modifier: Modifier = Modifier,
	keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
	keyboardActions: KeyboardActions = KeyboardActions.Default,
	singleLine: Boolean = true,
	enabled: Boolean = true,
	visualTransformation: VisualTransformation = VisualTransformation.None,
	autofocus: Boolean = false,
) {
	val color = Theme.text
	val muted = Theme.muted
	var field by rememberFieldValue(value)
	val focus = remember { FocusRequester() }
	// iOS focuses an alert's text field when it shows.
	if (autofocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
	BasicTextField(
		value = field,
		onValueChange = {
			field = it
			if (it.text != value) onValueChange(it.text)
		},
		modifier = modifier.fillMaxWidth().focusRequester(focus),
		enabled = enabled,
		singleLine = singleLine,
		textStyle = Type.text(17).copy(color = color),
		cursorBrush = SolidColor(Theme.accent),
		keyboardOptions = keyboardOptions,
		keyboardActions = keyboardActions,
		visualTransformation = visualTransformation,
		decorationBox = { inner ->
			Box(
				Modifier
					.fillMaxWidth()
					.heightIn(min = 50.dp)
					.background(Theme.field, RoundedCornerShape(14.dp))
					.padding(horizontal = 14.dp, vertical = 12.dp),
				contentAlignment = Alignment.CenterStart,
			) {
				if (value.isEmpty()) Text(placeholder, style = Type.text(17), color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
				inner()
			}
		},
	)
}

/** An error to show under a form, in the warning colour. */
@Composable
fun ErrorText(text: String, modifier: Modifier = Modifier) {
	Text(text, style = Type.text(14, FontWeight.Medium), color = Theme.warn, modifier = modifier)
}

/** A small capsule label ("Owner", "Expiring"). */
@Composable
fun Pill(text: String, color: Color, background: Color, modifier: Modifier = Modifier) {
	Text(
		text,
		style = Type.text(12, FontWeight.SemiBold),
		color = color,
		modifier = modifier.background(background, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
	)
}

/** A tab's big title (iOS large navigation titles: Nunito 34, heavy). */
@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier) {
	Text(text, style = Type.display(34), color = Theme.text, modifier = modifier)
}

/** A button in a [TopBar]: a label, maybe bold (the confirming one), maybe off. */
data class BarButton(val label: String, val enabled: Boolean = true, val bold: Boolean = false, val onClick: () -> Unit)

/**
 * The bar on top of a presented screen (iOS's inline navigation bar with its cancel and confirm
 * buttons): the title in the middle in Nunito 17 bold, a button on each side.
 */
@Composable
fun TopBar(title: String, leading: BarButton? = null, trailing: BarButton? = null, modifier: Modifier = Modifier) {
	Box(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
		Text(title, style = Type.display(17, FontWeight.Bold), color = Theme.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 88.dp))
		if (leading != null) {
			TextAction(leading.label, leading.onClick, Modifier.align(Alignment.CenterStart), leading.enabled, bold = leading.bold)
		}
		if (trailing != null) {
			TextAction(trailing.label, trailing.onClick, Modifier.align(Alignment.CenterEnd), trailing.enabled, bold = trailing.bold)
		}
	}
}

/** The "Close" (or "Cancel") button that goes back, for a [TopBar]. */
@Composable
fun closeButton(label: String = t("Close")): BarButton {
	val nav = LocalNavigator.current
	return BarButton(label) { nav.back() }
}

/**
 * A presented screen's frame (iOS's sheet with a NavigationStack): the [TopBar] under the status
 * bar, then [content] filling the rest on the app's background, inside the safe area (clear of the
 * status bar, the navigation bar and the keyboard). [leading] defaults to "Close", which goes back.
 */
@Composable
fun SheetScaffold(
	title: String,
	leading: BarButton? = closeButton(),
	trailing: BarButton? = null,
	content: @Composable ColumnScope.() -> Unit,
) {
	Column(Modifier.fillMaxSize().background(Theme.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
		TopBar(title, leading, trailing)
		Column(Modifier.fillMaxSize(), content = content)
	}
}

/** Room under a tab's scrolling content for the floating tab bar (and the navigation bar below it). */
@Composable
fun tabBarClearance(): Dp = 84.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** A spacer as tall as [tabBarClearance], for the end of a tab's scrolling column (iOS `tabBarClearance()`). */
@Composable
fun TabBarClearance() {
	Spacer(Modifier.height(tabBarClearance()))
}

/** The stock and the list need a house first. */
@Composable
fun NoHouse() {
	Column(
		Modifier.fillMaxSize().background(Theme.bg).padding(24.dp),
		verticalArrangement = Arrangement.Center,
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Text(t("Create a house first"), style = Type.display(24), color = Theme.text)
		Spacer(Modifier.height(10.dp))
		Text(t("The stock and the list belong to a house."), style = Type.text(16), color = Theme.muted)
	}
}

/** A screen that isn't built yet. */
@Composable
fun ComingSoon(title: String) {
	Column(
		Modifier.fillMaxSize().background(Theme.bg).padding(24.dp),
		verticalArrangement = Arrangement.Center,
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Text(title, style = Type.display(28), color = Theme.text)
		Spacer(Modifier.height(10.dp))
		Text(t("Coming soon."), style = Type.text(16), color = Theme.muted)
	}
}

/** A card for an empty screen, with the action that fills it (iOS `EmptyState`). */
@Composable
fun EmptyState(title: String, text: String, action: () -> Unit, actionLabel: String = t("Add item")) {
	Card {
		Text(title, style = Type.display(22), color = Theme.text)
		Text(text, style = Type.text(15), color = Theme.muted, modifier = Modifier.padding(top = 6.dp))
		SoftButton(actionLabel, action, Modifier.padding(top = 14.dp))
	}
}

/** A person's initial (or photo), name and @ (iOS `PersonRow`). */
@Composable
fun PersonRow(name: String, handle: String, avatarUrl: String = "", modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
	Row(modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
		Avatar(name.ifEmpty { handle }, 36.dp, avatarUrl)
		Spacer(Modifier.width(12.dp))
		Column(Modifier.weight(1f)) {
			Text(name.ifEmpty { handle }, style = Type.text(15, FontWeight.Medium), color = Theme.text)
			Text("@$handle", style = Type.text(13), color = Theme.muted)
		}
		trailing()
	}
}

/** One stock item: its icon, name, amount, and why it stands out (iOS `StockRow`). */
@Composable
fun StockRow(item: StockItem, houseId: String, onList: Boolean = false, modifier: Modifier = Modifier) {
	val parts = buildList {
		Formats.amount(item.fields.quantity, item.fields.unit)?.let { add(it) }
		item.expiryDate?.let { add(t("until %@", Formats.dayMonth(it))) }
		if (onList) add(t("on the list"))
	}
	val badge: Triple<String, Color, Color>? = when {
		item.expired -> Triple(t("Expired"), Theme.warn, Theme.warnTint)
		item.expiring -> Triple(t("Expiring"), Theme.warn, Theme.warnTint)
		item.low -> Triple(t("Running low"), Theme.mintInk, Theme.mint)
		else -> null
	}
	Row(modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
		ItemIconView(item.fields.itemIcon, item.fields.category, houseId, 40.dp)
		Spacer(Modifier.width(12.dp))
		Column(Modifier.weight(1f)) {
			Text(item.fields.name, style = Type.text(16, FontWeight.Medium), color = Theme.text)
			if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = Type.text(13), color = Theme.muted)
		}
		if (badge != null) {
			Spacer(Modifier.width(8.dp))
			Pill(badge.first, badge.second, badge.third)
		}
	}
}

/**
 * A question before something that can't be undone (iOS `confirmationDialog`/`alert`): [confirm] in
 * iOS's destructive red when [destructive].
 */
@Composable
fun ConfirmDialog(
	title: String,
	confirm: String,
	onConfirm: () -> Unit,
	onDismiss: () -> Unit,
	message: String? = null,
	destructive: Boolean = true,
	cancel: String = t("Cancel"),
) {
	AlertDialog(
		onDismissRequest = onDismiss,
		containerColor = Theme.card,
		title = { Text(title, style = Type.display(19), color = Theme.text) },
		text = message?.let { { Text(it, style = Type.text(15), color = Theme.muted) } },
		confirmButton = {
			TextButton(onClick = { onDismiss(); onConfirm() }) {
				Text(confirm, style = Type.text(16, FontWeight.SemiBold), color = if (destructive) Theme.destructive else Theme.accent)
			}
		},
		dismissButton = { TextButton(onClick = onDismiss) { Text(cancel, style = Type.text(16, FontWeight.Medium), color = Theme.accent) } },
	)
}

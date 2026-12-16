package com.nelsul.easylife.feature.stock

import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.AppLanguage
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.ItemCategory
import com.nelsul.easylife.core.ItemFields
import com.nelsul.easylife.core.ItemIcon
import com.nelsul.easylife.core.ItemUnit
import com.nelsul.easylife.core.ListItem
import com.nelsul.easylife.core.StockItem
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppTextField
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.Card
import com.nelsul.easylife.shared.FoodIcon
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.ItemIconView
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PhotoJpeg
import com.nelsul.easylife.shared.Photos
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.SoftButton
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import com.nelsul.easylife.shared.rememberPhotoPicker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.coroutines.cancellation.CancellationException

private enum class EditorKind { Stock, List }

/**
 * Adding or changing a stock item (null: a new one): the item's fields, plus place, expiry and
 * minimum. Shown as `Route.StockItemEditor`. iOS `ItemEditor(store:stock:)`.
 */
@Composable
fun ItemEditor(store: HouseStore, stock: StockItem?) {
	Editor(store, EditorKind.Stock, stock, null)
}

/** Adding or changing a shopping list item (null: a new one). Shown as `Route.ListItemEditor`. iOS `ItemEditor(store:list:)`. */
@Composable
fun ItemEditor(store: HouseStore, list: ListItem?) {
	Editor(store, EditorKind.List, null, list)
}

/** The item editor: the same fields for both kinds, plus place, expiry and minimum for the stock. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Editor(store: HouseStore, kind: EditorKind, stock: StockItem?, list: ListItem?) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	val isNew = (if (kind == EditorKind.Stock) stock?.id else list?.id).isNullOrEmpty()

	var stockItem by remember {
		mutableStateOf(if (kind == EditorKind.Stock) stock ?: StockItem(locationId = store.locations.firstOrNull()?.id) else null)
	}
	var listItem by remember { mutableStateOf(if (kind == EditorKind.List) list ?: ListItem() else null) }
	var fields by remember { mutableStateOf(stockItem?.fields ?: listItem?.fields ?: ItemFields()) }
	var hasExpiry by remember { mutableStateOf(stockItem?.expiryDate != null) }
	var expiry by remember { mutableStateOf(stockItem?.expiryDate ?: LocalDate.now().plusDays(7)) }
	var quantityText by remember { mutableStateOf(fields.quantity?.let(::formatNumber) ?: "") }
	var minText by remember { mutableStateOf(stockItem?.minQuantity?.let(::formatNumber) ?: "") }
	var iconChosenByHand by remember { mutableStateOf(!isNew) }
	var busy by remember { mutableStateOf(false) }
	var pickingDate by remember { mutableStateOf(false) }
	val nameFocus = remember { FocusRequester() }
	val cleanName = fields.name.trim()

	val title = when {
		kind == EditorKind.Stock && isNew -> t("New item")
		kind == EditorKind.List && isNew -> t("Add to the list")
		else -> t("Edit item")
	}

	// The screen is still sliding in at first, when focus doesn't take.
	LaunchedEffect(Unit) {
		if (!isNew) return@LaunchedEffect
		delay(450)
		runCatching { nameFocus.requestFocus() }
	}

	// Fills in the icon and category from the name, until the person picks an icon themself.
	fun suggestIcon(name: String) {
		if (iconChosenByHand) return
		FoodIcon.suggestion(name)?.let { fields = fields.withIcon(ItemIcon.Symbol(it.name)).copy(category = it.category) }
	}

	fun save() {
		val f = fields.copy(name = cleanName, quantity = parseNumber(quantityText))
		busy = true
		scope.launch {
			val s = stockItem
			val l = listItem
			val ok = when {
				s != null -> store.save(s.copy(fields = f, minQuantity = parseNumber(minText)).withExpiry(if (hasExpiry) expiry else null))
				l != null -> store.save(l.copy(fields = f))
				else -> false
			}
			busy = false
			if (ok) nav.back()
		}
	}

	val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
	SheetScaffold(
		title,
		leading = BarButton(t("Cancel")) { nav.back() },
		trailing = BarButton(if (isNew) t("Add") else t("Save"), enabled = !busy && cleanName.isNotEmpty(), bold = true) { save() },
	) {
		Column(
			Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
			verticalArrangement = Arrangement.spacedBy(24.dp),
		) {
			FormSection {
				FormRow(Modifier.padding(vertical = 4.dp)) {
					Box(
						Modifier
							.semantics { contentDescription = t("Choose icon") }
							.pressable {
								nav.open(Route.IconPicker(fields.itemIcon, fields.category) { icon, category ->
									fields = fields.withIcon(icon).copy(category = category)
									iconChosenByHand = true
								})
							},
					) {
						ItemIconView(fields.itemIcon, fields.category, store.houseId, 56.dp)
					}
					Spacer(Modifier.width(14.dp))
					FormField(
						fields.name,
						{
							fields = fields.copy(name = it)
							suggestIcon(it)
						},
						t("Name"),
						Modifier.weight(1f).focusRequester(nameFocus),
						style = Type.text(18, FontWeight.Medium),
						keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
					)
				}
				FormDivider()
				PickerRow(t("Category"), ItemCategory.entries.map { it to it.title }, fields.category) { fields = fields.copy(category = it) }
			}
			FormSection(header = t("Amount"), footer = t("Optional.")) {
				FormRow {
					FormField(quantityText, { quantityText = it }, t("Quantity"), Modifier.weight(1f), keyboardOptions = decimal)
					PickerButton(unitOptions(t("No unit")), fields.unit, { fields = fields.copy(unit = it) })
				}
			}
			val item = stockItem
			if (kind == EditorKind.Stock && item != null) {
				FormSection(header = t("Place")) {
					PickerRow(
						t("Place"),
						listOf<Pair<String?, String>>(null to t("Nowhere in particular")) + store.locations.map { it.id to it.title },
						item.locationId,
					) { stockItem = stockItem?.copy(locationId = it) }
				}
				FormSection {
					ToggleRow(t("Expiry date"), hasExpiry) { hasExpiry = it }
					AnimatedVisibility(hasExpiry) {
						Column {
							FormDivider()
							FormRow {
								Text(t("Expires on"), style = Type.text(16), color = Theme.text, modifier = Modifier.weight(1f))
								Text(
									Formats.abbreviatedDate(expiry),
									style = Type.text(16),
									color = Theme.text,
									modifier = Modifier
										.clip(RoundedCornerShape(8.dp))
										.background(Theme.field)
										.pressable(pressedAlpha = 0.6f) { pickingDate = true }
										.padding(horizontal = 12.dp, vertical = 7.dp),
								)
							}
						}
					}
				}
				FormSection(footer = t("Below the minimum, or marked by hand, the item shows as running low.")) {
					FormRow { FormField(minText, { minText = it }, t("Minimum quantity"), Modifier.weight(1f), keyboardOptions = decimal) }
					FormDivider()
					ToggleRow(t("Running low"), item.markedLow) { stockItem = stockItem?.copy(markedLow = it) }
				}
			}
			store.error?.let { error ->
				FormSection { FormRow { Text(error, style = Type.text(16), color = Theme.warn) } }
			}
		}
	}

	if (pickingDate) {
		val state = rememberDatePickerState(initialSelectedDateMillis = expiry.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
		DatePickerDialog(
			onDismissRequest = { pickingDate = false },
			confirmButton = {
				TextButton(onClick = {
					state.selectedDateMillis?.let { expiry = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
					pickingDate = false
				}) { Text(t("Done"), style = Type.text(16, FontWeight.SemiBold), color = Theme.accent) }
			},
			dismissButton = {
				TextButton(onClick = { pickingDate = false }) { Text(t("Cancel"), style = Type.text(16, FontWeight.Medium), color = Theme.accent) }
			},
			colors = DatePickerDefaults.colors(containerColor = Theme.card),
		) {
			// The calendar in the app's language, which can differ from the phone's.
			val base = LocalConfiguration.current
			val locale = AppLanguage.locale
			val configuration = remember(base, locale) { Configuration(base).apply { setLocale(locale) } }
			CompositionLocalProvider(LocalConfiguration provides configuration) {
				DatePicker(state, title = null, showModeToggle = false, colors = DatePickerDefaults.colors(containerColor = Theme.card))
			}
		}
	}
}

/** The unit picker's options: none (shown as [none]) and every unit. */
internal fun unitOptions(none: String): List<Pair<ItemUnit?, String>> = listOf<Pair<ItemUnit?, String>>(null to none) + ItemUnit.entries.map { it to it.title }

/**
 * Choosing an item's picture: one of the app's food icons, an emoji, or a photo (iOS `IconPicker`).
 * Shown as `Route.IconPicker`; [onChosen] gets the icon and category, then the picker goes back.
 */
@Composable
fun IconPicker(store: HouseStore, icon: ItemIcon, category: ItemCategory, onChosen: (ItemIcon, ItemCategory) -> Unit) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	val context = LocalContext.current
	var query by remember { mutableStateOf("") }
	var filter by remember { mutableStateOf<ItemCategory?>(null) }
	var emoji by remember { mutableStateOf("") }
	var askingEmoji by remember { mutableStateOf(false) }
	var uploading by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }

	val icons = FoodIcon.all.filter { (filter == null || it.category == filter) && (query.isEmpty() || it.matches(query)) }

	fun pick(newIcon: ItemIcon, newCategory: ItemCategory) {
		onChosen(newIcon, newCategory)
		nav.back()
	}

	// Shrinks the photo to 512 px, sends it, and uses it.
	suspend fun upload(uri: Uri) {
		uploading = true
		error = null
		try {
			val jpeg = PhotoJpeg.square(context, uri, 512, 80)
			if (jpeg == null) {
				error = t("Couldn't read that photo.")
				return
			}
			val newIcon = store.uploadPhoto(jpeg)
			if (newIcon is ItemIcon.Photo) {
				BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.let { Photos.put(context, Photos.itemUrl(newIcon.id, store.houseId), it) }
			}
			pick(newIcon, category)
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		} finally {
			uploading = false
		}
	}

	val pickPhoto = rememberPhotoPicker { uri -> if (uri != null) scope.launch { upload(uri) } }

	SheetScaffold(t("Item icon"), leading = BarButton(t("Cancel")) { nav.back() }) {
		SearchField(query, { query = it }, t("Search: milk, rice, bread…"), Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
		LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
			item(key = "chips") {
				Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					Chip(t("All"), filter == null) { filter = null }
					ItemCategory.entries.forEach { c -> Chip(c.title, filter == c) { filter = c } }
				}
			}
			items(icons.chunked(5)) { row ->
				Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					row.forEach { i ->
						val chosen = icon == ItemIcon.Symbol(i.name)
						val accent = Theme.accent
						Column(
							Modifier.weight(1f).pressable { pick(ItemIcon.Symbol(i.name), i.category) },
							horizontalAlignment = Alignment.CenterHorizontally,
						) {
							ItemIconView(
								ItemIcon.Symbol(i.name),
								i.category,
								store.houseId,
								56.dp,
								Modifier.drawBehind {
									if (chosen) {
										val out = 3.dp.toPx()
										drawRoundRect(
											accent,
											topLeft = Offset(-out, -out),
											size = Size(size.width + 2 * out, size.height + 2 * out),
											cornerRadius = CornerRadius(17.dp.toPx() + out),
											style = Stroke(3.dp.toPx()),
										)
									}
								},
							)
							Spacer(Modifier.height(6.dp))
							Text(i.title, style = Type.text(11, FontWeight.Medium), color = Theme.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
						}
					}
					repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
				}
			}
			item(key = "own") {
				Card(Modifier.padding(top = 2.dp)) {
					Text(t("Didn't find it? Use an emoji or a photo of your own."), style = Type.text(14), color = Theme.muted)
					Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
						SoftButton(t("Emoji"), { askingEmoji = true }, Modifier.weight(1f), icon = StockIcons.smile)
						Box(
							Modifier
								.weight(1f)
								.heightIn(min = 46.dp)
								.clip(RoundedCornerShape(14.dp))
								.background(Theme.sky)
								.pressable(!uploading) { pickPhoto() },
							contentAlignment = Alignment.Center,
						) {
							Row(Modifier.alpha(if (uploading) 0f else 1f), verticalAlignment = Alignment.CenterVertically) {
								Icon(com.nelsul.easylife.shared.AppIcons.camera, null, tint = Theme.skyInk, modifier = Modifier.size(20.dp))
								Spacer(Modifier.width(8.dp))
								Text(t("Photo"), style = Type.text(15, FontWeight.SemiBold), color = Theme.skyInk)
							}
							if (uploading) CircularProgressIndicator(color = Theme.skyInk, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
						}
					}
					error?.let { Text(it, style = Type.text(14, FontWeight.Medium), color = Theme.warn, modifier = Modifier.padding(top = 6.dp)) }
				}
			}
		}
	}

	if (askingEmoji) {
		AlertDialog(
			onDismissRequest = { askingEmoji = false },
			containerColor = Theme.card,
			title = { Text(t("Emoji"), style = Type.display(19), color = Theme.text) },
			text = {
				Column {
					Text(t("Type one emoji."), style = Type.text(15), color = Theme.muted)
					Spacer(Modifier.height(12.dp))
					AppTextField(emoji, { emoji = it }, "🍎")
				}
			},
			confirmButton = {
				TextButton(onClick = {
					askingEmoji = false
					firstCharacter(emoji.trim())?.let { pick(ItemIcon.Emoji(it), category) }
				}) { Text(t("Use"), style = Type.text(16, FontWeight.SemiBold), color = Theme.accent) }
			},
			dismissButton = {
				TextButton(onClick = { askingEmoji = false }) { Text(t("Cancel"), style = Type.text(16, FontWeight.Medium), color = Theme.accent) }
			},
		)
	}
}

/** The first character as people see it (one emoji, flags and skin tones included), like Swift's `first`. */
private fun firstCharacter(text: String): String? {
	if (text.isEmpty()) return null
	val it = android.icu.text.BreakIterator.getCharacterInstance()
	it.setText(text)
	val end = it.next()
	return if (end <= 0) null else text.substring(0, end)
}

/** A category filter (iOS `chip`): the chosen one dark with light text. */
@Composable
private fun Chip(title: String, selected: Boolean, onClick: () -> Unit) {
	Box(
		Modifier
			.heightIn(min = 40.dp)
			.clip(CircleShape)
			.background(if (selected) Theme.text else Theme.card)
			.pressable(pressedAlpha = 0.7f, onClick = onClick)
			.padding(horizontal = 14.dp),
		contentAlignment = Alignment.Center,
	) {
		Text(title, style = Type.text(14, if (selected) FontWeight.SemiBold else FontWeight.Medium), color = if (selected) Theme.onAccent else Theme.text)
	}
}

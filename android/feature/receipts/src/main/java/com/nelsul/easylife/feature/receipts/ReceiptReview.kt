package com.nelsul.easylife.feature.receipts

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.ItemCategory
import com.nelsul.easylife.core.ItemUnit
import com.nelsul.easylife.core.ReceiptDraft
import com.nelsul.easylife.core.ReceiptLine
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.ConfirmDialog
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.ItemIconView
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PrimaryButton
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.TextAction
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.closeButton
import com.nelsul.easylife.shared.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.coroutines.cancellation.CancellationException

/**
 * Reviewing a receipt before it counts: the market, the date and every line (name, amount, price, and
 * whether it goes into the stock). Confirming stores the purchase; the photo is then deleted (iOS
 * `ReceiptReview`). [done] runs when it's settled (confirmed or discarded).
 */
@Composable
fun ReceiptReview(store: HouseStore, draft: ReceiptDraft, done: () -> Unit) {
	ReceiptReviewScreen(store, draft, pushed = false, done = done)
}

/** The review, as a sheet of its own (from home: "Close") or pushed from the reader (a back chevron). */
@Composable
internal fun ReceiptReviewScreen(store: HouseStore, draft: ReceiptDraft, pushed: Boolean, done: () -> Unit) {
	if (pushed) {
		PushScaffold(t("Review the receipt")) { ReviewList(store, draft, done) }
	} else {
		SheetScaffold(t("Review the receipt"), leading = closeButton()) { ReviewList(store, draft, done) }
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewList(store: HouseStore, draft: ReceiptDraft, done: () -> Unit) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	val lines = remember { mutableStateListOf<ReceiptLine>().apply { addAll(draft.lines) } }
	var marketName by remember { mutableStateOf(draft.market.name) }
	var date by remember { mutableStateOf(LocalDateTime.ofInstant(draft.purchasedAt ?: Instant.now(), ZoneId.systemDefault())) }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	var discarding by remember { mutableStateOf(false) }
	val total = draft.total ?: lines.sumOf { it.totalPrice }

	fun confirm() {
		busy = true
		error = null
		scope.launch {
			try {
				Api.confirmReceipt(draft.id, store.houseId, marketName, date.atZone(ZoneId.systemDefault()).toInstant(), lines.toList())
				store.receiptsChanged()
				done()
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			}
			busy = false
		}
	}

	fun discard() {
		scope.launch {
			try {
				Api.discardReceipt(draft.id, store.houseId)
			} catch (e: Exception) {
				if (e is CancellationException) throw e
			}
			store.receiptsChanged()
			done()
		}
	}

	fun edit(line: ReceiptLine) {
		nav.present {
			ReceiptLineEditor(store, line) { edited ->
				val i = lines.indexOfFirst { it.id == edited.id }
				if (i >= 0) lines[i] = edited
			}
		}
	}

	LazyColumn(
		Modifier.fillMaxSize(),
		contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
	) {
		item(key = "head") {
			ListSection(footer = if (draft.source == "nfce") t("Read from SEFAZ.") else t("Read from the photo. Check the names, amounts and prices.")) {
				FormRow {
					PlainField(marketName, { marketName = it }, t("Market"), Modifier.weight(1f), style = Type.text(17, FontWeight.SemiBold))
				}
				RowDivider()
				DateTimeRow(t("Date"), date) { date = it }
				RowDivider()
				FormRow {
					Text(t("Total"), style = Type.text(17), color = Theme.text, modifier = Modifier.weight(1f))
					Text(Formats.money(total), style = Type.text(17, FontWeight.SemiBold), color = Theme.text)
				}
				if (draft.hasPhoto) {
					RowDivider()
					FormRow(Modifier.pressable(pressedAlpha = 0.6f) { nav.present { DraftPhoto(store, draft.id) } }) {
						Icon(receiptPhoto, null, tint = Theme.accent, modifier = Modifier.size(22.dp))
						Spacer(Modifier.width(12.dp))
						Text(t("See the photo"), style = Type.text(17), color = Theme.accent)
					}
				}
			}
		}
		item(key = "items-header") {
			Box(Modifier.padding(top = 24.dp)) { SectionHeader(t("%lld items", lines.size)) }
		}
		itemsIndexed(lines, key = { _, line -> line.id }) { i, line ->
			SwipeToDelete(onDelete = { lines.removeAll { it.id == line.id } }, first = i == 0, last = i == lines.lastIndex) {
				Row(
					Modifier.fillMaxWidth().background(Theme.card).padding(start = 6.dp, end = 16.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					val label = if (line.toStock) t("Goes into the stock") else t("Stays out of the stock")
					Box(
						Modifier
							.size(44.dp)
							.pressable(pressedAlpha = 0.6f) { lines[i] = line.copy(toStock = !line.toStock) }
							.semantics { contentDescription = label },
						contentAlignment = Alignment.Center,
					) {
						Tick(line.toStock)
					}
					Spacer(Modifier.width(10.dp))
					LineRow(line, store.houseId, Modifier.weight(1f).pressable(pressedAlpha = 0.6f) { edit(line) })
				}
				if (i != lines.lastIndex) RowDivider(60.dp)
			}
		}
		item(key = "items-footer") {
			SectionFooter(t("Ticked items go into the stock and leave the shopping list. All of them count for prices."))
		}
		error?.let { msg ->
			item(key = "error") {
				Box(Modifier.padding(top = 24.dp)) {
					ListSection { FormRow { Text(msg, style = Type.text(17), color = Theme.warn) } }
				}
			}
		}
		item(key = "actions") {
			Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
				PrimaryButton(t("Confirm"), { confirm() }, enabled = !busy && lines.isNotEmpty(), busy = busy)
				TextAction(t("Discard receipt"), { discarding = true }, Modifier.fillMaxWidth(), color = Theme.warn)
			}
		}
	}

	if (discarding) {
		ConfirmDialog(
			title = t("Discard this receipt? Nothing from it is kept."),
			confirm = t("Discard"),
			onConfirm = { discard() },
			onDismiss = { discarding = false },
		)
	}
}

/** A line of the list that swipes away to the left (iOS `.onDelete`). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDelete(onDelete: () -> Unit, first: Boolean, last: Boolean, content: @Composable () -> Unit) {
	val state = rememberSwipeToDismissBoxState()
	SwipeToDismissBox(
		state = state,
		modifier = Modifier.clip(rowShape(first, last)),
		enableDismissFromStartToEnd = false,
		onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onDelete() },
		backgroundContent = {
			Box(Modifier.fillMaxSize().background(Theme.warn).padding(end = 24.dp), contentAlignment = Alignment.CenterEnd) {
				Icon(AppIcons.trash, t("Delete"), tint = Theme.onAccent, modifier = Modifier.size(22.dp))
			}
		},
	) {
		Column(Modifier.background(Theme.card)) { content() }
	}
}

/** iOS `checkmark.circle.fill` (ticked) or `circle` (not), 22 dp. */
@Composable
private fun Tick(on: Boolean) {
	val accent = Theme.accent
	val onAccent = Theme.onAccent
	val muted = Theme.muted.copy(alpha = 0.6f)
	Canvas(Modifier.size(24.dp)) {
		val r = size.minDimension / 2
		if (on) {
			drawCircle(accent, r)
			val w = size.width
			val path = androidx.compose.ui.graphics.Path().apply {
				moveTo(w * 0.29f, w * 0.52f)
				lineTo(w * 0.44f, w * 0.67f)
				lineTo(w * 0.72f, w * 0.36f)
			}
			drawPath(path, onAccent, style = Stroke(width = w * 0.1f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
		} else {
			drawCircle(muted, r - 1.dp.toPx(), center = Offset(size.width / 2, size.height / 2), style = Stroke(1.6.dp.toPx()))
		}
	}
}

/** One receipt line: icon, name (and how it was printed), amount and price. */
@Composable
private fun LineRow(line: ReceiptLine, houseId: String, modifier: Modifier = Modifier) {
	Row(modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
		ItemIconView(line.fields.itemIcon, line.fields.category, houseId, 40.dp)
		Spacer(Modifier.width(12.dp))
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(line.fields.name, style = Type.text(16, FontWeight.Medium), color = Theme.text)
			val detail = listOfNotNull(line.rawName, Formats.amount(line.fields.quantity, line.fields.unit)).filter { it.isNotEmpty() }.joinToString(" · ")
			Text(detail, style = Type.text(12), color = Theme.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
		}
		Spacer(Modifier.width(8.dp))
		Text(Formats.money(line.totalPrice), style = Type.text(15, FontWeight.Medium), color = Theme.text)
	}
}

/**
 * A date and time row (iOS `DatePicker` with `.date` and `.hourAndMinute`): the day and the time as two
 * buttons, each opening its picker.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimeRow(label: String, value: LocalDateTime, onChange: (LocalDateTime) -> Unit) {
	val context = LocalContext.current
	var pickingDay by remember { mutableStateOf(false) }
	var pickingTime by remember { mutableStateOf(false) }
	FormRow {
		Text(label, style = Type.text(17), color = Theme.text, modifier = Modifier.weight(1f))
		Chip(Formats.abbreviatedDate(value)) { pickingDay = true }
		Spacer(Modifier.width(6.dp))
		Chip(Formats.date(value, "jmm")) { pickingTime = true }
	}
	if (pickingDay) {
		val state = rememberDatePickerState(initialSelectedDateMillis = value.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
		val colors = DatePickerDefaults.colors(containerColor = Theme.card)
		DatePickerDialog(
			onDismissRequest = { pickingDay = false },
			confirmButton = {
				TextButton(onClick = {
					state.selectedDateMillis?.let { ms ->
						val day = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
						onChange(value.with(day))
					}
					pickingDay = false
				}) { Text(t("Done"), style = Type.text(16, FontWeight.SemiBold), color = Theme.accent) }
			},
			dismissButton = {
				TextButton(onClick = { pickingDay = false }) { Text(t("Cancel"), style = Type.text(16, FontWeight.Medium), color = Theme.accent) }
			},
			colors = colors,
		) {
			DatePicker(state, colors = colors)
		}
	}
	if (pickingTime) {
		val state = rememberTimePickerState(value.hour, value.minute, android.text.format.DateFormat.is24HourFormat(context))
		AlertDialog(
			onDismissRequest = { pickingTime = false },
			containerColor = Theme.card,
			confirmButton = {
				TextButton(onClick = {
					onChange(value.withHour(state.hour).withMinute(state.minute))
					pickingTime = false
				}) { Text(t("Done"), style = Type.text(16, FontWeight.SemiBold), color = Theme.accent) }
			},
			dismissButton = {
				TextButton(onClick = { pickingTime = false }) { Text(t("Cancel"), style = Type.text(16, FontWeight.Medium), color = Theme.accent) }
			},
			text = { TimePicker(state, colors = TimePickerDefaults.colors(containerColor = Theme.card)) },
		)
	}
}

/** A value on a soft grey capsule that opens a picker (iOS's compact date picker). */
@Composable
private fun Chip(text: String, onClick: () -> Unit) {
	Box(Modifier.heightIn(min = 44.dp).pressable(pressedAlpha = 0.6f, onClick = onClick), contentAlignment = Alignment.Center) {
		Text(
			text,
			style = Type.text(17),
			color = Theme.text,
			modifier = Modifier.background(Theme.field, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
		)
	}
}

/** Fixing one line read from a receipt. */
@Composable
private fun ReceiptLineEditor(store: HouseStore, line: ReceiptLine, save: (ReceiptLine) -> Unit) {
	val nav = LocalNavigator.current
	var fields by remember { mutableStateOf(line.fields) }
	var toStock by remember { mutableStateOf(line.toStock) }
	var quantity by remember { mutableStateOf(line.fields.quantity?.let(::formatNumber) ?: "") }
	var unitPrice by remember { mutableStateOf(line.unitPrice?.let(::formatNumber) ?: "") }
	var totalPrice by remember { mutableStateOf(formatNumber(line.totalPrice)) }
	val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)

	SheetScaffold(
		t("Edit item"),
		leading = closeButton(t("Cancel")),
		trailing = BarButton(t("Save"), enabled = fields.name.isNotBlank(), bold = true) {
			save(
				line.copy(
					fields = fields.copy(quantity = parseNumber(quantity)),
					unitPrice = parseNumber(unitPrice),
					totalPrice = parseNumber(totalPrice) ?: 0.0,
					toStock = toStock,
				),
			)
			nav.back()
		},
	) {
		Column(
			Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
			verticalArrangement = Arrangement.spacedBy(24.dp),
		) {
			ListSection(footer = line.rawName.takeIf { it.isNotEmpty() }?.let { t("On the receipt: %@", it) }) {
				FormRow(minHeight = 68.dp) {
					Box(
						Modifier.pressable(pressedAlpha = 0.6f) {
							nav.open(Route.IconPicker(fields.itemIcon, fields.category) { icon, category -> fields = fields.withIcon(icon).copy(category = category) })
						},
					) {
						ItemIconView(fields.itemIcon, fields.category, store.houseId, 52.dp)
					}
					Spacer(Modifier.width(14.dp))
					PlainField(fields.name, { fields = fields.copy(name = it) }, t("Name"), Modifier.weight(1f), style = Type.text(17, FontWeight.Medium))
				}
				RowDivider()
				MenuPicker(t("Category"), fields.category, ItemCategory.entries, { it.title }, { fields = fields.copy(category = it) })
			}
			ListSection(header = t("Amount")) {
				Row(verticalAlignment = Alignment.CenterVertically) {
					PlainField(quantity, { quantity = it }, t("Quantity"), Modifier.weight(1f).padding(start = 16.dp), keyboardOptions = decimal)
					MenuPicker(null, fields.unit, listOf<ItemUnit?>(null) + ItemUnit.entries, { it?.title ?: t("No unit") }, { fields = fields.copy(unit = it) }, Modifier.width(150.dp))
				}
			}
			ListSection(header = t("Price")) {
				FormRow {
					Text(t("Unit price"), style = Type.text(17), color = Theme.text)
					Spacer(Modifier.width(12.dp))
					PlainField(unitPrice, { unitPrice = it }, t("0,00"), Modifier.weight(1f), keyboardOptions = decimal, textAlign = TextAlign.End)
				}
				RowDivider()
				FormRow {
					Text(t("Total"), style = Type.text(17), color = Theme.text)
					Spacer(Modifier.width(12.dp))
					PlainField(totalPrice, { totalPrice = it }, t("0,00"), Modifier.weight(1f), keyboardOptions = decimal, textAlign = TextAlign.End)
				}
			}
			ListSection {
				FormRow {
					Text(t("Goes into the stock"), style = Type.text(17), color = Theme.text, modifier = Modifier.weight(1f))
					Switch(
						checked = toStock,
						onCheckedChange = { toStock = it },
						colors = SwitchDefaults.colors(
							checkedTrackColor = Theme.accent,
							checkedThumbColor = Theme.onAccent,
							checkedBorderColor = Color.Transparent,
							uncheckedTrackColor = Theme.field,
							uncheckedThumbColor = Theme.card,
							uncheckedBorderColor = Color.Transparent,
						),
					)
				}
			}
		}
	}
}

/**
 * A draft's photo, while it waits for review. Loaded into memory only, as iOS does: a receipt carries
 * personal data, so it isn't kept in the photo cache on disk.
 */
@Composable
private fun DraftPhoto(store: HouseStore, draftId: String) {
	val nav = LocalNavigator.current
	var image by remember { mutableStateOf<Bitmap?>(null) }
	LaunchedEffect(draftId) {
		try {
			val bytes = Api.receiptPhoto(draftId, store.houseId)
			image = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
		} catch (e: Exception) {
			if (e is CancellationException) throw e
		}
	}
	SheetScaffold("", leading = null, trailing = BarButton(t("Done"), bold = true) { nav.back() }) {
		Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
			val bitmap = image
			if (bitmap != null) {
				Image(bitmap.asImageBitmap(), null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().padding(16.dp))
			} else {
				Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
					CircularProgressIndicator(color = Theme.muted, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
				}
			}
		}
	}
}

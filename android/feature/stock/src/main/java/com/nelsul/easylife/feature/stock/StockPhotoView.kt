package com.nelsul.easylife.feature.stock

import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.ItemUnit
import com.nelsul.easylife.core.Location
import com.nelsul.easylife.core.StockItem
import com.nelsul.easylife.core.StockSuggestion
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.ItemIconView
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PhotoJpeg
import com.nelsul.easylife.shared.PrimaryButton
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import com.nelsul.easylife.shared.rememberPhotoPicker
import com.nelsul.easylife.shared.rememberTakePhoto
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Adding to the stock from a photo of the fridge, the pantry or the shopping: the AI lists what it
 * sees, and the person picks what to add (items the house already has start unticked). iOS `StockPhotoView`.
 */
@Composable
fun StockPhotoView(store: HouseStore) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	val context = LocalContext.current
	var reading by remember { mutableStateOf(false) }
	var suggestions by remember { mutableStateOf<List<StockSuggestion>>(emptyList()) }
	var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }

	fun update(id: String, change: (StockSuggestion) -> StockSuggestion) {
		suggestions = suggestions.map { if (it.id == id) change(it) else it }
	}

	fun toggle(id: String) {
		picked = if (id in picked) picked - id else picked + id
	}

	fun read(uri: Uri) {
		reading = true
		error = null
		scope.launch {
			try {
				val jpeg = PhotoJpeg.receipt(context, uri)
				if (jpeg != null) {
					suggestions = Api.suggestStock(jpeg, store.houseId)
					picked = suggestions.filter { it.inStockId == null }.map { it.id }.toSet()
				}
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			}
			reading = false
		}
	}

	fun add() {
		val items = suggestions.filter { it.id in picked }.map { StockItem(fields = it.fields, locationId = it.locationId) }
		busy = true
		scope.launch {
			if (store.run("stock") { Api.addStock(items, store.houseId) }) nav.back()
			busy = false
		}
	}

	fun detail(s: StockSuggestion): String = buildList {
		store.locations.firstOrNull { it.id == s.locationId }?.let { add(it.title) }
		if (s.inStockId != null) add(t("already in stock"))
	}.joinToString(" · ")

	fun editAmount(id: String) {
		val s = suggestions.firstOrNull { it.id == id } ?: return
		nav.present {
			AmountEditor(
				name = s.fields.name,
				quantity = s.fields.quantity,
				unit = { suggestions.firstOrNull { it.id == id }?.fields?.unit },
				setUnit = { u -> update(id) { it.copy(fields = it.fields.copy(unit = u)) } },
				setQuantity = { q -> update(id) { it.copy(fields = it.fields.copy(quantity = q)) } },
			)
		}
	}

	val take = rememberTakePhoto { uri -> if (uri != null) read(uri) }
	val pick = rememberPhotoPicker { uri -> if (uri != null) read(uri) }

	SheetScaffold(t("Add from a photo"), leading = BarButton(t("Cancel")) { nav.back() }) {
		LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
			when {
				reading -> item(key = "reading") {
					Column(
						Modifier.fillMaxWidth().heightIn(min = 240.dp),
						verticalArrangement = Arrangement.Center,
						horizontalAlignment = Alignment.CenterHorizontally,
					) {
						CircularProgressIndicator(color = Theme.muted, modifier = Modifier.size(36.dp))
						Spacer(Modifier.height(14.dp))
						Text(t("Looking at the photo…"), style = Type.display(20), color = Theme.text)
					}
				}
				suggestions.isEmpty() -> item(key = "start") {
					Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
						Text(
							t("Take a photo of the fridge, a shelf of the pantry or the shopping on the table, and pick what to add."),
							style = Type.text(15),
							color = Theme.muted,
						)
						IconPrimaryButton(t("Take a photo"), AppIcons.camera) { if (hasCamera) take() else pick() }
						if (hasCamera) {
							Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).pressable(pressedAlpha = 0.6f) { pick() }, contentAlignment = Alignment.Center) {
								Text(t("Choose from the library"), style = Type.text(15, FontWeight.SemiBold), color = Theme.accent)
							}
						}
					}
				}
				else -> {
					itemsIndexed(suggestions, key = { _, s -> s.id }) { i, s ->
						val on = s.id in picked
						Column(Modifier.fillMaxWidth().clip(groupShape(i, suggestions.size)).background(Theme.card)) {
							Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
								Box(
									Modifier
										.size(44.dp)
										.semantics {
											role = Role.Checkbox
											selected = on
											contentDescription = s.fields.name
										}
										.pressable(pressedAlpha = 0.6f) { toggle(s.id) },
									contentAlignment = Alignment.Center,
								) { CheckCircle(on) }
								Spacer(Modifier.width(10.dp))
								ItemIconView(s.fields.itemIcon, s.fields.category, store.houseId, 40.dp)
								Spacer(Modifier.width(10.dp))
								Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
									Text(s.fields.name, style = Type.text(16, FontWeight.Medium), color = Theme.text)
									val d = detail(s)
									if (d.isNotEmpty()) Text(d, style = Type.text(12), color = Theme.muted)
									QuantityStepper(
										s.fields.quantity,
										s.fields.unit,
										onChange = { q -> update(s.id) { it.copy(fields = it.fields.copy(quantity = q)) } },
										edit = { editAmount(s.id) },
									)
								}
								Spacer(Modifier.width(4.dp))
								PlaceMenu(s.locationId, store.locations) { loc -> update(s.id) { it.copy(locationId = loc) } }
							}
							if (i < suggestions.lastIndex) FormDivider(start = 60.dp)
						}
					}
					item(key = "footer") {
						SectionFooter(t("Items the house already has start unticked. Adjust the amounts here; expiry dates go in the stock afterwards."))
					}
					item(key = "add") {
						PrimaryButton(t("Add %lld items", picked.size), { add() }, Modifier.padding(top = 24.dp), enabled = !busy && picked.isNotEmpty(), busy = busy)
					}
				}
			}
			error?.let { e ->
				item(key = "error") { Text(e, style = Type.text(14, FontWeight.Medium), color = Theme.warn, modifier = Modifier.padding(16.dp)) }
			}
		}
	}
}

/** The primary button with an icon before its label (iOS `Label` in `PrimaryButtonStyle`). */
@Composable
private fun IconPrimaryButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
	Row(
		Modifier
			.fillMaxWidth()
			.heightIn(min = 50.dp)
			.clip(RoundedCornerShape(16.dp))
			.background(Theme.accent)
			.pressable(pressedAlpha = 0.85f, onClick = onClick),
		horizontalArrangement = Arrangement.Center,
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(icon, null, tint = Theme.onAccent, modifier = Modifier.size(20.dp))
		Spacer(Modifier.width(8.dp))
		Text(text, style = Type.text(16, FontWeight.SemiBold), color = Theme.onAccent)
	}
}

/** The place of one suggestion: a pin that opens the house's places. */
@Composable
private fun PlaceMenu(selected: String?, locations: List<Location>, onSelect: (String?) -> Unit) {
	var open by remember { mutableStateOf(false) }
	Box {
		Box(
			Modifier
				.size(44.dp)
				.semantics { contentDescription = t("Place") }
				.pressable(pressedAlpha = 0.5f) { open = true },
			contentAlignment = Alignment.Center,
		) {
			Icon(StockIcons.pin, null, tint = Theme.accent, modifier = Modifier.size(22.dp))
		}
		PickerMenu(
			open,
			{ open = false },
			listOf<Pair<String?, String>>(null to t("Nowhere in particular")) + locations.map { it.id to it.title },
			selected,
			onSelect,
		)
	}
}

/** "– 2 un +": the amount of a suggestion, a step at a time; the number opens the exact amount (iOS `QuantityStepper`). */
@Composable
internal fun QuantityStepper(quantity: Double?, unit: ItemUnit?, onChange: (Double?) -> Unit, edit: () -> Unit) {
	// A sensible step for the unit: whole units, half a kilo or litre, 100 g or ml.
	val step = when (unit) {
		ItemUnit.Kg, ItemUnit.L -> 0.5
		ItemUnit.G, ItemUnit.Ml -> 100.0
		else -> 1.0
	}

	// Below one step the amount goes back to unknown.
	fun change(by: Double) {
		val next = (quantity ?: 0.0) + by
		onChange(if (next < step / 2) null else Math.round(next * 100) / 100.0)
	}

	Row(
		Modifier.padding(top = 4.dp).clip(CircleShape).background(Theme.field),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Box(
			Modifier
				.size(width = 36.dp, height = 32.dp)
				.semantics { contentDescription = t("Less") }
				.pressable(quantity != null, 0.5f) { change(-step) },
			contentAlignment = Alignment.Center,
		) {
			Icon(StockIcons.minus, null, tint = Theme.accent, modifier = Modifier.size(14.dp).alpha(if (quantity != null) 1f else 0.35f))
		}
		Box(
			Modifier
				.defaultMinSize(minWidth = 44.dp, minHeight = 32.dp)
				.pressable(pressedAlpha = 0.5f, onClick = edit),
			contentAlignment = Alignment.Center,
		) {
			Text(
				Formats.amount(quantity, unit) ?: t("Amount"),
				style = Type.text(13, FontWeight.SemiBold),
				color = if (quantity == null) Theme.muted else Theme.text,
				maxLines = 1,
			)
		}
		Box(
			Modifier
				.size(width = 36.dp, height = 32.dp)
				.semantics { contentDescription = t("More") }
				.pressable(pressedAlpha = 0.5f) { change(step) },
			contentAlignment = Alignment.Center,
		) {
			Icon(StockIcons.plusBold, null, tint = Theme.accent, modifier = Modifier.size(14.dp))
		}
	}
}

/**
 * The exact amount and unit of a suggestion (iOS `AmountEditor`). Like iOS, the unit changes as it's
 * picked and the amount on "Done".
 */
@Composable
internal fun AmountEditor(
	name: String,
	quantity: Double?,
	unit: () -> ItemUnit?,
	setUnit: (ItemUnit?) -> Unit,
	setQuantity: (Double?) -> Unit,
) {
	val nav = LocalNavigator.current
	var text by remember { mutableStateOf(quantity?.let(::formatNumber) ?: "") }
	val focus = remember { FocusRequester() }
	LaunchedEffect(Unit) {
		delay(350)
		runCatching { focus.requestFocus() }
	}
	SheetScaffold(
		name,
		leading = BarButton(t("Cancel")) { nav.back() },
		trailing = BarButton(t("Done"), bold = true) {
			setQuantity(text.replace(",", ".").trim().toDoubleOrNull()?.takeIf { it > 0 })
			nav.back()
		},
	) {
		Column(Modifier.fillMaxSize().padding(16.dp)) {
			FormSection(footer = t("Leave it empty when you don't want to count it.")) {
				FormRow {
					FormField(
						text,
						{ text = it },
						t("Amount"),
						Modifier.weight(1f).focusRequester(focus),
						keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
					)
				}
				FormDivider()
				PickerRow(t("Unit"), unitOptions(t("—")), unit(), setUnit)
			}
		}
	}
}

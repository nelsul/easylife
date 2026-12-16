package com.nelsul.easylife.feature.stock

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Location
import com.nelsul.easylife.core.Role
import com.nelsul.easylife.core.StockItem
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.AppTextField
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.EmptyState
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.LargeTitle
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.StockRow
import com.nelsul.easylife.shared.TextAction
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import com.nelsul.easylife.shared.tabBarClearance
import kotlinx.coroutines.launch

/** The orange of iOS's "Running low" swipe action (`.tint(.orange)`). */
private val orange = Color(0xFFFF9500)

/** The red of iOS's destructive swipe actions ("Delete"). */
internal val destructiveRed = Color(0xFFFF3B30)

/** One place and its items, as the stock shows them. */
private class StockSection(val id: String, val title: String, val items: List<StockItem>)

/** The house's stock, by place: what's running low or expiring stands out (iOS `StockView`). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockView(store: HouseStore) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	var query by rememberSaveable { mutableStateOf("") }
	var refreshing by remember { mutableStateOf(false) }
	val openRow = remember { mutableStateOf<Any?>(null) }

	val items = if (query.isEmpty()) store.stock else store.stock.filter { it.fields.name.contains(query, ignoreCase = true) }
	// The places that have items, in the house's order, then the items in no place.
	val sections = buildList {
		store.locations.forEach { loc ->
			val here = items.filter { it.locationId == loc.id }
			if (here.isNotEmpty()) add(StockSection(loc.id, loc.title, here))
		}
		val known = store.locations.map { it.id }.toSet()
		val elsewhere = items.filter { it.locationId == null || it.locationId !in known }
		if (elsewhere.isNotEmpty()) add(StockSection("none", t("Other items"), elsewhere))
	}
	val add = { nav.open(Route.StockItemEditor(null)) }

	Column(Modifier.fillMaxSize().background(Theme.bg).statusBarsPadding()) {
		Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
			var adding by remember { mutableStateOf(false) }
			var more by remember { mutableStateOf(false) }
			Box {
				ToolbarIcon(AppIcons.plus, t("Add item")) { adding = true }
				DropdownMenu(adding, { adding = false }, containerColor = Theme.card, shape = RoundedCornerShape(14.dp)) {
					MenuItem(t("Add item"), StockIcons.compose) {
						adding = false
						add()
					}
					MenuItem(t("Add from a photo"), StockIcons.viewfinder) {
						adding = false
						nav.present { StockPhotoView(store) }
					}
				}
			}
			Box {
				ToolbarIcon(StockIcons.more, t("Places and warnings")) { more = true }
				DropdownMenu(more, { more = false }, containerColor = Theme.card, shape = RoundedCornerShape(14.dp)) {
					MenuItem(t("Places and warnings"), StockIcons.sliders) {
						more = false
						nav.present { PlacesView(store) }
					}
				}
			}
		}
		PullToRefreshBox(
			isRefreshing = refreshing,
			onRefresh = {
				scope.launch {
					refreshing = true
					store.load()
					refreshing = false
				}
			},
			modifier = Modifier.fillMaxSize(),
		) {
			LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = tabBarClearance())) {
				item(key = "title") { LargeTitle(t("Stock"), Modifier.padding(start = 4.dp, bottom = 8.dp)) }
				item(key = "search") { SearchField(query, { query = it }, t("Search the stock"), Modifier.padding(bottom = 16.dp)) }
				if (store.loaded && store.stock.isEmpty()) {
					item(key = "empty") {
						EmptyState(t("Nothing in stock yet"), t("Add what you have in the fridge and the pantry. Quantity and expiry are optional."), add)
					}
				}
				sections.forEach { section ->
					item(key = "header-${section.id}") { SectionHeader(section.title, style = Type.text(12, FontWeight.SemiBold)) }
					itemsIndexed(section.items, key = { _, it -> it.id }) { i, item ->
						val onList = store.isOnList(item)
						Column(Modifier.fillMaxWidth().clip(groupShape(i, section.items.size)).background(Theme.card)) {
							SwipeRow(
								id = item.id,
								open = openRow,
								leading = buildList {
									if (!onList) add(SwipeAction(t("To the list"), StockIcons.cartPlus, Theme.accent) { scope.launch { store.putOnList(item) } })
									add(SwipeAction(if (item.markedLow) t("Not low") else t("Running low"), StockIcons.exclamation, orange) { scope.launch { store.setLow(item, !item.markedLow) } })
								},
								trailing = listOf(SwipeAction(t("Delete"), AppIcons.trash, destructiveRed) { scope.launch { store.delete(item) } }),
							) {
								StockRow(
									item,
									store.houseId,
									onList,
									Modifier.pressable(pressedAlpha = 0.6f) { nav.open(Route.StockItemEditor(item)) }.padding(horizontal = 16.dp, vertical = 10.dp),
								)
							}
							if (i < section.items.lastIndex) FormDivider(start = 68.dp)
						}
					}
					item(key = "gap-${section.id}") { Spacer(Modifier.height(22.dp)) }
				}
				store.error?.let { error ->
					item(key = "error") { Text(error, style = Type.text(14, FontWeight.Medium), color = Theme.warn, modifier = Modifier.padding(16.dp)) }
				}
			}
		}
	}
}

/** The house's places (the built-in ones and those people made) and its warning before expiry (iOS `PlacesView`). */
@Composable
fun PlacesView(store: HouseStore) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	var newName by remember { mutableStateOf("") }
	var renaming by remember { mutableStateOf<Location?>(null) }
	var renameText by remember { mutableStateOf("") }
	var days by remember { mutableIntStateOf(store.expiringDays) }
	val openRow = remember { mutableStateOf<Any?>(null) }
	val cleanNew = newName.trim()
	val addPlace = {
		val name = cleanNew
		scope.launch { if (store.addLocation(name)) newName = "" }
	}

	SheetScaffold(t("Places and warnings"), leading = null, trailing = BarButton(t("Done"), bold = true) { nav.back() }) {
		Column(
			Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
			verticalArrangement = Arrangement.spacedBy(24.dp),
		) {
			FormSection(header = t("Places"), footer = t("Deleting a place keeps its items, in no place.")) {
				for (loc in store.locations) key(loc.id) {
					val custom = loc.kind == Location.Kind.Custom
					SwipeRow(
						id = loc.id,
						open = openRow,
						trailing = if (custom) listOf(SwipeAction(t("Delete"), AppIcons.trash, destructiveRed) { scope.launch { store.delete(loc) } }) else emptyList(),
					) {
						FormRow {
							Text(loc.title, style = Type.text(16), color = Theme.text, modifier = Modifier.weight(1f))
							if (custom) {
								Box(
									Modifier
										.size(44.dp)
										.semantics { contentDescription = t("Rename") }
										.pressable(pressedAlpha = 0.5f) {
											renaming = loc
											renameText = loc.name
										},
									contentAlignment = Alignment.Center,
								) {
									Icon(AppIcons.edit, null, tint = Theme.accent, modifier = Modifier.size(20.dp))
								}
							}
						}
					}
					FormDivider()
				}
				FormRow {
					FormField(
						newName,
						{ newName = it },
						t("New place, like “Laundry shelf”"),
						Modifier.weight(1f),
						keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
						keyboardActions = KeyboardActions(onDone = { if (cleanNew.isNotEmpty()) addPlace() }),
					)
					TextAction(t("Add"), { addPlace() }, enabled = cleanNew.isNotEmpty())
				}
			}
			if (store.house.role == Role.Owner) {
				FormSection(header = t("Expiry warning"), footer = t("Items show as expiring this many days before their date.")) {
					FormRow {
						Text(t("%lld days before", days), style = Type.text(16), color = Theme.text, modifier = Modifier.weight(1f))
						Stepper(days, 0..30) {
							days = it
							scope.launch { store.setExpiringDays(it) }
						}
					}
				}
			}
			store.error?.let { error ->
				FormSection { FormRow { Text(error, style = Type.text(16), color = Theme.warn) } }
			}
		}
	}

	renaming?.let { loc ->
		AlertDialog(
			onDismissRequest = { renaming = null },
			containerColor = Theme.card,
			title = { Text(t("Rename place"), style = Type.display(19), color = Theme.text) },
			text = {
				AppTextField(renameText, { renameText = it }, t("Name"), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), autofocus = true)
			},
			confirmButton = {
				TextButton(onClick = {
					renaming = null
					scope.launch { store.rename(loc, renameText) }
				}) { Text(t("Save"), style = Type.text(16, FontWeight.SemiBold), color = Theme.accent) }
			},
			dismissButton = {
				TextButton(onClick = { renaming = null }) { Text(t("Cancel"), style = Type.text(16, FontWeight.Medium), color = Theme.accent) }
			},
		)
	}
}

/** iOS's `Stepper`: "–" and "+" side by side on a grey capsule, within [range]. */
@Composable
private fun Stepper(value: Int, range: IntRange, onChange: (Int) -> Unit) {
	Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Theme.field), verticalAlignment = Alignment.CenterVertically) {
		val canLess = value > range.first
		val canMore = value < range.last
		Box(
			Modifier
				.width(48.dp)
				.heightIn(min = 44.dp)
				.semantics { contentDescription = t("Less") }
				.pressable(canLess, 0.5f) { onChange(value - 1) },
			contentAlignment = Alignment.Center,
		) {
			Icon(StockIcons.minus, null, tint = Theme.text, modifier = Modifier.size(18.dp).alpha(if (canLess) 1f else 0.3f))
		}
		Box(Modifier.width(1.dp).height(20.dp).background(Theme.muted.copy(alpha = 0.3f)))
		Box(
			Modifier
				.width(48.dp)
				.heightIn(min = 44.dp)
				.semantics { contentDescription = t("More") }
				.pressable(canMore, 0.5f) { onChange(value + 1) },
			contentAlignment = Alignment.Center,
		) {
			Icon(StockIcons.plusBold, null, tint = Theme.text, modifier = Modifier.size(18.dp).alpha(if (canMore) 1f else 0.3f))
		}
	}
}

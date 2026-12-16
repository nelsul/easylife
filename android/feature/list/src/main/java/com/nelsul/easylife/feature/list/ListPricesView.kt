package com.nelsul.easylife.feature.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.ListPrices
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable

/** The list's estimate and the best single market, on top of the shopping list (iOS `ListPricesCard`). */
@Composable
internal fun ListPricesCard(prices: ListPrices, modifier: Modifier = Modifier, open: () -> Unit) {
	val shape = RoundedCornerShape(22.dp)
	Column(
		modifier
			.fillMaxWidth()
			.clip(shape)
			.background(Theme.sky, shape)
			.pressable(onClick = open)
			.padding(16.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		Row(Modifier.fillMaxWidth()) {
			Column(Modifier.alignByBaseline(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
				Text(t("Estimated"), style = Type.text(13, FontWeight.SemiBold), color = Theme.skyInk)
				Text(Formats.money(prices.estimate), style = Type.display(28), color = Theme.text)
			}
			Spacer(Modifier.weight(1f))
			Text(t("%lld of %lld items", prices.covered, prices.of), style = Type.text(13), color = Theme.skyInk, modifier = Modifier.alignByBaseline())
		}
		prices.markets.firstOrNull()?.let { best ->
			Row(verticalAlignment = Alignment.CenterVertically) {
				Icon(AppIcons.cart, contentDescription = null, tint = Theme.skyInk, modifier = Modifier.size(20.dp))
				Spacer(Modifier.width(8.dp))
				Text(
					t("All at %@: %@", best.market.name, Formats.money(best.total)),
					style = Type.text(14, FontWeight.Medium),
					color = Theme.text,
					modifier = Modifier.weight(1f),
				)
				Spacer(Modifier.width(4.dp))
				Icon(AppIcons.chevron, contentDescription = null, tint = Theme.muted, modifier = Modifier.size(14.dp))
			}
		}
	}
}

/** Where to buy: each market's total for the list, and each item's prices by market (iOS `ListPricesView`). [names]: list item id → name. */
@Composable
fun ListPricesView(prices: ListPrices, names: Map<String, String>) {
	val nav = LocalNavigator.current
	SheetScaffold(t("Where to buy"), leading = null, trailing = BarButton(t("Done"), bold = true) { nav.back() }) {
		LazyColumn(Modifier.fillMaxSize()) {
			item("markets") {
				Column(Modifier.padding(top = 16.dp)) {
					SectionHeading(t("Everything at one market"))
					Spacer(Modifier.height(8.dp))
					SectionCard {
						prices.markets.forEachIndexed { i, m ->
							if (i > 0) RowDivider(start = 16.dp)
							Row(
								Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 10.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
									Text(m.market.name, style = Type.text(16, FontWeight.SemiBold), color = Theme.text)
									Text(t("%lld of %lld items", m.covered, prices.of), style = Type.text(13), color = Theme.muted)
								}
								Spacer(Modifier.width(8.dp))
								Text(Formats.money(m.total), style = Type.display(18), color = if (i == 0) Theme.accent else Theme.text)
							}
						}
					}
					Spacer(Modifier.height(8.dp))
					SectionNote(t("Buying each item where it's cheapest: %@.", Formats.money(prices.estimate)))
				}
			}
			item("items") {
				Column(Modifier.padding(top = 28.dp)) {
					SectionHeading(t("By item"))
					Spacer(Modifier.height(8.dp))
					SectionCard {
						prices.items.forEachIndexed { i, item ->
							if (i > 0) RowDivider(start = 16.dp)
							Column(
								Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
								verticalArrangement = Arrangement.spacedBy(6.dp),
							) {
								val name = names[item.itemId]
								Text(name ?: item.product, style = Type.text(16, FontWeight.SemiBold), color = Theme.text)
								if (name != null && name != item.product) {
									Text(item.product, style = Type.text(12), color = Theme.muted)
								}
								item.markets.forEachIndexed { j, p ->
									val best = j == 0
									Row(Modifier.fillMaxWidth()) {
										Text(p.market.name, style = Type.text(14), color = if (best) Theme.accent else Theme.text, modifier = Modifier.weight(1f))
										Spacer(Modifier.width(8.dp))
										Text(
											price(p),
											style = Type.text(14, if (best) FontWeight.SemiBold else FontWeight.Normal),
											color = if (best) Theme.accent else Theme.text,
										)
									}
								}
							}
						}
					}
					Spacer(Modifier.height(8.dp))
					SectionNote(t("Averages of the last 90 days, from EasyLife receipts. Other houses' prices count only when at least two of them bought it there."))
					Spacer(Modifier.height(24.dp))
				}
			}
		}
	}
}

private fun price(p: ListPrices.Price): String = when (p.unit) {
	"kg" -> t("%@ / kg", Formats.money(p.price))
	"l" -> t("%@ / l", Formats.money(p.price))
	else -> Formats.money(p.price)
}

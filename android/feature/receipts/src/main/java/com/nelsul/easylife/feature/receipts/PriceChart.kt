package com.nelsul.easylife.feature.receipts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.PricePoint
import com.nelsul.easylife.shared.Dyn
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import java.time.ZoneId
import kotlin.math.max

/** The series colours, one per market, in order (Swift Charts' default palette, softened for the theme). */
private val palette = listOf(
	Dyn(0x2B5F8C, 0xA9CDEE),
	Dyn(0x2F7A57, 0x8FD4B2),
	Dyn(0xC0661F, 0xF0B080),
	Dyn(0x7A4FB5, 0xC6A8F0),
	Dyn(0xB0436E, 0xF0A0C0),
	Dyn(0x3E8C8C, 0x93D6D6),
)

/**
 * A product's unit price over time, one line (with its points) per market, and the markets' legend
 * under it (iOS `Chart` with `LineMark` and `PointMark` by market): 200 dp tall in all.
 */
@Composable
internal fun PriceChart(points: List<PricePoint>, modifier: Modifier = Modifier) {
	val sorted = remember(points) { points.sortedBy { it.purchasedAt } }
	val markets = remember(sorted) { sorted.map { it.market.name }.distinct() }
	val colors = markets.indices.map { palette[it % palette.size].current() }
	val grid = Theme.divider
	val muted = Theme.muted
	val measurer = rememberTextMeasurer()
	val label = Type.text(11).copy(color = muted)

	Column(modifier.fillMaxWidth()) {
		Canvas(Modifier.fillMaxWidth().height(164.dp)) {
			if (sorted.isEmpty()) return@Canvas
			val prices = sorted.mapNotNull { it.unitPrice }
			var low = prices.min()
			var high = prices.max()
			if (high - low < 0.01) {
				low -= 1
				high += 1
			}
			val pad = (high - low) * 0.1
			low = max(0.0, low - pad)
			high += pad
			val start = sorted.first().purchasedAt.toEpochMilli().toDouble()
			val end = max(sorted.last().purchasedAt.toEpochMilli().toDouble(), start + 1)

			// The price labels on the right (as Swift Charts puts them) and the dates under the plot.
			val ticks = (0..3).map { low + (high - low) * it / 3 }
			val tickTexts = ticks.map { measurer.measure(Formats.money(it), label) }
			val axisWidth = tickTexts.maxOf { it.size.width } + 6.dp.toPx()
			val firstDate = measurer.measure(Formats.dayMonth(sorted.first().purchasedAt.atZone(ZoneId.systemDefault())), label)
			val lastDate = measurer.measure(Formats.dayMonth(sorted.last().purchasedAt.atZone(ZoneId.systemDefault())), label)
			val plotWidth = size.width - axisWidth
			val plotHeight = size.height - firstDate.size.height - 6.dp.toPx()
			val inset = 6.dp.toPx()

			fun x(ms: Long) = inset + ((ms - start) / (end - start)).toFloat() * (plotWidth - 2 * inset)
			fun y(price: Double) = plotHeight - ((price - low) / (high - low)).toFloat() * plotHeight

			ticks.forEachIndexed { i, tick ->
				val ty = y(tick)
				drawLine(grid, Offset(0f, ty), Offset(plotWidth, ty), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
				val text = tickTexts[i]
				drawText(text, topLeft = Offset(plotWidth + 6.dp.toPx(), (ty - text.size.height / 2f).coerceIn(0f, size.height - text.size.height)))
			}
			drawText(firstDate, topLeft = Offset(0f, size.height - firstDate.size.height))
			if (sorted.size > 1) drawText(lastDate, topLeft = Offset(plotWidth - lastDate.size.width, size.height - lastDate.size.height))

			markets.forEachIndexed { m, market ->
				val series = sorted.filter { it.market.name == market && it.unitPrice != null }
				val color = colors[m]
				val path = Path()
				series.forEachIndexed { i, p ->
					val px = x(p.purchasedAt.toEpochMilli())
					val py = y(p.unitPrice ?: 0.0)
					if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
				}
				if (series.size > 1) drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
				series.forEach { p -> drawCircle(color, 4.dp.toPx(), Offset(x(p.purchasedAt.toEpochMilli()), y(p.unitPrice ?: 0.0))) }
			}
		}
		FlowRow(
			Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			markets.forEachIndexed { m, market ->
				Row(Modifier.height(28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
					Box(Modifier.size(8.dp).background(colors.getOrElse(m) { Color.Gray }, CircleShape))
					Text(market, style = Type.text(12), color = muted, maxLines = 1)
				}
			}
		}
	}
}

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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** The series colours, one per market, in order: Swift Charts' default palette (the system colours). */
private val palette = listOf(
	Dyn(0x007AFF, 0x0A84FF),
	Dyn(0x34C759, 0x30D158),
	Dyn(0xFF9500, 0xFF9F0A),
	Dyn(0xAF52DE, 0xBF5AF2),
	Dyn(0xFF3B30, 0xFF453A),
	Dyn(0x32ADE6, 0x64D2FF),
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
			// Like Swift Charts: the price axis starts at zero and ends on a round number, in round steps.
			val prices = sorted.mapNotNull { it.unitPrice }
			val step = niceStep(max(prices.maxOrNull() ?: 1.0, 0.01) / 4)
			val low = 0.0
			val high = ceil((prices.maxOrNull() ?: 1.0) / step).coerceAtLeast(1.0) * step
			val start = sorted.first().purchasedAt.toEpochMilli().toDouble()
			val end = max(sorted.last().purchasedAt.toEpochMilli().toDouble(), start + 1)

			// The price labels on the right (as Swift Charts puts them) and the dates under the plot.
			val ticks = (0..(high / step).roundToInt()).map { it * step }
			val tickTexts = ticks.map { measurer.measure(Formats.number(it), label) }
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

/** A round step at least [raw]: 1, 2 or 5 times a power of ten (how Swift Charts picks its ticks). */
private fun niceStep(raw: Double): Double {
	val magnitude = 10.0.pow(floor(log10(raw)))
	return listOf(1.0, 2.0, 5.0, 10.0).first { it * magnitude >= raw } * magnitude
}

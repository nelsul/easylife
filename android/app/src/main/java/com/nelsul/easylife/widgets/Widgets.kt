package com.nelsul.easylife.widgets

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.nelsul.easylife.MainActivity
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.ItemCategory
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.Dyn
import com.nelsul.easylife.shared.FoodIcon
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.tintColor
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import androidx.glance.color.ColorProvider as dayNight

/**
 * The home screen widgets, 1:1 with `ios/EasyLifeWidgets/EasyLifeWidgets.swift`: the shopping list, items
 * about to expire and the month's spending. They draw the snapshot the app writes ([WidgetSync]); a tap
 * opens the app at `easylife://open/list|stock|home`.
 */
object EasyLifeWidgets {
	suspend fun updateAll(context: Context) {
		ShoppingListWidget().updateAll(context)
		ExpiringWidget().updateAll(context)
		SpendingWidget().updateAll(context)
	}
}

class ShoppingListWidgetReceiver : GlanceAppWidgetReceiver() {
	override val glanceAppWidget: GlanceAppWidget = ShoppingListWidget()
}

class ExpiringWidgetReceiver : GlanceAppWidgetReceiver() {
	override val glanceAppWidget: GlanceAppWidget = ExpiringWidget()
}

class SpendingWidgetReceiver : GlanceAppWidgetReceiver() {
	override val glanceAppWidget: GlanceAppWidget = SpendingWidget()
}

// Sizes: iOS's small, medium and large widgets.
private val Small = DpSize(110.dp, 110.dp)
private val Medium = DpSize(250.dp, 110.dp)
private val Large = DpSize(250.dp, 250.dp)

private val Dyn.provider: ColorProvider get() = dayNight(light, dark)

private fun text(size: Int, color: Dyn, weight: FontWeight = FontWeight.Normal) =
	TextStyle(color = color.provider, fontSize = size.sp, fontWeight = weight)

/** Nunito's headings, in the system font (widgets can't use the app's fonts). */
private fun display(size: TextUnit, color: Dyn) = TextStyle(color = color.provider, fontSize = size, fontWeight = FontWeight.Bold)

/** The widget's frame: its background, padding and where a tap goes. */
@Composable
private fun Frame(open: String, background: Dyn, content: @Composable ColumnScope.() -> Unit) {
	val context = LocalContext.current
	val intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData("easylife://open/$open".toUri())
	Column(
		GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(20.dp).background(background.provider)
			.padding(14.dp).clickable(actionStartActivity(intent)),
		content = content,
	)
}

@Composable
private fun snapshot(): WidgetSnapshot? {
	val value by WidgetSync.snapshot(LocalContext.current).collectAsState()
	return value
}

/** The house's food icon on its category's colour (emoji and photos as a plain tile). */
@Composable
private fun WidgetIcon(item: WidgetSnapshot.Item, size: Int = 22) {
	val category = ItemCategory.entries.firstOrNull { it.raw == item.category } ?: ItemCategory.Other
	Box(
		GlanceModifier.size(size.dp).cornerRadius((size * 0.3f).dp).background(category.tintColor.provider),
		contentAlignment = Alignment.Center,
	) {
		val image = if (item.icon.startsWith("icon:")) FoodIcon.named(item.icon.removePrefix("icon:"))?.image else null
		when {
			image != null -> Image(ImageProvider(image), contentDescription = null, modifier = GlanceModifier.size((size * 0.72f).dp))
			item.icon.startsWith("emoji:") -> Text(item.icon.removePrefix("emoji:"), style = TextStyle(fontSize = (size * 0.6f).sp))
			else -> Text(item.name.take(1), style = display((size * 0.5f).sp, Theme.Muted))
		}
	}
}

/** Shown before the app has written anything (or after sign-out). */
@Composable
private fun OpenTheApp() {
	Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
		Image(ImageProvider(com.nelsul.easylife.shared.R.drawable.logo), contentDescription = null, modifier = GlanceModifier.size(28.dp).cornerRadius(7.dp))
		Spacer(GlanceModifier.height(6.dp))
		Text(
			t("Open EasyLife to see your house here."),
			style = TextStyle(color = Theme.Muted.provider, fontSize = 12.sp, textAlign = TextAlign.Center),
		)
	}
}

@Composable
private fun ItemRow(item: WidgetSnapshot.Item) {
	Row(GlanceModifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
		WidgetIcon(item)
		Spacer(GlanceModifier.width(8.dp))
		Text(item.name, style = text(13, Theme.Text, FontWeight.Medium), maxLines = 1)
	}
}

// Shopping list

class ShoppingListWidget : GlanceAppWidget() {
	override val sizeMode = SizeMode.Responsive(setOf(Small, Medium, Large))

	override suspend fun provideGlance(context: Context, id: GlanceId) {
		provideContent { ShoppingListContent(snapshot()) }
	}
}

@Composable
private fun ShoppingListContent(s: WidgetSnapshot?) {
	val size = LocalSize.current
	val small = size.width < Medium.width
	val rows = when {
		size.height >= Large.height -> 8
		small -> 2
		else -> 3
	}
	Frame("list", Theme.Card) {
		if (s == null) {
			OpenTheApp()
		} else {
			Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
				Text(t("Shopping list"), style = text(12, Theme.SkyInk, FontWeight.Medium), maxLines = 1)
				Spacer(GlanceModifier.defaultWeight())
				Text(s.houseName, style = text(11, Theme.Muted), maxLines = 1)
			}
			if (s.toBuyCount == 0) {
				Spacer(GlanceModifier.defaultWeight())
				Text(t("Nothing to buy"), style = display(18.sp, Theme.Text))
				Spacer(GlanceModifier.defaultWeight())
			} else {
				Text(t("%lld to buy", s.toBuyCount), style = display(if (small) 26.sp else 22.sp, Theme.Text), maxLines = 1)
				s.toBuy.take(rows).forEach { ItemRow(it) }
			}
		}
	}
}

// Expiring

class ExpiringWidget : GlanceAppWidget() {
	override val sizeMode = SizeMode.Responsive(setOf(Small, Medium))

	override suspend fun provideGlance(context: Context, id: GlanceId) {
		provideContent { ExpiringContent(snapshot()) }
	}
}

@Composable
private fun ExpiringContent(s: WidgetSnapshot?) {
	val small = LocalSize.current.width < Medium.width
	Frame("stock", Theme.Card) {
		if (s == null) {
			OpenTheApp()
		} else {
			Text(t("Expiring soon"), style = text(12, Theme.Warn, FontWeight.Medium), maxLines = 1)
			if (s.expiringCount == 0) {
				Spacer(GlanceModifier.defaultWeight())
				Text(t("Nothing expiring"), style = display(18.sp, Theme.Text))
				Spacer(GlanceModifier.defaultWeight())
			} else {
				s.expiring.take(if (small) 3 else 4).forEach { item ->
					val (label, late) = whenExpires(item)
					Row(GlanceModifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
						WidgetIcon(item)
						Spacer(GlanceModifier.width(8.dp))
						Column {
							Text(item.name, style = text(13, Theme.Text, FontWeight.Medium), maxLines = 1)
							Text(label, style = text(11, if (late) Theme.Warn else Theme.Muted), maxLines = 1)
						}
					}
				}
			}
		}
	}
}

/** "Expired", "Today", "Tomorrow" or "In 3 days", and whether it's already past. */
private fun whenExpires(item: WidgetSnapshot.Item): Pair<String, Boolean> {
	if (item.expired) return t("Expired") to true
	val date = item.expiresOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return "" to false
	val days = ChronoUnit.DAYS.between(LocalDate.now(), date)
	return when {
		// The snapshot can be older than today: a date gone by is expired.
		days < 0 -> t("Expired") to true
		days < 1 -> t("Today") to false
		days == 1L -> t("Tomorrow") to false
		else -> t("In %lld days", days) to false
	}
}

// Spending

class SpendingWidget : GlanceAppWidget() {
	override val sizeMode = SizeMode.Single

	override suspend fun provideGlance(context: Context, id: GlanceId) {
		provideContent { SpendingContent(snapshot()) }
	}
}

@Composable
private fun SpendingContent(s: WidgetSnapshot?) {
	Frame("home", Theme.Mint) {
		if (s == null) {
			OpenTheApp()
		} else {
			Text(t("Spent this month"), style = text(12, Theme.MintInk, FontWeight.Medium), maxLines = 1)
			Spacer(GlanceModifier.defaultWeight())
			Text(Formats.money(s.spendingTotal ?: 0.0), style = display(24.sp, Theme.Text), maxLines = 1)
			Text(t("%lld purchases", s.purchases), style = text(12, Theme.MintInk), maxLines = 1)
		}
	}
}

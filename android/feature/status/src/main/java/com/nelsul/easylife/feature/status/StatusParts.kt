package com.nelsul.easylife.feature.status

import android.icu.text.BreakIterator
import android.icu.text.DisplayContext
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import android.view.WindowInsetsController
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.nelsul.easylife.core.AppLanguage
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.NavigatorState
import com.nelsul.easylife.shared.Photos
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.lineIcon
import com.nelsul.easylife.shared.pressable
import java.time.Duration
import java.time.Instant

/** The SF Symbols this feature uses that [AppIcons] doesn't have. */
internal object StatusIcons {
	/** eye */
	val eye = lineIcon("eye", "M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z", "M15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0")
	/** paperplane.fill */
	val send = lineIcon("send", "M21.6 2.4L2.6 10.3c-.6.3-.6 1.1 0 1.4l6.9 2.8 2.8 6.9c.3.6 1.1.6 1.4 0z", filled = true)
	/** plus, bold */
	val plusBold = lineIcon("plusBold", "M12 5v14M5 12h14", stroke = 3f)
	/** minus (inside minus.circle.fill) */
	val minus = lineIcon("minus", "M7 12h10", stroke = 2.6f)
	/** checkmark (inside checkmark.circle.fill) */
	val checkSmall = lineIcon("checkSmall", "M7 12.5l3.2 3.2L17 9", stroke = 2.6f)
	/** chevron.up.chevron.down: a menu picker's value */
	val upDown = lineIcon("upDown", "M8 9.5l4-4 4 4M8 14.5l4 4 4-4")
}

/** A status photo (iOS `StatusPhoto`): the grey fill with a spinner while it loads, a photo icon if it can't. */
@Composable
internal fun StatusPhoto(postId: String, modifier: Modifier = Modifier, fill: Boolean = false, thumb: Boolean = false) {
	val context = LocalContext.current
	var state by remember(postId) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
	Box(modifier, contentAlignment = Alignment.Center) {
		if (state !is AsyncImagePainter.State.Success) {
			Box(Modifier.fillMaxSize().background(Theme.field), contentAlignment = Alignment.Center) {
				if (state is AsyncImagePainter.State.Error) {
					Icon(AppIcons.photo, null, tint = Theme.muted, modifier = Modifier.size(22.dp))
				} else {
					CircularProgressIndicator(color = Theme.muted, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
				}
			}
		}
		AsyncImage(
			model = Photos.request(context, Photos.statusUrl(postId, thumb)),
			contentDescription = null,
			contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
			onState = { state = it },
			modifier = Modifier.fillMaxSize(),
		)
	}
}

/** iOS `RelativeDateTimeFormatter` with `.short` units: "5 min. ago", "há 2 h". */
internal fun ago(date: Instant, now: Instant = Instant.now()): String {
	val seconds = Duration.between(date, now).seconds.coerceAtLeast(0)
	val (value, unit) = when {
		seconds < 60 -> seconds to RelativeDateTimeFormatter.RelativeDateTimeUnit.SECOND
		seconds < 3600 -> seconds / 60 to RelativeDateTimeFormatter.RelativeDateTimeUnit.MINUTE
		seconds < 86_400 -> seconds / 3600 to RelativeDateTimeFormatter.RelativeDateTimeUnit.HOUR
		else -> seconds / 86_400 to RelativeDateTimeFormatter.RelativeDateTimeUnit.DAY
	}
	val f = RelativeDateTimeFormatter.getInstance(
		ULocale.forLocale(AppLanguage.locale), null, RelativeDateTimeFormatter.Style.SHORT, DisplayContext.CAPITALIZATION_NONE,
	)
	return f.formatNumeric(-value.toDouble(), unit)
}

/** How many characters people see in [s] (Swift's `String.count`: grapheme clusters, so an emoji is one). */
internal fun characterCount(s: String): Int {
	val it = BreakIterator.getCharacterInstance()
	it.setText(s)
	var n = 0
	while (it.next() != BreakIterator.DONE) n++
	return n
}

/**
 * Whether another screen is presented over the one calling this (iOS: a sheet over it). The caller
 * is the top screen when it first draws (it was just presented).
 */
@Composable
internal fun coveredByAnotherScreen(): Boolean {
	val nav = LocalNavigator.current as? NavigatorState ?: return false
	val entry = remember(nav) { nav.stack.lastOrNull() } ?: return false
	val i = nav.stack.indexOf(entry)
	return i >= 0 && (i + 1 until nav.stack.size).any { nav.stack[it].visible.targetState }
}

/** Light status and navigation bar icons while [on] (a screen on black), the app's own otherwise. */
@Composable
internal fun LightSystemBarIcons(on: Boolean) {
	val controller = LocalActivity.current?.window?.insetsController ?: return
	val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
	val original = remember(controller) { controller.systemBarsAppearance and mask }
	DisposableEffect(controller, on) {
		controller.setSystemBarsAppearance(if (on) 0 else original, mask)
		onDispose { controller.setSystemBarsAppearance(original, mask) }
	}
}

// iOS `Form` and `List` (inset grouped): sections of rows on cards, with a header and a footer.

/** A grouped section: [header] above, rows on a card, [footer] below. */
@Composable
internal fun FormSection(header: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
	Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
		if (header != null) {
			Text(header, style = Type.text(13), color = Theme.muted, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp))
		}
		Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Theme.card), content = content)
		if (footer != null) {
			Text(footer, style = Type.text(13), color = Theme.muted, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
		}
	}
}

/** The line between two rows of a section, from the text's start. */
@Composable
internal fun RowDivider(inset: Dp = 16.dp) {
	HorizontalDivider(Modifier.padding(start = inset), thickness = 0.5.dp, color = Theme.divider)
}

/** A tappable row of a section, at least 44 dp tall. */
@Composable
internal fun FormRow(onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
	val base = Modifier.fillMaxWidth().heightIn(min = 46.dp)
	Row(
		(if (onClick != null) base.pressable(onClick = onClick) else base).padding(horizontal = 16.dp, vertical = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
		content = content,
	)
}

/** A button row with an icon and its label in the accent colour (iOS `Button { Label(...) }` in a Form). */
@Composable
internal fun LabelRow(text: String, icon: ImageVector, onClick: () -> Unit) {
	FormRow(onClick) {
		Icon(icon, null, tint = Theme.accent, modifier = Modifier.size(22.dp))
		Spacer(Modifier.width(14.dp))
		Text(text, style = Type.text(17), color = Theme.accent)
	}
}

/** A choice row: its label and, when chosen, a check in the accent colour. */
@Composable
internal fun CheckRow(text: String, checked: Boolean, onClick: () -> Unit) {
	FormRow(onClick) {
		Text(text, style = Type.text(17), color = Theme.text, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
		if (checked) Icon(AppIcons.check, null, tint = Theme.accent, modifier = Modifier.size(20.dp))
	}
}

/** SF Symbols' `*.circle.fill`: [glyph] cut out of a filled circle. */
@Composable
internal fun FilledCircleIcon(glyph: ImageVector, color: Color, size: Dp = 22.dp) {
	Box(Modifier.size(size).background(color, CircleShape), contentAlignment = Alignment.Center) {
		Icon(glyph, null, tint = Theme.card, modifier = Modifier.size(size * 0.8f))
	}
}

/** A pushed screen's bar (iOS's navigation bar after a push): "‹ Back title" on the left, the title in the middle. */
@Composable
internal fun PushBar(title: String, backTitle: String) {
	val nav = LocalNavigator.current
	Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
		Text(title, style = Type.display(17, FontWeight.Bold), color = Theme.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 96.dp))
		Row(
			Modifier.align(Alignment.CenterStart).heightIn(min = 44.dp).pressable(pressedAlpha = 0.6f) { nav.back() }.padding(end = 8.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(2.dp),
		) {
			Icon(AppIcons.back, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
			Text(backTitle, style = Type.text(16, FontWeight.Medium), color = Theme.accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 88.dp))
		}
	}
}

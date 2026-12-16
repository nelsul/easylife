package com.nelsul.easylife.feature.list

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.Dyn
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.lineIcon
import com.nelsul.easylife.shared.pressable
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// The pieces of an iOS inset grouped List that this module's screens are made of.

/** Space from the screen's edges to the grouped sections (iOS's inset grouped margin). */
internal val ListMargin = 16.dp

/** The corners of a section's card (iOS 26's inset grouped sections). */
internal val SectionShape = RoundedCornerShape(26.dp)

/** iOS's destructive red (swipe to delete). */
private val Red = Dyn(0xFF3B30, 0xFF453A)

/** SF Symbols `circle` and `checkmark.circle.fill`, for ticking an item. */
internal object ListIcons {
	val circle = lineIcon("circle", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0", stroke = 1.6f)
	val circleFill = lineIcon("circleFill", "M22 12a10 10 0 1 1-20 0a10 10 0 1 1 20 0", filled = true)
	val tick = lineIcon("tick", "M7.5 12.3l3 3 6-6.3", stroke = 2.2f)
}

/** A section's card: rows on the card colour, separated by hairlines from [dividerStart]. */
@Composable
internal fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
	Column(
		modifier
			.padding(horizontal = ListMargin)
			.fillMaxWidth()
			.clip(SectionShape)
			.background(Theme.card),
		content = content,
	)
}

/** The hairline between two rows of a section, starting under the rows' text. */
@Composable
internal fun RowDivider(start: Dp, end: Dp = 0.dp) {
	Box(
		Modifier
			.padding(start = start, end = end)
			.fillMaxWidth()
			.height(0.5.dp)
			.background(Theme.divider),
	)
}

/** A section's plain footer text, in the margin below its card. */
@Composable
internal fun SectionNote(text: String, modifier: Modifier = Modifier) {
	Text(text, style = Type.text(13), color = Theme.muted, modifier = modifier.padding(horizontal = ListMargin + 16.dp))
}

/** A list section's plain header (iOS 26 draws a `List` section's `Text` header large and semibold). */
@Composable
internal fun SectionHeading(text: String, modifier: Modifier = Modifier) {
	Text(text, style = Type.text(17, FontWeight.SemiBold), color = Theme.muted, modifier = modifier.padding(horizontal = ListMargin + 16.dp))
}

/**
 * A row that slides left to show its "Delete" button (iOS `swipeActions(edge: .trailing)` with a
 * destructive button): a full swipe deletes at once. [delete] answers whether it worked; if not,
 * the row slides back.
 */
@Composable
internal fun SwipeToDelete(delete: suspend () -> Boolean, content: @Composable () -> Unit) {
	val scope = rememberCoroutineScope()
	val offset = remember { Animatable(0f) }
	var width by remember { mutableIntStateOf(0) }
	val button = with(LocalDensity.current) { 74.dp.toPx() }
	val label = t("Delete")
	fun remove() {
		scope.launch {
			offset.animateTo(-width.toFloat())
			if (!delete()) offset.animateTo(0f)
		}
	}
	val drag = rememberDraggableState { delta ->
		scope.launch { offset.snapTo((offset.value + delta).coerceIn(-width.toFloat(), 0f)) }
	}
	Box(
		Modifier
			.fillMaxWidth()
			.onSizeChanged { width = it.width }
			.clipToBounds()
			.semantics { customActions = listOf(CustomAccessibilityAction(label) { remove(); true }) }
			.draggable(
				drag,
				Orientation.Horizontal,
				onDragStopped = { velocity ->
					val shown = -offset.value
					when {
						shown > width * 0.6f || (velocity < -3000f && shown > button) -> remove()
						shown > button / 2 || velocity < -600f -> offset.animateTo(-button)
						else -> offset.animateTo(0f)
					}
				},
			),
	) {
		val shown = -offset.value
		if (shown > 0f) {
			Box(
				Modifier
					.matchParentSize()
					.background(Red.current()),
			) {
				Box(
					Modifier
						.align(Alignment.CenterEnd)
						.width(with(LocalDensity.current) { maxOf(shown, button).toDp() })
						.fillMaxHeight()
						.pressable { remove() },
					contentAlignment = Alignment.Center,
				) {
					Icon(AppIcons.trash, contentDescription = label, tint = Color.White, modifier = Modifier.size(22.dp))
				}
			}
		}
		Box(Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }.background(Theme.card)) {
			content()
			// While the button shows, a tap on the row only slides it back.
			if (abs(offset.value) > 0.5f) {
				Box(
					Modifier
						.matchParentSize()
						.clickable(remember { MutableInteractionSource() }, indication = null) { scope.launch { offset.animateTo(0f) } },
				)
			}
		}
	}
}

/** A section title over the list's cards ("Dairy and eggs", "In the cart"). */
@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
	Text(text, style = Type.text(12, FontWeight.SemiBold), color = Theme.muted, modifier = modifier.padding(horizontal = ListMargin + 16.dp))
}

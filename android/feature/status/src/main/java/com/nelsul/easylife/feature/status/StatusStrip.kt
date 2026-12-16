package com.nelsul.easylife.feature.status

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Person
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.Avatar
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import kotlinx.coroutines.launch

/**
 * A row of circles on the home screen: "my status" first, then friends (new posts ringed in green).
 * It opens the composer and the viewer itself (iOS `StatusStrip`).
 */
@Composable
fun StatusStrip(status: StatusModel, me: Person?) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	val reload: () -> Unit = { scope.launch { status.load() } }
	val compose = { nav.present { StatusComposer(reload) } }
	val view = { pages: StatusPages -> nav.present { StatusViewer(pages, reload) } }

	Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
		Text(t("Food status"), style = Type.display(18), color = Theme.text)
		Row(
			Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
			horizontalArrangement = Arrangement.spacedBy(14.dp),
			verticalAlignment = Alignment.Top,
		) {
			// Mine: the latest post (or my photo) with a + to post another.
			Box(
				Modifier.pressable {
					if (status.mine.isEmpty()) {
						compose()
					} else if (me != null) {
						view(StatusPages(me, status.mine, mine = true))
					}
				},
			) {
				StatusCircle(
					postId = status.mine.lastOrNull()?.id,
					name = t("You"),
					ring = if (status.mine.isEmpty()) Color.Transparent else Theme.divider,
					placeholder = me?.name ?: "?",
					avatarUrl = me?.avatarUrl ?: "",
				)
				val label = t("New status")
				Box(
					Modifier
						.align(Alignment.TopEnd)
						.offset(x = (-4).dp, y = 44.dp)
						.size(24.dp)
						.border(2.dp, Theme.bg, CircleShape)
						.padding(1.dp)
						.background(Theme.accent, CircleShape)
						.clip(CircleShape)
						.pressable(onClick = compose)
						.semantics { contentDescription = label },
					contentAlignment = Alignment.Center,
				) {
					Icon(StatusIcons.plusBold, null, tint = Theme.onAccent, modifier = Modifier.size(13.dp))
				}
			}
			status.friends.forEach { f ->
				Box(Modifier.pressable { view(StatusPages(f.person, f.posts, mine = false)) }) {
					StatusCircle(postId = f.posts.lastOrNull()?.id, name = f.person.name, ring = if (f.unseen > 0) Theme.accent else Theme.divider)
				}
			}
		}
		if (status.friends.isEmpty() && status.mine.isEmpty()) {
			Text(t("Share what you cooked or ate today. Your friends see it for 24 hours."), style = Type.text(13), color = Theme.muted)
		}
	}
}

/** A person's latest post in a ring, with their name under it (iOS `StatusCircle`). */
@Composable
private fun StatusCircle(postId: String?, name: String, ring: Color, placeholder: String? = null, avatarUrl: String = "") {
	Column(Modifier.widthIn(min = 76.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
		Box(
			Modifier
				.drawBehind { drawCircle(ring, radius = size.minDimension / 2, style = Stroke(3.dp.toPx())) }
				.padding(3.dp)
				.size(64.dp)
				.clip(CircleShape),
		) {
			if (postId != null) {
				StatusPhoto(postId, Modifier.size(64.dp), fill = true, thumb = true)
			} else {
				Avatar(placeholder ?: name, 64.dp, avatarUrl)
			}
		}
		Text(
			name.split(" ").firstOrNull { it.isNotEmpty() } ?: name,
			style = Type.text(12, FontWeight.Medium),
			color = Theme.text,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			textAlign = TextAlign.Center,
			modifier = Modifier.widthIn(max = 76.dp),
		)
	}
}

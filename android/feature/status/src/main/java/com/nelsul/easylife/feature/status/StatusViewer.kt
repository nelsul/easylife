package com.nelsul.easylife.feature.status

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.StatusActivity
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.Avatar
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.ConfirmDialog
import com.nelsul.easylife.shared.LocalDark
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.Route
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

private const val SECONDS = 6.0
private const val STEP = 0.05

/**
 * One person's posts, full screen, one after another (6 seconds each, or a tap). Friends react and
 * reply; the author sees who viewed and can take a post down (iOS `StatusViewer`). [changed] runs
 * when something changed (seen, reacted, deleted): the feed reloads.
 */
@Composable
fun StatusViewer(pages: StatusPages, changed: () -> Unit) {
	val nav = LocalNavigator.current
	val scope = rememberCoroutineScope()
	val focus = LocalFocusManager.current
	val posts = remember(pages.id) { mutableStateListOf(*pages.posts.toTypedArray()) }
	var index by remember(pages.id) { mutableIntStateOf(if (pages.mine) 0 else pages.posts.indexOfFirst { !it.seen }.coerceAtLeast(0)) }
	var progress by remember { mutableFloatStateOf(0f) }
	var reply by remember { mutableStateOf("") }
	var replying by remember { mutableStateOf(false) }
	var showingActivity by remember { mutableStateOf(false) }
	var deleting by remember { mutableStateOf(false) }
	var notice by remember { mutableStateOf<String?>(null) }
	// A finger held on the photo pauses it.
	var holding by remember { mutableStateOf(false) }
	var closing by remember { mutableStateOf(false) }
	// The activity or a recipe on top (iOS: a sheet over it).
	val covered = coveredByAnotherScreen()
	val paused by rememberUpdatedState(holding || replying || deleting || covered || closing)

	val post = posts.getOrNull(minOf(index, posts.size - 1))
	if (post == null) {
		Box(Modifier.fillMaxSize().background(Color.Black))
		return
	}

	fun dismiss() {
		if (!closing) {
			closing = true
			nav.back()
		}
	}

	fun next() {
		if (index < posts.size - 1) index += 1 else dismiss()
	}

	fun previous() {
		if (index > 0) index -= 1 else progress = 0f
	}

	fun react(emoji: String) {
		val id = post.id
		val new = if (post.reaction == emoji) "" else emoji
		scope.launch {
			try {
				Api.reactToStatus(id, new)
				val i = posts.indexOfFirst { it.id == id }
				if (i >= 0) posts[i] = posts[i].copy(reaction = new)
				changed()
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				e.messageToShow()?.let { notice = it }
			}
		}
	}

	fun send() {
		val text = reply.trim()
		if (text.isEmpty()) return
		val id = post.id
		scope.launch {
			try {
				Api.replyToStatus(id, text)
				reply = ""
				focus.clearFocus()
				notice = t("Reply sent")
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				e.messageToShow()?.let { notice = it }
			}
		}
	}

	fun remove() {
		val id = post.id
		scope.launch {
			try {
				Api.deleteStatus(id)
				changed()
				posts.removeAll { it.id == id }
				if (posts.isEmpty()) dismiss() else index = minOf(index, posts.size - 1)
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				e.messageToShow()?.let { notice = it }
			}
		}
	}

	// Shows the post for 6 seconds, then moves on; marks a friend's post seen.
	LaunchedEffect(pages.id, index) {
		progress = 0f
		notice = null
		val current = posts.getOrNull(minOf(index, posts.size - 1)) ?: return@LaunchedEffect
		if (!pages.mine && !current.seen) {
			val ok = try {
				Api.markStatusSeen(current.id)
				true
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				false
			}
			if (ok) {
				val i = posts.indexOfFirst { it.id == current.id }
				if (i >= 0) posts[i] = posts[i].copy(seen = true)
				changed()
			}
		}
		while (progress < 1f) {
			delay((STEP * 1000).toLong())
			if (!paused) progress += (STEP / SECONDS).toFloat()
		}
		next()
	}

	LightSystemBarIcons(!covered || showingActivity)

	// Always dark, like iOS's `.preferredColorScheme(.dark)` (its dialog too).
	CompositionLocalProvider(LocalDark provides true) {
		Box(Modifier.fillMaxSize().background(Color.Black)) {
			StatusPhoto(post.id, Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)))
			// Tap the left half for the previous post, the right half for the next; hold to pause.
			Box(
				Modifier.fillMaxSize().pointerInput(Unit) {
					detectTapGestures(
						onPress = {
							holding = true
							tryAwaitRelease()
							holding = false
						},
						onLongPress = {},
						onTap = { offset -> if (offset.x < size.width / 2f) previous() else next() },
					)
				},
			)
			Column(Modifier.fillMaxSize()) {
				Top(pages, posts.size, index, { progress }, ago(post.createdAt), onDelete = { deleting = true }, onClose = { dismiss() })
				Spacer(Modifier.weight(1f))
				Column(
					Modifier
						.fillMaxWidth()
						.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
						.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
						.padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 40.dp),
					verticalArrangement = Arrangement.spacedBy(12.dp),
				) {
					if (post.caption.isNotEmpty()) {
						Text(post.caption, style = Type.text(17, FontWeight.Medium), color = Color.White)
					}
					post.recipe?.let { recipe ->
						Row(
							Modifier
								.background(Color.White.copy(alpha = 0.18f), CircleShape)
								.pressable { nav.open(Route.RecipeDetail(recipe.id)) }
								.padding(horizontal = 12.dp, vertical = 8.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(6.dp),
						) {
							Icon(AppIcons.forkKnife, null, tint = Color.White, modifier = Modifier.size(16.dp))
							Text(recipe.title, style = Type.text(14, FontWeight.SemiBold), color = Color.White)
						}
					}
					notice?.let { Text(it, style = Type.text(13, FontWeight.Medium), color = Color.White.copy(alpha = 0.85f)) }
					if (pages.mine) {
						Row(
							Modifier
								.fillMaxWidth()
								.heightIn(min = 44.dp)
								.pressable {
									showingActivity = true
									val id = post.id
									nav.present { StatusActivityView(id) { showingActivity = false } }
								},
							horizontalArrangement = Arrangement.Center,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Icon(StatusIcons.eye, null, tint = Color.White, modifier = Modifier.size(20.dp))
							Spacer(Modifier.width(8.dp))
							Text(t("Seen by %lld", post.viewCount ?: 0), style = Type.text(15, FontWeight.SemiBold), color = Color.White)
						}
					} else {
						Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
							Api.statusReactions.forEach { e ->
								Box(
									Modifier
										.size(44.dp)
										.background(if (post.reaction == e) Color.White.copy(alpha = 0.3f) else Color.Transparent, CircleShape)
										.pressable { react(e) }
										.semantics { contentDescription = e },
									contentAlignment = Alignment.Center,
								) {
									Text(e, fontSize = 26.sp)
								}
							}
						}
						Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							BasicTextField(
								value = reply,
								onValueChange = { reply = it },
								singleLine = true,
								textStyle = Type.text(17).copy(color = Color.White),
								cursorBrush = SolidColor(Color.White),
								keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
								keyboardActions = KeyboardActions(onSend = { send() }),
								modifier = Modifier.weight(1f).onFocusChanged { replying = it.isFocused },
								decorationBox = { inner ->
									Box(
										Modifier
											.fillMaxWidth()
											.heightIn(min = 44.dp)
											.background(Color.White.copy(alpha = 0.15f), CircleShape)
											.padding(horizontal = 14.dp),
										contentAlignment = Alignment.CenterStart,
									) {
										if (reply.isEmpty()) Text(t("Reply…"), style = Type.text(17), color = Color.White.copy(alpha = 0.55f))
										inner()
									}
								},
							)
							if (reply.isNotBlank()) {
								val label = t("Send")
								Box(
									Modifier.size(44.dp).pressable { send() }.semantics { contentDescription = label },
									contentAlignment = Alignment.Center,
								) {
									Icon(StatusIcons.send, null, tint = Color.White, modifier = Modifier.size(22.dp))
								}
							}
						}
					}
				}
			}
			if (deleting) {
				ConfirmDialog(t("Take this status down?"), t("Delete"), onConfirm = { remove() }, onDismiss = { deleting = false })
			}
		}
	}
}

/** The progress bars, who posted and when, and the delete and close buttons. */
@Composable
private fun Top(pages: StatusPages, count: Int, index: Int, progress: () -> Float, ago: String, onDelete: () -> Unit, onClose: () -> Unit) {
	Column(
		Modifier
			.fillMaxWidth()
			.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
			.padding(horizontal = 12.dp)
			.padding(top = 8.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
			repeat(count) { i ->
				val fill = if (i < index) 1f else if (i == index) progress().coerceIn(0f, 1f) else 0f
				Box(Modifier.weight(1f).height(3.dp).background(Color.White.copy(alpha = 0.35f), CircleShape)) {
					if (fill > 0f) Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(Color.White, CircleShape))
				}
			}
		}
		Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
			Avatar(pages.person.name, 36.dp, pages.person.avatarUrl)
			Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
				Text(if (pages.mine) t("You") else pages.person.name, style = Type.text(15, FontWeight.SemiBold), color = Color.White, maxLines = 1)
				Text(ago, style = Type.text(12), color = Color.White.copy(alpha = 0.75f), maxLines = 1)
			}
			if (pages.mine) {
				val label = t("Delete")
				Box(Modifier.size(44.dp).pressable(onClick = onDelete).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
					Icon(AppIcons.trash, null, tint = Color.White, modifier = Modifier.size(22.dp))
				}
			}
			val close = t("Close")
			Box(Modifier.size(44.dp).pressable(onClick = onClose).semantics { contentDescription = close }, contentAlignment = Alignment.Center) {
				Icon(AppIcons.close, null, tint = Color.White, modifier = Modifier.size(22.dp))
			}
		}
	}
}

/** Who viewed the author's post, their reactions, and the replies (iOS `StatusActivityView`), dark like the viewer. */
@Composable
private fun StatusActivityView(postId: String, closed: () -> Unit) {
	val nav = LocalNavigator.current
	var activity by remember { mutableStateOf<StatusActivity?>(null) }
	var error by remember { mutableStateOf<String?>(null) }
	DisposableEffect(Unit) { onDispose { closed() } }
	LaunchedEffect(postId) {
		try {
			activity = Api.statusActivity(postId)
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
	}
	CompositionLocalProvider(LocalDark provides true) {
		SheetScaffold(t("Activity"), leading = null, trailing = BarButton(t("Done"), bold = true) { nav.back() }) {
			Column(
				Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp),
				verticalArrangement = Arrangement.spacedBy(24.dp),
			) {
				val a = activity
				val msg = error
				when {
					a != null -> {
						FormSection(header = t("Seen by %lld", a.views.size)) {
							if (a.views.isEmpty()) {
								FormRow { Text(t("Nobody has seen it yet."), style = Type.text(17), color = Theme.muted) }
							}
							a.views.forEachIndexed { i, v ->
								if (i > 0) RowDivider(64.dp)
								FormRow {
									Avatar(v.person.name, 36.dp, v.person.avatarUrl)
									Spacer(Modifier.width(12.dp))
									Text(v.person.name, style = Type.text(16), color = Theme.text, modifier = Modifier.weight(1f))
									if (v.reaction.isNotEmpty()) Text(v.reaction, fontSize = 24.sp)
								}
							}
						}
						if (a.replies.isNotEmpty()) {
							FormSection(header = t("Replies")) {
								a.replies.forEachIndexed { i, r ->
									if (i > 0) RowDivider()
									FormRow {
										Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
											Text(r.person.name, style = Type.text(14, FontWeight.SemiBold), color = Theme.text)
											Text(r.text, style = Type.text(16), color = Theme.text)
										}
									}
								}
							}
						}
					}
					msg != null -> FormSection { FormRow { Text(msg, style = Type.text(17), color = Theme.warn) } }
					else -> FormSection {
						FormRow { CircularProgressIndicator(color = Theme.muted, strokeWidth = 2.dp, modifier = Modifier.size(20.dp)) }
					}
				}
			}
		}
	}
}

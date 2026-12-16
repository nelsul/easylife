package com.nelsul.easylife.feature.status

import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.Recipe
import com.nelsul.easylife.core.StatusAudience
import com.nelsul.easylife.core.StatusFriend
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.Avatar
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.ErrorText
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PhotoJpeg
import com.nelsul.easylife.shared.Presentation
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.TopBar
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.pressable
import com.nelsul.easylife.shared.rememberPhotoPicker
import com.nelsul.easylife.shared.rememberTakePhoto
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Posting a food status: the photo, a caption, a recipe it's from, and who sees it (iOS `StatusComposer`). [posted] runs after it's shared. */
@Composable
fun StatusComposer(posted: () -> Unit) {
	val nav = LocalNavigator.current
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var image by remember { mutableStateOf<Bitmap?>(null) }
	var caption by remember { mutableStateOf("") }
	var recipeId by remember { mutableStateOf<String?>(null) }
	var recipes by remember { mutableStateOf<List<Recipe>>(emptyList()) }
	var saved by remember { mutableStateOf(StatusAudience()) }
	val audience = remember { mutableStateOf(StatusAudience()) }
	val friends = remember { mutableStateOf<List<StatusFriend>>(emptyList()) }
	val keepForNext = remember { mutableStateOf(false) }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	var choosingRecipe by remember { mutableStateOf(false) }
	val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }

	// A picked or taken photo, upright and at the size it's sent (iOS `receiptJPEG()`: 1600 px).
	val use: (android.net.Uri?) -> Unit = { uri ->
		if (uri != null) scope.launch { PhotoJpeg.load(context, uri, 1600)?.let { image = it } }
	}
	val pick = rememberPhotoPicker(use)
	val take = rememberTakePhoto(use)
	val count = characterCount(caption)

	LaunchedEffect(Unit) {
		try {
			val (s, f) = Api.statusAudience()
			saved = s
			friends.value = f
			audience.value = s
			recipes = Api.recipes()
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
	}

	fun share() {
		val bitmap = image ?: return
		busy = true
		error = null
		scope.launch {
			try {
				val jpeg = withContext(Dispatchers.Default) { PhotoJpeg.fitted(bitmap) }
				var own: StatusAudience? = if (audience.value == saved) null else audience.value
				if (keepForNext.value && audience.value != saved) {
					Api.setStatusAudience(audience.value)
					own = null
				}
				Api.postStatus(jpeg, caption.trim(), recipeId, own)
				posted()
				nav.back()
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			}
			busy = false
		}
	}

	// iOS `interactiveDismissDisabled(busy)`.
	BackHandler(enabled = busy) {}

	Column(Modifier.fillMaxSize().background(Theme.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
		Box {
			TopBar(
				t("New status"),
				leading = BarButton(t("Cancel"), enabled = !busy) { nav.back() },
				trailing = if (busy) null else BarButton(t("Post"), enabled = image != null && count <= 150, bold = true) { share() },
			)
			if (busy) {
				CircularProgressIndicator(color = Theme.muted, strokeWidth = 2.dp, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 20.dp).size(20.dp))
			}
		}
		Column(
			Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(24.dp),
		) {
			FormSection {
				val photo = image
				if (photo != null) {
					Box(Modifier.fillMaxWidth().height(260.dp)) {
						Image(remember(photo) { photo.asImageBitmap() }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
						Text(
							t("Change"),
							style = Type.text(14, FontWeight.SemiBold),
							color = Color.White,
							modifier = Modifier
								.align(Alignment.BottomEnd)
								.padding(10.dp)
								.background(Color.Black.copy(alpha = 0.5f), CircleShape)
								.pressable(onClick = pick)
								.padding(horizontal = 12.dp, vertical = 8.dp),
						)
					}
				} else {
					LabelRow(t("Take a photo"), AppIcons.camera) { if (hasCamera) take() else pick() }
					if (hasCamera) {
						RowDivider(52.dp)
						LabelRow(t("Choose from the library"), AppIcons.photo, pick)
					}
				}
			}
			FormSection(footer = if (count > 120) t("%lld characters left", 150 - count) else null) {
				FormRow {
					val text = Theme.text
					val muted = Theme.muted
					BasicTextField(
						value = caption,
						onValueChange = { caption = it },
						textStyle = Type.text(17).copy(color = text),
						cursorBrush = SolidColor(Theme.accent),
						maxLines = 4,
						keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
						modifier = Modifier.fillMaxWidth(),
						decorationBox = { inner ->
							Box {
								if (caption.isEmpty()) Text(t("Caption (optional)"), style = Type.text(17), color = muted)
								inner()
							}
						},
					)
				}
			}
			FormSection(footer = t("Made it from a recipe in the app? Friends can open it.")) {
				Box {
					FormRow({ choosingRecipe = true }) {
						Text(t("Recipe"), style = Type.text(17), color = Theme.text)
						Spacer(Modifier.width(12.dp))
						Text(
							recipes.firstOrNull { it.id == recipeId }?.fields?.title ?: t("None"),
							style = Type.text(17),
							// A Form's picker shows its value in the tint, like iOS.
							color = Theme.accent,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
							textAlign = TextAlign.End,
							modifier = Modifier.weight(1f),
						)
						Spacer(Modifier.width(4.dp))
						Icon(StatusIcons.upDown, null, tint = Theme.accent, modifier = Modifier.size(16.dp))
					}
					DropdownMenu(expanded = choosingRecipe, onDismissRequest = { choosingRecipe = false }, containerColor = Theme.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.align(Alignment.CenterEnd)) {
						MenuChoice(t("None"), recipeId == null) { recipeId = null; choosingRecipe = false }
						recipes.forEach { r ->
							MenuChoice(r.fields.title, recipeId == r.id) { recipeId = r.id; choosingRecipe = false }
						}
					}
				}
			}
			FormSection(footer = t("For 24 hours, then it's deleted.")) {
				FormRow({ nav.present(Presentation.Push) { AudienceEditor(audience, friends, keepForNext) } }) {
					Text(t("Who sees it"), style = Type.text(17), color = Theme.text)
					Spacer(Modifier.weight(1f))
					Text(summary(audience.value), style = Type.text(17), color = Theme.muted, maxLines = 1)
					Spacer(Modifier.width(6.dp))
					Icon(AppIcons.chevron, null, tint = Theme.muted, modifier = Modifier.size(16.dp))
				}
			}
			error?.let { msg ->
				FormSection { FormRow { ErrorText(msg) } }
			}
		}
	}
}

@Composable
private fun MenuChoice(text: String, checked: Boolean, onClick: () -> Unit) {
	DropdownMenuItem(
		text = { Text(text, style = Type.text(17), color = Theme.text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
		leadingIcon = { Box(Modifier.size(20.dp)) { if (checked) Icon(AppIcons.check, null, tint = Theme.text, modifier = Modifier.size(20.dp)) } },
		onClick = onClick,
	)
}

private fun summary(a: StatusAudience): String = when (a.mode) {
	StatusAudience.Mode.All -> t("All friends")
	StatusAudience.Mode.Except -> t("All except %lld", a.people.size)
	StatusAudience.Mode.Only -> t("Only %lld", a.people.size)
}

/** Who sees a status: all friends, all but some, or only some (iOS `AudienceEditor`, pushed from the composer). */
@Composable
private fun AudienceEditor(audience: MutableState<StatusAudience>, friendsState: State<List<StatusFriend>>, keepForNext: MutableState<Boolean>) {
	val a = audience.value
	val friends = friendsState.value
	fun choose(mode: StatusAudience.Mode) {
		if (audience.value.mode != mode) audience.value = StatusAudience(mode, emptyList())
	}
	fun toggle(id: String) {
		val people = audience.value.people
		audience.value = audience.value.copy(people = if (id in people) people - id else people + id)
	}
	Column(Modifier.fillMaxSize().background(Theme.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
		PushBar(t("Who sees it"), t("New status"))
		Column(
			Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(24.dp),
		) {
			FormSection {
				CheckRow(t("All my friends"), a.mode == StatusAudience.Mode.All) { choose(StatusAudience.Mode.All) }
				RowDivider()
				CheckRow(t("All my friends except…"), a.mode == StatusAudience.Mode.Except) { choose(StatusAudience.Mode.Except) }
				RowDivider()
				CheckRow(t("Only…"), a.mode == StatusAudience.Mode.Only) { choose(StatusAudience.Mode.Only) }
			}
			if (a.mode != StatusAudience.Mode.All) {
				val except = a.mode == StatusAudience.Mode.Except
				FormSection(header = if (except) t("Hide from") else t("Show to")) {
					if (friends.isEmpty()) {
						FormRow { Text(t("No friends yet. Add them in your account."), style = Type.text(17), color = Theme.muted) }
					}
					friends.forEachIndexed { i, f ->
						if (i > 0) RowDivider(64.dp)
						FormRow({ toggle(f.accountId) }) {
							Avatar(f.name, 36.dp)
							Spacer(Modifier.width(12.dp))
							Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
								Text(f.name, style = Type.text(16), color = Theme.text)
								Text(t("@%@", f.handle), style = Type.text(13), color = Theme.muted)
							}
							if (f.accountId in a.people) {
								if (except) FilledCircleIcon(StatusIcons.minus, Theme.warn) else FilledCircleIcon(StatusIcons.checkSmall, Theme.accent)
							}
						}
					}
				}
			}
			FormSection {
				FormRow({ keepForNext.value = !keepForNext.value }) {
					Text(t("Use for my next posts too"), style = Type.text(17), color = Theme.text, modifier = Modifier.weight(1f))
					Spacer(Modifier.width(12.dp))
					Switch(
						checked = keepForNext.value,
						onCheckedChange = { keepForNext.value = it },
						colors = SwitchDefaults.colors(
							checkedTrackColor = Theme.accent,
							checkedThumbColor = Theme.onAccent,
							uncheckedTrackColor = Theme.field,
							uncheckedThumbColor = Theme.card,
							uncheckedBorderColor = Color.Transparent,
						),
					)
				}
			}
		}
	}
}

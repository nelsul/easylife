package com.nelsul.easylife.feature.settings

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Accounts
import com.nelsul.easylife.core.AppLanguage
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.Avatar
import com.nelsul.easylife.shared.BarButton
import com.nelsul.easylife.shared.ConfirmDialog
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PhotoJpeg
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.lineIcon
import com.nelsul.easylife.shared.pressable
import com.nelsul.easylife.shared.rememberPhotoPicker
import com.nelsul.easylife.shared.rememberTakePhoto
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

// 1:1 with ios/EasyLife/Features/Settings/SettingsView.swift. iOS draws it as an inset grouped List:
// here, sections of rows on rounded cards, with a header and a footer in small muted text.

/** person.crop.circle */
private val personCircle = lineIcon("personCircle", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0", "M15 10a3 3 0 1 1-6 0a3 3 0 1 1 6 0", "M6.2 18.4c1.4-2 3.5-3.1 5.8-3.1s4.4 1.1 5.8 3.1")

/** rectangle.portrait.and.arrow.right */
private val signOutIcon = lineIcon("signOut", "M14 4H6v16h8", "M10 12h11M18 9l3 3-3 3")

/** The language options' titles. On Android the first one is the phone's (iOS: "Same as the iPhone"). */
private fun AppLanguage.title(): String = when (this) {
	AppLanguage.System -> t("Same as the phone")
	AppLanguage.Portuguese -> t("Português (Brasil)")
	AppLanguage.English -> t("English")
}

/**
 * Settings: the profile photo (at the account service, the same in every nelsul.com app), the app's
 * language (`AppLanguage.choose`, applies at once) and signing out (iOS `SettingsView`). Shown as
 * `Route.Settings`.
 */
@Composable
fun SettingsView() {
	val model = LocalAppModel.current
	val nav = LocalNavigator.current
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val language by AppLanguage.chosen.collectAsState()
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	var photoMenu by remember { mutableStateOf(false) }
	var signingOut by remember { mutableStateOf(false) }
	val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
	val version = remember { versionText(context) }

	// Does the work, then reloads the profile (the API's copy follows the account service).
	fun run(work: suspend () -> Unit) {
		busy = true
		error = null
		scope.launch {
			try {
				work()
				model.load()
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			}
			busy = false
		}
	}

	// The middle square of the photo at 512 px: the account service shows it in a circle.
	fun upload(uri: android.net.Uri?) {
		if (uri == null) return
		run {
			val jpeg = PhotoJpeg.square(context, uri, 512, 85) ?: return@run
			Accounts.setAvatar(jpeg)
		}
	}

	val pick = rememberPhotoPicker(::upload)
	val take = rememberTakePhoto(::upload)

	SheetScaffold(t("Settings"), leading = null, trailing = BarButton(t("Done"), bold = true) { nav.back() }) {
		Column(
			Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
		) {
			// The person
			Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
				Box(contentAlignment = Alignment.Center) {
					Avatar(model.me?.name ?: "?", 96.dp, model.me?.avatarUrl ?: "")
					if (busy) {
						Box(Modifier.size(96.dp).background(Color.Black.copy(alpha = 0.25f), CircleShape), contentAlignment = Alignment.Center) {
							CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
						}
					}
				}
				model.me?.let { me ->
					Spacer(Modifier.height(10.dp))
					Text(me.name, style = Type.display(22), color = Theme.text)
					Spacer(Modifier.height(10.dp))
					Text("@${me.handle}", style = Type.text(14), color = Theme.muted)
				}
			}

			// The profile photo
			Section(footer = t("Your photo is the same in every nelsul.com app.")) {
				Box {
					ActionRow(icon = personCircle, title = t("Change profile photo"), color = Theme.accent, enabled = !busy) { photoMenu = true }
					DropdownMenu(expanded = photoMenu, onDismissRequest = { photoMenu = false }, containerColor = Theme.card, shape = RoundedCornerShape(14.dp)) {
						if (hasCamera) {
							MenuItem(t("Take a photo"), AppIcons.camera, Theme.text) {
								photoMenu = false
								take()
							}
						}
						MenuItem(t("Choose from the library"), AppIcons.photo, Theme.text) {
							photoMenu = false
							pick()
						}
						if (!model.me?.avatarUrl.isNullOrEmpty()) {
							MenuItem(t("Remove photo"), AppIcons.trash, Theme.destructive) {
								photoMenu = false
								run { Accounts.removeAvatar() }
							}
						}
					}
				}
			}

			// The language: applies at once on Android (iOS waits for the next launch).
			Section(header = t("Language"), footer = t("Notifications follow the phone's language.")) {
				AppLanguage.entries.forEachIndexed { i, option ->
					if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = Theme.divider)
					Row(
						Modifier
							.fillMaxWidth()
							.heightIn(min = 52.dp)
							.pressable { AppLanguage.choose(option) }
							.padding(horizontal = 16.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(option.title(), style = Type.text(17), color = Theme.text, modifier = Modifier.weight(1f))
						if (option == language) Icon(AppIcons.check, null, tint = Theme.accent, modifier = Modifier.size(20.dp))
					}
				}
			}

			// Signing out, and the version
			Section(footer = version) {
				ActionRow(icon = signOutIcon, title = t("Sign out"), color = Theme.destructive, iconColor = Theme.accent) { signingOut = true }
			}

			error?.let { Text(it, style = Type.text(14, FontWeight.Medium), color = Theme.warn, modifier = Modifier.padding(top = 16.dp)) }
		}
	}

	if (signingOut) {
		ConfirmDialog(
			title = t("Sign out of EasyLife?"),
			confirm = t("Sign out"),
			onConfirm = {
				// The root closes every screen once the person is signed out.
				scope.launch { model.signOut() }
			},
			onDismiss = { signingOut = false },
		)
	}
}

/** A group of rows on a rounded card, with an optional header above and footer below (iOS `Section` in an inset grouped `List`). */
@Composable
private fun Section(header: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
	Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
		if (header != null) {
			Text(header, style = Type.text(17, FontWeight.SemiBold), color = Theme.muted, modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp))
		}
		Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Theme.card), content = content)
		if (footer != null) {
			Text(footer, style = Type.text(13), color = Theme.muted, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
		}
	}
}

/** A row that acts: an icon and a title in [color] (the accent, or red for destructive ones; iOS keeps their icon in the accent). */
@Composable
private fun ActionRow(icon: ImageVector, title: String, color: Color, iconColor: Color = color, enabled: Boolean = true, onClick: () -> Unit) {
	Row(
		Modifier
			.fillMaxWidth()
			.heightIn(min = 52.dp)
			.pressable(enabled, onClick = onClick)
			.padding(horizontal = 16.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.Start,
	) {
		Icon(icon, null, tint = iconColor.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(22.dp))
		Spacer(Modifier.width(14.dp))
		Text(title, style = Type.text(17), color = color.copy(alpha = if (enabled) 1f else 0.4f))
	}
}

@Composable
private fun MenuItem(title: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
	DropdownMenuItem(
		text = { Text(title, style = Type.text(16), color = color) },
		trailingIcon = { Icon(icon, null, tint = color, modifier = Modifier.size(20.dp)) },
		onClick = onClick,
	)
}

/** "EasyLife 0.1.0 (1)": the app's version and build, like iOS's footer. */
private fun versionText(context: Context): String {
	val info = packageInfo(context)
	return "EasyLife ${info.versionName ?: ""} (${info.longVersionCode})"
}

private fun packageInfo(context: Context): PackageInfo =
	if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
		context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
	} else {
		legacyPackageInfo(context)
	}

/** Android 11 and 12 have only the int-flags call, deprecated from Android 13 (the branch above). */
@Suppress("DEPRECATION")
private fun legacyPackageInfo(context: Context): PackageInfo = context.packageManager.getPackageInfo(context.packageName, 0)

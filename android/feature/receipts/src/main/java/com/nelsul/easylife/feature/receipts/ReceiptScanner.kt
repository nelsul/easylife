package com.nelsul.easylife.feature.receipts

import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.ReceiptDraft
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.AppTextField
import com.nelsul.easylife.shared.Card
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PhotoJpeg
import com.nelsul.easylife.shared.Presentation
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.TextAction
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.closeButton
import com.nelsul.easylife.shared.pressable
import com.nelsul.easylife.shared.rememberPhotoPicker
import com.nelsul.easylife.shared.rememberTakePhoto
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Bringing a receipt in: a photo of it (camera or library), or its NFC-e QR code (scanned, or its
 * link pasted). Reading takes a few seconds; then the person reviews it (iOS `ReceiptScanner`).
 * Shown as `Route.ReceiptScanner`.
 */
@Composable
fun ReceiptScanner(store: HouseStore) {
	val nav = LocalNavigator.current
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var link by remember { mutableStateOf("") }
	var reading by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	// iOS asks whether the phone has a camera (and VisionKit's scanner); here the same camera reads both.
	val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
	val canScanQR = hasCamera

	fun read(work: suspend () -> ReceiptDraft) {
		reading = true
		error = null
		scope.launch {
			try {
				val draft = work()
				// Confirming or discarding closes the review and this screen together (iOS `dismiss()`).
				nav.present(Presentation.Push) {
					ReceiptReviewScreen(store, draft, pushed = true) {
						nav.back()
						nav.back()
					}
				}
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			}
			reading = false
		}
	}

	fun readPhoto(uri: Uri) {
		scope.launch {
			val jpeg = PhotoJpeg.receipt(context, uri) ?: return@launch
			read { Api.readReceipt(jpeg, store.houseId) }
		}
	}

	fun readLink(raw: String) {
		val url = raw.trim()
		if (!url.startsWith("http")) {
			error = t("That QR code isn't an NFC-e link.")
			return
		}
		read { Api.readReceipt(nfce = url, houseId = store.houseId) }
	}

	val pick = rememberPhotoPicker { uri -> uri?.let(::readPhoto) }
	val take = rememberTakePhoto { uri -> uri?.let(::readPhoto) }

	SheetScaffold(t("Read a receipt"), leading = closeButton(t("Cancel"))) {
		Column(
			Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			if (reading) {
				Column(
					Modifier.fillMaxWidth().heightIn(min = 280.dp),
					verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
					horizontalAlignment = Alignment.CenterHorizontally,
				) {
					CircularProgressIndicator(color = Theme.muted, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
					Text(t("Reading the receipt…"), style = Type.display(20), color = Theme.text)
					Text(t("This takes a few seconds."), style = Type.text(15), color = Theme.muted)
				}
			} else {
				Choice(t("Receipt photo"), t("The whole receipt, flat and in focus."), AppIcons.camera, Theme.mint, Theme.mintInk) {
					if (hasCamera) {
						try {
							take()
						} catch (_: ActivityNotFoundException) {
							pick()
						}
					} else {
						pick()
					}
				}
				if (hasCamera) {
					TextAction(t("Choose from the library"), pick, Modifier.fillMaxWidth(), bold = true)
				}
				Choice(
					t("NFC-e QR code"),
					t("Exact data from SEFAZ: Amazonas, São Paulo and Paraná."),
					AppIcons.qr,
					Theme.sky,
					Theme.skyInk,
					enabled = canScanQR,
				) {
					nav.present {
						QRScanner { code ->
							nav.back()
							readLink(code)
						}
					}
				}
				Card {
					Text(t("Or paste the QR code's link"), style = Type.text(14, FontWeight.SemiBold), color = Theme.text)
					Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
						AppTextField(
							link,
							{ link = it },
							t("https://…"),
							Modifier.weight(1f),
							keyboardOptions = KeyboardOptions(
								capitalization = KeyboardCapitalization.None,
								autoCorrectEnabled = false,
								keyboardType = KeyboardType.Uri,
								imeAction = ImeAction.Go,
							),
							keyboardActions = KeyboardActions(onGo = { if (link.startsWith("http")) readLink(link) }),
						)
						Spacer(Modifier.width(4.dp))
						TextAction(t("Read"), { readLink(link) }, enabled = link.startsWith("http"), bold = true)
					}
				}
			}
			error?.let { Text(it, style = Type.text(14, FontWeight.Medium), color = Theme.warn) }
		}
	}
}

/** One of the two big ways in: an icon, a title and a line under it, on a coloured tile. */
@Composable
private fun Choice(title: String, text: String, icon: ImageVector, background: Color, foreground: Color, enabled: Boolean = true, onClick: () -> Unit) {
	Row(
		Modifier
			.fillMaxWidth()
			.heightIn(min = 84.dp)
			.alpha(if (enabled) 1f else 0.5f)
			.clip(RoundedCornerShape(22.dp))
			.background(background)
			.pressable(enabled, 0.85f, onClick)
			.padding(16.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
			Icon(icon, null, tint = foreground, modifier = Modifier.size(30.dp))
		}
		Spacer(Modifier.width(14.dp))
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(title, style = Type.display(18), color = foreground)
			Text(text, style = Type.text(13), color = foreground.copy(alpha = 0.85f))
		}
	}
}

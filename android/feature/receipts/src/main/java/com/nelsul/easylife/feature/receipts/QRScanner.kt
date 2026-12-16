package com.nelsul.easylife.feature.receipts

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppIcons
import com.nelsul.easylife.shared.LocalNavigator
import com.nelsul.easylife.shared.PrimaryButton
import com.nelsul.easylife.shared.SheetScaffold
import com.nelsul.easylife.shared.TextAction
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.closeButton
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The live camera reading a QR code, answering its text once (iOS `QRScanner`, VisionKit's scanner).
 * The camera needs the person's permission: it's asked for when the scanner opens (as iOS does), and
 * while it isn't given the screen says why it's needed, asks again or, once refused for good, opens
 * the app's settings. "Cancel" always goes back to the reader, where the link can be pasted instead.
 */
@Composable
internal fun QRScanner(found: (String) -> Unit) {
	val context = LocalContext.current
	val nav = LocalNavigator.current
	var allowed by remember { mutableStateOf(context.hasCameraPermission()) }
	// Refused for good: the system won't ask again, only the settings can turn it on.
	var blocked by remember { mutableStateOf(false) }
	val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
		allowed = ok
		blocked = !ok && context.findActivity()?.let { !ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA) } == true
	}
	LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
	// Back from the settings with the camera turned on.
	LifecycleResumeEffect(Unit) {
		allowed = context.hasCameraPermission()
		onPauseOrDispose {}
	}

	if (allowed) {
		Box(Modifier.fillMaxSize().background(Color.Black)) {
			CameraQR(found)
			Box(Modifier.size(240.dp).align(Alignment.Center).border(3.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(28.dp)))
			Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
				TextAction(t("Cancel"), { nav.back() }, Modifier.padding(start = 8.dp, top = 4.dp), color = Color.White, bold = true)
				Box(Modifier.weight(1f))
				Text(
					t("Point the camera at the receipt's QR code."),
					style = Type.text(15, FontWeight.SemiBold),
					color = Color.White,
					textAlign = TextAlign.Center,
					modifier = Modifier
						.align(Alignment.CenterHorizontally)
						.padding(24.dp)
						.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
						.padding(horizontal = 16.dp, vertical = 10.dp),
				)
			}
		}
	} else {
		SheetScaffold("", leading = closeButton(t("Cancel"))) {
			Column(
				Modifier.fillMaxSize().padding(24.dp),
				verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
				horizontalAlignment = Alignment.CenterHorizontally,
			) {
				Box(Modifier.size(84.dp).background(Theme.sky, CircleShape), contentAlignment = Alignment.Center) {
					Icon(AppIcons.qr, null, tint = Theme.skyInk, modifier = Modifier.size(40.dp))
				}
				Text(t("Allow the camera"), style = Type.display(24), color = Theme.text, textAlign = TextAlign.Center)
				Text(
					if (blocked) {
						t("The camera is off for EasyLife. Turn it on in the settings, or paste the QR code's link.")
					} else {
						t("The camera reads the receipt's QR code. You can also paste its link.")
					},
					style = Type.text(16),
					color = Theme.muted,
					textAlign = TextAlign.Center,
				)
				if (blocked) {
					PrimaryButton(t("Open settings"), { context.openAppSettings() }, Modifier.fillMaxWidth().padding(top = 8.dp))
				} else {
					PrimaryButton(t("Allow the camera"), { ask.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth().padding(top = 8.dp))
				}
			}
		}
	}
}

/** The camera's picture, with ML Kit looking for a QR code in every frame until one reads. */
@Composable
private fun CameraQR(found: (String) -> Unit) {
	val context = LocalContext.current
	val owner = LocalLifecycleOwner.current
	val onFound by rememberUpdatedState(found)
	val controller = remember { LifecycleCameraController(context) }
	DisposableEffect(owner) {
		val scanner = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
		val worker = Executors.newSingleThreadExecutor()
		val main = ContextCompat.getMainExecutor(context)
		val done = AtomicBoolean(false)
		controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
		controller.setImageAnalysisAnalyzer(worker) { frame ->
			analyze(frame, scanner, done) { code -> main.execute { onFound(code) } }
		}
		controller.bindToLifecycle(owner)
		onDispose {
			controller.clearImageAnalysisAnalyzer()
			controller.unbind()
			scanner.close()
			worker.shutdown()
		}
	}
	AndroidView(
		factory = { ctx ->
			PreviewView(ctx).apply {
				scaleType = PreviewView.ScaleType.FILL_CENTER
				this.controller = controller
			}
		},
		modifier = Modifier.fillMaxSize(),
	)
}

/** Reads one camera frame; the first QR code with text is answered, once. */
@androidx.annotation.OptIn(ExperimentalGetImage::class)
private fun analyze(frame: ImageProxy, scanner: BarcodeScanner, done: AtomicBoolean, found: (String) -> Unit) {
	val image = frame.image
	if (image == null || done.get()) {
		frame.close()
		return
	}
	scanner.process(InputImage.fromMediaImage(image, frame.imageInfo.rotationDegrees))
		.addOnSuccessListener { codes ->
			val text = codes.firstNotNullOfOrNull { it.rawValue?.takeIf(String::isNotEmpty) }
			if (text != null && done.compareAndSet(false, true)) found(text)
		}
		.addOnCompleteListener { frame.close() }
}

private fun Context.hasCameraPermission(): Boolean =
	ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
	is Activity -> this
	is ContextWrapper -> baseContext.findActivity()
	else -> null
}

/** This app's page in the system settings, where the camera can be turned on. */
private fun Context.openAppSettings() {
	startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

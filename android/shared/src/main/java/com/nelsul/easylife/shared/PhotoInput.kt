package com.nelsul.easylife.shared

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Picking a photo from the gallery (the system Photo Picker: no permission) or taking one with the
 * camera app (no camera permission either), then making the JPEG the API wants, like iOS:
 *
 * ```
 * val scope = rememberCoroutineScope()
 * val pick = rememberPhotoPicker { uri -> scope.launch { val jpeg = PhotoJpeg.receipt(context, uri) ... } }
 * val take = rememberTakePhoto { uri -> ... }
 * SoftButton(t("Take a photo"), take)
 * ```
 * Both call back with null when the person backs out.
 */
@Composable
fun rememberPhotoPicker(onPicked: (Uri?) -> Unit): () -> Unit {
	val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { onPicked(it) }
	return remember(launcher) { { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
}

/** The camera app, for one photo (saved in the app's cache, then handed back as a content uri). */
@Composable
fun rememberTakePhoto(onTaken: (Uri?) -> Unit): () -> Unit {
	val context = LocalContext.current
	var pending by rememberSaveable { mutableStateOf<String?>(null) }
	val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
		val uri = pending?.let(Uri::parse)
		pending = null
		onTaken(if (ok) uri else null)
	}
	return remember(launcher) {
		{
			val uri = PhotoJpeg.newCameraUri(context)
			pending = uri.toString()
			launcher.launch(uri)
		}
	}
}

/** Photos read and fitted for the API (iOS `receiptJPEG()`, `squareThumbnail(_:)`). */
object PhotoJpeg {
	/** A new file in cache/camera for the camera app to write to. */
	fun newCameraUri(context: Context): Uri {
		val dir = File(context.cacheDir, "camera").apply { mkdirs() }
		dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.delete() }
		val file = File(dir, "photo-${System.currentTimeMillis()}.jpg")
		return FileProvider.getUriForFile(context, context.packageName + ".photos", file)
	}

	/** Reads a picture upright (EXIF rotation applied), at most [maxSide] pixels on its long side. Off the main thread. */
	suspend fun load(context: Context, uri: Uri, maxSide: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
		runCatching {
			ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
				decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
				val long = max(info.size.width, info.size.height)
				if (long > maxSide) {
					val scale = maxSide.toDouble() / long
					decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
				}
			}
		}.getOrNull()
	}

	/** A photo for reading (receipts, stock, status and recipe photos): at most 1600 px on its long side, JPEG at 75%. */
	fun fitted(bitmap: Bitmap, maxSide: Int = 1600, quality: Int = 75): ByteArray {
		val long = max(bitmap.width, bitmap.height)
		val scale = min(1.0, maxSide.toDouble() / long)
		val out = if (scale < 1) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).roundToInt(), (bitmap.height * scale).roundToInt(), true) else bitmap
		return jpeg(out, quality)
	}

	/** The middle square of the picture, at most [side] pixels wide (item and profile photos: 512). */
	fun squareThumbnail(bitmap: Bitmap, side: Int = 512): Bitmap {
		val edge = min(bitmap.width, bitmap.height)
		val square = Bitmap.createBitmap(bitmap, (bitmap.width - edge) / 2, (bitmap.height - edge) / 2, edge, edge)
		val target = min(side, edge)
		return if (target == edge) square else Bitmap.createScaledBitmap(square, target, target, true)
	}

	fun jpeg(bitmap: Bitmap, quality: Int): ByteArray =
		ByteArrayOutputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it); it.toByteArray() }

	/** A picked or taken photo as iOS sends receipts, stock photos, statuses and recipe photos. */
	suspend fun receipt(context: Context, uri: Uri): ByteArray? = load(context, uri, 3200)?.let { withContext(Dispatchers.Default) { fitted(it) } }

	/** A picked or taken photo as a square JPEG (an item's own photo at 80%, a profile photo at 85%). */
	suspend fun square(context: Context, uri: Uri, side: Int = 512, quality: Int = 80): ByteArray? =
		load(context, uri, side * 4)?.let { withContext(Dispatchers.Default) { jpeg(squareThumbnail(it, side), quality) } }
}

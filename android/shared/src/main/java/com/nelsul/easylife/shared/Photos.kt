package com.nelsul.easylife.shared

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.compose.AsyncImage
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.Endpoints
import com.nelsul.easylife.core.Http
import com.nelsul.easylife.core.TokenStore
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/**
 * Photos from the API (item, recipe, status and receipt photos), 1:1 with iOS `PhotoCache`: Coil 3 on
 * the app's OkHttp client, which adds the session to requests for the API's host only. The API answers
 * a photo with a redirect to a short-lived signed link; OkHttp follows it (and drops the session on the
 * way, since it's another host). Pictures are cached in memory and on disk (150 MB) by the API's own
 * address ([itemUrl], [recipeUrl], [statusUrl], [receiptUrl]), never the signed link, so a cached copy
 * stays good: a picture never changes (a new one gets a new id). Signing out empties both caches.
 *
 * In a composable: `ApiImage(Photos.recipeUrl(photoId, recipeId, thumb = true), Modifier.size(64.dp))`.
 */
object Photos {
	private val apiHost by lazy { Endpoints.api.toHttpUrl().host }

	private val client: OkHttpClient by lazy {
		Http.client.newBuilder()
			.addInterceptor { chain ->
				val r = chain.request()
				val token = TokenStore.token
				chain.proceed(if (token != null && r.url.host == apiHost) r.newBuilder().header("Authorization", "Bearer $token").build() else r)
			}
			.build()
	}

	/** Sets Coil's image loader for the app. Called once, from the Application. */
	fun init(context: Context) {
		SingletonImageLoader.setSafe { ctx ->
			ImageLoader.Builder(ctx)
				.components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
				.memoryCache { MemoryCache.Builder().maxSizePercent(ctx, 0.2).build() }
				.diskCache { DiskCache.Builder().directory(ctx.cacheDir.resolve("photos")).maxSizeBytes(150L shl 20).build() }
				.crossfade(true)
				.build()
		}
		SingletonImageLoader.get(context)
	}

	/** An item's own photo (512 px). */
	fun itemUrl(photoId: String, houseId: String): String = Api.photoUrl(photoId, houseId)

	/** A recipe photo: the full picture, or the 400 px thumbnail for lists. */
	fun recipeUrl(photoId: String, recipeId: String, thumb: Boolean = false): String = Api.recipePhotoUrl(photoId, recipeId, thumb)

	/** A status photo: the full picture, or the 400 px thumbnail for circles. */
	fun statusUrl(postId: String, thumb: Boolean = false): String = Api.statusPhotoUrl(postId, thumb)

	/** The photo of a receipt still waiting for review. */
	fun receiptUrl(draftId: String, houseId: String): String = Api.receiptPhotoUrl(draftId, houseId)

	/** A request for one of the API's photos, cached by its address. */
	fun request(context: Context, url: String): ImageRequest =
		ImageRequest.Builder(context).data(url).memoryCacheKey(url).diskCacheKey(url).build()

	/** A just-uploaded photo, so it shows before the round trip (iOS `PhotoCache.put`). */
	fun put(context: Context, url: String, bitmap: Bitmap) {
		SingletonImageLoader.get(context).memoryCache?.set(MemoryCache.Key(url), MemoryCache.Value(bitmap.asImage()))
	}

	/** On sign-out: the next person on this phone doesn't see these pictures. */
	fun clear(context: Context) {
		val loader = SingletonImageLoader.get(context)
		loader.memoryCache?.clear()
		loader.diskCache?.clear()
	}
}

/** One of the API's photos ([Photos] addresses), loaded with the session and cached. Empty while it loads. */
@Composable
fun ApiImage(url: String, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop, contentDescription: String? = null) {
	val context = LocalContext.current
	AsyncImage(model = Photos.request(context, url), contentDescription = contentDescription, contentScale = contentScale, modifier = modifier)
}

package com.nelsul.easylife.core

import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * An error from either service, with a message ready to show. The EasyLife API also sends a stable
 * [code] (api/API.md, "Errors"). Status 0: no answer (no connection, or an answer the app can't read).
 */
class ApiError(val status: Int, val code: String?, override val message: String) : Exception(message) {
	val isUnauthorized: Boolean get() = status == 401
}

/** Where the two services are: production, or the local stack in debug builds (local.properties). */
object Endpoints {
	val api: String = BuildConfig.API_BASE_URL.trimEnd('/')
	val accounts: String = BuildConfig.ACCOUNTS_BASE_URL.trimEnd('/')
}

/**
 * HTTP for both services (iOS `HTTP`). The session goes as a bearer token; the app sends no cookie and
 * no Origin, which the account service treats as a native app. Never log the token.
 */
object Http {
	val json = Json {
		ignoreUnknownKeys = true
		explicitNulls = false
		coerceInputValues = true
		encodeDefaults = true
	}

	/** One client for the app (the photo loader shares its pool through [client]'s `newBuilder`). */
	val client: OkHttpClient = OkHttpClient.Builder()
		.connectTimeout(15, TimeUnit.SECONDS)
		.readTimeout(30, TimeUnit.SECONDS)
		.build()

	private val jsonType = "application/json".toMediaType()

	/** The language the API should answer in: English or Portuguese, as the app shows itself. */
	val acceptLanguage: String get() = AppLanguage.acceptLanguage

	/**
	 * A request to `base + path`, with the session, `Accept-Language` and JSON headers. A POST, PUT or
	 * PATCH without a body sends an empty one.
	 */
	fun request(base: String, method: String, path: String, query: Map<String, String?> = emptyMap(), body: RequestBody? = null): Request {
		val url = (base.trimEnd('/') + "/" + path.trimStart('/')).toHttpUrl().newBuilder()
			.apply { query.forEach { (k, v) -> if (v != null) addQueryParameter(k, v) } }
			.build()
		val sent = body ?: if (method == "POST" || method == "PUT" || method == "PATCH") ByteArray(0).toRequestBody(jsonType) else null
		return Request.Builder()
			.url(url)
			.method(method, sent)
			.header("Accept", "application/json")
			.header("Accept-Language", acceptLanguage)
			.apply { TokenStore.token?.let { header("Authorization", "Bearer $it") } }
			.build()
	}

	/** A JSON body. */
	inline fun <reified B> body(value: B): RequestBody = json.encodeToString(value).toRequestBody("application/json".toMediaType())

	/** Raw bytes (a JPEG) as the body. */
	fun bytes(data: ByteArray, type: String): RequestBody = data.toRequestBody(type.toMediaType())

	private class Answer(val code: Int, val ok: Boolean, val bytes: ByteArray)

	/**
	 * Runs a request and answers its body, or throws an [ApiError] with the server's message. A screen
	 * that leaves cancels the call itself (a [CancellationException], never "No connection").
	 * [timeoutSeconds] stretches the read timeout for slow calls (receipts, AI).
	 */
	suspend fun send(req: Request, timeoutSeconds: Long? = null): ByteArray {
		val c = if (timeoutSeconds != null) client.newBuilder().readTimeout(timeoutSeconds, TimeUnit.SECONDS).callTimeout(timeoutSeconds + 15, TimeUnit.SECONDS).build() else client
		val call = c.newCall(req)
		val r = try {
			suspendCancellableCoroutine<Answer> { cont ->
				cont.invokeOnCancellation { call.cancel() }
				call.enqueue(object : Callback {
					override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
					override fun onResponse(call: Call, response: Response) {
						val answer = try {
							response.use { Answer(it.code, it.isSuccessful, it.body.bytes()) }
						} catch (e: IOException) {
							cont.resumeWithException(e)
							return
						}
						cont.resume(answer)
					}
				})
			}
		} catch (e: IOException) {
			currentCoroutineContext().ensureActive()
			Log.w("Http", "${req.method} ${req.url.encodedPath} failed: ${e.javaClass.simpleName}")
			throw ApiError(0, null, t("No connection. Try again in a moment."))
		}
		if (!r.ok) {
			val obj = runCatching { json.parseToJsonElement(r.bytes.decodeToString()).jsonObject }.getOrNull()
			val message = obj?.get("error")?.jsonPrimitive?.content
			val code = obj?.get("code")?.jsonPrimitive?.content
			throw ApiError(r.code, code, message ?: t("Something went wrong (%lld).", r.code.toLong()))
		}
		return r.bytes
	}

	/** Runs a request and decodes its JSON answer. */
	suspend inline fun <reified T> json(req: Request, timeoutSeconds: Long? = null): T = decode(send(req, timeoutSeconds).decodeToString())

	/** Decodes an answer, or throws "Unexpected answer from the server". */
	inline fun <reified T> decode(text: String): T = try {
		json.decodeFromString<T>(text)
	} catch (_: SerializationException) {
		throw ApiError(0, null, t("Unexpected answer from the server. Update the app."))
	} catch (_: IllegalArgumentException) {
		throw ApiError(0, null, t("Unexpected answer from the server. Update the app."))
	}

	/** Did the work stop because its screen went away (nothing to show), rather than fail? */
	fun cancelled(error: Throwable): Boolean = error is CancellationException
}

/** The message to show for [error], or null when it was only cancelled (iOS `HTTP.cancelled`). */
fun Throwable.messageToShow(): String? = when (this) {
	is CancellationException -> null
	is ApiError -> message
	else -> message ?: t("Something went wrong (%lld).", 0L)
}

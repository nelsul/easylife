package com.nelsul.easylife.core

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * Live changes to a house (Server-Sent Events, api/API.md "Live changes"), like iOS `houseEvents`:
 * emits "stock", "list", "house" or "purchases" whenever someone changes that part, and "reconnected"
 * each time the stream (re)opens, since changes may have been missed. Reconnects (1 s, doubling up to
 * 30 s) until the collector is cancelled.
 */
fun houseEvents(houseId: String): Flow<String> = flow {
	var wait = 1L
	while (true) {
		try {
			oneStream(houseId).collect { topic ->
				if (topic == "reconnected") wait = 1
				emit(topic)
			}
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			// Dropped or refused: wait and try again.
		}
		delay(wait * 1000)
		wait = minOf(wait * 2, 30)
	}
}

private val sseClient by lazy {
	// The server pings every 25 s.
	Http.client.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()
}

/** One connection: ends when the server closes it, fails when it drops. */
private fun oneStream(houseId: String): Flow<String> = callbackFlow {
	val request = Http.request(Api.base, "GET", "houses/$houseId/events").newBuilder().header("Accept", "text/event-stream").build()
	val source = EventSources.createFactory(sseClient).newEventSource(request, object : EventSourceListener() {
		override fun onOpen(eventSource: EventSource, response: Response) {
			trySend("reconnected")
		}

		override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
			if (type != null) trySend(type)
		}

		override fun onClosed(eventSource: EventSource) {
			close()
		}

		override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
			close(t ?: IOException("events: ${response?.code ?: 0}"))
		}
	})
	awaitClose { source.cancel() }
}

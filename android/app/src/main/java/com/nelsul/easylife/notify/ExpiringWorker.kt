package com.nelsul.easylife.notify

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.ApiError
import com.nelsul.easylife.core.TokenStore
import com.nelsul.easylife.core.t
import com.nelsul.easylife.widgets.WidgetSync
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * The daily notice of items about to expire, made on the phone (the server sends it through APNs only):
 * around 9:00 local time it loads the open house's stock with the stored session and, for items that
 * started expiring (within the house's warning days) since the last notice, posts one notification
 * with the push's words (`push.expiring.*`). Like the server, it tells each item once (again if its
 * date changes), and runs at most once a day. A tap opens the stock.
 */
class ExpiringWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
	override suspend fun doWork(): Result {
		val context = applicationContext
		// A new day: the widgets' "Today" and "Tomorrow" move on too.
		WidgetSync.refresh(context)
		if (TokenStore.token == null) return Result.success()
		val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
		val today = LocalDate.now()
		if (prefs.getString(LAST_DAY, null) == today.toString()) return Result.success()
		return try {
			val houses = Api.houses()
			// The house open in the app (AppModel keeps it in the "app" preferences), or the first.
			val current = context.getSharedPreferences("app", Context.MODE_PRIVATE).getString("currentHouseID", null)
			val house = houses.firstOrNull { it.id == current } ?: houses.firstOrNull() ?: return Result.success()
			val stock = Api.stock(house.id)
			val until = today.plusDays(stock.expiringDays.toLong())
			val told = prefs.getStringSet(TOLD, emptySet()).orEmpty()
			val expiring = stock.items.filter { item ->
				val date = item.expiryDate
				date != null && !date.isBefore(today) && !date.isAfter(until)
			}
			val fresh = expiring.filter { "${it.id}|${it.expiresOn}" !in told }.sortedWith(compareBy({ it.expiresOn }, { it.fields.name }))
			// Remember what's expiring now; items gone or with a new date are forgotten.
			prefs.edit {
				putStringSet(TOLD, expiring.map { "${it.id}|${it.expiresOn}" }.toSet())
				putString(LAST_DAY, today.toString())
			}
			if (fresh.isNotEmpty()) notify(context, house.name, fresh.map { it.fields.name })
			Result.success()
		} catch (e: CancellationException) {
			throw e
		} catch (e: ApiError) {
			if (e.isUnauthorized || e.status in 400..499) Result.success() else Result.retry()
		} catch (_: Exception) {
			Result.retry()
		}
	}

	private fun notify(context: Context, house: String, names: List<String>) {
		val text = when (names.size) {
			1 -> t("push.expiring.one", names[0], house)
			2 -> t("push.expiring.two", names[0], names[1], house)
			else -> t("push.expiring.many", names[0], names[1], (names.size - 2).toString(), house)
		}
		val notification = Notifications.builder(context, Notifications.EXPIRING)
			.setContentText(text)
			.setStyle(NotificationCompat.BigTextStyle().bigText(text))
			.setContentIntent(Notifications.open(context, "stock", Notifications.EXPIRING_ID))
			.setAutoCancel(true)
			.build()
		Notifications.post(context, Notifications.EXPIRING_ID, notification)
	}

	companion object {
		private const val WORK = "expiring"
		private const val PREFS = "expiring-notice"
		private const val LAST_DAY = "lastDay"
		private const val TOLD = "told"

		/** After sign-in: every day, from the next 9:00 (kept if already scheduled). */
		fun schedule(context: Context) {
			val now = LocalDateTime.now()
			var next = now.toLocalDate().atTime(LocalTime.of(9, 0))
			if (!next.isAfter(now)) next = next.plusDays(1)
			val request = PeriodicWorkRequestBuilder<ExpiringWorker>(1, TimeUnit.DAYS)
				.setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
				.setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
				.build()
			WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
		}

		/** On sign-out: no more notices, and the next person starts afresh. */
		fun cancel(context: Context) {
			WorkManager.getInstance(context).cancelUniqueWork(WORK)
			context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { clear() }
			Notifications.manager(context).cancel(Notifications.EXPIRING_ID)
		}
	}
}

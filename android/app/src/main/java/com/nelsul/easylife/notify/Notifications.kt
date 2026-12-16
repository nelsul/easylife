package com.nelsul.easylife.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.nelsul.easylife.MainActivity
import com.nelsul.easylife.R
import com.nelsul.easylife.core.t

/**
 * The app's own notifications (Android has no push yet): the shopping trip ([LiveShopping]) and the daily
 * notice of items about to expire ([ExpiringWorker]).
 */
object Notifications {
	/** The shopping trip: low importance, silent. */
	const val SHOPPING = "shopping"

	/** Items about to expire: a normal notification. */
	const val EXPIRING = "expiring"

	const val SHOPPING_ID = 1
	const val EXPIRING_ID = 2

	/** Whether the app may post notifications (Android 13 asks; earlier ones allow unless turned off). */
	fun allowed(context: Context): Boolean {
		if (Build.VERSION.SDK_INT >= 33 &&
			ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
		) return false
		return manager(context).areNotificationsEnabled()
	}

	fun manager(context: Context): NotificationManager = context.getSystemService(NotificationManager::class.java)

	/** Makes (or renames, after a language change) the channels. */
	fun channels(context: Context) {
		manager(context).createNotificationChannels(
			listOf(
				NotificationChannel(SHOPPING, t("Shopping list"), NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) },
				NotificationChannel(EXPIRING, t("Expiring soon"), NotificationManager.IMPORTANCE_DEFAULT),
			),
		)
	}

	/** A tap opens the app at `easylife://open/<place>`. */
	fun open(context: Context, place: String, request: Int): PendingIntent {
		val intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData("easylife://open/$place".toUri())
		return PendingIntent.getActivity(context, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
	}

	fun builder(context: Context, channel: String): NotificationCompat.Builder =
		NotificationCompat.Builder(context, channel)
			.setSmallIcon(R.drawable.ic_notification)
			.setColor(ContextCompat.getColor(context, R.color.notification_accent))

	/** Posts [notification] when the app may. */
	fun post(context: Context, id: Int, notification: Notification) {
		if (!allowed(context)) return
		channels(context)
		manager(context).notify(id, notification)
	}

	fun isShowing(context: Context, id: Int): Boolean = manager(context).activeNotifications.any { it.id == id }
}

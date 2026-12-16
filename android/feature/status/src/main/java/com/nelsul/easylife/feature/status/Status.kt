package com.nelsul.easylife.feature.status

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nelsul.easylife.core.Api
import com.nelsul.easylife.core.FriendStatus
import com.nelsul.easylife.core.Person
import com.nelsul.easylife.core.StatusPost
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.ComingSoon
import com.nelsul.easylife.shared.SheetScaffold
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/** The food status feed: the person's own posts and their friends' (iOS `StatusModel`). The home screen keeps one. */
class StatusModel {
	var mine by mutableStateOf<List<StatusPost>>(emptyList())
		private set
	var friends by mutableStateOf<List<FriendStatus>>(emptyList())
		private set
	var error by mutableStateOf<String?>(null)

	suspend fun load() {
		try {
			val feed = Api.statusFeed()
			mine = feed.mine
			friends = feed.friends
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			error = e.messageToShow()
		}
	}
}

/** What the viewer shows: one person's posts. */
data class StatusPages(val person: Person, val posts: List<StatusPost>, val mine: Boolean, val id: String = UUID.randomUUID().toString())

/**
 * A row of circles on the home screen: "my status" first, then friends (new posts ringed in green).
 * It opens the composer and the viewer itself, with `LocalNavigator.current.present { ... }`.
 *
 * PLACEHOLDER until `:feature:status` is ported.
 */
@Composable
fun StatusStrip(status: StatusModel, me: Person?) {
}

/** Posting a photo for 24 hours (iOS `StatusComposer`). [posted] runs after it's shared. PLACEHOLDER. */
@Composable
fun StatusComposer(posted: () -> Unit) {
	SheetScaffold(t("New status")) { ComingSoon(t("New status")) }
}

/** One person's posts, full screen (iOS `StatusViewer`). [changed] runs when the feed should reload. PLACEHOLDER. */
@Composable
fun StatusViewer(pages: StatusPages, changed: () -> Unit) {
	SheetScaffold(pages.person.name) { ComingSoon(pages.person.name) }
}

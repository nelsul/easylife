package com.nelsul.easylife

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import com.nelsul.easylife.core.TokenStore
import com.nelsul.easylife.shared.NavigatorState

class MainActivity : ComponentActivity() {
	private val model get() = (application as EasyLifeApp).model

	/** Screens draw under the system bars and keep their controls clear of them; the bars' icons follow light and dark. */
	private fun edgeToEdge() = enableEdgeToEdge(SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))

	override fun onCreate(savedInstanceState: Bundle?) {
		edgeToEdge()
		super.onCreate(savedInstanceState)
		// Debug builds only: start signed in as a test person of the local account service, e.g.
		// adb shell am start -n com.nelsul.easylife.debug/com.nelsul.easylife.MainActivity --es devToken tok-ana
		// Only on a fresh launch: a recreated activity keeps whoever signed in since.
		if (savedInstanceState == null) {
			if (BuildConfig.DEBUG) intent.getStringExtra("devToken")?.takeIf { it.isNotEmpty() && it != TokenStore.token }?.let { TokenStore.save(it) }
			openLink(intent)
		}
		Shortcuts.publish(this)
		setContent {
			// Outside the theme, so a language change (which redraws everything) keeps the open screens.
			val navigator = remember { NavigatorState() }
			EasyLifeRoot(model, navigator)
		}
	}

	/**
	 * Light and dark (and the window's size) change without recreating the activity (the manifest's
	 * `configChanges`), so the open tab and screens stay as on iOS; Compose redraws in the new theme,
	 * and the bars' icons follow it here.
	 */
	override fun onConfigurationChanged(newConfig: Configuration) {
		super.onConfigurationChanged(newConfig)
		edgeToEdge()
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		openLink(intent)
	}

	/** easylife://join/<code> or easylife://open/list|stock|home (`list?add=1`: the "Add to the list" shortcut). */
	private fun openLink(intent: Intent) {
		val url = intent.data?.toString() ?: return
		Shortcuts.opened(this, intent)
		if (Shortcuts.isAdd(url)) Shortcuts.addRequested = true
		model.open(url)
	}

	override fun onStart() {
		super.onStart()
		model.setActive(true)
	}

	override fun onStop() {
		super.onStop()
		model.setActive(false)
	}
}

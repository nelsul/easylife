package com.nelsul.easylife

import android.app.Application
import com.nelsul.easylife.core.AppLanguage
import com.nelsul.easylife.core.Strings
import com.nelsul.easylife.core.TokenStore
import com.nelsul.easylife.shared.AppModel
import com.nelsul.easylife.shared.Photos
import kotlinx.coroutines.MainScope

/** The app's process: reads the session, the language, the text table and the photo loader, and keeps the one [AppModel]. */
class EasyLifeApp : Application() {
	lateinit var model: AppModel
		private set

	override fun onCreate() {
		super.onCreate()
		TokenStore.init(this)
		AppLanguage.init(this)
		Strings.init(this)
		Photos.init(this)
		model = AppModel(this, MainScope())
		SystemSync.install(this)
	}
}

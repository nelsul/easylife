plugins {
	alias(libs.plugins.android.library)
	alias(libs.plugins.kotlin.compose)
}

android {
	namespace = "com.nelsul.easylife.feature.home"
	compileSdk = 37

	defaultConfig { minSdk = 30 }

	buildFeatures { compose = true }
}

kotlin {
	compilerOptions { allWarningsAsErrors.set(true) }
}

dependencies {
	implementation(project(":shared"))
	// The home screen shows the food status strip.
	implementation(project(":feature:status"))
	debugImplementation(libs.compose.ui.tooling)
}

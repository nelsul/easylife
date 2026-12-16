plugins {
	alias(libs.plugins.android.library)
	alias(libs.plugins.kotlin.compose)
}

android {
	namespace = "com.nelsul.easylife.shared"
	compileSdk = 37

	defaultConfig { minSdk = 30 }

	buildFeatures { compose = true }
}

kotlin {
	compilerOptions { allWarningsAsErrors.set(true) }
}

dependencies {
	api(project(":core"))
	api(libs.androidx.core.ktx)
	api(libs.androidx.activity.compose)
	api(libs.androidx.lifecycle.runtime.compose)
	api(platform(libs.compose.bom))
	api(libs.compose.ui)
	api(libs.compose.foundation)
	api(libs.compose.material3)
	api(libs.compose.ui.tooling.preview)
	api(libs.coil.compose)
	implementation(libs.coil.network.okhttp)
	testImplementation(libs.junit)
}

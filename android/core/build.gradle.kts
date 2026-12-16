import java.util.Properties

plugins {
	alias(libs.plugins.android.library)
	alias(libs.plugins.kotlin.serialization)
}

val localProps = Properties().apply {
	rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
	namespace = "com.nelsul.easylife.core"
	compileSdk = 37

	defaultConfig {
		minSdk = 30
		buildConfigField("String", "API_BASE_URL", "\"https://easylife.nelsul.com\"")
		buildConfigField("String", "ACCOUNTS_BASE_URL", "\"https://accounts.nelsul.com\"")
	}

	buildTypes {
		debug {
			// The local stack (see local.properties.example).
			localProps.getProperty("apiBaseUrl")?.let { buildConfigField("String", "API_BASE_URL", "\"$it\"") }
			localProps.getProperty("accountsBaseUrl")?.let { buildConfigField("String", "ACCOUNTS_BASE_URL", "\"$it\"") }
		}
	}

	buildFeatures { buildConfig = true }
}

kotlin {
	compilerOptions { allWarningsAsErrors.set(true) }
}

dependencies {
	implementation(libs.androidx.core.ktx)
	api(libs.kotlinx.serialization.json)
	api(libs.kotlinx.coroutines.android)
	api(libs.okhttp)
	implementation(libs.okhttp.sse)
	testImplementation(libs.junit)
}

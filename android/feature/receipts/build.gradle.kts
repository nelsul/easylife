plugins {
	alias(libs.plugins.android.library)
	alias(libs.plugins.kotlin.compose)
}

android {
	namespace = "com.nelsul.easylife.feature.receipts"
	compileSdk = 37

	defaultConfig { minSdk = 30 }

	buildFeatures { compose = true }
}

kotlin {
	compilerOptions { allWarningsAsErrors.set(true) }
}

dependencies {
	implementation(project(":shared"))
	// The camera and the NFC-e QR code reader (ML Kit, bundled model: works offline, no Play Services download).
	implementation(libs.camerax.camera2)
	implementation(libs.camerax.lifecycle)
	implementation(libs.camerax.view)
	implementation(libs.mlkit.barcode)
	debugImplementation(libs.compose.ui.tooling)
}

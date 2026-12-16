import java.util.Properties

plugins {
	alias(libs.plugins.android.application)
	alias(libs.plugins.kotlin.compose)
	alias(libs.plugins.kotlin.serialization)
}

// The release key lives only on Nelson's Mac (git-ignored keystore.properties + keystore). Without
// it, release builds are signed with this machine's debug key: fine to install for testing, but a
// phone must uninstall that build before installing one signed with the real key.
val keystoreProps = Properties().apply {
	rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
	namespace = "com.nelsul.easylife"
	compileSdk = 37

	defaultConfig {
		applicationId = "com.nelsul.easylife"
		// Android 11 and up, like Albums Lite.
		minSdk = 30
		targetSdk = 37
		versionCode = 1
		versionName = "0.1.0"
	}

	signingConfigs {
		if (keystoreProps.getProperty("storeFile") != null) {
			create("release") {
				storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
				storePassword = keystoreProps.getProperty("storePassword")
				keyAlias = keystoreProps.getProperty("keyAlias")
				keyPassword = keystoreProps.getProperty("keyPassword")
			}
		}
	}

	buildTypes {
		debug {
			applicationIdSuffix = ".debug"
			// Phones and the Mac's emulator only: the QR reader's native code for 32-bit and x86 doubles the install.
			ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
		}
		release {
			isMinifyEnabled = true
			isShrinkResources = true
			proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
			signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
		}
	}

	buildFeatures {
		compose = true
		buildConfig = true
	}
}

kotlin {
	compilerOptions { allWarningsAsErrors.set(true) }
}

dependencies {
	implementation(project(":shared"))
	implementation(project(":feature:home"))
	implementation(project(":feature:stock"))
	implementation(project(":feature:list"))
	implementation(project(":feature:receipts"))
	implementation(project(":feature:recipes"))
	implementation(project(":feature:status"))
	implementation(project(":feature:houses"))
	implementation(project(":feature:settings"))
	// Widgets (Glance), and the daily expiring notice (WorkManager).
	implementation(libs.glance.appwidget)
	implementation(libs.work.runtime.ktx)
	debugImplementation(libs.compose.ui.tooling)
}

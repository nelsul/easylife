pluginManagement {
	repositories {
		google()
		mavenCentral()
		gradlePluginPortal()
	}
}
dependencyResolutionManagement {
	repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
	repositories {
		google()
		mavenCentral()
	}
}
rootProject.name = "EasyLife"

// The data layer (API, login, strings) and what every screen uses (theme, components, app state).
include(":core")
include(":shared")
// One module per feature, each built on :core and :shared.
include(":feature:home")
include(":feature:stock")
include(":feature:list")
include(":feature:receipts")
include(":feature:recipes")
include(":feature:status")
include(":feature:houses")
include(":feature:settings")
// The app: the shell, sign-in and the wiring.
include(":app")

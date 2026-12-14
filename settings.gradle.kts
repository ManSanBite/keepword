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

rootProject.name = "learning-keyboard"

// Companion app: save words, My words, settings, onboarding (Jetpack Compose)
include(":app")
// Matching engine (steps 1 to 3). Must never use the network.
include(":learning")
// Saved words, their details and use counts (Room comes in Phase 1)
include(":words")
// The ONLY module allowed to talk to the cloud word helper
include(":wordhelper-client")

// The keyboard itself (HeliBoard or FlorisBoard fork) is added as ":keyboard"
// once the base is chosen. See keyboard/README.md.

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
        // HeliBoard's color picker comes from JitPack; allow only that group.
        maven {
            url = uri("https://jitpack.io")
            content { includeGroup("com.github.skydoves") }
        }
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

// The keyboard itself: HeliBoard (GPL-3.0), imported with git subtree into keyboard/.
// Keep changes inside keyboard/ small so upstream updates merge easily (see docs/heliboard.md).
include(":keyboard")
project(":keyboard").projectDir = file("keyboard/app")

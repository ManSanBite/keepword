// Top-level build file. Module settings live in each module's build.gradle.kts.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    // Declaring the Compose compiler plugin here also aligns the built-in Kotlin version.
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

// In CI, sign every app's debug build with the shared key from the DEBUG_KEYSTORE_BASE64
// secret (written to debug.keystore, which git ignores), so each CI build installs over the
// previous one ("Update") instead of failing with "package conflicts". Without that file,
// the usual per-machine debug key is used.
val sharedDebugKeystore = rootProject.file("debug.keystore")
if (sharedDebugKeystore.exists()) subprojects {
    plugins.withId("com.android.application") {
        extensions.configure<com.android.build.api.dsl.ApplicationExtension> {
            signingConfigs.getByName("debug") {
                storeFile = sharedDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }
}

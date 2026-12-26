import com.android.build.api.variant.ApplicationVariant

plugins {
    id("com.android.application")
    // learning-keyboard: plugin versions come from the root build (gradle/libs.versions.toml)
    kotlin("plugin.serialization")
    kotlin("plugin.compose")
}

android {
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.mansanbite.keepword" // learning-keyboard: the app's own ID
        minSdk = 21
        targetSdk = 37
        versionCode = 4303 // learning-keyboard: kept above HeliBoard's, whose settings upgrades look at it
        versionName = "1.0.1"
        ndk {
            abiFilters.clear()
            // learning-keyboard: no 32-bit x86 (old emulators only): the model runtime is large for every processor type
            // -Pabis=arm64-v8a,armeabi-v7a builds the smaller download, without the emulator's processor type
            abiFilters.addAll((project.findProperty("abis") as String?)?.split(",") ?: listOf("armeabi-v7a", "arm64-v8a", "x86_64"))
        }
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            isDebuggable = false
            isJniDebuggable = false
        }
        create("nouserlib") { // same as release, but does not allow the user to provide a library
            matchingFallbacks += "release" // learning-keyboard: our library modules only have debug/release
            isMinifyEnabled = true
            isShrinkResources = false
            isDebuggable = false
            isJniDebuggable = false
        }
        debug {
            // "normal" debug has minify for smaller APK to fit the GitHub 25 MB limit when zipped
            // and for better performance in case users want to install a debug APK
            isMinifyEnabled = true
            isJniDebuggable = false
            applicationIdSuffix = ".debug"
        }
        create("runTests") { // build variant for running tests on CI that skips tests known to fail
            matchingFallbacks += "debug" // learning-keyboard
            isMinifyEnabled = false
            isJniDebuggable = false
        }
        create("debugNoMinify") { // for faster builds in IDE
            matchingFallbacks += "debug" // learning-keyboard
            isDebuggable = true
            isMinifyEnabled = false
            isJniDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
            //isDefault = true // would be nice as default, but breaks unit test handling in Android Studio
        }

        // learning-keyboard: the app is for Arabic speakers learning English, so only the English, Arabic and French
        // (common in North Africa) dictionaries are built in: about 12 MB smaller. Others can be added in settings.
        val otherDictionaries = listOf("bg", "bn", "de", "el", "es", "hu", "it", "nl", "pl", "pt-BR", "pt-PT", "ro", "ru", "sv", "tr")
            .map { "main_$it.dict" }
        androidComponents.onVariants { variant: ApplicationVariant ->
            variant.androidResources.ignoreAssetsPatterns = otherDictionaries
            if (variant.buildType == "debug") {
                variant.proguardFiles = emptyList()
                //noinspection ProguardAndroidTxtUsage we intentionally use the "normal" file here
                variant.proguardFiles.add(project.layout.buildDirectory.file(project.buildFile.parent + "/dontoptimize.pro"))
                variant.proguardFiles.add(project.layout.buildDirectory.file(project.buildFile.parent + "/proguard-rules.pro"))
            }
            variant.outputs.forEach { output ->
                if (output is com.android.build.api.variant.impl.VariantOutputImpl) {
                    output.outputFileName = "keepword-${defaultConfig.versionName}-${variant.buildType}.apk"
                }
            }
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
        compose = true
    }

    externalNativeBuild {
        ndkBuild {
            path = File("src/main/jni/Android.mk")
        }
    }
    ndkVersion = "28.0.13004108"

    packaging {
        jniLibs {
            // shrinks APK by 3 MB, zipped size unchanged
            useLegacyPackaging = true
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // see https://github.com/HeliBorg/HeliBoard/issues/477
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    namespace = "helium314.keyboard.latin"
    lint {
        abortOnError = true
    }
}

dependencies {
    // learning-keyboard: our own modules (matching engine and saved words)
    implementation(project(":learning"))
    implementation(project(":words"))
    // learning-keyboard: runs the on-phone language model
    implementation(libs.onnxruntime.android)

    // androidx
    implementation("androidx.core:core-ktx:1.17.0") // 1.18.0 requires minSdk 23
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.autofill:autofill:1.3.0")
    implementation("androidx.viewpager2:viewpager2:1.1.0")

    // kotlin
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    // compose
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(platform("androidx.compose:compose-bom:2025.11.01")) // newer requires minSdk 23
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    "debugNoMinifyImplementation"("androidx.compose.ui:ui-tooling")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("sh.calvin.reorderable:reorderable:3.1.0") // for easier re-ordering
    implementation("com.github.skydoves:colorpicker-compose:1.1.3") // for user-defined colors, newer requires minSdk 23

    // test
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit")
    testImplementation("org.mockito:mockito-core:5.23.0")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.test:runner:1.7.0")
    testImplementation("androidx.test:core:1.7.0")
}

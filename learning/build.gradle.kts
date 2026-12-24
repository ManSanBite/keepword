plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "org.learningkeyboard.learning"
    compileSdk = 37

    defaultConfig {
        minSdk = 21
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":words"))
    // the app that uses the brain brings the Android runtime (keyboard/)
    compileOnly(libs.onnxruntime)
    testImplementation(libs.junit)
    testImplementation(libs.onnxruntime)
    testImplementation(libs.json) // org.json is part of Android but not of a computer's Java
}

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "org.learningkeyboard.learning"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":words"))
    testImplementation(libs.junit)
}

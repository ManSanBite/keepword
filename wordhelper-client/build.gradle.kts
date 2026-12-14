plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "org.learningkeyboard.wordhelper"
    compileSdk = 36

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

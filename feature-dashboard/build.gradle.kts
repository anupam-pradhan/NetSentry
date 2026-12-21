plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.netsentry.app.dashboard"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = libs.versions.compileSdkMinor.get().toInt() }
    }
    defaultConfig.minSdk = libs.versions.minSdk.get().toInt()
    buildFeatures.compose = true
}

dependencies {
    implementation(project(":core-design"))
    implementation(project(":feature-premium"))
    implementation(project(":feature-apps"))
    implementation(project(":core-engine"))
    implementation(project(":core-data"))
    implementation(project(":core-rules"))
    implementation(libs.activity.compose)
}

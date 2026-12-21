plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.netsentry.app.engine"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = libs.versions.compileSdkMinor.get().toInt() }
    }
    defaultConfig.minSdk = libs.versions.minSdk.get().toInt()
}

dependencies {
    api(libs.coroutines.core)
    // api: the UI reads feature state (Features, Schedules, DataCaps...) straight from core-rules.
    api(project(":core-rules"))
    // Published with <packaging>jar</packaging> but the file is an AAR.
    api(libs.firestack) { artifact { type = "aar" } }
    implementation(libs.tor.android)
    testImplementation(libs.junit)
}

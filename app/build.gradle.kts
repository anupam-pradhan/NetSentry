import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Ads: Google's public sample ad ids, used until the real ones are passed in as ADMOB_APP_ID,
// ADMOB_BANNER_ID and ADMOB_REWARDED_ID. A release build refuses the sample ids (see the end of this file).
val sampleAdsAppId = "ca-app-pub-3940256099942544~3347511713"
val sampleBannerId = "ca-app-pub-3940256099942544/6300978111"
val sampleRewardedId = "ca-app-pub-3940256099942544/5224354917"
fun envOr(name: String, fallback: String): String =
    providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() } ?: fallback
val admobAppId = envOr("ADMOB_APP_ID", sampleAdsAppId)
val admobBannerId = envOr("ADMOB_BANNER_ID", sampleBannerId)
val admobRewardedId = envOr("ADMOB_REWARDED_ID", sampleRewardedId)
// Test builds can pretend to be in a country (FORCE_COUNTRY=IN), because an emulator has no Play Store.
val forcedCountry = envOr("FORCE_COUNTRY", "").trim()

android {
    // Per-app language picker in Android settings (13+), built from the values-* folders.
    androidResources { generateLocaleConfig = true }
    namespace = "com.netsentry.app"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = libs.versions.compileSdkMinor.get().toInt() }
    }

    defaultConfig {
        applicationId = "com.netsentryfirewall.app"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.compileSdk.get().toInt()
        versionCode = 5
        versionName = "1.0.0"
        manifestPlaceholders["admobAppId"] = admobAppId
        buildConfigField("String", "ADMOB_BANNER_ID", "\"$admobBannerId\"")
        buildConfigField("String", "ADMOB_REWARDED_ID", "\"$admobRewardedId\"")
        buildConfigField("String", "FORCE_COUNTRY", "\"$forcedCountry\"")
    }

    // One APK per CPU type keeps downloads small (the engine's native library is ~20 MB per type),
    // plus a universal APK for anyone unsure which to pick. Off for bundles: Play splits those itself.
    val bundling = gradle.startParameter.taskNames.any { it.contains("bundle", ignoreCase = true) }
    splits {
        abi {
            isEnable = !bundling
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }

    // Release signing: CI passes the key through environment variables (repo secrets); a local machine
    // reads ~/.android/netsentry-release.properties. Neither is in the repo. With neither, the debug key is used.
    val local = File(System.getProperty("user.home"), ".android/netsentry-release.properties")
        .takeIf { it.isFile }
        ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
    fun signing(env: String, prop: String): String? = providers.environmentVariable(env).orNull ?: local?.getProperty(prop)
    val keystore = signing("NETSENTRY_KEYSTORE", "storeFile")
    signingConfigs {
        create("release") {
            if (keystore != null) {
                storeFile = file(keystore)
                storePassword = signing("NETSENTRY_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signing("NETSENTRY_KEY_ALIAS", "keyAlias")
                keyPassword = signing("NETSENTRY_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (keystore != null) "release" else "debug")
        }
    }

    // Two store builds, same applicationId. "play" ships no ad-blocking lists (Google Play policy on
    // interfering with other apps' ads); "github" keeps every list. Library code reads the store from the
    // netsentry_store string (core-rules Store), the app from BuildConfig.STORE.
    flavorDimensions += "store"
    productFlavors {
        create("play") {
            dimension = "store"
            buildConfigField("String", "STORE", "\"play\"")
            resValue("string", "netsentry_store", "play")
        }
        create("github") {
            dimension = "store"
            buildConfigField("String", "STORE", "\"github\"")
            resValue("string", "netsentry_store", "github")
        }
    }

    buildFeatures.compose = true
    buildFeatures.buildConfig = true
    buildFeatures.resValues = true
}

dependencies {
    implementation(project(":core-engine"))
    implementation(project(":core-rules"))
    implementation(project(":core-data"))
    implementation(project(":core-design"))
    implementation(project(":feature-dashboard"))
    implementation(project(":feature-apps"))
    implementation(project(":feature-map"))
    implementation(project(":feature-logs"))
    implementation(project(":feature-settings"))
    implementation(project(":feature-premium"))
    implementation(libs.activity.compose)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    debugImplementation(libs.compose.ui.tooling)
}

// A release must never ship Google's sample ad ids or a forced country. Read from the requested task
// names (not the task graph) so it works with the configuration cache.
val releaseRequested = gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }
val sampleAds = admobAppId == sampleAdsAppId || admobBannerId == sampleBannerId || admobRewardedId == sampleRewardedId
if (releaseRequested && (sampleAds || forcedCountry.isNotEmpty()) && !project.hasProperty("allowTestAds")) {
    throw GradleException(
        "Release build needs ADMOB_APP_ID, ADMOB_BANNER_ID and ADMOB_REWARDED_ID, and no FORCE_COUNTRY (or -PallowTestAds for a trial build).",
    )
}

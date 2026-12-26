val releaseKeystorePath = System.getenv("KAMOU_RELEASE_KEYSTORE_PATH")
val releaseKeystorePassword = System.getenv("KAMOU_RELEASE_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("KAMOU_RELEASE_KEY_ALIAS")
val releaseKeyPassword = System.getenv("KAMOU_RELEASE_KEY_PASSWORD")
val releaseSigningEnabled = listOf(
    releaseKeystorePath, releaseKeystorePassword, releaseKeyAlias, releaseKeyPassword
).all { !it.isNullOrBlank() }

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.kamouvision.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.kamouvision.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 68
        versionName = "0.68.0"
    }
    signingConfigs {
        if (releaseSigningEnabled) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            if (releaseSigningEnabled) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

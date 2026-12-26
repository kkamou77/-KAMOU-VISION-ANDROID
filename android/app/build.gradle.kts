import java.net.URI

val releaseKeystorePath = System.getenv("KAMOU_RELEASE_KEYSTORE_PATH")
val releaseKeystorePassword = System.getenv("KAMOU_RELEASE_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("KAMOU_RELEASE_KEY_ALIAS")
val releaseKeyPassword = System.getenv("KAMOU_RELEASE_KEY_PASSWORD")
val releaseSigningEnabled = listOf(
    releaseKeystorePath, releaseKeystorePassword, releaseKeyAlias, releaseKeyPassword
).all { !it.isNullOrBlank() }

// The production API URL is a public origin, not a secret. Keep the static feed as
// the safe default until a persistent HTTPS backend is configured in GitHub Variables.
val configuredApiBaseUrl = System.getenv("KAMOU_API_BASE_URL")?.trim()?.trimEnd('/').orEmpty()
val defaultApiBaseUrl = "https://raw.githubusercontent.com/kkamou77/-KAMOU-VISION-ANDROID/main/docs"
val apiBaseUrl = if (configuredApiBaseUrl.isBlank()) {
    defaultApiBaseUrl
} else {
    val uri = runCatching { URI(configuredApiBaseUrl) }.getOrElse {
        throw GradleException("KAMOU_API_BASE_URL must be a valid HTTPS URL")
    }
    if (
        !uri.scheme.equals("https", ignoreCase = true) ||
        uri.host.isNullOrBlank() ||
        uri.rawUserInfo != null ||
        uri.rawQuery != null ||
        uri.rawFragment != null ||
        (uri.port != -1 && uri.port != 443)
    ) {
        throw GradleException("KAMOU_API_BASE_URL must be an HTTPS origin without credentials, query, fragment or a non-standard port")
    }
    configuredApiBaseUrl
}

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
        versionCode = 72
        versionName = "0.72.0"
        buildConfigField("String", "API_BASE_URL", "\"${apiBaseUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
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

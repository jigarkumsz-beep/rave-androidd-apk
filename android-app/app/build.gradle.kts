plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val raveServerUrl = (project.findProperty("raveServerUrl") as String?)
    ?.trim()
    ?.ifEmpty { null }
    ?: "https://rave-watch-party-808795011609.asia-southeast1.run.app"

val raveAppVersion = (project.findProperty("raveAppVersion") as String?)
    ?.trim()
    ?.ifEmpty { null }
    ?: "1.0.0"

val raveVersionCode = (project.findProperty("raveVersionCode") as String?)
    ?.trim()
    ?.toIntOrNull()
    ?: 1

val ravePackageName = (project.findProperty("ravePackageName") as String?)
    ?.trim()
    ?.ifEmpty { null }
    ?: "app.raveuzb.watchparty"

val releaseKeystorePath = System.getenv("KEYSTORE_PATH")
    ?: (project.findProperty("keystorePath") as String?)
val releaseKeystorePassword = System.getenv("KEYSTORE_PASSWORD")
    ?: (project.findProperty("keystorePassword") as String?)
val releaseKeyAlias = System.getenv("KEY_ALIAS")
    ?: (project.findProperty("keyAlias") as String?)
val releaseKeyPassword = System.getenv("KEY_PASSWORD")
    ?: (project.findProperty("keyPassword") as String?)

val hasReleaseKeystore = !releaseKeystorePath.isNullOrBlank() &&
    file(releaseKeystorePath).exists() &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "app.raveuzb.watchparty"
    compileSdk = 35

    defaultConfig {
        applicationId = ravePackageName
        minSdk = 24
        targetSdk = 35
        versionCode = raveVersionCode
        versionName = raveAppVersion

        buildConfigField(
            "String",
            "RAVE_SERVER_URL",
            "\"${raveServerUrl.replace("\"", "\\\"")}\""
        )
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.google.android.material:material:1.12.0")
}
